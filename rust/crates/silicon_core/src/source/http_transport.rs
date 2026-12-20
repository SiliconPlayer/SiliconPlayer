use super::http::{parse_http_source_spec, HttpSourceSpec};
use crate::network::credentials::CredentialStoreModel;
use base64::{engine::general_purpose::STANDARD, Engine};
use serde::{Deserialize, Serialize};
use std::collections::{BTreeMap, HashMap};
use std::io::Read;
use std::sync::{
    atomic::{AtomicBool, AtomicI64, Ordering},
    mpsc::{self, Receiver, RecvTimeoutError, SyncSender},
    Arc, Mutex, OnceLock,
};
use std::time::Duration;
use url::Url;

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Request {
    url: String,
    method: String,
    headers: BTreeMap<String, String>,
    connect_timeout: u64,
    read_timeout: u64,
    follow_redirects: bool,
    credentials: Option<String>,
}

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Response {
    status: u16,
    reason: String,
    final_url: String,
    headers: BTreeMap<String, String>,
}

struct Stream {
    receiver: Receiver<Result<Vec<u8>, String>>,
    pending: Vec<u8>,
    offset: usize,
    eof: bool,
}

struct Connection {
    cancelled: Arc<AtomicBool>,
    response: Mutex<Receiver<Result<Response, String>>>,
    stream: Mutex<Stream>,
}

static NEXT_ID: AtomicI64 = AtomicI64::new(1);
static CONNECTIONS: OnceLock<Mutex<HashMap<i64, Arc<Connection>>>> = OnceLock::new();

fn connections() -> &'static Mutex<HashMap<i64, Arc<Connection>>> {
    CONNECTIONS.get_or_init(|| Mutex::new(HashMap::new()))
}

fn connection(id: i64) -> Result<Arc<Connection>, String> {
    connections()
        .lock()
        .unwrap()
        .get(&id)
        .cloned()
        .ok_or_else(|| "HTTP connection closed".into())
}

fn receive<T>(receiver: &Receiver<T>, cancelled: &AtomicBool) -> Result<T, String> {
    loop {
        if cancelled.load(Ordering::Acquire) {
            return Err("HTTP request cancelled".into());
        }
        match receiver.recv_timeout(Duration::from_millis(100)) {
            Ok(value) => return Ok(value),
            Err(RecvTimeoutError::Timeout) => continue,
            Err(RecvTimeoutError::Disconnected) => return Err("HTTP connection closed".into()),
        }
    }
}

pub fn start(request: Request) -> Result<i64, String> {
    let cancelled = Arc::new(AtomicBool::new(false));
    let (response_tx, response_rx) = mpsc::sync_channel(1);
    let (body_tx, body_rx) = mpsc::sync_channel(2);
    let worker_cancelled = Arc::clone(&cancelled);
    std::thread::Builder::new()
        .name("silicon-http".into())
        .spawn(move || match open(request, &worker_cancelled) {
            Ok((response, metadata)) => {
                if response_tx.send(Ok(metadata)).is_ok() {
                    transfer(response.into_reader(), &body_tx, &worker_cancelled);
                }
            }
            Err(error) => {
                let _ = response_tx.send(Err(error));
            }
        })
        .map_err(|error| error.to_string())?;
    let id = NEXT_ID.fetch_add(1, Ordering::Relaxed);
    connections().lock().unwrap().insert(
        id,
        Arc::new(Connection {
            cancelled,
            response: Mutex::new(response_rx),
            stream: Mutex::new(Stream {
                receiver: body_rx,
                pending: Vec::new(),
                offset: 0,
                eof: false,
            }),
        }),
    );
    Ok(id)
}

fn transfer(
    mut reader: impl Read,
    sender: &SyncSender<Result<Vec<u8>, String>>,
    cancelled: &AtomicBool,
) {
    while !cancelled.load(Ordering::Acquire) {
        let mut buffer = vec![0; 32 * 1024];
        match reader.read(&mut buffer) {
            Ok(count) => {
                buffer.truncate(count);
                if sender.send(Ok(buffer)).is_err() || count == 0 {
                    return;
                }
            }
            Err(error) => {
                let _ = sender.send(Err(error.to_string()));
                return;
            }
        }
    }
}

pub fn response(id: i64) -> Result<Response, String> {
    let connection = connection(id)?;
    let response = connection.response.lock().unwrap();
    receive(&response, &connection.cancelled)?
}

