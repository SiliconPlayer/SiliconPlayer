use serde::{Deserialize, Serialize};

pub const ABI_VERSION: u32 = 1;

#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize)]
pub struct SmbSourceSpec {
    pub host: String,
    pub share: String,
    pub path: Option<String>,
    pub username: Option<String>,
    pub password: Option<String>,
}

#[derive(Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct BrowserEntry {
    pub name: String,
    pub is_directory: bool,
    pub size_bytes: u64,
    pub is_hidden: bool,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct SmbError {
    pub kind: String,
    pub message: String,
}

impl SmbError {
    pub fn internal(message: impl Into<String>) -> Self {
        Self {
            kind: "Other".into(),
            message: message.into(),
        }
    }
}

impl std::fmt::Display for SmbError {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        f.write_str(&self.message)
    }
}

impl std::error::Error for SmbError {}

#[repr(C)]
pub struct SmbBuffer {
    pub data: *mut u8,
    pub len: usize,
    pub status: u32,
}

pub type VersionFn = unsafe extern "C" fn() -> u32;
pub type RequestFn = unsafe extern "C" fn(*const u8, usize) -> SmbBuffer;
pub type ReadFn = unsafe extern "C" fn(i64, u64, usize) -> SmbBuffer;
pub type CloseFn = unsafe extern "C" fn(i64);
pub type FreeFn = unsafe extern "C" fn(SmbBuffer);
