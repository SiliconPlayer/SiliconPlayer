//! JSON codecs for recents (`RecentPathEntry`) and pinned home entries
//! (`HomePinnedEntry`), matching the legacy `org.json` decoding rules and
//! dedupe semantics exactly.

use super::source_identity::{same_path, same_recent_track};
use serde_json::{json, Map, Value};
use std::time::{SystemTime, UNIX_EPOCH};

fn now_epoch_ms() -> i64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|duration| duration.as_millis() as i64)
        .unwrap_or(0)
}

fn opt_string(object: &Map<String, Value>, key: &str) -> String {
    match object.get(key) {
        Some(Value::String(s)) => s.clone(),
        Some(Value::Number(n)) => n.to_string(),
        Some(Value::Bool(b)) => b.to_string(),
        _ => String::new(),
    }
}

fn opt_non_blank(object: &Map<String, Value>, key: &str) -> Option<String> {
    let value = opt_string(object, key);
    let trimmed = value.trim();
    if trimmed.is_empty() || trimmed == "null" {
        None
    } else {
        Some(value)
    }
}

fn opt_bool(object: &Map<String, Value>, key: &str, default: bool) -> bool {
    match object.get(key) {
        Some(Value::Bool(b)) => *b,
        Some(Value::String(s)) => match s.to_ascii_lowercase().as_str() {
            "true" => true,
            "false" => false,
            _ => default,
        },
        _ => default,
    }
}

fn opt_long(object: &Map<String, Value>, key: &str, default: i64) -> i64 {
    match object.get(key) {
        Some(Value::Number(n)) => n
            .as_i64()
            .or_else(|| n.as_f64().map(|f| f as i64))
            .unwrap_or(default),
        Some(Value::String(s)) => s.trim().parse::<i64>().unwrap_or(default),
        _ => default,
    }
}

fn opt_int(object: &Map<String, Value>, key: &str, default: i32) -> i32 {
    opt_long(object, key, default as i64) as i32
}

fn opt_source_node_id(object: &Map<String, Value>) -> Option<i64> {
    match object.get("sourceNodeId") {
        Some(Value::Null) | None => None,
        _ => {
            let value = opt_long(object, "sourceNodeId", 0);
            if value > 0 {
                Some(value)
            } else {
                None
            }
        }
    }
}

fn opt_subtune_index(object: &Map<String, Value>) -> Option<i32> {
    let value = opt_int(object, "subtuneIndex", -1);
    if value >= 0 {
        Some(value)
    } else {
        None
    }
}

fn has_duplicate(entries: &[Value], candidate_path: &str, subtune: Option<i32>, per_subtune: bool) -> Option<usize> {
    entries.iter().position(|entry| {
        let path = entry.get("path").and_then(Value::as_str);
        if per_subtune {
            let entry_subtune = entry
                .get("subtuneIndex")
                .and_then(Value::as_i64)
                .map(|value| value as i32);
            same_recent_track(path, entry_subtune, Some(candidate_path), subtune)
        } else {
            same_path(path, Some(candidate_path))
        }
    })
}

fn merge_recent_entry(existing: &Value, incoming: &Value) -> Value {
    let mut out = existing.as_object().cloned().unwrap_or_default();
    let fill = |out: &mut Map<String, Value>, key: &str| {
        let is_missing = match out.get(key) {
            None | Some(Value::Null) => true,
            Some(Value::String(text)) => text.is_empty(),
            _ => false,
        };
        if is_missing {
            if let Some(value) = incoming.get(key) {
                if !value.is_null() {
                    let value = match value {
                        Value::String(text) if text.is_empty() => return,
                        other => other.clone(),
                    };
                    out.insert(key.to_string(), value);
                }
            }
        }
    };
    for key in [
        "locationId",
        "title",
        "artist",
        "decoderName",
        "sourceNodeId",
        "artworkThumbnailCacheKey",
        "playlistSourceHint",
        "subtuneIndex",
    ] {
        fill(&mut out, key);
    }
    let is_playlist = out
        .get("isPlaylist")
        .and_then(Value::as_bool)
        .unwrap_or(false);
    let incoming_playlist = incoming
        .get("isPlaylist")
        .and_then(Value::as_bool)
        .unwrap_or(false);
    out.insert("isPlaylist".to_string(), json!(is_playlist || incoming_playlist));
    Value::Object(out)
}

