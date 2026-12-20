use silicon_smb_abi::{BrowserEntry, SmbBuffer, SmbError, SmbSourceSpec};
use smb2::{
    ClientConfig, Error, ErrorKind, FileAttributes, FileReader, ShareListOptions, SmbClient, Tree,
};
use std::collections::HashMap;
use std::panic::{catch_unwind, AssertUnwindSafe};
use std::sync::atomic::{AtomicI64, Ordering};
use std::sync::{Arc, LazyLock, Mutex, OnceLock};
use tokio::runtime::Runtime;
use tokio::sync::{watch, Mutex as AsyncMutex};

static RUNTIME: OnceLock<Runtime> = OnceLock::new();
static NEXT_HANDLE: AtomicI64 = AtomicI64::new(1);
static FILES: LazyLock<Mutex<HashMap<i64, Arc<OpenFile>>>> =
    LazyLock::new(|| Mutex::new(HashMap::new()));
type SessionKey = (String, String, String);
type SessionSlot = Arc<AsyncMutex<Option<Session>>>;
static SESSIONS: LazyLock<Mutex<HashMap<SessionKey, SessionSlot>>> =
    LazyLock::new(|| Mutex::new(HashMap::new()));

fn runtime() -> &'static Runtime {
    RUNTIME.get_or_init(|| {
        tokio::runtime::Builder::new_multi_thread()
            .worker_threads(2)
            .enable_all()
            .build()
            .expect("SMB runtime")
    })
}

fn address(host: &str) -> String {
    let host = host.trim().trim_start_matches('[').trim_end_matches(']');
    if host.matches(':').count() == 1
        && host
            .rsplit_once(':')
            .is_some_and(|(_, port)| port.parse::<u16>().is_ok())
    {
        return host.to_string();
    }
    if host.contains(':') {
        format!("[{host}]:445")
    } else {
        format!("{host}:445")
    }
}

fn key(spec: &SmbSourceSpec) -> SessionKey {
    (
        spec.host.clone(),
        spec.username.clone().unwrap_or_default(),
        spec.password.clone().unwrap_or_default(),
    )
}

async fn connect(spec: &SmbSourceSpec) -> smb2::Result<SmbClient> {
    let (_, username, mut password) = key(spec);
    if username.is_empty() {
        password.clear();
    }
    let mut config = ClientConfig {
        addr: address(&spec.host),
        username,
        password,
        auto_reconnect: true,
        ..Default::default()
    };
    match SmbClient::connect(config.clone()).await {
        Err(error)
            if config.username.is_empty()
                && matches!(
                    error.kind(),
                    ErrorKind::AuthRequired | ErrorKind::AccessDenied | ErrorKind::SigningRequired
                ) =>
        {
            config.username = "guest".into();
            match SmbClient::connect(config).await {
                Err(error)
                    if matches!(
                        error.kind(),
                        ErrorKind::AuthRequired
                            | ErrorKind::AccessDenied
                            | ErrorKind::SigningRequired
                    ) =>
                {
                    Err(Error::Auth {
                        message: "Unable to authenticate SMB session".into(),
                    })
                }
                result => result,
            }
        }
        result => result,
    }
}

struct Session {
    client: SmbClient,
    trees: HashMap<String, Tree>,
}

pub fn list(spec: &SmbSourceSpec, path: Option<&str>) -> smb2::Result<Vec<BrowserEntry>> {
    let slot = SESSIONS
        .lock()
        .unwrap()
        .entry(key(spec))
        .or_insert_with(|| Arc::new(AsyncMutex::new(None)))
        .clone();
    runtime().block_on(async {
        let mut session = slot.lock().await;
        for attempt in 0..2 {
            if session.is_none() {
                *session = Some(Session {
                    client: connect(spec).await?,
                    trees: HashMap::new(),
                });
            }
            let result = list_entries(session.as_mut().unwrap(), spec, path).await;
            match result {
                Err(error) if attempt == 0 && error.is_retryable() => *session = None,
                result => return result,
            }
        }
        unreachable!()
    })
}

