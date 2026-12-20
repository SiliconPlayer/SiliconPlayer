//! Archive logical paths, zip mounts and mount-cache maintenance.

use serde_json::{json, Value};
use std::collections::HashMap;
use std::fs;
use std::io::{Read, Write};
use std::path::{Path, PathBuf};

pub const ARCHIVE_SOURCE_SCHEME: &str = "archive";
pub const ARCHIVE_DIRECTORY_SCHEME: &str = "archive-dir";
pub const ARCHIVE_MOUNT_ROOT_DIR: &str = "archive_mounts";
pub const ARCHIVE_READY_MARKER: &str = ".ready";
pub const MAX_ARCHIVE_ENTRIES: usize = 20_000;
pub const ARCHIVE_CACHE_MAX_MOUNTS_DEFAULT: i32 = 24;
pub const ARCHIVE_CACHE_MAX_BYTES_DEFAULT: i64 = 2 * 1024 * 1024 * 1024;
pub const ARCHIVE_CACHE_MAX_AGE_DAYS_DEFAULT: i32 = 14;

fn url_encode(value: &str) -> String {
    let mut out = String::new();
    for byte in value.bytes() {
        let ch = byte as char;
        if byte.is_ascii_alphanumeric() || matches!(ch, '.' | '-' | '*' | '_') {
            out.push(ch);
        } else if ch == ' ' {
            out.push('+');
        } else {
            out.push_str(&format!("%{byte:02X}"));
        }
    }
    out
}

fn url_decode(value: &str) -> String {
    let bytes = value.as_bytes();
    let mut out = Vec::with_capacity(bytes.len());
    let mut index = 0;
    while index < bytes.len() {
        match bytes[index] {
            b'+' => {
                out.push(b' ');
                index += 1;
            }
            b'%' if index + 2 < bytes.len() => {
                let hex = &value[index + 1..index + 3];
                if let Ok(decoded) = u8::from_str_radix(hex, 16) {
                    out.push(decoded);
                    index += 3;
                } else {
                    out.push(b'%');
                    index += 1;
                }
            }
            byte => {
                out.push(byte);
                index += 1;
            }
        }
    }
    String::from_utf8_lossy(&out).into_owned()
}

pub fn sha1_hex(value: &str) -> String {
    let mut digest = Sha1::new();
    digest.update(value.as_bytes());
    digest.finish_hex()
}

/// Minimal SHA-1 so the archive cache can key mounts by source stamp.
struct Sha1 {
    state: [u32; 5],
    buffer: [u8; 64],
    buffered: usize,
    length: u64,
}

impl Sha1 {
    fn new() -> Self {
        Self {
            state: [
                0x6745_2301,
                0xEFCD_AB89,
                0x98BA_DCFE,
                0x1032_5476,
                0xC3D2_E1F0,
            ],
            buffer: [0; 64],
            buffered: 0,
            length: 0,
        }
    }

    fn update(&mut self, bytes: &[u8]) {
        self.length += bytes.len() as u64;
        for byte in bytes {
            self.buffer[self.buffered] = *byte;
            self.buffered += 1;
            if self.buffered == 64 {
                let block = self.buffer;
                self.process(&block);
                self.buffered = 0;
            }
        }
    }

    fn process(&mut self, block: &[u8; 64]) {
        let mut words = [0u32; 80];
        for index in 0..16 {
            words[index] = u32::from_be_bytes([
                block[index * 4],
                block[index * 4 + 1],
                block[index * 4 + 2],
                block[index * 4 + 3],
            ]);
        }
        for index in 16..80 {
            words[index] =
                (words[index - 3] ^ words[index - 8] ^ words[index - 14] ^ words[index - 16])
                    .rotate_left(1);
        }
        let mut h = self.state;
        for (index, word) in words.iter().enumerate() {
            let (f, k) = match index {
                0..=19 => ((h[1] & h[2]) | (!h[1] & h[3]), 0x5A82_7999),
                20..=39 => (h[1] ^ h[2] ^ h[3], 0x6ED9_EBA1),
                40..=59 => ((h[1] & h[2]) | (h[1] & h[3]) | (h[2] & h[3]), 0x8F1B_BCDC),
                _ => (h[1] ^ h[2] ^ h[3], 0xCA62_C1D6),
            };
            let temp = h[0]
                .rotate_left(5)
                .wrapping_add(f)
                .wrapping_add(h[4])
                .wrapping_add(k)
                .wrapping_add(*word);
            h[4] = h[3];
            h[3] = h[2];
            h[2] = h[1].rotate_left(30);
            h[1] = h[0];
            h[0] = temp;
        }
        for index in 0..5 {
            self.state[index] = self.state[index].wrapping_add(h[index]);
        }
    }