fn decode_recent_object(object: &Map<String, Value>) -> Option<Value> {
    let path = opt_string(object, "path").trim().to_string();
    if path.is_empty() {
        return None;
    }
    let mut out = Map::new();
    out.insert("path".to_string(), json!(path));
    out.insert(
        "locationId".to_string(),
        json!(opt_non_blank(object, "locationId").unwrap_or_default()),
    );
    out.insert("title".to_string(), json!(opt_non_blank(object, "title").unwrap_or_default()));
    out.insert("artist".to_string(), json!(opt_non_blank(object, "artist").unwrap_or_default()));
    out.insert(
        "decoderName".to_string(),
        json!(opt_non_blank(object, "decoderName").unwrap_or_default()),
    );
    out.insert(
        "sourceNodeId".to_string(),
        json!(opt_source_node_id(object)),
    );
    out.insert(
        "artworkThumbnailCacheKey".to_string(),
        json!(opt_non_blank(object, "artworkThumbnailCacheKey").unwrap_or_default()),
    );
    out.insert(
        "isPlaylist".to_string(),
        json!(opt_bool(object, "isPlaylist", false)),
    );
    out.insert(
        "playlistSourceHint".to_string(),
        json!(opt_non_blank(object, "playlistSourceHint").unwrap_or_default()),
    );
    out.insert(
        "subtuneIndex".to_string(),
        json!(opt_subtune_index(object)),
    );
    Some(Value::Object(out))
}

pub fn decode_recent_entries(raw: Option<&str>, max_items: i32, per_subtune_rows: bool) -> Value {
    let Some(text) = raw.map(str::trim).filter(|value| !value.is_empty()) else {
        return json!([]);
    };
    let Ok(Value::Array(array)) = serde_json::from_str::<Value>(text) else {
        return json!([]);
    };
    let mut deduped: Vec<Value> = Vec::new();
    for item in &array {
        let Some(object) = item.as_object() else {
            continue;
        };
        let Some(decoded) = decode_recent_object(object) else {
            continue;
        };
        let path = decoded
            .get("path")
            .and_then(Value::as_str)
            .unwrap_or_default()
            .to_string();
        let subtune = decoded
            .get("subtuneIndex")
            .and_then(Value::as_i64)
            .map(|value| value as i32);
        if let Some(index) = has_duplicate(&deduped, &path, subtune, per_subtune_rows) {
            deduped[index] = merge_recent_entry(&deduped[index], &decoded);
            continue;
        }
        deduped.push(decoded);
        if max_items >= 0 && deduped.len() as i32 >= max_items {
            break;
        }
    }
    Value::Array(deduped)
}

pub fn decode_pinned_home_entries(raw: Option<&str>, max_items: i32) -> Value {
    let Some(text) = raw.map(str::trim).filter(|value| !value.is_empty()) else {
        return json!([]);
    };
    let Ok(Value::Array(array)) = serde_json::from_str::<Value>(text) else {
        return json!([]);
    };
    let now = now_epoch_ms();
    let mut deduped: Vec<Value> = Vec::new();
    for (index, item) in array.iter().enumerate() {
        let Some(object) = item.as_object() else {
            continue;
        };
        let path = opt_string(object, "path").trim().to_string();
        if path.is_empty() {
            continue;
        }
        let pinned_raw = opt_long(object, "pinnedAtEpochMs", 0);
        let pinned_at = if pinned_raw > 0 {
            pinned_raw
        } else {
            now - index as i64
        };
        let mut decoded = Map::new();
        decoded.insert("path".to_string(), json!(path));
        decoded.insert(
            "isFolder".to_string(),
            json!(opt_bool(object, "isFolder", false)),
        );
        decoded.insert(
            "locationId".to_string(),
            json!(opt_non_blank(object, "locationId").unwrap_or_default()),
        );
        decoded.insert("title".to_string(), json!(opt_non_blank(object, "title").unwrap_or_default()));
        decoded.insert("artist".to_string(), json!(opt_non_blank(object, "artist").unwrap_or_default()));
        decoded.insert(
            "decoderName".to_string(),
            json!(opt_non_blank(object, "decoderName").unwrap_or_default()),
        );
        decoded.insert(
            "sourceNodeId".to_string(),
            json!(opt_source_node_id(object)),
        );
        decoded.insert(
            "artworkThumbnailCacheKey".to_string(),
            json!(opt_non_blank(object, "artworkThumbnailCacheKey").unwrap_or_default()),
        );
        decoded.insert(
            "subtuneIndex".to_string(),
            json!(opt_subtune_index(object)),
        );
        decoded.insert("pinnedAtEpochMs".to_string(), json!(pinned_at));
        let decoded = Value::Object(decoded);
        let existing_index = deduped.iter().position(|entry| {
            let entry_path = entry.get("path").and_then(Value::as_str);
            let candidate_path = decoded.get("path").and_then(Value::as_str);
            same_path(entry_path, candidate_path)
        });
        if let Some(index) = existing_index {
            deduped[index] = merge_pinned_entry(&deduped[index], &decoded);
            continue;
        }
        deduped.push(decoded);
        if max_items >= 0 && deduped.len() as i32 >= max_items {
            break;
        }
    }
    Value::Array(deduped)
}

