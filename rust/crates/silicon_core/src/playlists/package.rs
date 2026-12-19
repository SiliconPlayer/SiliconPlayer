//! `.sppl` playlist package (zip) writer/parser and playlist export names.

use base64::Engine;
use serde_json::{json, Value};
use std::io::{Cursor, Read, Write};

pub const PLAYLIST_PACKAGE_EXTENSION: &str = "sppl";
pub const PLAYLIST_PACKAGE_MIME_TYPE: &str = "application/zip";
pub const PLAYLIST_PACKAGE_MAX_BYTES: u64 = 64 * 1024 * 1024;
pub const PLAYLIST_PACKAGE_MAX_ENTRIES: usize = 10_000;

const INDEX_NAME: &str = "index.json";
const PLAYLISTS_PREFIX: &str = "playlists/";
const COVERS_PREFIX: &str = "covers/";

fn base64_encode(bytes: &[u8]) -> String {
    base64::engine::general_purpose::STANDARD.encode(bytes)
}

fn base64_decode(text: &str) -> Option<Vec<u8>> {
    base64::engine::general_purpose::STANDARD.decode(text).ok()
}

pub fn sanitize_playlist_file_name(title: &str) -> String {
    let trimmed: String = title
        .trim()
        .chars()
        .map(|ch| {
            if matches!(ch, '\\' | '/' | ':' | '*' | '?' | '"' | '<' | '>' | '|') {
                '_'
            } else {
                ch
            }
        })
        .collect();
    if trimmed.is_empty() {
        "Playlist".to_string()
    } else {
        trimmed
    }
}

pub fn suggested_playlist_export_file_name(title: &str, extension: &str) -> String {
    format!("{}.{}", sanitize_playlist_file_name(title), extension)
}

/// Writes a package from the backup index text plus per-playlist entries.
///
/// `entries` items: `{"id": .., "extension": .., "content": .., "cover": base64?}`.
pub fn create_playlist_package(index_json: &str, entries: &Value) -> Option<Vec<u8>> {
    let entries = entries.as_array()?;
    if entries.len() > PLAYLIST_PACKAGE_MAX_ENTRIES {
        return None;
    }
    let mut output = Cursor::new(Vec::new());
    {
        let mut zip = zip::ZipWriter::new(&mut output);
        let options = zip::write::SimpleFileOptions::default()
            .compression_method(zip::CompressionMethod::Deflated);
        zip.start_file(INDEX_NAME, options).ok()?;
        zip.write_all(index_json.as_bytes()).ok()?;
        for entry in entries {
            let object = entry.as_object()?;
            let id = object.get("id").and_then(Value::as_str).unwrap_or_default();
            let extension = object.get("extension").and_then(Value::as_str).unwrap_or_default();
            let content = object.get("content").and_then(Value::as_str).unwrap_or_default();
            if id.is_empty() || extension.is_empty() {
                return None;
            }
            if id.contains('/') || id.contains("..") || extension.contains('/') {
                return None;
            }
            zip.start_file(format!("{PLAYLISTS_PREFIX}{id}.{extension}"), options)
                .ok()?;
            zip.write_all(content.as_bytes()).ok()?;
            if let Some(cover) = object.get("cover").and_then(Value::as_str) {
                let bytes = base64_decode(cover)?;
                zip.start_file(format!("{COVERS_PREFIX}{id}"), options).ok()?;
                zip.write_all(&bytes).ok()?;
            }
        }
        zip.finish().ok()?;
    }
    let bytes = output.into_inner();
    if bytes.len() as u64 > PLAYLIST_PACKAGE_MAX_BYTES {
        return None;
    }
    Some(bytes)
}

fn valid_entry_name(name: &str) -> bool {
    if name == INDEX_NAME {
        return true;
    }
    if name.ends_with('/') || name.contains("..") {
        return false;
    }
    name.starts_with(PLAYLISTS_PREFIX) || name.starts_with(COVERS_PREFIX)
}

