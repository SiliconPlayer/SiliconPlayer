use super::{close as close_reader, list, open as open_reader, read as read_reader};
use crate::archive::sha1_hex;
use crate::cache::{self, CHUNK_STATE_CACHED, CHUNK_STATE_FETCHING, CHUNK_STATE_UNCACHED};
use crate::network::credentials::{resolve_credentialed_smb_spec, CredentialStoreModel};
use crate::recents::source_identity::normalize_source_identity;
use crate::source::smb::{build_smb_source_id, SmbSourceSpec};
use std::collections::HashMap;
use std::fs::{self, File, OpenOptions};
use std::io;
use std::os::unix::fs::FileExt;
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicBool, AtomicI64, Ordering};
use std::sync::{Arc, Condvar, LazyLock, Mutex, Weak};
use std::time::{Duration, Instant};

const CHUNK_SIZE: usize = cache::DEFAULT_PROGRESSIVE_CACHE_CHUNK_SIZE_BYTES as usize;
const MAX_ARTWORK_BYTES: usize = 8 * 1024 * 1024;

struct Paths {
    cache: PathBuf,
    config: PathBuf,
}

static PATHS: Mutex<Option<Paths>> = Mutex::new(None);
static CREDENTIALS: Mutex<Option<CredentialStoreModel>> = Mutex::new(None);
static CACHES: LazyLock<Mutex<HashMap<PathBuf, Weak<Cache>>>> =
    LazyLock::new(|| Mutex::new(HashMap::new()));
static HANDLES: LazyLock<Mutex<HashMap<i64, Arc<Handle>>>> =
    LazyLock::new(|| Mutex::new(HashMap::new()));
static NEXT_HANDLE: AtomicI64 = AtomicI64::new(1);
static AVIO_GENERATION: AtomicI64 = AtomicI64::new(0);

pub fn configure(cache: PathBuf, config: PathBuf) {
    let mut paths = PATHS.lock().unwrap();
    if paths.as_ref().is_some_and(|paths| paths.config != config) {
        *CREDENTIALS.lock().unwrap() = None;
    }
    *paths = Some(Paths { cache, config });
}

pub fn update_credentials(json: &str) {
    *CREDENTIALS.lock().unwrap() = Some(CredentialStoreModel::from_json(Some(json)));
}

fn configured_paths() -> io::Result<(PathBuf, PathBuf)> {
    PATHS
        .lock()
        .unwrap()
        .as_ref()
        .map(|paths| (paths.cache.clone(), paths.config.clone()))
        .ok_or_else(|| io::Error::other("SMB cache is not configured"))
}

fn load_credentials(config: &Path) -> CredentialStoreModel {
    let path = config.join("credentials.json");
    let json = [path.clone(), crate::config::atomic::backup_path(&path)]
        .into_iter()
        .filter_map(|path| fs::read_to_string(path).ok())
        .find(|raw| {
            serde_json::from_str::<serde_json::Value>(raw).is_ok_and(|value| value.is_object())
        });
    CredentialStoreModel::from_json(json.as_deref())
}

fn resolve_spec(input: &str, config: &Path) -> io::Result<SmbSourceSpec> {
    let mut credentials = CREDENTIALS
        .lock()
        .unwrap()
        .clone()
        .unwrap_or_else(|| load_credentials(config));
    let spec = resolve_credentialed_smb_spec(&mut credentials, input, None)
        .ok_or_else(|| io::Error::other("Invalid SMB source"))?;
    if spec.share.is_empty() || spec.path.as_deref().unwrap_or_default().is_empty() {
        return Err(io::Error::other("SMB source must point to a file"));
    }
    Ok(spec)
}

fn error(error: super::SmbError) -> io::Error {
    io::Error::other(super::error_message(&error))
}