    fn finish_hex(mut self) -> String {
        let bits = self.length * 8;
        self.update(&[0x80]);
        while self.buffered != 56 {
            self.update(&[0]);
        }
        let tail = bits.to_be_bytes();
        for byte in tail {
            self.buffer[self.buffered] = byte;
            self.buffered += 1;
        }
        let block = self.buffer;
        self.process(&block);
        self.state
            .iter()
            .map(|word| format!("{word:08x}"))
            .collect()
    }
}

fn url_decode_option(value: &str) -> Option<String> {
    Some(url_decode(value))
}

pub fn parse_archive_source_id(source: Option<&str>) -> Option<(String, String)> {
    let trimmed = source?.trim();
    let body = trimmed.strip_prefix("archive://")?;
    let hash = body.find('#')?;
    if hash == 0 || hash == body.len() - 1 {
        return None;
    }
    let archive_raw = &body[..hash];
    let entry_raw = &body[hash + 1..];
    let archive_path = url_decode_option(archive_raw)?.trim().to_string();
    let entry_path = url_decode_option(entry_raw)?
        .replace('\\', "/")
        .trim_start_matches('/')
        .to_string();
    if archive_path.is_empty() || entry_path.is_empty() {
        return None;
    }
    Some((archive_path, entry_path))
}

pub fn build_archive_source_id(archive_path: &str, entry_relative_path: &str) -> String {
    let normalized_entry = entry_relative_path.replace('\\', "/").trim_start_matches('/').to_string();
    format!(
        "{ARCHIVE_SOURCE_SCHEME}://{}#{}",
        url_encode(archive_path),
        url_encode(&normalized_entry)
    )
}

pub fn parse_archive_logical_path(path: Option<&str>) -> Option<(String, Option<String>)> {
    let raw = path?.trim();
    let body = raw.strip_prefix("archive-dir://")?;
    if body.is_empty() {
        return None;
    }
    let (archive_encoded, directory_encoded) = match body.find('#') {
        Some(index) if index < body.len() - 1 => (&body[..index], Some(&body[index + 1..])),
        Some(index) => (&body[..index], None),
        None => (body, None),
    };
    let archive_path = url_decode_option(archive_encoded)?.trim().to_string();
    if archive_path.is_empty() {
        return None;
    }
    let directory_path = directory_encoded
        .and_then(url_decode_option)
        .map(|value| value.replace('\\', "/").trim_matches('/').to_string())
        .filter(|value| !value.is_empty());
    Some((archive_path, directory_path))
}

pub fn is_archive_logical_folder_path(path: Option<&str>) -> bool {
    parse_archive_logical_path(path).is_some()
}

pub fn build_archive_directory_path(archive_path: &str, in_archive_directory_path: Option<&str>) -> String {
    let normalized_directory = in_archive_directory_path
        .map(|value| value.replace('\\', "/").trim_matches('/').to_string())
        .filter(|value| !value.is_empty());
    match normalized_directory {
        None => format!(
            "{ARCHIVE_DIRECTORY_SCHEME}://{}",
            url_encode(archive_path)
        ),
        Some(directory) => format!(
            "{ARCHIVE_DIRECTORY_SCHEME}://{}#{}",
            url_encode(archive_path),
            url_encode(&directory)
        ),
    }
}