pub fn read(id: i64, output: &mut [u8]) -> Result<usize, String> {
    if output.is_empty() {
        return Ok(0);
    }
    let connection = connection(id)?;
    let mut stream = connection.stream.lock().unwrap();
    if stream.eof {
        return Ok(0);
    }
    if stream.offset == stream.pending.len() {
        stream.pending = receive(&stream.receiver, &connection.cancelled)??;
        stream.offset = 0;
        if stream.pending.is_empty() {
            stream.eof = true;
            return Ok(0);
        }
    }
    let count = output.len().min(stream.pending.len() - stream.offset);
    output[..count].copy_from_slice(&stream.pending[stream.offset..stream.offset + count]);
    stream.offset += count;
    Ok(count)
}

pub fn close(id: i64) {
    if let Some(connection) = connections().lock().unwrap().remove(&id) {
        connection.cancelled.store(true, Ordering::Release);
    }
}

fn authorization(spec: &HttpSourceSpec) -> Option<String> {
    if spec.username.is_none() && spec.password.is_none() {
        return None;
    }
    Some(format!(
        "Basic {}",
        STANDARD.encode(format!(
            "{}:{}",
            spec.username.as_deref().unwrap_or_default(),
            spec.password.as_deref().unwrap_or_default()
        ))
    ))
}

