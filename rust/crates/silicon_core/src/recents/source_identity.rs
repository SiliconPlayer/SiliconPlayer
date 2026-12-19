//! Port of `SessionSupportCommon.normalizeSourceIdentity` / `samePath` /
//! `sameRecentTrack` for the pure source schemes. Local paths fall back to a
//! lexical absolute-path normalization matching `File.absoluteFile.normalize()`.

use std::path::{Path, PathBuf};

fn uri_scheme(text: &str) -> Option<String> {
    let colon = text.find(':')?;
    let candidate = &text[..colon];
    if candidate.is_empty() {
        return None;
    }
    let mut chars = candidate.chars();
    let first = chars.next()?;
    if !first.is_ascii_alphabetic() {
        return None;
    }
    if !chars.all(|c| c.is_ascii_alphanumeric() || c == '+' || c == '-' || c == '.') {
        return None;
    }
    Some(candidate.to_ascii_lowercase())
}

fn path_scheme(text: &str) -> Option<String> {
    if let Some(scheme) = uri_scheme(text) {
        return Some(scheme);
    }
    if let Some(index) = text.find("://") {
        return Some(text[..index].to_ascii_lowercase());
    }
    None
}

/// Java's `URLEncoder.encode(value, "UTF-8")`.
pub fn java_url_encode(value: &str) -> String {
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

/// Java's `URLDecoder.decode(value, "UTF-8")`.
pub fn java_url_decode(value: &str) -> String {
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

fn safe_uri_encode(value: &str) -> String {
    java_url_encode(value)
        .replace('+', "%20")
        .replace("%2F", "/")
}

fn lexical_normalize(path: &str) -> String {
    let absolute = if Path::new(path).is_absolute() {
        path.to_string()
    } else {
        let cwd = std::env::current_dir()
            .map(|dir| dir.to_string_lossy().into_owned())
            .unwrap_or_default();
        if cwd.is_empty() {
            path.to_string()
        } else {
            format!("{}/{}", cwd.trim_end_matches('/'), path.trim_start_matches('/'))
        }
    };
    let mut prefix = String::new();
    let rest = if let Some(stripped) = absolute.strip_prefix("//") {
        prefix.push_str("//");
        stripped
    } else {
        absolute.as_str()
    };
    let mut stack: Vec<&str> = Vec::new();
    for segment in rest.split('/') {
        match segment {
            "" | "." => {}
            ".." => {
                if let Some(last) = stack.last() {
                    if *last != ".." {
                        stack.pop();
                        continue;
                    }
                }
                if !prefix.is_empty() || !absolute.starts_with('/') {
                    stack.push("..");
                }
            }
            other => stack.push(other),
        }
    }
    let joined = stack.join("/");
    let mut result = String::new();
    result.push_str(&prefix);
    if absolute.starts_with('/') && !result.starts_with("//") {
        result = format!("/{joined}");
    } else {
        result.push_str(&joined);
    }
    if result.is_empty() {
        ".".to_string()
    } else {
        result
    }
}

fn canonical_local(path: &str) -> String {
    let candidate = PathBuf::from(path);
    match std::fs::canonicalize(&candidate) {
        Ok(canonical) => canonical
            .to_string_lossy()
            .into_owned(),
        Err(_) => lexical_normalize(path),
    }
}

struct HttpSpec {
    scheme: String,
    host: String,
    port: Option<u16>,
    path: String,
    query: Option<String>,
}

fn normalize_http_path(path: &str) -> String {
    let trimmed = path.trim();
    if trimmed.is_empty() {
        return "/".to_string();
    }
    let with_slash = if trimmed.starts_with('/') {
        trimmed.to_string()
    } else {
        format!("/{trimmed}")
    };
    with_slash.replace('\\', "/")
}

fn parse_http_spec(input: &str) -> Option<HttpSpec> {
    let trimmed = input.trim();
    let scheme_end = trimmed.find("://")?;
    let scheme = trimmed[..scheme_end].to_ascii_lowercase();
    if scheme != "http" && scheme != "https" {
        return None;
    }
    let after = &trimmed[scheme_end + 3..];
    let authority_end = after.find(['/', '?', '#']).unwrap_or(after.len());
    let authority = &after[..authority_end];
    let remainder = &after[authority_end..];
    let host_port = authority.rsplit('@').next().unwrap_or(authority);
    if host_port.is_empty() {
        return None;
    }
    let (raw_host, port) = if let Some(rest) = host_port.strip_prefix('[') {
        let end = rest.find(']')?;
        let host = &rest[..end];
        let port_part = rest[end + 1..].strip_prefix(':');
        (host.to_string(), port_part.and_then(|p| p.parse::<u16>().ok()))
    } else if let Some((host, port_text)) = host_port.rsplit_once(':') {
        if !port_text.is_empty() && port_text.chars().all(|c| c.is_ascii_digit()) {
            (host.to_string(), port_text.parse::<u16>().ok())
        } else {
            (host_port.to_string(), None)
        }
    } else {
        (host_port.to_string(), None)
    };
    let host = raw_host.trim().to_string();
    if host.is_empty() {
        return None;
    }
    let (path_query, _fragment) = match remainder.find('#') {
        Some(index) => (&remainder[..index], &remainder[index..]),
        None => (remainder, ""),
    };
    let (raw_path, raw_query) = match path_query.find('?') {
        Some(index) => (&path_query[..index], Some(&path_query[index + 1..])),
        None => (path_query, None),
    };
    let path = normalize_http_path(&java_url_decode_or_raw(raw_path));
    let query = raw_query
        .map(java_url_decode_or_raw)
        .map(|q| q.trim().to_string())
        .filter(|q| !q.is_empty());
    Some(HttpSpec {
        scheme,
        host,
        port: port.filter(|p| *p > 0),
        path,
        query,
    })
}

fn java_url_decode_or_raw(value: &str) -> String {
    java_url_decode(value)
}

fn build_http_source_id(spec: &HttpSpec) -> String {
    let host = spec.host.trim().trim_start_matches('[').trim_end_matches(']');
    let authority = match spec.port {
        Some(port) => format!("{host}:{port}"),
        None => host.to_string(),
    };
    let mut out = format!("{}://{}{}", spec.scheme, authority, normalize_http_path(&spec.path));
    if let Some(query) = &spec.query {
        out.push('?');
        out.push_str(query);
    }
    out
}

struct SmbSpec {
    host: String,
    share: String,
    path: Option<String>,
}

fn normalize_smb_path_for_share(raw: &str) -> Option<String> {
    let normalized = raw
        .replace('\\', "/")
        .split('/')
        .map(str::trim)
        .filter(|segment| !segment.is_empty() && *segment != ".")
        .collect::<Vec<_>>()
        .join("/");
    if normalized.is_empty() {
        None
    } else {
        Some(normalized)
    }
}

fn parse_smb_spec(input: &str) -> Option<SmbSpec> {
    let trimmed = input.trim();
    if !trimmed.to_ascii_lowercase().starts_with("smb://") {
        return None;
    }
    let without_scheme = trimmed.split_once("://").map(|(_, rest)| rest)?;
    if without_scheme.is_empty() {
        return None;
    }
    let authority_and_path = without_scheme
        .split('#')
        .next()
        .unwrap_or(without_scheme);
    let authority_and_path = authority_and_path
        .split('?')
        .next()
        .unwrap_or(authority_and_path);
    let authority = authority_and_path.split('/').next().unwrap_or("").trim();
    let raw_path = authority_and_path
        .split_once('/')
        .map(|(_, rest)| rest)
        .unwrap_or("")
        .trim();
    if authority.is_empty() {
        return None;
    }
    let host_part = authority.rsplit('@').next().unwrap_or(authority).trim();
    let host = host_part
        .trim_start_matches('[')
        .trim_end_matches(']')
        .trim()
        .to_ascii_lowercase();
    if host.is_empty() {
        return None;
    }
    let segments: Vec<String> = raw_path
        .replace('\\', "/")
        .split('/')
        .map(|segment| java_url_decode(segment).trim().to_string())
        .filter(|segment| !segment.is_empty())
        .collect();
    let share = segments.first().cloned().unwrap_or_default();
    let relative_path = if share.is_empty() {
        None
    } else {
        let joined = segments[1..].join("/");
        if joined.is_empty() {
            None
        } else {
            Some(joined)
        }
    };
    Some(SmbSpec {
        host,
        share,
        path: relative_path,
    })
}

fn build_smb_source_id(spec: &SmbSpec) -> String {
    let host = spec.host.trim();
    let authority_host = if host.contains(':') && !host.starts_with('[') && !host.ends_with(']') {
        format!("[{host}]")
    } else {
        host.to_string()
    };
    let mut path_segments: Vec<String> = Vec::new();
    if !spec.share.trim().is_empty() {
        path_segments.push(safe_uri_encode(spec.share.trim()));
        if let Some(path) = spec.path.as_deref().and_then(normalize_smb_path_for_share) {
            for segment in path.split('/').filter(|s| !s.is_empty()) {
                path_segments.push(safe_uri_encode(segment));
            }
        }
    }
    let path = if path_segments.is_empty() {
        String::new()
    } else {
        format!("/{}", path_segments.join("/"))
    };
    format!("smb://{authority_host}{path}")
}

fn parse_archive_source_id(source: &str) -> Option<(String, String)> {
    let trimmed = source.trim();
    let body = trimmed.strip_prefix("archive://")?;
    let hash = body.find('#')?;
    if hash == 0 || hash == body.len() - 1 {
        return None;
    }
    let archive_raw = &body[..hash];
    let entry_raw = &body[hash + 1..];
    let archive_path = java_url_decode(archive_raw).trim().to_string();
    let entry_path = java_url_decode(entry_raw)
        .replace('\\', "/")
        .trim_start_matches('/')
        .to_string();
    if archive_path.is_empty() || entry_path.is_empty() {
        return None;
    }
    Some((archive_path, entry_path))
}

fn build_archive_source_id(archive_path: &str, entry_relative_path: &str) -> String {
    let encoded_archive = java_url_encode(archive_path);
    let normalized_entry = entry_relative_path
        .replace('\\', "/")
        .trim_start_matches('/')
        .to_string();
    let encoded_entry = java_url_encode(&normalized_entry);
    format!("archive://{encoded_archive}#{encoded_entry}")
}

fn parse_archive_directory_path(path: &str) -> Option<(String, Option<String>)> {
    let raw = path.trim();
    let body = raw.strip_prefix("archive-dir://")?;
    if body.trim().is_empty() {
        return None;
    }
    let hash = body.find('#');
    let archive_encoded = match hash {
        Some(index) => &body[..index],
        None => body,
    };
    let dir_encoded = match hash {
        Some(index) if index < body.len() - 1 => Some(&body[index + 1..]),
        _ => None,
    };
    let archive_path = java_url_decode(archive_encoded).trim().to_string();
    if archive_path.is_empty() {
        return None;
    }
    let directory_path = dir_encoded
        .map(java_url_decode)
        .map(|value| value.replace('\\', "/"))
        .map(|value| value.trim_matches('/').to_string())
        .filter(|value| !value.is_empty());
    Some((archive_path, directory_path))
}

fn build_archive_directory_path(archive_path: &str, dir_path: Option<&str>) -> String {
    let encoded_archive = java_url_encode(archive_path);
    match dir_path
        .map(|value| value.replace('\\', "/"))
        .map(|value| value.trim_matches('/').to_string())
        .filter(|value| !value.is_empty())
    {
        None => format!("archive-dir://{encoded_archive}"),
        Some(dir) => format!(
            "archive-dir://{encoded_archive}#{}",
            java_url_encode(&dir)
        ),
    }
}

fn normalize_archive_container_location(raw: &str) -> String {
    match path_scheme(raw).as_deref() {
        Some("http") | Some("https") | Some("smb") => {
            normalize_source_identity(Some(raw)).unwrap_or_else(|| raw.to_string())
        }
        Some("file") => {
            let local = file_uri_path(raw)
                .filter(|value| !value.trim().is_empty())
                .unwrap_or_else(|| raw.to_string());
            canonical_local(&local)
        }
        _ => canonical_local(raw),
    }
}

fn file_uri_path(raw: &str) -> Option<String> {
    let trimmed = raw.trim();
    let rest = trimmed.strip_prefix("file://")?;
    let path = if let Some(slash) = rest.find('/') {
        &rest[slash..]
    } else {
        ""
    };
    if path.is_empty() {
        None
    } else {
        Some(java_url_decode(path))
    }
}

pub fn normalize_source_identity(path: Option<&str>) -> Option<String> {
    let raw = path?;
    if raw.trim().is_empty() {
        return None;
    }
    let trimmed_full = raw.trim();
    let trimmed = trimmed_full
        .split("#subtune=")
        .next()
        .unwrap_or(trimmed_full);
    let scheme = path_scheme(trimmed);
    match scheme.as_deref() {
        Some("playlist") => Some(trimmed.to_string()),
        Some("http") | Some("https") => match parse_http_spec(trimmed) {
            Some(spec) => Some(build_http_source_id(&spec)),
            None => Some(trimmed.to_string()),
        },
        Some("archive") => match parse_archive_source_id(trimmed) {
            Some((archive_path, entry_path)) => {
                let normalized_archive = normalize_archive_container_location(&archive_path);
                Some(build_archive_source_id(&normalized_archive, &entry_path))
            }
            None => Some(trimmed.to_string()),
        },
        Some("archive-dir") => match parse_archive_directory_path(trimmed) {
            Some((archive_path, directory_path)) => {
                let normalized_archive = normalize_archive_container_location(&archive_path);
                Some(build_archive_directory_path(
                    &normalized_archive,
                    directory_path.as_deref(),
                ))
            }
            None => Some(trimmed.to_string()),
        },
        Some("file") => {
            let local = file_uri_path(trimmed)
                .or_else(|| {
                    let rest = trimmed
                        .strip_prefix("file:")
                        .or_else(|| trimmed.strip_prefix("FILE:"))
                        .unwrap_or(trimmed);
                    let stripped = rest.trim_start_matches("//");
                    if stripped.is_empty() {
                        None
                    } else {
                        Some(stripped.to_string())
                    }
                })
                .filter(|value| !value.trim().is_empty())?;
            Some(canonical_local(&local))
        }
        Some("smb") => {
            let mut spec = parse_smb_spec(trimmed)?;
            spec.host = spec
                .host
                .trim()
                .trim_start_matches('[')
                .trim_end_matches(']')
                .trim()
                .to_string();
            Some(build_smb_source_id(&spec))
        }
        _ => Some(canonical_local(trimmed)),
    }
}

pub fn same_path(a: Option<&str>, b: Option<&str>) -> bool {
    if let (Some(left), Some(right)) = (a, b) {
        if left == right {
            return true;
        }
    }
    let left = match normalize_source_identity(a) {
        Some(value) => value,
        None => return false,
    };
    let right = match normalize_source_identity(b) {
        Some(value) => value,
        None => return false,
    };
    left == right
}

pub fn same_recent_track(
    a_path: Option<&str>,
    a_subtune: Option<i32>,
    b_path: Option<&str>,
    b_subtune: Option<i32>,
) -> bool {
    if !same_path(a_path, b_path) {
        return false;
    }
    a_subtune.unwrap_or(0) == b_subtune.unwrap_or(0)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn normalizes_http_sources_without_userinfo() {
        let normalized = normalize_source_identity(Some(
            "http://user:pass@Example.com:8080/audio/song.mp3?x=1#subtune=2",
        ))
        .unwrap();
        assert_eq!(normalized, "http://Example.com:8080/audio/song.mp3?x=1");
    }

    #[test]
    fn normalizes_smb_sources() {
        let normalized =
            normalize_source_identity(Some("smb://user:pass@NAS/Music/song.mod")).unwrap();
        assert_eq!(normalized, "smb://nas/Music/song.mod");
    }

    #[test]
    fn normalizes_archive_and_directory_sources() {
        let archive = normalize_source_identity(Some(
            "archive:///music/pack.zip#dir/song.mod",
        ))
        .unwrap();
        assert!(archive.starts_with("archive://"));
        assert!(archive.ends_with("#dir%2Fsong.mod"));
        let directory = normalize_source_identity(Some("archive-dir:///music/pack.zip#dir"))
            .unwrap();
        assert_eq!(directory, "archive-dir://%2Fmusic%2Fpack.zip#dir");
    }

    #[test]
    fn same_path_collapses_dot_segments() {
        assert!(same_path(Some("/music/./track.mod"), Some("/music/track.mod")));
        assert!(same_recent_track(Some("/music/a.mod"), None, Some("/music/a.mod"), Some(0)));
        assert!(!same_recent_track(Some("/music/a.mod"), Some(0), Some("/music/a.mod"), Some(1)));
    }
}