/// Parses a package into `{"ok":true,"index":..,"playlists":[{id,extension,content}],
/// "covers":{id: base64}}`, or `{"ok":false}`.
pub fn parse_playlist_package(bytes: &[u8]) -> Value {
    if bytes.is_empty() || bytes.len() as u64 > PLAYLIST_PACKAGE_MAX_BYTES {
        return json!({"ok": false});
    }
    let mut archive = match zip::ZipArchive::new(Cursor::new(bytes)) {
        Ok(archive) => archive,
        Err(_) => return json!({"ok": false}),
    };
    if archive.len() > PLAYLIST_PACKAGE_MAX_ENTRIES {
        return json!({"ok": false});
    }
    let mut index: Option<String> = None;
    let mut playlists: Vec<Value> = Vec::new();
    let mut covers = serde_json::Map::new();
    let mut total_bytes: u64 = 0;
    for index_in_zip in 0..archive.len() {
        let mut entry = match archive.by_index(index_in_zip) {
            Ok(entry) => entry,
            Err(_) => return json!({"ok": false}),
        };
        let name = entry.name().to_string();
        if !valid_entry_name(&name) {
            return json!({"ok": false});
        }
        let remaining = PLAYLIST_PACKAGE_MAX_BYTES - total_bytes;
        let mut content = Vec::new();
        if entry.by_ref().take(remaining + 1).read_to_end(&mut content).is_err() {
            return json!({"ok": false});
        }
        if content.len() as u64 > remaining {
            return json!({"ok": false});
        }
        total_bytes += content.len() as u64;
        if name == INDEX_NAME {
            index = Some(String::from_utf8_lossy(&content).into_owned());
        } else if let Some(id) = name.strip_prefix(COVERS_PREFIX) {
            covers.insert(id.to_string(), json!(base64_encode(&content)));
        } else if let Some(rest) = name.strip_prefix(PLAYLISTS_PREFIX) {
            let (id, extension) = match rest.rsplit_once('.') {
                Some((id, ext)) => (id, ext),
                None => (rest, ""),
            };
            playlists.push(json!({
                "id": id,
                "extension": extension,
                "content": String::from_utf8_lossy(&content),
            }));
        }
    }
    let Some(index) = index else {
        return json!({"ok": false});
    };
    json!({
        "ok": true,
        "index": index,
        "playlists": playlists,
        "covers": Value::Object(covers),
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn package_round_trips_index_playlists_and_cover() {
        let index = r#"{"version":1,"playlists":[],"folders":[]}"#;
        let entries = json!([
            {"id": "p1", "extension": "json", "content": "{\"title\":\"One\"}", "cover": base64_encode(&[1, 2, 3])},
            {"id": "p2", "extension": "m3u8", "content": "#EXTM3U\n"}
        ]);
        let bytes = create_playlist_package(index, &entries).unwrap();
        let parsed = parse_playlist_package(&bytes);
        assert_eq!(parsed["ok"], true);
        assert_eq!(parsed["index"], index);
        assert_eq!(parsed["playlists"][0]["id"], "p1");
        assert_eq!(parsed["covers"]["p1"], base64_encode(&[1, 2, 3]));
    }

    #[test]
    fn rejects_traversal_and_non_package_entries() {
        let mut output = Cursor::new(Vec::new());
        {
            let mut zip = zip::ZipWriter::new(&mut output);
            let options = zip::write::SimpleFileOptions::default();
            zip.start_file("index.json", options).unwrap();
            zip.write_all(b"{}").unwrap();
            zip.start_file("covers/../evil", options).unwrap();
            zip.write_all(b"x").unwrap();
            zip.finish().unwrap();
        }
        assert_eq!(parse_playlist_package(output.get_ref())["ok"], false);
    }

    #[test]
    fn export_file_names_sanitize_invalid_characters() {
        assert_eq!(sanitize_playlist_file_name("a/b:c"), "a_b_c");
        assert_eq!(sanitize_playlist_file_name("  "), "Playlist");
        assert_eq!(suggested_playlist_export_file_name("List", "m3u8"), "List.m3u8");
    }
}
