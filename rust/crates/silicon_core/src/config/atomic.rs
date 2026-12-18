use std::fs::{self, File, OpenOptions};
use std::io::{self, Write};
use std::path::{Path, PathBuf};

pub fn backup_path(path: &Path) -> PathBuf {
    let mut name = path
        .file_name()
        .map(|s| s.to_os_string())
        .unwrap_or_default();
    name.push(".bak");
    path.with_file_name(name)
}

pub fn temp_path(path: &Path) -> PathBuf {
    let mut name = path
        .file_name()
        .map(|s| s.to_os_string())
        .unwrap_or_default();
    name.push(".tmp");
    path.with_file_name(name)
}

/// Reads the primary file, falling back to its `.bak` sibling when the primary
/// is missing or unreadable/empty.
pub fn read_with_backup(path: &Path) -> io::Result<Option<Vec<u8>>> {
    match fs::read(path) {
        Ok(bytes) if !bytes.is_empty() => Ok(Some(bytes)),
        _ => read_backup_bytes(path),
    }
}

/// Reads only the `.bak` sibling (used when the primary parses as invalid JSON).
pub fn read_backup_bytes(path: &Path) -> io::Result<Option<Vec<u8>>> {
    match fs::read(backup_path(path)) {
        Ok(bytes) if !bytes.is_empty() => Ok(Some(bytes)),
        Ok(_) => Ok(None),
        Err(err) if err.kind() == io::ErrorKind::NotFound => Ok(None),
        Err(err) => Err(err),
    }
}

/// Writes via `.tmp` + rename, keeping the previous file as `.bak`.
pub fn write_atomic(path: &Path, bytes: &[u8]) -> io::Result<()> {
    if let Some(parent) = path.parent() {
        fs::create_dir_all(parent)?;
    }
    let tmp = temp_path(path);
    {
        let mut file = OpenOptions::new()
            .write(true)
            .create(true)
            .truncate(true)
            .open(&tmp)?;
        file.write_all(bytes)?;
        file.sync_all()?;
    }
    let backup = backup_path(path);
    if path.is_file() {
        if backup.is_file() {
            let _ = fs::remove_file(&backup);
        }
        let _ = fs::rename(path, &backup);
    }
    match fs::rename(&tmp, path) {
        Ok(()) => Ok(()),
        Err(err) => {
            fs::copy(&tmp, path)?;
            let _ = fs::remove_file(&tmp);
            Err(err)
        }
    }
}

pub fn delete_file_and_siblings(path: &Path) -> io::Result<()> {
    for candidate in [path.to_path_buf(), temp_path(path), backup_path(path)] {
        match fs::remove_file(&candidate) {
            Ok(()) => {}
            Err(err) if err.kind() == io::ErrorKind::NotFound => {}
            Err(err) => return Err(err),
        }
    }
    Ok(())
}

pub fn restrict_to_owner(path: &Path) -> io::Result<()> {
    #[cfg(unix)]
    {
        use std::os::unix::fs::PermissionsExt;
        let mut perms = fs::metadata(path)?.permissions();
        perms.set_mode(0o600);
        fs::set_permissions(path, perms)?;
    }
    #[cfg(not(unix))]
    {
        let _ = path;
    }
    Ok(())
}

#[allow(dead_code)]
fn _assert_file_send(_: File) {}