async fn list_entries(
    session: &mut Session,
    spec: &SmbSourceSpec,
    path: Option<&str>,
) -> smb2::Result<Vec<BrowserEntry>> {
    let mut entries = if let Some(path) = path {
        if !session.trees.contains_key(&spec.share) {
            let tree = session.client.connect_share(&spec.share).await?;
            session.trees.insert(spec.share.clone(), tree);
        }
        let tree = session.trees.get_mut(&spec.share).unwrap();
        session
            .client
            .list_directory(tree, path)
            .await?
            .into_iter()
            .map(|entry| BrowserEntry {
                name: entry.name.trim().to_string(),
                is_directory: entry.is_directory,
                size_bytes: if entry.is_directory { 0 } else { entry.size },
                is_hidden: entry.attributes.contains(FileAttributes::HIDDEN),
            })
            .collect::<Vec<_>>()
    } else {
        session
            .client
            .list_shares_with(ShareListOptions::new().include_hidden(true))
            .await?
            .into_iter()
            .filter(|share| !share.name.eq_ignore_ascii_case("IPC$"))
            .map(|share| BrowserEntry {
                is_hidden: share.name.ends_with('$'),
                name: share.name.trim().to_string(),
                is_directory: true,
                size_bytes: 0,
            })
            .collect()
    };
    entries
        .retain(|entry| !entry.name.trim().is_empty() && entry.name != "." && entry.name != "..");
    entries.sort_by(|a, b| {
        b.is_directory
            .cmp(&a.is_directory)
            .then_with(|| a.name.to_lowercase().cmp(&b.name.to_lowercase()))
            .then_with(|| a.name.cmp(&b.name))
    });
    Ok(entries)
}

struct Reader {
    client: SmbClient,
    tree: Tree,
    file: FileReader,
}

struct OpenFile {
    reader: AsyncMutex<Option<Reader>>,
    cancelled: watch::Sender<bool>,
    size: u64,
}

pub fn open(spec: &SmbSourceSpec) -> smb2::Result<(i64, u64)> {
    let reader = runtime().block_on(async {
        let mut client = connect(spec).await?;
        let tree = client.connect_share(&spec.share).await?;
        let file = client
            .open_file_reader(&tree, spec.path.as_deref().unwrap_or_default())
            .await?;
        Ok::<_, Error>(Reader { client, tree, file })
    })?;
    let size = reader.file.size();
    let handle = NEXT_HANDLE.fetch_add(1, Ordering::Relaxed);
    let (cancelled, _) = watch::channel(false);
    FILES.lock().unwrap().insert(
        handle,
        Arc::new(OpenFile {
            reader: AsyncMutex::new(Some(reader)),
            cancelled,
            size,
        }),
    );
    Ok((handle, size))
}

pub fn read(handle: i64, offset: u64, length: usize) -> smb2::Result<Vec<u8>> {
    let file = FILES
        .lock()
        .unwrap()
        .get(&handle)
        .cloned()
        .ok_or(Error::Disconnected)?;
    let mut cancelled = file.cancelled.subscribe();
    runtime().block_on(async {
        tokio::select! {
            biased;
            _ = cancelled.wait_for(|value| *value) => Err(Error::Cancelled),
            result = async {
                let mut guard = file.reader.lock().await;
                let reader = guard.as_mut().ok_or(Error::Cancelled)?;
                let length = (length as u64).min(file.size.saturating_sub(offset));
                match reader.file.read_at(offset, length).await {
                    Err(error) if error.is_retryable() || error.kind() == ErrorKind::SessionExpired => {
                        let Reader { client, tree, file } = reader;
                        *file = client.reopen_file_reader(tree, file).await?;
                        file.read_at(offset, length).await
                    }
                    result => result,
                }
            } => result,
        }
    })
}

pub fn close(handle: i64) {
    let file = FILES.lock().unwrap().remove(&handle);
    if let Some(file) = file {
        file.cancelled.send_replace(true);
        runtime().spawn(async move {
            if let Some(reader) = file.reader.lock().await.take() {
                let Reader {
                    mut client,
                    tree,
                    file,
                } = reader;
                let _ = file.close().await;
                let _ = client.disconnect_share(&tree).await;
            }
        });
    }
}