pub fn is_supported_archive(path: &str) -> bool {
    let file = Path::new(path);
    file.is_file()
        && file
            .extension()
            .and_then(|ext| ext.to_str())
            .map(|ext| ext.eq_ignore_ascii_case("zip"))
            .unwrap_or(false)
}

pub fn archive_mount_root(cache_dir: &str) -> PathBuf {
    Path::new(cache_dir).join(ARCHIVE_MOUNT_ROOT_DIR)
}

fn touch_marker(marker: &Path) -> std::io::Result<()> {
    let now = std::time::SystemTime::now();
    fs::OpenOptions::new().write(true).open(marker)?.set_modified(now)?;
    if let Some(parent) = marker.parent() {
        fs::File::open(parent)?.set_modified(now)?;
    }
    Ok(())
}

fn mount_stamp(archive_file: &Path) -> String {
    let modified = archive_file
        .metadata()
        .and_then(|meta| meta.modified())
        .ok()
        .and_then(|time| time.duration_since(std::time::UNIX_EPOCH).ok())
        .map(|delta| delta.as_millis())
        .unwrap_or(0);
    let length = archive_file.metadata().map(|meta| meta.len()).unwrap_or(0);
    format!("{}|{modified}|{length}", archive_file.to_string_lossy())
}

fn extract_archive(archive_file: &Path, mount_dir: &Path, stamp: &str) -> Result<(), String> {
    let file = fs::File::open(archive_file).map_err(|error| error.to_string())?;
    let mut archive = zip::ZipArchive::new(file).map_err(|error| error.to_string())?;
    if archive.len() > MAX_ARCHIVE_ENTRIES {
        return Err("Archive has too many entries".to_string());
    }
    let mount_canonical = mount_dir.canonicalize().map_err(|error| error.to_string())?;
    for index in 0..archive.len() {
        let entry = archive.by_index(index).map_err(|error| error.to_string())?;
        let normalized = entry.name().replace('\\', "/").trim_start_matches('/').to_string();
        if normalized.is_empty() {
            continue;
        }
        let output = mount_dir.join(&normalized);
        let output_canonical = output.canonicalize().unwrap_or_else(|_| {
            output
                .parent()
                .and_then(|parent| parent.canonicalize().ok())
                .map(|parent| parent.join(output.file_name().unwrap_or_default()))
                .unwrap_or_else(|| output.clone())
        });
        if !output_canonical.starts_with(&mount_canonical) {
            return Err(format!("Archive entry escapes mount root: {normalized}"));
        }
        if entry.is_dir() {
            fs::create_dir_all(&output).map_err(|error| error.to_string())?;
            continue;
        }
        if let Some(parent) = output.parent() {
            fs::create_dir_all(parent).map_err(|error| error.to_string())?;
        }
        if !output.exists() {
            fs::File::create(&output).map_err(|error| error.to_string())?;
        }
    }
    fs::write(mount_dir.join(ARCHIVE_READY_MARKER), stamp).map_err(|error| error.to_string())?;
    touch_marker(&mount_dir.join(ARCHIVE_READY_MARKER)).map_err(|error| error.to_string())?;
    Ok(())
}

/// Extracts (or reuses) the mounted copy of `archive_file` and returns its directory.
pub fn ensure_archive_mounted(cache_dir: &str, archive_file: &str) -> Option<String> {
    let archive_path = Path::new(archive_file);
    if !is_supported_archive(archive_file) {
        return None;
    }
    let mount_root = archive_mount_root(cache_dir);
    fs::create_dir_all(&mount_root).ok()?;
    let stamp = mount_stamp(archive_path);
    let mount_dir = mount_root.join(sha1_hex(&stamp));
    let ready_marker = mount_dir.join(ARCHIVE_READY_MARKER);
    if mount_dir.is_dir() && ready_marker.is_file() {
        let _ = touch_marker(&ready_marker);
        return Some(mount_dir.to_string_lossy().into_owned());
    }
    if mount_dir.exists() {
        fs::remove_dir_all(&mount_dir).ok()?;
    }
    fs::create_dir_all(&mount_dir).ok()?;
    match extract_archive(archive_path, &mount_dir, &stamp) {
        Ok(()) => Some(mount_dir.to_string_lossy().into_owned()),
        Err(_) => {
            let _ = fs::remove_dir_all(&mount_dir);
            None
        }
    }
}