fn merge_pinned_entry(existing: &Value, incoming: &Value) -> Value {
    let mut out = existing.as_object().cloned().unwrap_or_default();
    let existing_folder = out
        .get("isFolder")
        .and_then(Value::as_bool)
        .unwrap_or(false);
    let incoming_folder = incoming
        .get("isFolder")
        .and_then(Value::as_bool)
        .unwrap_or(false);
    out.insert("isFolder".to_string(), json!(existing_folder || incoming_folder));
    for key in [
        "locationId",
        "title",
        "artist",
        "decoderName",
        "sourceNodeId",
        "artworkThumbnailCacheKey",
        "subtuneIndex",
    ] {
        let missing = match out.get(key) {
            None | Some(Value::Null) => true,
            Some(Value::String(text)) => text.is_empty(),
            _ => false,
        };
        if missing {
            if let Some(value) = incoming.get(key) {
                if !value.is_null() {
                    out.insert(key.to_string(), value.clone());
                }
            }
        }
    }
    let existing_pinned = out
        .get("pinnedAtEpochMs")
        .and_then(Value::as_i64)
        .unwrap_or(0);
    let incoming_pinned = incoming
        .get("pinnedAtEpochMs")
        .and_then(Value::as_i64)
        .unwrap_or(0);
    out.insert(
        "pinnedAtEpochMs".to_string(),
        json!(existing_pinned.max(incoming_pinned)),
    );
    Value::Object(out)
}

fn encode_optional_string(entry: &Value, key: &str) -> Value {
    match entry.get(key) {
        Some(Value::String(text)) => json!(text),
        Some(Value::Null) | None => json!(""),
        Some(other) => json!(other.to_string()),
    }
}

fn encode_subtune(entry: &Value) -> Value {
    match entry.get("subtuneIndex").and_then(Value::as_i64) {
        Some(value) if value >= 0 => json!(value as i32),
        _ => json!(-1),
    }
}