pub fn error_message(error: &Error) -> String {
    if let Error::Auth { message } = error {
        if message == "Unable to authenticate SMB session" {
            return message.clone();
        }
    }
    if let Some(status) = error.status() {
        let name = match status.0 {
            0xc000006a => "STATUS_WRONG_PASSWORD".to_string(),
            _ => status.to_string(),
        };
        return format!("{name}: {error}");
    }
    match error.kind() {
        ErrorKind::GuestSessionRefused => format!("STATUS_LOGON_FAILURE: {error}"),
        ErrorKind::AuthRequired | ErrorKind::SigningRequired => {
            format!("Unable to authenticate SMB session: {error}")
        }
        ErrorKind::AccessDenied => format!("STATUS_ACCESS_DENIED: {error}"),
        _ => error.to_string(),
    }
}

fn encode_result(result: Result<Vec<u8>, SmbError>) -> SmbBuffer {
    let (bytes, status) = match result {
        Ok(bytes) => (bytes, 0),
        Err(error) => (serde_json::to_vec(&error).unwrap_or_default(), 1),
    };
    let bytes = bytes.into_boxed_slice();
    let len = bytes.len();
    let data = Box::into_raw(bytes) as *mut u8;
    SmbBuffer { data, len, status }
}

fn protocol_error(error: Error) -> SmbError {
    SmbError {
        kind: format!("{:?}", error.kind()),
        message: error_message(&error),
    }
}

fn ffi_result(operation: impl FnOnce() -> Result<Vec<u8>, SmbError>) -> SmbBuffer {
    let result = catch_unwind(AssertUnwindSafe(operation))
        .unwrap_or_else(|_| Err(SmbError::internal("SMB backend panicked")));
    encode_result(result)
}

unsafe fn decode<T: serde::de::DeserializeOwned>(
    data: *const u8,
    len: usize,
) -> Result<T, SmbError> {
    if data.is_null() || len > isize::MAX as usize {
        return Err(SmbError::internal("Invalid SMB request buffer"));
    }
    let data = unsafe { std::slice::from_raw_parts(data, len) };
    serde_json::from_slice(data).map_err(|error| SmbError::internal(error.to_string()))
}

fn encode<T: serde::Serialize>(value: &T) -> Result<Vec<u8>, SmbError> {
    serde_json::to_vec(value).map_err(|error| SmbError::internal(error.to_string()))
}

#[no_mangle]
pub extern "C" fn silicon_smb_abi_version() -> u32 {
    silicon_smb_abi::ABI_VERSION
}

#[no_mangle]
pub unsafe extern "C" fn silicon_smb_list(data: *const u8, len: usize) -> SmbBuffer {
    ffi_result(|| {
        let (spec, path): (SmbSourceSpec, Option<String>) = unsafe { decode(data, len) }?;
        encode(&list(&spec, path.as_deref()).map_err(protocol_error)?)
    })
}

#[no_mangle]
pub unsafe extern "C" fn silicon_smb_open(data: *const u8, len: usize) -> SmbBuffer {
    ffi_result(|| {
        let spec: SmbSourceSpec = unsafe { decode(data, len) }?;
        encode(&open(&spec).map_err(protocol_error)?)
    })
}

#[no_mangle]
pub extern "C" fn silicon_smb_read(handle: i64, offset: u64, length: usize) -> SmbBuffer {
    ffi_result(|| read(handle, offset, length).map_err(protocol_error))
}

#[no_mangle]
pub extern "C" fn silicon_smb_close(handle: i64) {
    let _ = catch_unwind(AssertUnwindSafe(|| close(handle)));
}

#[no_mangle]
pub unsafe extern "C" fn silicon_smb_free(buffer: SmbBuffer) {
    if !buffer.data.is_null() {
        unsafe {
            drop(Box::from_raw(std::ptr::slice_from_raw_parts_mut(
                buffer.data,
                buffer.len,
            )));
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn server_address_handles_ipv4_ipv6_and_explicit_port() {
        assert_eq!(address("nas.local"), "nas.local:445");
        assert_eq!(address("127.0.0.1:14445"), "127.0.0.1:14445");
        assert_eq!(address("::1"), "[::1]:445");
    }

    #[test]
    fn invalid_handle_returns_serialized_error_through_abi() {
        let buffer = silicon_smb_read(-1, 0, 1);
        assert_eq!(buffer.status, 1);
        let bytes = unsafe { std::slice::from_raw_parts(buffer.data, buffer.len) };
        let error: SmbError = serde_json::from_slice(bytes).unwrap();
        assert_eq!(error.kind, format!("{:?}", Error::Disconnected.kind()));
        unsafe { silicon_smb_free(buffer) };
    }
}