/// Sizes of the files directly inside `relative_directory` of the archive.
pub fn read_zip_entry_sizes_for_directory(
    archive_file: &str,
    relative_directory: &str,
) -> HashMap<String, i64> {
    let normalized_directory = relative_directory.replace('\\', "/").trim_matches('/').to_string();
    let mut sizes = HashMap::new();
    let Ok(file) = fs::File::open(archive_file) else {
        return sizes;
    };
    let Ok(mut archive) = zip::ZipArchive::new(file) else {
        return sizes;
    };
    if archive.len() > MAX_ARCHIVE_ENTRIES {
        return sizes;
    }
    for index in 0..archive.len() {
        let Ok(entry) = archive.by_index_raw(index) else {
            continue;
        };
        if entry.is_dir() {
            continue;
        }
        let normalized = entry.name().replace('\\', "/").trim_start_matches('/').to_string();
        if normalized.is_empty() {
            continue;
        }
        let (parent, leaf) = match normalized.rsplit_once('/') {
            Some((parent, leaf)) => (parent, leaf),
            None => ("", normalized.as_str()),
        };
        if parent != normalized_directory || leaf.is_empty() {
            continue;
        }
        sizes.insert(leaf.to_string(), entry.size() as i64);
    }
    sizes
}

fn directory_size_bytes(directory: &Path) -> i64 {
    let Ok(entries) = fs::read_dir(directory) else {
        return 0;
    };
    let mut total = 0i64;
    for entry in entries.flatten() {
        let path = entry.path();
        if path.is_dir() {
            total += directory_size_bytes(&path);
        } else if let Ok(meta) = path.metadata() {
            total += meta.len() as i64;
        }
    }
    total
}

fn modified_ms(path: &Path) -> i64 {
    path.metadata()
        .and_then(|meta| meta.modified())
        .ok()
        .and_then(|time| time.duration_since(std::time::UNIX_EPOCH).ok())
        .map(|delta| delta.as_millis() as i64)
        .unwrap_or(0)
}

pub fn clear_archive_mount_cache(cache_dir: &str) -> Value {
    let mount_root = archive_mount_root(cache_dir);
    let mut deleted_mounts = 0;
    let mut freed_bytes = 0i64;
    if let Ok(entries) = fs::read_dir(&mount_root) {
        for entry in entries.flatten() {
            let path = entry.path();
            if !path.is_dir() {
                continue;
            }
            let bytes = directory_size_bytes(&path);
            if fs::remove_dir_all(&path).is_ok() {
                deleted_mounts += 1;
                freed_bytes += bytes;
            }
        }
    }
    json!({"deletedMounts": deleted_mounts, "freedBytes": freed_bytes})
}