pub fn encode_recent_entries(entries: &Value, max_items: i32, per_subtune_rows: bool) -> Value {
    let array = entries.as_array().cloned().unwrap_or_default();
    let mut deduped: Vec<Value> = Vec::new();
    for entry in array {
        let Some(object) = entry.as_object() else {
            continue;
        };
        let path = opt_string(object, "path").trim().to_string();
        if path.is_empty() {
            continue;
        }
        let mut normalized = Map::new();
        normalized.insert("path".to_string(), json!(path));
        normalized.insert(
            "locationId".to_string(),
            json!(opt_non_blank(object, "locationId").unwrap_or_default()),
        );
        normalized.insert("title".to_string(), json!(opt_non_blank(object, "title").unwrap_or_default()));
        normalized.insert("artist".to_string(), json!(opt_non_blank(object, "artist").unwrap_or_default()));
        normalized.insert(
            "decoderName".to_string(),
            json!(opt_non_blank(object, "decoderName").unwrap_or_default()),
        );
        normalized.insert(
            "sourceNodeId".to_string(),
            json!(opt_source_node_id(object)),
        );
        normalized.insert(
            "artworkThumbnailCacheKey".to_string(),
            json!(opt_non_blank(object, "artworkThumbnailCacheKey").unwrap_or_default()),
        );
        normalized.insert(
            "isPlaylist".to_string(),
            json!(opt_bool(object, "isPlaylist", false)),
        );
        normalized.insert(
            "playlistSourceHint".to_string(),
            json!(opt_non_blank(object, "playlistSourceHint").unwrap_or_default()),
        );
        normalized.insert(
            "subtuneIndex".to_string(),
            json!(opt_subtune_index(object)),
        );
        let normalized = Value::Object(normalized);
        let path = normalized
            .get("path")
            .and_then(Value::as_str)
            .unwrap_or_default()
            .to_string();
        let subtune = normalized
            .get("subtuneIndex")
            .and_then(Value::as_i64)
            .map(|value| value as i32);
        if let Some(index) = has_duplicate(&deduped, &path, subtune, per_subtune_rows) {
            deduped[index] = merge_recent_entry(&deduped[index], &normalized);
            continue;
        }
        deduped.push(normalized);
    }
    if max_items >= 0 && deduped.len() > max_items as usize {
        deduped.truncate(max_items as usize);
    }
    let encoded: Vec<Value> = deduped
        .iter()
        .map(|entry| {
            let mut out = Map::new();
            out.insert(
                "path".to_string(),
                json!(entry.get("path").and_then(Value::as_str).unwrap_or_default()),
            );
            out.insert("locationId".to_string(), encode_optional_string(entry, "locationId"));
            out.insert("title".to_string(), encode_optional_string(entry, "title"));
            out.insert("artist".to_string(), encode_optional_string(entry, "artist"));
            out.insert("decoderName".to_string(), encode_optional_string(entry, "decoderName"));
            out.insert(
                "sourceNodeId".to_string(),
                match entry.get("sourceNodeId").and_then(Value::as_i64) {
                    Some(value) => json!(value),
                    None => Value::Null,
                },
            );
            out.insert(
                "artworkThumbnailCacheKey".to_string(),
                encode_optional_string(entry, "artworkThumbnailCacheKey"),
            );
            out.insert(
                "isPlaylist".to_string(),
                json!(entry.get("isPlaylist").and_then(Value::as_bool).unwrap_or(false)),
            );
            out.insert(
                "playlistSourceHint".to_string(),
                encode_optional_string(entry, "playlistSourceHint"),
            );
            out.insert("subtuneIndex".to_string(), encode_subtune(entry));
            Value::Object(out)
        })
        .collect();
    Value::Array(encoded)
}