fn safe_leaf(spec: &SmbSourceSpec) -> String {
    let leaf = spec
        .path
        .as_deref()
        .unwrap_or_default()
        .rsplit('/')
        .next()
        .unwrap_or_default()
        .trim();
    let sanitized: String = leaf
        .chars()
        .map(|c| {
            if matches!(c, '\\' | '/' | ':' | '*' | '?' | '"' | '<' | '>' | '|') {
                '_'
            } else {
                c
            }
        })
        .collect();
    if sanitized.is_empty() {
        return "remote".into();
    }
    if sanitized.encode_utf16().count() <= 120 {
        return sanitized;
    }
    let units: Vec<u16> = sanitized.encode_utf16().collect();
    let extension = units
        .iter()
        .rposition(|unit| *unit == b'.' as u16)
        .map(|dot| &units[dot + 1..])
        .unwrap_or_default();
    let extension = &extension[..extension.len().min(12)];
    let stem_end = units
        .len()
        .saturating_sub(extension.len() + 1)
        .min(120 - extension.len() - 1);
    let stem = String::from_utf16_lossy(&units[..stem_end]);
    let stem = stem.trim_end_matches(['.', ' ']);
    if stem.is_empty() {
        String::from_utf16_lossy(&units[..120])
    } else if extension.is_empty() {
        stem.into()
    } else {
        format!("{stem}.{}", String::from_utf16_lossy(extension))
    }
}

struct Cache {
    size: i64,
    data: File,
    map: File,
    states: Mutex<Vec<u8>>,
    changed: Condvar,
}

fn writable(path: &Path) -> io::Result<File> {
    OpenOptions::new()
        .read(true)
        .write(true)
        .create(true)
        .truncate(false)
        .open(path)
}

fn cache_path(root: &Path, spec: &SmbSourceSpec) -> PathBuf {
    let source = build_smb_source_id(spec);
    root.join(cache::PROGRESSIVE_REMOTE_SOURCE_CACHE_DIR)
        .join(format!("{}_{}", sha1_hex(&source), safe_leaf(spec)))
}

fn cache_for(root: &Path, spec: &SmbSourceSpec, size: i64) -> io::Result<Arc<Cache>> {
    let path = cache_path(root, spec);
    let source = build_smb_source_id(spec);
    let root = root.join(cache::PROGRESSIVE_REMOTE_SOURCE_CACHE_DIR);
    fs::create_dir_all(&root)?;
    let leaf = path.file_name().unwrap().to_string_lossy().into_owned();
    let mut caches = CACHES.lock().unwrap();
    caches.retain(|_, cache| cache.strong_count() > 0);
    if let Some(cache) = caches.get(&path).and_then(Weak::upgrade) {
        if cache.size != size {
            return Err(io::Error::other("SMB cache size changed while in use"));
        }
        return Ok(cache);
    }
    let map_path = root.join(format!("{leaf}.chunks"));
    let meta_path = root.join(format!("{leaf}.meta"));
    let existing = fs::read_to_string(&meta_path).ok();
    if !cache::meta_matches(existing.as_deref(), size, CHUNK_SIZE as i32) {
        writable(&path)?.set_len(0)?;
        writable(&map_path)?.set_len(0)?;
        fs::write(&meta_path, cache::meta_contents(size, CHUNK_SIZE as i32))?;
    }
    let data = writable(&path)?;
    let map = writable(&map_path)?;
    let count = (size as u64).div_ceil(CHUNK_SIZE as u64) as i64;
    if count > i32::MAX as i64 {
        return Err(io::Error::other("SMB file too large for progressive cache"));
    }
    if map.metadata()?.len() > count as u64 {
        map.set_len(count as u64)?;
    }
    let persisted = fs::read(&map_path)?;
    let states = cache::restore_chunk_states(
        &persisted,
        data.metadata()?.len() as i64,
        size,
        CHUNK_SIZE as i32,
    );
    map.write_all_at(&states, 0)?;
    let cache = Arc::new(Cache {
        size,
        data,
        map,
        states: Mutex::new(states),
        changed: Condvar::new(),
    });
    caches.insert(path, Arc::downgrade(&cache));
    let index = root.join(".source_index.json");
    let mut entries: serde_json::Map<String, serde_json::Value> = fs::read_to_string(&index)
        .ok()
        .and_then(|text| serde_json::from_str(&text).ok())
        .unwrap_or_default();
    entries.insert(leaf, serde_json::Value::String(source));
    let _ = fs::write(index, serde_json::to_vec(&entries)?);
    Ok(cache)
}

