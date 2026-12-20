use std::ffi::{c_char, c_void, CStr};
use std::panic::{catch_unwind, AssertUnwindSafe};

#[repr(C)]
pub struct IoProvider {
    pub user_data: *mut c_void,
    pub resolve_archive_companion: Option<
        unsafe extern "C" fn(*mut c_void, *const c_char, *const c_char, *mut c_char, usize) -> i32,
    >,
    pub open_smb_avio: Option<unsafe extern "C" fn(*mut c_void, *const c_char, *mut i64) -> i32>,
    pub read_smb_avio: Option<unsafe extern "C" fn(*mut c_void, i64, i64, *mut u8, i32) -> i32>,
    pub get_smb_avio_size: Option<extern "C" fn(*mut c_void, i64) -> i64>,
    pub close_smb_avio: Option<extern "C" fn(*mut c_void, i64)>,
    pub cancel_smb_avio: Option<extern "C" fn(*mut c_void)>,
}

impl IoProvider {
    pub fn core() -> Self {
        Self {
            user_data: std::ptr::null_mut(),
            resolve_archive_companion: Some(resolve_archive_companion),
            open_smb_avio: Some(smb_open),
            read_smb_avio: Some(smb_read),
            get_smb_avio_size: Some(smb_size),
            close_smb_avio: Some(smb_close),
            cancel_smb_avio: Some(smb_cancel),
        }
    }
}

pub unsafe extern "C" fn resolve_archive_companion(
    _user_data: *mut c_void,
    base: *const c_char,
    requested: *const c_char,
    output: *mut c_char,
    capacity: usize,
) -> i32 {
    catch_unwind(AssertUnwindSafe(|| {
        if base.is_null() || requested.is_null() || output.is_null() || capacity == 0 {
            return 0;
        }
        unsafe { *output = 0 };
        let (Ok(base), Ok(requested)) = (
            unsafe { CStr::from_ptr(base) }.to_str(),
            unsafe { CStr::from_ptr(requested) }.to_str(),
        ) else {
            return 0;
        };
        let Some(path) =
            crate::archive::resolve_companion(base, requested, !cfg!(target_os = "android"))
        else {
            return 0;
        };
        let Some(path) = path.to_str() else {
            return 0;
        };
        if path.len() >= capacity {
            return 0;
        }
        unsafe {
            std::ptr::copy_nonoverlapping(path.as_ptr(), output.cast(), path.len());
            *output.add(path.len()) = 0;
        }
        1
    }))
    .unwrap_or(0)
}

pub unsafe extern "C" fn smb_open(
    _user_data: *mut std::ffi::c_void,
    request_uri: *const std::ffi::c_char,
    out_handle: *mut i64,
) -> i32 {
    catch_unwind(AssertUnwindSafe(|| {
        if request_uri.is_null() || out_handle.is_null() {
            return 0;
        }
        let Ok(uri) = unsafe { std::ffi::CStr::from_ptr(request_uri) }.to_str() else {
            return 0;
        };
        match crate::smb::avio::open(uri, None, None, true) {
            Ok(handle) => {
                unsafe { *out_handle = handle };
                1
            }
            Err(_) => 0,
        }
    }))
    .unwrap_or(0)
}

pub unsafe extern "C" fn smb_read(
    _user_data: *mut std::ffi::c_void,
    handle: i64,
    offset: i64,
    buffer: *mut u8,
    length: i32,
) -> i32 {
    catch_unwind(AssertUnwindSafe(|| {
        if buffer.is_null() || offset < 0 || length <= 0 {
            return -1;
        }
        let buffer = unsafe { std::slice::from_raw_parts_mut(buffer, length as usize) };
        match crate::smb::avio::read(handle, offset as u64, buffer) {
            Ok(count) => count as i32,
            Err(_) => {
                crate::smb::avio::close(handle);
                -1
            }
        }
    }))
    .unwrap_or(-1)
}

pub extern "C" fn smb_size(_user_data: *mut std::ffi::c_void, handle: i64) -> i64 {
    catch_unwind(AssertUnwindSafe(|| {
        crate::smb::avio::size(handle).unwrap_or(-1)
    }))
    .unwrap_or(-1)
}

pub extern "C" fn smb_close(_user_data: *mut std::ffi::c_void, handle: i64) {
    let _ = catch_unwind(AssertUnwindSafe(|| crate::smb::avio::close(handle)));
}

pub extern "C" fn smb_cancel(_user_data: *mut std::ffi::c_void) {
    let _ = catch_unwind(AssertUnwindSafe(crate::smb::avio::cancel_all));
}