pub fn encode_pinned_home_entries(entries: &Value, max_items: i32) -> Value {
    let array = entries.as_array().cloned().unwrap_or_default();
    let mut deduped: Vec<Value> = Vec::new();
    for entry in array {
        let Some(object) = entry.as_object() else {
            continue;
        };
        let path = opt_string(object, "path").trim().to_string();
        if path.is_empty() {
            continue;
        }
        let mut normalized = Map::new();
        normalized.insert("path".to_string(), json!(path));
        normalized.insert(
            "isFolder".to_string(),
            json!(opt_bool(object, "isFolder", false)),
        );
        normalized.insert(
            "locationId".to_string(),
            json!(opt_non_blank(object, "locationId").unwrap_or_default()),
        );
        normalized.insert("title".to_string(), json!(opt_non_blank(object, "title").unwrap_or_default()));
        normalized.insert("artist".to_string(), json!(opt_non_blank(object, "artist").unwrap_or_default()));
        normalized.insert(
            "decoderName".to_string(),
            json!(opt_non_blank(object, "decoderName").unwrap_or_default()),
        );
        normalized.insert(
            "sourceNodeId".to_string(),
            json!(opt_source_node_id(object)),
        );
        normalized.insert(
            "artworkThumbnailCacheKey".to_string(),
            json!(opt_non_blank(object, "artworkThumbnailCacheKey").unwrap_or_default()),
        );
        normalized.insert(
            "subtuneIndex".to_string(),
            json!(opt_subtune_index(object)),
        );
        normalized.insert(
            "pinnedAtEpochMs".to_string(),
            json!(opt_long(object, "pinnedAtEpochMs", 0)),
        );
        let normalized = Value::Object(normalized);
        let existing_index = deduped.iter().position(|existing| {
            same_path(
                existing.get("path").and_then(Value::as_str),
                normalized.get("path").and_then(Value::as_str),
            )
        });
        if let Some(index) = existing_index {
            deduped[index] = merge_pinned_entry(&deduped[index], &normalized);
            continue;
        }
        deduped.push(normalized);
    }
    if max_items >= 0 && deduped.len() > max_items as usize {
        deduped.truncate(max_items as usize);
    }
    let encoded: Vec<Value> = deduped
        .iter()
        .map(|entry| {
            let mut out = Map::new();
            out.insert(
                "path".to_string(),
                json!(entry.get("path").and_then(Value::as_str).unwrap_or_default()),
            );
            out.insert(
                "isFolder".to_string(),
                json!(entry.get("isFolder").and_then(Value::as_bool).unwrap_or(false)),
            );
            out.insert("locationId".to_string(), encode_optional_string(entry, "locationId"));
            out.insert("title".to_string(), encode_optional_string(entry, "title"));
            out.insert("artist".to_string(), encode_optional_string(entry, "artist"));
            out.insert("decoderName".to_string(), encode_optional_string(entry, "decoderName"));
            out.insert(
                "sourceNodeId".to_string(),
                match entry.get("sourceNodeId").and_then(Value::as_i64) {
                    Some(value) => json!(value),
                    None => Value::Null,
                },
            );
            out.insert(
                "artworkThumbnailCacheKey".to_string(),
                encode_optional_string(entry, "artworkThumbnailCacheKey"),
            );
            out.insert("subtuneIndex".to_string(), encode_subtune(entry));
            out.insert(
                "pinnedAtEpochMs".to_string(),
                json!(entry.get("pinnedAtEpochMs").and_then(Value::as_i64).unwrap_or(0)),
            );
            Value::Object(out)
        })
        .collect();
    Value::Array(encoded)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn decodes_recents_and_dedupes_by_path() {
        let raw = r#"[
            {"path":"/music/a.mod","title":"A","subtuneIndex":2,"sourceNodeId":5},
            {"path":"/music/./a.mod","artist":"Art","isPlaylist":true},
            {"path":"   ","title":"skip"},
            {"path":"/music/b.sid","title":"B"}
        ]"#;
        let decoded = decode_recent_entries(Some(raw), 20, false);
        let array = decoded.as_array().unwrap();
        assert_eq!(array.len(), 2);
        assert_eq!(array[0]["title"], "A");
        assert_eq!(array[0]["artist"], "Art");
        assert_eq!(array[0]["isPlaylist"], true);
        assert_eq!(array[0]["sourceNodeId"], 5);
        assert_eq!(array[0]["subtuneIndex"], 2);
    }

    #[test]
    fn absent_optional_strings_decode_as_empty_not_null() {
        // Kotlin reads these through org.json optString, which would turn a
        // JSON null into the literal text "null".
        let decoded = decode_recent_entries(
            Some(r#"[{"path":"/music/a.mod","title":"Reloaded Installer 4"}]"#),
            20,
            false,
        );
        let entry = &decoded[0];
        assert_eq!(entry["artist"], "");
        assert_eq!(entry["locationId"], "");
        assert_eq!(entry["decoderName"], "");
        assert_eq!(entry["artworkThumbnailCacheKey"], "");
        assert_eq!(entry["playlistSourceHint"], "");
        assert_eq!(entry["title"], "Reloaded Installer 4");

        // Rows written while the bug was live contain the literal text "null".
        let healed = decode_recent_entries(
            Some(r#"[{"path":"/music/b.mod","title":"T","artist":"null","decoderName":"null"}]"#),
            20,
            false,
        );
        assert_eq!(healed[0]["artist"], "");
        assert_eq!(healed[0]["decoderName"], "");

        let pinned = decode_pinned_home_entries(
            Some(r#"[{"path":"/music/a.mod","title":"A"}]"#),
            5,
        );
        assert_eq!(pinned[0]["artist"], "");
        assert_eq!(pinned[0]["locationId"], "");
    }

    #[test]
    fn per_subtune_rows_keep_distinct_subtunes() {
        let raw = r#"[
            {"path":"/music/a.mod","title":"A2","subtuneIndex":1},
            {"path":"/music/a.mod","title":"A1","subtuneIndex":0}
        ]"#;
        let split = decode_recent_entries(Some(raw), 20, true);
        assert_eq!(split.as_array().unwrap().len(), 2);
        let merged = decode_recent_entries(Some(raw), 20, false);
        assert_eq!(merged.as_array().unwrap().len(), 1);
        assert_eq!(merged[0]["subtuneIndex"], 1);
    }

    #[test]
    fn recents_roundtrip_preserves_nullable_fields() {
        let raw = r#"[{"path":"/music/a.mod","locationId":"loc","title":"A","sourceNodeId":7,"subtuneIndex":1}]"#;
        let decoded = decode_recent_entries(Some(raw), 20, false);
        let encoded = encode_recent_entries(&decoded, 20, false);
        assert_eq!(encoded[0]["locationId"], "loc");
        assert_eq!(encoded[0]["sourceNodeId"], 7);
        assert_eq!(encoded[0]["subtuneIndex"], 1);
        assert_eq!(encoded[0]["artist"], "");
        assert_eq!(encoded[0]["isPlaylist"], false);
        let null_id = encode_recent_entries(&json!([{"path":"/music/b.mod"}]), 20, false);
        assert_eq!(null_id[0]["sourceNodeId"], Value::Null);
        assert_eq!(null_id[0]["subtuneIndex"], -1);
    }

    #[test]
    fn pinned_entries_decode_dedupe_and_merge_folder_flag() {
        let raw = r#"[
            {"path":"/music","isFolder":true,"pinnedAtEpochMs":10},
            {"path":"/music/./","title":"Music","pinnedAtEpochMs":20},
            {"path":"/music/a.mod","title":"A"}
        ]"#;
        let decoded = decode_pinned_home_entries(Some(raw), 5);
        let array = decoded.as_array().unwrap();
        assert_eq!(array.len(), 2);
        assert_eq!(array[0]["isFolder"], true);
        assert_eq!(array[0]["title"], "Music");
        assert_eq!(array[0]["pinnedAtEpochMs"], 20);
        let second_pinned = array[1]["pinnedAtEpochMs"].as_i64().unwrap();
        assert!(second_pinned > 0);
    }

    #[test]
    fn pinned_missing_timestamp_falls_back_to_now_minus_index() {
        let before = now_epoch_ms();
        let decoded = decode_pinned_home_entries(
            Some(r#"[{"path":"/a"},{"path":"/b"}]"#),
            5,
        );
        let after = now_epoch_ms();
        let first = decoded[0]["pinnedAtEpochMs"].as_i64().unwrap();
        let second = decoded[1]["pinnedAtEpochMs"].as_i64().unwrap();
        assert!(first >= before && first <= after);
        assert_eq!(first - second, 1);
    }

    #[test]
    fn pinned_encode_dedupes_and_truncates() {
        let entries = json!([
            {"path":"/music","isFolder":false,"pinnedAtEpochMs":5},
            {"path":"/music","isFolder":true,"title":"Music","pinnedAtEpochMs":8},
            {"path":"/music/a.mod","pinnedAtEpochMs":3}
        ]);
        let encoded = encode_pinned_home_entries(&entries, 2);
        let array = encoded.as_array().unwrap();
        assert_eq!(array.len(), 2);
        assert_eq!(array[0]["isFolder"], true);
        assert_eq!(array[0]["title"], "Music");
        assert_eq!(array[0]["pinnedAtEpochMs"], 8);
        assert_eq!(array[0]["sourceNodeId"], Value::Null);
    }

    #[test]
    fn recover_from_garbage_input() {
        assert_eq!(decode_recent_entries(Some("not json"), 20, false), json!([]));
        assert_eq!(decode_pinned_home_entries(Some("{}"), 5), json!([]));
        assert_eq!(decode_recent_entries(None, 20, false), json!([]));
    }
}