fn open(request: Request, cancelled: &AtomicBool) -> Result<(ureq::Response, Response), String> {
    let mut url = Url::parse(&request.url).map_err(|_| "Invalid HTTP URL")?;
    let initial_origin = url.origin();
    let initial_auth = parse_http_source_spec(url.as_str())
        .as_ref()
        .and_then(authorization);
    let credentials = request
        .credentials
        .as_deref()
        .map(|json| CredentialStoreModel::from_json(Some(json)));
    let agent = ureq::AgentBuilder::new()
        .redirects(0)
        .timeout_connect(Duration::from_millis(request.connect_timeout.max(1)))
        .timeout_read(Duration::from_millis(request.read_timeout.max(1)))
        .timeout_write(Duration::from_millis(request.read_timeout.max(1)))
        .build();
    if !matches!(request.method.as_str(), "GET" | "HEAD") {
        return Err("Invalid HTTP method".into());
    }
    for hop in 0..=6 {
        if cancelled.load(Ordering::Acquire) {
            return Err("HTTP request cancelled".into());
        }
        if !matches!(url.scheme(), "http" | "https") {
            return Err(format!("Refused redirect to {}", url.scheme()));
        }
        let spec = parse_http_source_spec(url.as_str()).ok_or("Invalid HTTP URL")?;
        let spec = credentials
            .as_ref()
            .map_or(spec.clone(), |store| store.apply_http(&spec));
        let auth = authorization(&spec).or_else(|| {
            if url.origin() == initial_origin {
                initial_auth.clone()
            } else {
                None
            }
        });
        let _ = url.set_username("");
        let _ = url.set_password(None);
        let mut call = agent.request(&request.method, url.as_str());
        for (key, value) in &request.headers {
            if key.eq_ignore_ascii_case("authorization") && url.origin() != initial_origin {
                continue;
            }
            call = call.set(key, value);
        }
        if let Some(auth) = auth {
            if url.origin() != initial_origin
                || !request
                    .headers
                    .keys()
                    .any(|key| key.eq_ignore_ascii_case("authorization"))
            {
                call = call.set("Authorization", &auth);
            }
        }
        let response = match call.call() {
            Ok(response) | Err(ureq::Error::Status(_, response)) => response,
            Err(error) => return Err(error.to_string()),
        };
        let status = response.status();
        if request.follow_redirects && (300..400).contains(&status) {
            if hop == 6 {
                return Err("Too many redirects".into());
            }
            let location = response
                .header("Location")
                .ok_or_else(|| format!("Redirect missing Location header (HTTP {status})"))?;
            url = url.join(location).map_err(|_| "Invalid redirect URL")?;
            continue;
        }
        let headers = response
            .headers_names()
            .into_iter()
            .filter_map(|key| {
                response
                    .header(&key)
                    .map(|value| (key.to_ascii_lowercase(), value.to_owned()))
            })
            .collect();
        let metadata = Response {
            status,
            reason: response.status_text().into(),
            final_url: url.to_string(),
            headers,
        };
        return Ok((response, metadata));
    }
    Err("Too many redirects".into())
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::io::{BufRead, BufReader, Write};
    use std::net::TcpListener;

    fn request(url: String) -> Request {
        Request {
            url,
            method: "GET".into(),
            headers: BTreeMap::new(),
            connect_timeout: 2000,
            read_timeout: 2000,
            follow_redirects: true,
            credentials: None,
        }
    }

    fn server(responses: Vec<&'static str>) -> (String, std::thread::JoinHandle<Vec<String>>) {
        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let url = format!("http://{}", listener.local_addr().unwrap());
        let worker = std::thread::spawn(move || {
            let mut requests = Vec::new();
            for response in responses {
                let (mut stream, _) = listener.accept().unwrap();
                let mut reader = BufReader::new(&mut stream);
                let mut request = String::new();
                loop {
                    let mut line = String::new();
                    reader.read_line(&mut line).unwrap();
                    request.push_str(&line);
                    if line == "\r\n" || line.is_empty() {
                        break;
                    }
                }
                requests.push(request);
                stream.write_all(response.as_bytes()).unwrap();
            }
            requests
        });
        (url, worker)
    }

    #[test]
    fn follows_redirects_and_reads_stream_in_small_chunks() {
        let (url, worker) = server(vec![
            "HTTP/1.1 302 Found\r\nLocation: /music\r\nContent-Length: 0\r\nConnection: close\r\n\r\n",
            "HTTP/1.1 200 OK\r\nContent-Length: 5\r\nConnection: close\r\n\r\nhello",
        ]);
        let mut request = request(url.replacen("://", "://user:secret@", 1));
        request.headers.insert("User-Agent".into(), "test".into());
        let handle = start(request).unwrap();
        let metadata = response(handle).unwrap();
        assert_eq!(metadata.final_url, format!("{url}/music"));
        assert_eq!(metadata.status, 200);
        let mut buffer = [0; 2];
        let mut data = Vec::new();
        loop {
            let count = read(handle, &mut buffer).unwrap();
            if count == 0 {
                break;
            }
            data.extend_from_slice(&buffer[..count]);
        }
        close(handle);
        assert_eq!(data, b"hello");
        for request in worker.join().unwrap() {
            assert!(request
                .to_ascii_lowercase()
                .contains("authorization: basic "));
        }
    }

    #[test]
    fn refuses_non_http_redirects_and_preserves_http_status() {
        let (url, worker) = server(vec!["HTTP/1.1 302 Found\r\nLocation: file:///tmp/private\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"]);
        let handle = start(request(url)).unwrap();
        assert!(response(handle).unwrap_err().contains("Refused redirect"));
        close(handle);
        worker.join().unwrap();
        let (url, worker) = server(vec![
            "HTTP/1.1 401 Unauthorized\r\nContent-Length: 0\r\nConnection: close\r\n\r\n",
        ]);
        let handle = start(request(url)).unwrap();
        assert_eq!(response(handle).unwrap().status, 401);
        close(handle);
        worker.join().unwrap();
    }

    #[test]
    fn redirect_does_not_forward_credentials_to_another_origin() {
        let (target, target_worker) = server(vec![
            "HTTP/1.1 200 OK\r\nContent-Length: 0\r\nConnection: close\r\n\r\n",
        ]);
        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let url = format!("http://user:secret@{}", listener.local_addr().unwrap());
        let worker = std::thread::spawn(move || {
            let (mut stream, _) = listener.accept().unwrap();
            let mut reader = BufReader::new(&mut stream);
            loop {
                let mut line = String::new();
                reader.read_line(&mut line).unwrap();
                if line == "\r\n" || line.is_empty() {
                    break;
                }
            }
            write!(stream, "HTTP/1.1 302 Found\r\nLocation: {target}\r\nContent-Length: 0\r\nConnection: close\r\n\r\n").unwrap();
        });
        let handle = start(request(url)).unwrap();
        assert_eq!(response(handle).unwrap().status, 200);
        close(handle);
        worker.join().unwrap();
        let requests = target_worker.join().unwrap();
        assert!(!requests[0].to_ascii_lowercase().contains("authorization:"));
    }

    #[test]
    fn cancels_waiting_body_read() {
        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let url = format!("http://{}", listener.local_addr().unwrap());
        let (release, wait) = mpsc::channel();
        let worker = std::thread::spawn(move || {
            let (mut stream, _) = listener.accept().unwrap();
            let mut buf = [0; 1024];
            stream.read(&mut buf).unwrap();
            stream
                .write_all(b"HTTP/1.1 200 OK\r\nContent-Length: 100\r\n\r\n")
                .unwrap();
            wait.recv().unwrap();
        });
        let handle = start(request(url)).unwrap();
        response(handle).unwrap();
        let reader = std::thread::spawn(move || read(handle, &mut [0; 8]));
        std::thread::sleep(Duration::from_millis(20));
        close(handle);
        assert!(reader.join().unwrap().is_err());
        release.send(()).unwrap();
        worker.join().unwrap();
    }
}
