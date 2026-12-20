pub mod avio;

use crate::source::smb::SmbSourceSpec;
use libloading::Library;
pub use silicon_smb_abi::{BrowserEntry, SmbError};
use silicon_smb_abi::{CloseFn, FreeFn, ReadFn, RequestFn, SmbBuffer, VersionFn, ABI_VERSION};
use std::ffi::{CStr, OsStr};
use std::os::unix::ffi::OsStrExt;
use std::path::Path;
use std::sync::OnceLock;

type Result<T> = std::result::Result<T, SmbError>;
const LIBRARY_NAME: &str = "libsilicon_smb.so";

struct Backend {
    _library: Library,
    list: RequestFn,
    open: RequestFn,
    read: ReadFn,
    close: CloseFn,
    free: FreeFn,
}

static BACKEND: OnceLock<Result<Backend>> = OnceLock::new();

fn load_library() -> Result<Library> {
    let mut info: libc::Dl_info = unsafe { std::mem::zeroed() };
    if unsafe { libc::dladdr(load_library as *const () as *const libc::c_void, &mut info) } != 0
        && !info.dli_fname.is_null()
    {
        let name = unsafe { CStr::from_ptr(info.dli_fname) };
        let path = Path::new(OsStr::from_bytes(name.to_bytes()));
        if let Some(directory) = path.parent() {
            let sibling = directory.join(LIBRARY_NAME);
            if let Ok(library) = unsafe { Library::new(sibling) } {
                return Ok(library);
            }
        }
    }
    unsafe { Library::new(LIBRARY_NAME) }
        .map_err(|error| SmbError::internal(format!("Failed to load SMB backend: {error}")))
}

impl Backend {
    fn load() -> Result<Self> {
        let library = load_library()?;
        unsafe {
            let version = *library
                .get::<VersionFn>(b"silicon_smb_abi_version\0")
                .map_err(|error| SmbError::internal(error.to_string()))?;
            if version() != ABI_VERSION {
                return Err(SmbError::internal("Incompatible SMB backend ABI"));
            }
            let list = *library
                .get::<RequestFn>(b"silicon_smb_list\0")
                .map_err(|error| SmbError::internal(error.to_string()))?;
            let open = *library
                .get::<RequestFn>(b"silicon_smb_open\0")
                .map_err(|error| SmbError::internal(error.to_string()))?;
            let read = *library
                .get::<ReadFn>(b"silicon_smb_read\0")
                .map_err(|error| SmbError::internal(error.to_string()))?;
            let close = *library
                .get::<CloseFn>(b"silicon_smb_close\0")
                .map_err(|error| SmbError::internal(error.to_string()))?;
            let free = *library
                .get::<FreeFn>(b"silicon_smb_free\0")
                .map_err(|error| SmbError::internal(error.to_string()))?;
            Ok(Self {
                _library: library,
                list,
                open,
                read,
                close,
                free,
            })
        }
    }

    fn bytes(&self, buffer: SmbBuffer) -> Result<Vec<u8>> {
        let status = buffer.status;
        let bytes = if buffer.data.is_null() || buffer.len > isize::MAX as usize {
            return Err(SmbError::internal("Invalid SMB response buffer"));
        } else {
            unsafe { std::slice::from_raw_parts(buffer.data, buffer.len) }.to_vec()
        };
        unsafe { (self.free)(buffer) };
        if status == 0 {
            Ok(bytes)
        } else {
            Err(serde_json::from_slice(&bytes)
                .unwrap_or_else(|_| SmbError::internal("Invalid SMB error response")))
        }
    }

    fn request<T: serde::Serialize, R: serde::de::DeserializeOwned>(
        &self,
        call: RequestFn,
        args: &T,
    ) -> Result<R> {
        let args =
            serde_json::to_vec(args).map_err(|error| SmbError::internal(error.to_string()))?;
        let result = self.bytes(unsafe { call(args.as_ptr(), args.len()) })?;
        serde_json::from_slice(&result).map_err(|error| SmbError::internal(error.to_string()))
    }
}

fn backend() -> Result<&'static Backend> {
    BACKEND
        .get_or_init(Backend::load)
        .as_ref()
        .map_err(Clone::clone)
}

pub fn list(spec: &SmbSourceSpec, path: Option<&str>) -> Result<Vec<BrowserEntry>> {
    let backend = backend()?;
    backend.request(backend.list, &(spec, path))
}

pub fn open(spec: &SmbSourceSpec) -> Result<(i64, u64)> {
    let backend = backend()?;
    backend.request(backend.open, spec)
}

pub fn read(handle: i64, offset: u64, length: usize) -> Result<Vec<u8>> {
    let backend = backend()?;
    backend.bytes(unsafe { (backend.read)(handle, offset, length) })
}

pub fn close(handle: i64) {
    if let Ok(backend) = backend() {
        unsafe { (backend.close)(handle) };
    }
}

pub fn error_message(error: &SmbError) -> String {
    error.message.clone()
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::source::parse_smb_source_spec;

    #[test]
    fn invalid_handle_cannot_read() {
        close(-1);
        assert!(read(-1, 0, 1).is_err());
    }

    #[test]
    fn live_server_listing_and_positioned_reads() {
        let Ok(uri) = std::env::var("SILICONPLAYER_SMB_TEST_URI") else {
            return;
        };
        let spec = parse_smb_source_spec(&uri).unwrap();
        let path = spec.path.as_deref().unwrap();
        let (parent, name) = path.rsplit_once('/').unwrap_or(("", path));
        let shares = list(&spec, None).unwrap();
        assert!(shares.iter().any(|entry| entry.name == spec.share));
        let entries = list(&spec, Some(parent)).unwrap();
        let entry = entries.iter().find(|entry| entry.name == name).unwrap();
        let (handle, size) = open(&spec).unwrap();
        assert_eq!(size, entry.size_bytes);
        assert!(size > 0);
        let head = read(handle, 0, 4096).unwrap();
        assert_eq!(head.len() as u64, size.min(4096));
        assert_eq!(read(handle, size - 1, 4096).unwrap().len(), 1);
        assert!(read(handle, size, 4096).unwrap().is_empty());
        assert_eq!(read(handle, 0, 4096).unwrap(), head);
        close(handle);
        assert!(read(handle, 0, 1).is_err());
    }
}