struct Handle {
    cache: Arc<Cache>,
    reader: i64,
    prefetch: Mutex<Option<i64>>,
    cancelled: AtomicBool,
    avio: bool,
    prefetch_failed: AtomicBool,
}

impl Handle {
    fn cancelled(&self) -> bool {
        self.cancelled.load(Ordering::Acquire)
    }

    fn cancel(&self) {
        self.cancelled.store(true, Ordering::Release);
        close_reader(self.reader);
        if let Some(reader) = self.prefetch.lock().unwrap().take() {
            close_reader(reader);
        }
        let _states = self.cache.states.lock().unwrap();
        self.cache.changed.notify_all();
    }

    fn check_open(&self) -> io::Result<()> {
        if self.cancelled() {
            Err(io::Error::other("SMB cache cancelled"))
        } else {
            Ok(())
        }
    }

    fn ensure_chunk(&self, index: usize, reader: i64) -> io::Result<bool> {
        let mut states = self.cache.states.lock().unwrap();
        loop {
            self.check_open()?;
            match states[index] {
                CHUNK_STATE_CACHED => return Ok(false),
                CHUNK_STATE_FETCHING => states = self.cache.changed.wait(states).unwrap(),
                _ => {
                    states[index] = CHUNK_STATE_FETCHING;
                    break;
                }
            }
        }
        drop(states);
        let offset = index as u64 * CHUNK_SIZE as u64;
        let length = (self.cache.size as u64 - offset).min(CHUNK_SIZE as u64) as usize;
        let result = (|| {
            let bytes = read_reader(reader, offset, length).map_err(error)?;
            if bytes.len() != length {
                return Err(io::Error::other("SMB cache short read"));
            }
            self.check_open()?;
            self.cache.data.write_all_at(&bytes, offset)?;
            self.cache
                .map
                .write_all_at(&[CHUNK_STATE_CACHED], index as u64)?;
            Ok(())
        })();
        let mut states = self.cache.states.lock().unwrap();
        states[index] = if result.is_ok() {
            CHUNK_STATE_CACHED
        } else {
            CHUNK_STATE_UNCACHED
        };
        self.cache.changed.notify_all();
        result.map(|_| true)
    }

    fn prefix(&self) -> i64 {
        cache::cached_prefix_bytes(
            &self.cache.states.lock().unwrap(),
            self.cache.size,
            CHUNK_SIZE as i32,
        )
    }

    fn prefetch(&self, spec: SmbSourceSpec, target: i64, rate: Option<i64>) -> io::Result<()> {
        if self.prefix() >= target {
            return Ok(());
        }
        let (reader, size) = open_reader(&spec).map_err(error)?;
        {
            let mut prefetch = self.prefetch.lock().unwrap();
            if self.cancelled() {
                close_reader(reader);
                return Ok(());
            }
            *prefetch = Some(reader);
        }
        let result = (|| {
            if size != self.cache.size as u64 {
                return Err(io::Error::other("SMB prefetch size changed"));
            }
            let started = Instant::now();
            let mut fetched = 0i64;
            for index in 0..(target as u64).div_ceil(CHUNK_SIZE as u64) as usize {
                if self.ensure_chunk(index, reader)? {
                    fetched +=
                        (self.cache.size - index as i64 * CHUNK_SIZE as i64).min(CHUNK_SIZE as i64);
                    if let Some(rate) = rate {
                        let delay = cache::rate_limit_delay_ms(
                            fetched,
                            0,
                            started.elapsed().as_millis() as i64,
                            Some(rate),
                        );
                        if delay > 0 {
                            let states = self.cache.states.lock().unwrap();
                            let _ = self
                                .cache
                                .changed
                                .wait_timeout_while(
                                    states,
                                    Duration::from_millis(delay as u64),
                                    |_| !self.cancelled(),
                                )
                                .unwrap();
                        }
                    }
                }
            }
            Ok(())
        })();
        self.prefetch.lock().unwrap().take();
        close_reader(reader);
        result
    }
}