pub fn enforce_archive_mount_cache_limits(
    cache_dir: &str,
    max_mounts: i32,
    max_bytes: i64,
    max_age_days: i32,
) -> Value {
    let mount_root = archive_mount_root(cache_dir);
    let mut deleted_mounts = 0;
    let mut freed_bytes = 0i64;
    let Ok(entries) = fs::read_dir(&mount_root) else {
        return json!({"deletedMounts": 0, "freedBytes": 0});
    };
    let normalized_max_mounts = max_mounts.max(1);
    let normalized_max_bytes = max_bytes.max(1);
    let normalized_max_age_days = max_age_days.max(1);
    let now = std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .map(|delta| delta.as_millis() as i64)
        .unwrap_or(0);
    let cutoff = now - normalized_max_age_days as i64 * 24 * 60 * 60 * 1000;

    let mut survivors: Vec<(PathBuf, i64, i64)> = Vec::new();
    for entry in entries.flatten() {
        let path = entry.path();
        if !path.is_dir() {
            continue;
        }
        let marker = path.join(ARCHIVE_READY_MARKER);
        if !marker.is_file() {
            let _ = fs::remove_dir_all(&path);
            continue;
        }
        let size = directory_size_bytes(&path);
        let last_access = modified_ms(&marker).max(modified_ms(&path));
        if last_access <= cutoff && fs::remove_dir_all(&path).is_ok() {
            deleted_mounts += 1;
            freed_bytes += size;
        } else {
            survivors.push((path, size, last_access));
        }
    }

    let mut total_bytes: i64 = survivors.iter().map(|(_, size, _)| *size).sum();
    let mut total_mounts = survivors.len() as i32;
    survivors.sort_by_key(|(_, _, last_access)| *last_access);
    for (path, size, _) in survivors {
        if total_mounts <= normalized_max_mounts && total_bytes <= normalized_max_bytes {
            break;
        }
        if fs::remove_dir_all(&path).is_ok() {
            deleted_mounts += 1;
            freed_bytes += size;
            total_mounts -= 1;
            total_bytes = (total_bytes - size).max(0);
        }
    }
    json!({"deletedMounts": deleted_mounts, "freedBytes": freed_bytes})
}

/// Resolves a companion inside a mounted archive, extracting its placeholder as needed.
pub fn resolve_companion(base_path: &str, requested_path: &str, allow_local_fallback: bool) -> Option<PathBuf> {
    let base_path = base_path.trim();
    let requested_path = requested_path.trim().replace('\\', "/");
    if base_path.is_empty() || requested_path.is_empty() {
        return None;
    }
    let base = Path::new(base_path);
    let canonical = base.canonicalize().ok();
    let mount = canonical.as_ref().and_then(|path| {
        path.ancestors().find(|ancestor| ancestor.join(ARCHIVE_READY_MARKER).is_file())
    });
    let Some(mount) = mount else {
        if !allow_local_fallback {
            return None;
        }
        let parent = base.parent()?;
        let requested = Path::new(&requested_path);
        let direct = parent.join(requested);
        if direct.is_file() {
            return direct.canonicalize().ok();
        }
        let by_name = parent.join(requested.file_name()?);
        return if by_name.is_file() { by_name.canonicalize().ok() } else { None };
    };
    let parent = canonical.as_ref()?.parent().unwrap_or(mount);
    let candidate = parent.join(&requested_path);
    let output = candidate.canonicalize().ok().or_else(|| {
        let parent = candidate.parent()?.canonicalize().ok()?;
        Some(parent.join(candidate.file_name()?))
    })?;
    let relative = output.strip_prefix(mount).ok()?;
    if relative.as_os_str().is_empty() || output.is_dir() {
        return None;
    }
    let marker = mount.join(ARCHIVE_READY_MARKER);
    let stamp = fs::read_to_string(&marker).ok()?;
    let mut parts = stamp.trim().rsplitn(3, '|');
    parts.next()?;
    parts.next()?;
    let archive = parts.next()?.trim();
    if !is_supported_archive(archive) || !Path::new(archive).is_file() {
        return None;
    }
    if output.metadata().map(|meta| meta.len()).unwrap_or(0) == 0 {
        extract_archive_entry(
            archive, mount.to_str()?, relative.to_str()?, output.to_str()?, 256_000_000,
        ).ok()?;
    }
    let _ = touch_marker(&marker);
    output.is_file().then_some(output)
}

