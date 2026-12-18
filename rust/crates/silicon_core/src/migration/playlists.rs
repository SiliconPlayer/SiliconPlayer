use crate::config::{self, atomic};
use serde_json::{Map, Value};
use std::fs;
use std::io;
use std::path::Path;

const PLAYLIST_DIR_NAME: &str = "playlists";
const INDEX_FILE_NAME: &str = "index.json";
const FAVORITES_FILE_NAME: &str = "favorites.json";
const ID_KEY: &str = "id";
const FILE_KEY: &str = "file";

/// Migrates a legacy flat `playlist_library_json` blob into the indexed
/// playlist directory layout used by the Kotlin store: `playlists/index.json`,
/// `playlists/<id>.json`, and `favorites.json`.
pub fn import_flat_library(
    config_dir: &Path,
    raw: &str,
) -> io::Result<bool> {
    let Ok(Value::Object(root)) = serde_json::from_str::<Value>(raw) else {
        return Ok(false);
    };
    let dir = config_dir.join(PLAYLIST_DIR_NAME);
    let index_path = dir.join(INDEX_FILE_NAME);
    if index_path.is_file() || atomic::backup_path(&index_path).is_file() {
        return Ok(false);
    }
    fs::create_dir_all(&dir)?;
    let folders = root
        .get("folders")
        .cloned()
        .unwrap_or_else(|| Value::Array(Vec::new()));
    let playlists = root
        .get("playlists")
        .and_then(Value::as_array)
        .cloned()
        .unwrap_or_default();
    let favorites = root
        .get("favorites")
        .cloned()
        .unwrap_or_else(|| Value::Array(Vec::new()));

    let mut roster = Vec::new();
    let mut seen_ids = std::collections::HashSet::new();
    for item in playlists {
        let Some(obj) = item.as_object() else {
            continue;
        };
        let mut copy = obj.clone();
        let id = obj
            .get(ID_KEY)
            .and_then(Value::as_str)
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .map(str::to_string)
            .unwrap_or_else(new_uuid_like);
        if !seen_ids.insert(id.clone()) {
            continue;
        }
        copy.insert(ID_KEY.to_string(), Value::String(id.clone()));
        let file_name = format!("{}.json", sanitize_file_name(&id));
        let text = serde_json::to_string(&Value::Object(copy))
            .map_err(|err| io::Error::new(io::ErrorKind::InvalidData, err))?;
        config::write_domain_text(&dir, &file_name, &text)?;
        let mut entry = Map::new();
        entry.insert(ID_KEY.to_string(), Value::String(id));
        entry.insert(FILE_KEY.to_string(), Value::String(file_name));
        roster.push(Value::Object(entry));
    }

    let mut index = Map::new();
    index.insert("folders".to_string(), folders);
    index.insert("playlists".to_string(), Value::Array(roster));
    let index_text = serde_json::to_string(&Value::Object(index))
        .map_err(|err| io::Error::new(io::ErrorKind::InvalidData, err))?;
    config::write_domain_text(&dir, INDEX_FILE_NAME, &index_text)?;

    let favorites_text = serde_json::to_string(&favorites)
        .map_err(|err| io::Error::new(io::ErrorKind::InvalidData, err))?;
    config::write_domain_text(config_dir, FAVORITES_FILE_NAME, &favorites_text)?;
    Ok(true)
}

pub fn sanitize_file_name(name: &str) -> String {
    let sanitized: String = name
        .chars()
        .map(|c| {
            if c.is_alphanumeric() || c == '-' || c == '_' || c == '.' {
                c
            } else {
                '_'
            }
        })
        .collect();
    let trimmed = sanitized.trim_matches(|c| c == '_' || c == '.' || c == ' ');
    if trimmed.is_empty() {
        "unnamed".to_string()
    } else {
        trimmed.to_string()
    }
}

fn new_uuid_like() -> String {
    let nanos = std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .map(|d| d.as_nanos())
        .unwrap_or(0);
    format!("migrated-{nanos:x}")
}