pub fn open(
    input: &str,
    max_prefetch: Option<i64>,
    rate: Option<i64>,
    avio: bool,
) -> io::Result<i64> {
    let generation = AVIO_GENERATION.load(Ordering::Acquire);
    let (root, config) = configured_paths()?;
    let spec = resolve_spec(input, &config)?;
    let (reader, size) = open_reader(&spec).map_err(error)?;
    let cache = match i64::try_from(size)
        .map_err(io::Error::other)
        .and_then(|size| cache_for(&root, &spec, size))
    {
        Ok(cache) => cache,
        Err(error) => {
            close_reader(reader);
            return Err(error);
        }
    };
    let handle = Arc::new(Handle {
        cache,
        reader,
        prefetch: Mutex::new(None),
        cancelled: AtomicBool::new(false),
        avio,
        prefetch_failed: AtomicBool::new(false),
    });
    let id = NEXT_HANDLE.fetch_add(1, Ordering::Relaxed);
    {
        let mut handles = HANDLES.lock().unwrap();
        if avio && generation != AVIO_GENERATION.load(Ordering::Acquire) {
            handle.cancel();
            return Err(io::Error::other("SMB AVIO open cancelled"));
        }
        handles.insert(id, handle.clone());
    }
    let target = cache::prefetch_target_bytes(max_prefetch, handle.cache.size);
    if handle.prefix() < target {
        let prefetch = handle.clone();
        let source = spec.clone();
        if std::thread::Builder::new()
            .name("smb-prefetch".into())
            .spawn(move || {
                if prefetch.prefetch(source, target, rate).is_err() {
                    prefetch.prefetch_failed.store(true, Ordering::Release);
                }
            })
            .is_err()
        {
            handle.prefetch_failed.store(true, Ordering::Release);
        }
    }
    if avio {
        let _ = std::thread::Builder::new()
            .name("smb-artwork".into())
            .spawn(move || {
                let _ = cache_artwork(&root, &spec);
            });
    }
    Ok(id)
}

fn handle(id: i64) -> io::Result<Arc<Handle>> {
    HANDLES
        .lock()
        .unwrap()
        .get(&id)
        .cloned()
        .ok_or_else(|| io::Error::other("SMB cache handle is closed"))
}

pub fn read(id: i64, offset: u64, buffer: &mut [u8]) -> io::Result<usize> {
    let handle = handle(id)?;
    handle.check_open()?;
    let length = (handle.cache.size as u64)
        .saturating_sub(offset)
        .min(buffer.len() as u64) as usize;
    if length == 0 {
        return Ok(0);
    }
    let first = offset / CHUNK_SIZE as u64;
    let last = (offset + length as u64 - 1) / CHUNK_SIZE as u64;
    for index in first..=last {
        handle.ensure_chunk(index as usize, handle.reader)?;
    }
    handle.check_open()?;
    handle
        .cache
        .data
        .read_exact_at(&mut buffer[..length], offset)?;
    Ok(length)
}

pub fn size(id: i64) -> io::Result<i64> {
    Ok(handle(id)?.cache.size)
}

fn cached_source_size(root: &Path, spec: &SmbSourceSpec) -> Option<i64> {
    let path = cache_path(root, spec);
    if let Some(cache) = CACHES.lock().unwrap().get(&path).and_then(Weak::upgrade) {
        return Some(cache.size);
    }
    let mut meta_path = path.into_os_string();
    meta_path.push(".meta");
    let contents = fs::read_to_string(meta_path).ok()?;
    let size = contents
        .lines()
        .find_map(|line| line.strip_prefix("sizeBytes="))?
        .parse::<i64>()
        .ok()?;
    (size > 0 && cache::meta_matches(Some(&contents), size, CHUNK_SIZE as i32)).then_some(size)
}

pub fn source_size(input: &str) -> Option<i64> {
    let (root, _) = configured_paths().ok()?;
    let spec = crate::source::parse_smb_source_spec(input)?;
    cached_source_size(&root, &spec)
}