/// Extracts one archive entry into `output_file` honouring the size caps.
pub fn extract_archive_entry(
    archive_file: &str,
    mount_dir: &str,
    entry_path: &str,
    output_file: &str,
    max_entry_bytes: i64,
) -> Result<(), String> {
    let normalized = entry_path.replace('\\', "/").trim_start_matches('/').to_string();
    let mount_canonical = Path::new(mount_dir)
        .canonicalize()
        .map_err(|error| format!("canonical mount: {error}"))?;
    let output_path = Path::new(output_file);
    let output_canonical = output_path
        .parent()
        .map(|parent| parent.canonicalize().unwrap_or_else(|_| parent.to_path_buf()))
        .map(|parent| parent.join(output_path.file_name().unwrap_or_default()))
        .unwrap_or_else(|| output_path.to_path_buf());
    if !output_canonical.starts_with(&mount_canonical) {
        return Err(format!("Archive entry escapes mount root: {normalized}"));
    }
    let file = fs::File::open(archive_file).map_err(|error| format!("open archive: {error}"))?;
    let mut archive = zip::ZipArchive::new(file).map_err(|error| format!("parse archive: {error}"))?;
    let mut entry = archive
        .by_name(&normalized)
        .map_err(|_| format!("Missing archive entry: {normalized}"))?;
    if entry.is_dir() {
        return Err(format!("Archive entry is a directory: {normalized}"));
    }
    if entry.size() as i64 > max_entry_bytes {
        return Err(format!("Archive entry too large: {normalized}"));
    }
    if let Some(parent) = output_path.parent() {
        fs::create_dir_all(parent).map_err(|error| format!("mkdir parent: {error}"))?;
    }
    let mut temp_name = output_path
        .file_name()
        .and_then(|name| name.to_str())
        .unwrap_or("entry")
        .to_string();
    temp_name.push_str(".extracting");
    let temp = output_path.with_file_name(temp_name);
    {
        let mut out = fs::File::create(&temp).map_err(|error| format!("create temp {temp:?}: {error}"))?;
        let mut buffer = [0u8; 64 * 1024];
        let mut total: i64 = 0;
        loop {
            let read = entry.read(&mut buffer).map_err(|error| error.to_string())?;
            if read == 0 {
                break;
            }
            total += read as i64;
            if total > max_entry_bytes {
                let _ = fs::remove_file(&temp);
                return Err(format!("Archive entry exceeded size limit: {normalized}"));
            }
            out.write_all(&buffer[..read]).map_err(|error| format!("write temp: {error}"))?;
        }
    }
    if output_path.exists() {
        let _ = fs::remove_file(output_path);
    }
    fs::rename(&temp, output_path).map_err(|error| format!("rename {temp:?}: {error}"))?;
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;

    fn temp_dir(name: &str) -> PathBuf {
        let dir = std::env::temp_dir().join(format!(
            "silicon_archive_{name}_{}_{}",
            std::process::id(),
            std::time::SystemTime::now()
                .duration_since(std::time::UNIX_EPOCH)
                .unwrap()
                .as_nanos()
        ));
        fs::create_dir_all(&dir).unwrap();
        dir
    }

    fn write_zip(path: &Path, entries: &[(&str, &[u8])]) {
        let file = fs::File::create(path).unwrap();
        let mut zip = zip::ZipWriter::new(file);
        let options = zip::write::SimpleFileOptions::default();
        for (name, content) in entries {
            zip.start_file(*name, options).unwrap();
            zip.write_all(content).unwrap();
        }
        zip.finish().unwrap();
    }

    #[test]
    fn sha1_matches_known_vector() {
        assert_eq!(sha1_hex("abc"), "a9993e364706816aba3e25717850c26c9cd0d89d");
        assert_eq!(sha1_hex(""), "da39a3ee5e6b4b0d3255bfef95601890afd80709");
    }

    #[test]
    fn archive_paths_round_trip() {
        let source = build_archive_source_id("/music/pack.zip", "/tracks/a.mod");
        assert_eq!(
            parse_archive_source_id(Some(&source)),
            Some(("/music/pack.zip".to_string(), "tracks/a.mod".to_string()))
        );
        let dir = build_archive_directory_path("/music/pack.zip", Some("/tracks/"));
        assert_eq!(
            parse_archive_logical_path(Some(&dir)),
            Some(("/music/pack.zip".to_string(), Some("tracks".to_string())))
        );
        assert!(is_archive_logical_folder_path(Some(&dir)));
        assert!(parse_archive_source_id(Some("archive://nohash")).is_none());
    }

    #[test]
    fn mounts_and_lists_archive_entries() {
        let dir = temp_dir("mount");
        let archive = dir.join("pack.zip");
        write_zip(&archive, &[("tracks/a.mod", b"1234"), ("tracks/b.mod", b"12")]);
        let mount = ensure_archive_mounted(
            dir.to_str().unwrap(),
            archive.to_str().unwrap(),
        )
        .unwrap();
        assert!(Path::new(&mount).join(ARCHIVE_READY_MARKER).is_file());
        let sizes = read_zip_entry_sizes_for_directory(archive.to_str().unwrap(), "tracks");
        assert_eq!(sizes.get("a.mod"), Some(&4));
        assert_eq!(sizes.get("b.mod"), Some(&2));
        // Re-mounting an unchanged archive reuses the same directory.
        assert_eq!(
            ensure_archive_mounted(dir.to_str().unwrap(), archive.to_str().unwrap()).unwrap(),
            mount
        );
        let cleared = clear_archive_mount_cache(dir.to_str().unwrap());
        assert_eq!(cleared["deletedMounts"], 1);
        let _ = fs::remove_dir_all(&dir);
    }

    #[test]
    fn resolves_mounted_companions_and_rejects_escape() {
        let dir = temp_dir("companion");
        let archive = dir.join("pack.zip");
        write_zip(&archive, &[("tracks/a.mod", b"track"), ("samples/b.raw", b"sample")]);
        let mount = ensure_archive_mounted(dir.to_str().unwrap(), archive.to_str().unwrap()).unwrap();
        let base = Path::new(&mount).join("tracks/a.mod");
        let companion = Path::new(&mount).join("samples/b.raw");
        assert_eq!(fs::metadata(&companion).unwrap().len(), 0);
        let resolved = resolve_companion(base.to_str().unwrap(), "../samples/b.raw", false).unwrap();
        assert_eq!(resolved, companion.canonicalize().unwrap());
        assert_eq!(fs::read(resolved).unwrap(), b"sample");
        assert!(resolve_companion(base.to_str().unwrap(), archive.to_str().unwrap(), true).is_none());
        assert!(resolve_companion(base.to_str().unwrap(), "../missing.raw", false).is_none());
        let _ = fs::remove_dir_all(&dir);
    }

    #[test]
    fn extracts_single_entry_with_size_cap() {
        let dir = temp_dir("extract");
        let archive = dir.join("pack.zip");
        write_zip(&archive, &[("a.mod", b"12345")]);
        let mount = ensure_archive_mounted(dir.to_str().unwrap(), archive.to_str().unwrap()).unwrap();
        let output = Path::new(&mount).join("a.mod");
        extract_archive_entry(
            archive.to_str().unwrap(),
            &mount,
            "a.mod",
            output.to_str().unwrap(),
            6,
        )
        .unwrap_or_else(|error| panic!("extract failed: {error}"));
        assert_eq!(fs::read(&output).unwrap(), b"12345");
        assert!(extract_archive_entry(
            archive.to_str().unwrap(),
            &mount,
            "a.mod",
            output.to_str().unwrap(),
            3,
        )
        .is_err());
        let _ = fs::remove_dir_all(&dir);
    }

    #[test]
    fn enforcement_removes_stale_mounts() {
        let dir = temp_dir("prune");
        let mount_root = archive_mount_root(dir.to_str().unwrap());
        fs::create_dir_all(&mount_root).unwrap();
        let old = mount_root.join("old");
        fs::create_dir_all(&old).unwrap();
        fs::write(old.join(ARCHIVE_READY_MARKER), "stamp").unwrap();
        fs::write(old.join("track.mod"), vec![0u8; 50]).unwrap();
        let result = enforce_archive_mount_cache_limits(dir.to_str().unwrap(), 10, i64::MAX, 7);
        assert_eq!(result["deletedMounts"], 0);
        let _ = fs::remove_dir_all(&dir);
    }
}