pub fn prefix(id: i64) -> io::Result<i64> {
    let handle = handle(id)?;
    if handle.prefetch_failed.load(Ordering::Acquire) {
        return Err(io::Error::other("SMB prefetch failed"));
    }
    Ok(handle.prefix())
}

pub fn close(id: i64) {
    let handle = HANDLES.lock().unwrap().remove(&id);
    if let Some(handle) = handle {
        handle.cancel();
    }
}

pub fn cancel_all() {
    let handles = {
        let mut handles = HANDLES.lock().unwrap();
        AVIO_GENERATION.fetch_add(1, Ordering::AcqRel);
        let ids = handles
            .iter()
            .filter_map(|(id, handle)| handle.avio.then_some(*id))
            .collect::<Vec<_>>();
        ids.into_iter()
            .filter_map(|id| handles.remove(&id))
            .collect::<Vec<_>>()
    };
    for handle in handles {
        handle.cancel();
    }
}

fn cache_artwork(root: &Path, spec: &SmbSourceSpec) -> io::Result<()> {
    let names = [
        "cover.jpg",
        "cover.jpeg",
        "cover.png",
        "cover.webp",
        "folder.jpg",
        "folder.jpeg",
        "folder.png",
        "folder.webp",
        "album.jpg",
        "album.jpeg",
        "album.png",
        "album.webp",
        "front.jpg",
        "front.jpeg",
        "front.png",
        "front.webp",
        "artwork.jpg",
        "artwork.jpeg",
        "artwork.png",
        "artwork.webp",
    ];
    let source = build_smb_source_id(spec);
    let identity = normalize_source_identity(Some(&source)).unwrap_or(source);
    let directory = root.join("remote_source_artwork");
    let key = format!("{}.artwork", sha1_hex(&identity));
    let target = directory.join(&key);
    if target.metadata().is_ok_and(|meta| meta.len() > 0) {
        return Ok(());
    }
    let path = spec.path.as_deref().unwrap_or_default();
    let parent = path
        .rsplit_once('/')
        .map(|(parent, _)| parent)
        .unwrap_or_default();
    let entries = list(spec, Some(parent)).map_err(error)?;
    let Some(entry) = names.iter().find_map(|name| {
        entries
            .iter()
            .find(|entry| !entry.is_directory && entry.name.eq_ignore_ascii_case(name))
    }) else {
        return Ok(());
    };
    let mut artwork = spec.clone();
    artwork.path = Some(if parent.is_empty() {
        entry.name.clone()
    } else {
        format!("{parent}/{}", entry.name)
    });
    let (reader, size) = open_reader(&artwork).map_err(error)?;
    let result = (|| {
        if size == 0 || size > MAX_ARTWORK_BYTES as u64 {
            return Ok(());
        }
        let bytes = read_reader(reader, 0, size as usize).map_err(error)?;
        if bytes.len() as u64 != size {
            return Err(io::Error::other("SMB artwork short read"));
        }
        fs::create_dir_all(&directory)?;
        let temp = directory.join(format!(
            "{key}.{}.part",
            NEXT_HANDLE.fetch_add(1, Ordering::Relaxed)
        ));
        fs::write(&temp, &bytes)?;
        let result = fs::rename(&temp, &target);
        if result.is_err() {
            let _ = fs::remove_file(&temp);
        }
        result
    })();
    close_reader(reader);
    result
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::sync::mpsc;

    fn fixture_dir() -> PathBuf {
        let dir = std::env::temp_dir().join(format!(
            "silicon-smb-cache-{}-{}",
            std::process::id(),
            NEXT_HANDLE.fetch_add(1, Ordering::Relaxed)
        ));
        fs::create_dir_all(&dir).unwrap();
        dir
    }

    #[test]
    fn credentials_recover_from_non_object_primary() {
        let root = fixture_dir();
        let path = root.join("credentials.json");
        fs::write(&path, "[]").unwrap();
        fs::write(crate::config::atomic::backup_path(&path), r#"{"version":1,"smb":[{"host":"fixture","share":"media","username":"test","password":"dummy"}],"http":[]}"#).unwrap();
        let spec = crate::source::parse_smb_source_spec("smb://fixture/media/test.wav").unwrap();
        let spec = load_credentials(&root).apply_smb(&spec);
        assert_eq!(spec.username.as_deref(), Some("test"));
        assert_eq!(spec.password.as_deref(), Some("dummy"));
        fs::remove_dir_all(root).unwrap();
    }

    #[test]
    fn source_size_reports_full_length_of_partial_cache() {
        let root = fixture_dir();
        let spec = crate::source::parse_smb_source_spec("smb://fixture/media/test.flac").unwrap();
        let credentialed = crate::source::parse_smb_source_spec(
            "smb://user:secret@fixture/media/test.flac",
        ).unwrap();
        let other = crate::source::parse_smb_source_spec("smb://fixture/other/test.flac").unwrap();
        let size = 5 * 1024 * 1024 * 1024i64;
        assert_eq!(cached_source_size(&root, &spec), None);
        let cache = cache_for(&root, &spec, size).unwrap();
        assert_eq!(cache.data.metadata().unwrap().len(), 0);
        assert_eq!(cached_source_size(&root, &credentialed), Some(size));
        assert_eq!(cached_source_size(&root, &other), None);
        drop(cache);
        assert_eq!(cached_source_size(&root, &spec), Some(size));
        let mut meta_path = cache_path(&root, &spec).into_os_string();
        meta_path.push(".meta");
        fs::write(meta_path, "sizeBytes=123\n").unwrap();
        assert_eq!(cached_source_size(&root, &spec), None);
        fs::remove_dir_all(root).unwrap();
    }

    #[test]
    fn cancel_wakes_chunk_waiter() {
        let root = fixture_dir();
        let spec = crate::source::parse_smb_source_spec("smb://fixture/media/test.wav").unwrap();
        let cache = cache_for(&root, &spec, CHUNK_SIZE as i64).unwrap();
        cache.states.lock().unwrap()[0] = CHUNK_STATE_FETCHING;
        let handle = Arc::new(Handle {
            cache,
            reader: -1,
            prefetch: Mutex::new(None),
            cancelled: AtomicBool::new(false),
            avio: true,
            prefetch_failed: AtomicBool::new(false),
        });
        let (sender, receiver) = mpsc::channel();
        let waiter = handle.clone();
        let thread =
            std::thread::spawn(move || sender.send(waiter.ensure_chunk(0, -1).is_err()).unwrap());
        assert!(receiver.recv_timeout(Duration::from_millis(100)).is_err());
        handle.cancel();
        assert!(receiver.recv_timeout(Duration::from_secs(2)).unwrap());
        thread.join().unwrap();
        fs::remove_dir_all(root).unwrap();
    }

    #[test]
    fn live_cache_reuses_persisted_chunks() {
        let Ok(uri) = std::env::var("SILICONPLAYER_SMB_TEST_URI") else {
            return;
        };
        let root = fixture_dir();
        configure(root.clone(), root.clone());
        let handle = open(&uri, Some(0), None, false).unwrap();
        let length = size(handle).unwrap();
        assert!(length > 0);
        let mut head = [0; 4096];
        let count = read(handle, 0, &mut head).unwrap();
        assert_eq!(count as i64, length.min(head.len() as i64));
        let mut tail = [0; 64];
        assert_eq!(read(handle, length as u64 - 1, &mut tail).unwrap(), 1);
        let previous_prefix = prefix(handle).unwrap();
        close(handle);
        let reopened = open(&uri, Some(0), None, false).unwrap();
        let mut again = [0; 4096];
        assert_eq!(read(reopened, 0, &mut again).unwrap(), count);
        assert_eq!(again, head);
        assert_eq!(prefix(reopened).unwrap(), previous_prefix);
        close(reopened);
        assert!(read(reopened, 0, &mut again).is_err());
        fs::remove_dir_all(root).unwrap();
    }
}
