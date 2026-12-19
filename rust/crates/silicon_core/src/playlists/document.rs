//! JSON codecs for the playlist library documents (`PlaylistStore` /
//! `PlaylistSupport`). Mirrors the legacy `org.json` field names, defaults and
//! validation so existing stores decode identically.

use serde_json::{json, Map, Value};
use std::time::{SystemTime, UNIX_EPOCH};

fn now_epoch_ms() -> i64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_millis() as i64)
        .unwrap_or(0)
}

fn generated_id() -> String {
    use std::cell::Cell;
    thread_local! {
        static COUNTER: Cell<u64> = const { Cell::new(0) };
    }
    let nanos = SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_nanos())
        .unwrap_or(0);
    let seq = COUNTER.with(|cell| {
        let next = cell.get() + 1;
        cell.set(next);
        next
    });
    format!("gen-{nanos:x}-{seq:x}")
}

/// `org.json`'s `optString` accepts strings, numbers and booleans.
fn opt_string(object: &Map<String, Value>, key: &str) -> String {
    match object.get(key) {
        Some(Value::String(s)) => s.clone(),
        Some(Value::Number(n)) => n.to_string(),
        Some(Value::Bool(b)) => b.to_string(),
        _ => String::new(),
    }
}

fn opt_trimmed_nonblank(object: &Map<String, Value>, key: &str) -> Option<String> {
    let trimmed = opt_string(object, key).trim().to_string();
    if trimmed.is_empty() {
        None
    } else {
        Some(trimmed)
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

fn opt_double(object: &Map<String, Value>, key: &str, default: f64) -> f64 {
    match object.get(key) {
        Some(Value::Number(n)) => n.as_f64().unwrap_or(default),
        Some(Value::String(s)) => s.trim().parse::<f64>().unwrap_or(default),
        _ => default,
    }
}

fn has_non_null(object: &Map<String, Value>, key: &str) -> bool {
    matches!(object.get(key), Some(value) if !value.is_null())
}

fn parse_playlist_entry(item: &Value, fallback_added_at: i64) -> Option<Value> {
    let object = item.as_object()?;
    let source = opt_string(object, "source").trim().to_string();
    let title = opt_string(object, "title").trim().to_string();
    if source.is_empty() || title.is_empty() {
        return None;
    }
    let id = opt_trimmed_nonblank(object, "id").unwrap_or_else(generated_id);
    let request_url_hint = opt_trimmed_nonblank(object, "request_url_hint");
    let custom_title = opt_trimmed_nonblank(object, "custom_title");
    let artist = opt_trimmed_nonblank(object, "artist");
    let album = opt_trimmed_nonblank(object, "album");
    let artwork_key = opt_trimmed_nonblank(object, "artworkThumbnailCacheKey");
    let subtune_index = opt_int(object, "subtune_index", i32::MIN);
    let subtune_index = if subtune_index == i32::MIN || subtune_index < 0 {
        Value::Null
    } else {
        json!(subtune_index)
    };
    let duration = opt_double(object, "duration_seconds_override", f64::NAN);
    let duration_override = if duration.is_finite() && duration > 0.0 {
        json!(duration)
    } else {
        Value::Null
    };
    let added_at = opt_long(object, "added_at_ms", 0);
    let added_at_ms = if added_at > 0 { added_at } else { fallback_added_at };

    let mut out = Map::new();
    out.insert("id".to_string(), json!(id));
    out.insert("source".to_string(), json!(source));
    out.insert(
        "request_url_hint".to_string(),
        json!(request_url_hint.unwrap_or_default()),
    );
    out.insert("title".to_string(), json!(title));
    if let Some(custom) = custom_title {
        out.insert("custom_title".to_string(), json!(custom));
    }
    out.insert("artist".to_string(), json!(artist.unwrap_or_default()));
    out.insert("album".to_string(), json!(album.unwrap_or_default()));
    out.insert(
        "artworkThumbnailCacheKey".to_string(),
        json!(artwork_key.unwrap_or_default()),
    );
    out.insert(
        "subtune_index".to_string(),
        json!(if subtune_index.is_null() { -1 } else { subtune_index.as_i64().unwrap() as i32 }),
    );
    out.insert("added_at_ms".to_string(), json!(added_at_ms));
    if let Some(duration) = duration_override.as_f64() {
        out.insert("duration_seconds_override".to_string(), json!(duration));
    }
    Some(Value::Object(out))
}

pub fn parse_playlist_entries_array(array: &[Value]) -> Vec<Value> {
    let length = array.len() as i64;
    let mut entries = Vec::new();
    for (index, item) in array.iter().enumerate() {
        let fallback_added_at = length - index as i64;
        if let Some(entry) = parse_playlist_entry(item, fallback_added_at) {
            entries.push(entry);
        }
    }
    entries
}

pub fn parse_playlist_entries_json(raw: Option<&str>) -> Value {
    let Some(text) = raw.map(str::trim).filter(|s| !s.is_empty()) else {
        return json!([]);
    };
    match serde_json::from_str::<Value>(text) {
        Ok(Value::Array(array)) => Value::Array(parse_playlist_entries_array(&array)),
        _ => json!([]),
    }
}

fn parse_playlist(item: &Value) -> Option<Value> {
    let object = item.as_object()?;
    let title = opt_string(object, "title").trim().to_string();
    if title.is_empty() {
        return None;
    }
    let entries = match object.get("entries") {
        Some(Value::Array(array)) => Value::Array(parse_playlist_entries_array(array)),
        _ => json!([]),
    };
    let is_pinned = opt_bool(object, "is_pinned", false);
    let folder_id = opt_trimmed_nonblank(object, "folder_id");
    let custom_artwork_uri = opt_trimmed_nonblank(object, "custom_artwork_uri");
    let icon_tint = if has_non_null(object, "icon_tint") {
        json!(opt_long(object, "icon_tint", 0))
    } else {
        Value::Null
    };
    let auto_generate_cover = opt_bool(object, "auto_generate_cover", true);
    let effect_chain = opt_trimmed_nonblank(object, "effect_chain");
    let id = opt_trimmed_nonblank(object, "id").unwrap_or_else(generated_id);
    let format = {
        let raw = opt_string(object, "format");
        match raw.trim() {
            "m3u" => "m3u",
            "m3u8" => "m3u8",
            _ => "internal",
        }
    };
    let source_id_hint = opt_trimmed_nonblank(object, "source_id_hint");
    let updated_at = opt_long(object, "updated_at_ms", 0);
    let updated_at_ms = if updated_at > 0 {
        updated_at
    } else {
        now_epoch_ms()
    };

    let mut out = Map::new();
    out.insert("id".to_string(), json!(id));
    out.insert("title".to_string(), json!(title));
    out.insert("format".to_string(), json!(format));
    out.insert(
        "source_id_hint".to_string(),
        json!(source_id_hint.unwrap_or_default()),
    );
    out.insert("updated_at_ms".to_string(), json!(updated_at_ms));
    out.insert("is_pinned".to_string(), json!(is_pinned));
    if let Some(folder_id) = folder_id {
        out.insert("folder_id".to_string(), json!(folder_id));
    }
    if let Some(artwork) = custom_artwork_uri {
        out.insert("custom_artwork_uri".to_string(), json!(artwork));
    }
    if let Some(tint) = icon_tint.as_i64() {
        out.insert("icon_tint".to_string(), json!(tint));
    }
    out.insert("auto_generate_cover".to_string(), json!(auto_generate_cover));
    if let Some(chain) = effect_chain {
        out.insert("effect_chain".to_string(), json!(chain));
    }
    out.insert("entries".to_string(), entries);
    Some(Value::Object(out))
}

pub fn parse_stored_playlist_json(raw: Option<&str>) -> Option<Value> {
    let text = raw?.trim();
    if text.is_empty() {
        return None;
    }
    let value: Value = serde_json::from_str(text).ok()?;
    parse_playlist(&value)
}

pub fn parse_stored_playlists_array(array: &[Value]) -> Vec<Value> {
    array.iter().filter_map(parse_playlist).collect()
}

fn parse_playlist_folder(item: &Value) -> Option<Value> {
    let object = item.as_object()?;
    let title = opt_string(object, "title").trim().to_string();
    if title.is_empty() {
        return None;
    }
    let id = opt_trimmed_nonblank(object, "id").unwrap_or_else(generated_id);
    let parent_id = opt_trimmed_nonblank(object, "parent_folder_id");
    let created_at = opt_long(object, "created_at_ms", 0);
    let created_at_ms = if created_at > 0 {
        created_at
    } else {
        now_epoch_ms()
    };
    let is_pinned = opt_bool(object, "is_pinned", false);
    let mut out = Map::new();
    out.insert("id".to_string(), json!(id));
    out.insert("title".to_string(), json!(title));
    out.insert(
        "parent_folder_id".to_string(),
        json!(parent_id.unwrap_or_default()),
    );
    out.insert("created_at_ms".to_string(), json!(created_at_ms));
    out.insert("is_pinned".to_string(), json!(is_pinned));
    Some(Value::Object(out))
}

pub fn parse_playlist_folders_array(array: &[Value]) -> Vec<Value> {
    array
        .iter()
        .filter_map(parse_playlist_folder)
        .collect()
}

pub fn parse_playlist_folders_json(raw: Option<&str>) -> Value {
    let Some(text) = raw.map(str::trim).filter(|s| !s.is_empty()) else {
        return json!([]);
    };
    match serde_json::from_str::<Value>(text) {
        Ok(Value::Array(array)) => Value::Array(parse_playlist_folders_array(&array)),
        _ => json!([]),
    }
}

/// Canonical flat library state (`favorites`, `playlists`, `folders`),
/// matching `decodePlaylistLibraryState`.
pub fn parse_library_state_json(raw: Option<&str>) -> Value {
    let empty = json!({"favorites": [], "playlists": [], "folders": []});
    let Some(text) = raw.map(str::trim).filter(|s| !s.is_empty()) else {
        return empty;
    };
    let Ok(Value::Object(root)) = serde_json::from_str::<Value>(text) else {
        return empty;
    };
    let favorites = match root.get("favorites") {
        Some(Value::Array(array)) => Value::Array(parse_playlist_entries_array(array)),
        _ => json!([]),
    };
    let playlists = match root.get("playlists") {
        Some(Value::Array(array)) => Value::Array(parse_stored_playlists_array(array)),
        _ => json!([]),
    };
    let folders = match root.get("folders") {
        Some(Value::Array(array)) => Value::Array(parse_playlist_folders_array(array)),
        _ => json!([]),
    };
    json!({
        "favorites": favorites,
        "playlists": playlists,
        "folders": folders,
    })
}

/// Encodes the flat library state from canonical entries/playlists/folders.
pub fn encode_library_state(
    favorites: &Value,
    playlists: &Value,
    folders: &Value,
) -> Value {
    let favorites = favorites
        .as_array()
        .map(|array| Value::Array(parse_playlist_entries_array(array)))
        .unwrap_or_else(|| json!([]));
    let playlists = playlists
        .as_array()
        .map(|array| Value::Array(parse_stored_playlists_array(array)))
        .unwrap_or_else(|| json!([]));
    let folders = folders
        .as_array()
        .map(|array| Value::Array(parse_playlist_folders_array(array)))
        .unwrap_or_else(|| json!([]));
    json!({
        "favorites": favorites,
        "playlists": playlists,
        "folders": folders,
    })
}

/// Canonical indexed playlist file roster: mirrors `encodePlaylistLibraryIndex`.
pub fn encode_library_index(
    playlists: &Value,
    folders: &Value,
    file_name_for: impl Fn(&str) -> String,
) -> Value {
    let parsed_playlists = playlists
        .as_array()
        .map(|array| parse_stored_playlists_array(array))
        .unwrap_or_default();
    let parsed_folders = folders
        .as_array()
        .map(|array| Value::Array(parse_playlist_folders_array(array)))
        .unwrap_or_else(|| json!([]));
    let roster: Vec<Value> = parsed_playlists
        .iter()
        .filter_map(|playlist| {
            let id = playlist.get("id")?.as_str()?;
            Some(json!({
                "id": id,
                "file": file_name_for(id),
            }))
        })
        .collect();
    json!({
        "folders": parsed_folders,
        "playlists": roster,
    })
}

/// Decodes the indexed library index + playlist file documents into the flat
/// state shape. `files` maps roster file names to raw playlist JSON texts.
pub fn parse_library_index(
    index_raw: Option<&str>,
    favorites_raw: Option<&str>,
    files: &[(String, Option<String>)],
) -> Value {
    let empty = json!({"favorites": [], "playlists": [], "folders": []});
    let Some(text) = index_raw.map(str::trim).filter(|s| !s.is_empty()) else {
        return empty;
    };
    let Ok(Value::Object(root)) = serde_json::from_str::<Value>(text) else {
        return empty;
    };
    let folders = match root.get("folders") {
        Some(Value::Array(array)) => Value::Array(parse_playlist_folders_array(array)),
        _ => json!([]),
    };
    let mut playlists = Vec::new();
    if let Some(Value::Array(roster)) = root.get("playlists") {
        for item in roster {
            let Some(object) = item.as_object() else {
                continue;
            };
            let id = opt_string(object, "id").trim().to_string();
            let file_name = opt_string(object, "file").trim().to_string();
            if id.is_empty() || file_name.is_empty() {
                continue;
            }
            let raw = files
                .iter()
                .find(|(name, _)| name == &file_name)
                .and_then(|(_, raw)| raw.as_deref());
            if let Some(mut playlist) = parse_stored_playlist_json(raw) {
                if playlist.get("id").and_then(Value::as_str) != Some(id.as_str()) {
                    if let Some(object) = playlist.as_object_mut() {
                        object.insert("id".to_string(), json!(id));
                    }
                }
                playlists.push(playlist);
            }
        }
    }
    let favorites = parse_playlist_entries_json(favorites_raw);
    json!({
        "favorites": favorites,
        "playlists": Value::Array(playlists),
        "folders": folders,
    })
}

pub fn sort_entries_by_mode(entries: &Value, mode: &str) -> Value {
    let parsed = entries
        .as_array()
        .map(|array| parse_playlist_entries_array(array))
        .unwrap_or_default();
    if parsed.len() <= 1 || mode == "custom" {
        return Value::Array(parsed);
    }
    let text_of = |entry: &Value, key: &str| -> String {
        let raw = entry
            .get(key)
            .and_then(Value::as_str)
            .unwrap_or_default()
            .trim()
            .to_lowercase();
        if raw.is_empty() {
            "\u{FFFF}".to_string()
        } else {
            raw
        }
    };
    let title_of = |entry: &Value| -> String {
        entry
            .get("title")
            .and_then(Value::as_str)
            .unwrap_or_default()
            .to_lowercase()
    };
    let mut indexed: Vec<(usize, Value)> = parsed.into_iter().enumerate().collect();
    indexed.sort_by(|(left_index, left), (right_index, right)| {
        let ordering = match mode {
            "title" => title_of(left)
                .cmp(&title_of(right))
                .then_with(|| text_of(left, "artist").cmp(&text_of(right, "artist")))
                .then_with(|| text_of(left, "album").cmp(&text_of(right, "album"))),
            "artist" => text_of(left, "artist")
                .cmp(&text_of(right, "artist"))
                .then_with(|| title_of(left).cmp(&title_of(right)))
                .then_with(|| text_of(left, "album").cmp(&text_of(right, "album"))),
            "album" => text_of(left, "album")
                .cmp(&text_of(right, "album"))
                .then_with(|| text_of(left, "artist").cmp(&text_of(right, "artist")))
                .then_with(|| title_of(left).cmp(&title_of(right))),
            "recently_added" => right
                .get("added_at_ms")
                .and_then(Value::as_i64)
                .unwrap_or(0)
                .cmp(&left.get("added_at_ms").and_then(Value::as_i64).unwrap_or(0)),
            _ => std::cmp::Ordering::Equal,
        };
        ordering.then_with(|| left_index.cmp(right_index))
    });
    Value::Array(indexed.into_iter().map(|(_, entry)| entry).collect())
}

pub fn sort_playlists_by_mode(playlists: &Value, mode: &str) -> Value {
    let parsed = playlists
        .as_array()
        .map(|array| parse_stored_playlists_array(array))
        .unwrap_or_default();
    if parsed.len() <= 1 || mode == "custom" {
        return Value::Array(parsed);
    }
    let title_of = |playlist: &Value| -> String {
        playlist
            .get("title")
            .and_then(Value::as_str)
            .unwrap_or_default()
            .to_lowercase()
    };
    let updated_of = |playlist: &Value| -> i64 {
        playlist
            .get("updated_at_ms")
            .and_then(Value::as_i64)
            .unwrap_or(0)
    };
    let entry_count = |playlist: &Value| -> usize {
        playlist
            .get("entries")
            .and_then(Value::as_array)
            .map(Vec::len)
            .unwrap_or(0)
    };
    let mut indexed: Vec<(usize, Value)> = parsed.into_iter().enumerate().collect();
    indexed.sort_by(|(left_index, left), (right_index, right)| {
        let ordering = match mode {
            "recently_updated" => updated_of(right).cmp(&updated_of(left)),
            "alphabetical_asc" => title_of(left).cmp(&title_of(right)),
            "alphabetical_desc" => title_of(right).cmp(&title_of(left)),
            "track_count" => entry_count(right).cmp(&entry_count(left)),
            _ => std::cmp::Ordering::Equal,
        };
        ordering.then_with(|| left_index.cmp(right_index))
    });
    Value::Array(indexed.into_iter().map(|(_, playlist)| playlist).collect())
}

#[cfg(test)]
mod tests {
    use super::*;

    const SAMPLE_STATE: &str = r#"{
        "favorites": [
            {"id":"fav1","source":"file:///music/a.mod","title":"Fav","artist":"Art","subtune_index":2,"added_at_ms":50}
        ],
        "playlists": [
            {"id":"p1","title":"List","format":"m3u8","source_id_hint":"s","updated_at_ms":10,"is_pinned":true,
             "folder_id":"f1","custom_artwork_uri":"/art.jpg","icon_tint":255,"auto_generate_cover":false,
             "effect_chain":"{\"schemaVersion\":1}","entries":[
                {"id":"e1","source":"file:///a","request_url_hint":"https://x/a","title":"A","custom_title":"CA",
                 "artist":"Art","album":"Alb","artworkThumbnailCacheKey":"k","subtune_index":1,
                 "duration_seconds_override":12.5,"added_at_ms":99}
             ]},
            {"id":"p2","title":"Bad","format":"internal","entries":[{"source":"","title":"x"}]}
        ],
        "folders": [
            {"id":"f1","title":"Folder","parent_folder_id":"root","created_at_ms":5,"is_pinned":true}
        ]
    }"#;

    #[test]
    fn canonicalizes_library_state_like_legacy_decoder() {
        let parsed = parse_library_state_json(Some(SAMPLE_STATE));
        assert_eq!(parsed["favorites"][0]["id"], "fav1");
        assert_eq!(parsed["favorites"][0]["subtune_index"], 2);
        assert_eq!(parsed["playlists"].as_array().unwrap().len(), 2);
        let first = &parsed["playlists"][0];
        assert_eq!(first["format"], "m3u8");
        assert_eq!(first["is_pinned"], true);
        assert_eq!(first["auto_generate_cover"], false);
        assert_eq!(first["icon_tint"], 255);
        assert_eq!(first["entries"][0]["custom_title"], "CA");
        assert_eq!(first["entries"][0]["duration_seconds_override"], 12.5);
        assert_eq!(parsed["playlists"][1]["entries"].as_array().unwrap().len(), 0);
        assert_eq!(parsed["folders"][0]["parent_folder_id"], "root");
    }

    #[test]
    fn rejects_blob_with_blank_title_and_normalizes_missing_fields() {
        let parsed = parse_stored_playlist_json(Some(r#"{"id":"p","title":"  ","entries":[]}"#));
        assert!(parsed.is_none());
        let parsed = parse_stored_playlist_json(Some(
            r#"{"title":"T","format":"bogus","updated_at_ms":0,"entries":[]}"#,
        ))
        .unwrap();
        assert_eq!(parsed["format"], "internal");
        assert!(parsed["updated_at_ms"].as_i64().unwrap() > 0);
        assert!(parsed["id"].as_str().unwrap().starts_with("gen-"));
        assert_eq!(parsed["auto_generate_cover"], true);
    }

    #[test]
    fn invalid_blob_yields_empty_state_or_null_playlist() {
        assert_eq!(
            parse_library_state_json(Some("not json")),
            json!({"favorites": [], "playlists": [], "folders": []})
        );
        assert_eq!(
            parse_library_state_json(None),
            json!({"favorites": [], "playlists": [], "folders": []})
        );
        assert!(parse_stored_playlist_json(Some("{" )).is_none());
        assert_eq!(parse_playlist_entries_json(Some("[1,2]")), json!([]));
    }

    #[test]
    fn entry_defaults_and_fallback_added_at_match_legacy() {
        let result = parse_playlist_entries_json(Some(
            r#"[{"source":"file:///a","title":"A"},{"source":"file:///b","title":"B"}]"#,
        ));
        let entries = result.as_array().unwrap();
        assert_eq!(entries[0]["added_at_ms"], 2);
        assert_eq!(entries[1]["added_at_ms"], 1);
        assert_eq!(entries[0]["subtune_index"], -1);
        assert_eq!(entries[0]["artist"], "");
        assert!(entries[0].get("duration_seconds_override").is_none());
    }

    #[test]
    fn indexed_library_loads_roster_over_files() {
        let index = r#"{
            "folders":[{"id":"f1","title":"F","created_at_ms":7}],
            "playlists":[{"id":"p1","file":"p1.json"},{"id":"missing","file":"none.json"}]
        }"#;
        let files = vec![("p1.json".to_string(), Some(r#"{"id":"other","title":"List","entries":[]}"#.to_string()))];
        let parsed = parse_library_index(Some(index), Some(r#"[{"path":"/x"}]"#), &files);
        assert_eq!(parsed["playlists"].as_array().unwrap().len(), 1);
        assert_eq!(parsed["playlists"][0]["id"], "p1");
        assert_eq!(parsed["folders"][0]["title"], "F");
        assert_eq!(parsed["favorites"].as_array().unwrap().len(), 0);
    }

    #[test]
    fn sorting_entries_matches_kotlin_contract() {
        let entries = json!([
            {"id":"a","source":"s","title":"b","artist":"","album":"","added_at_ms":5},
            {"id":"b","source":"s","title":"a","artist":"","album":"","added_at_ms":9},
            {"id":"c","source":"s","title":"a","artist":"art","album":"","added_at_ms":1}
        ]);
        // Kotlin sortablePlaylistText maps blank artist to U+FFFF, so a named
        // artist sorts ahead of a missing one on the same title.
        let by_title = sort_entries_by_mode(&entries, "title");
        assert_eq!(by_title[0]["id"], "c");
        assert_eq!(by_title[1]["id"], "b");
        assert_eq!(by_title[2]["id"], "a");
        let by_recent = sort_entries_by_mode(&entries, "recently_added");
        assert_eq!(by_recent[0]["id"], "b");
        let custom = sort_entries_by_mode(&entries, "custom");
        assert_eq!(custom[0]["id"], "a");
    }

    #[test]
    fn sorting_playlists_matches_kotlin_contract() {
        let playlists = json!([
            {"id":"p1","title":"B","updated_at_ms":100,"entries":[]},
            {"id":"p2","title":"A","updated_at_ms":500,"entries":[{"source":"s","title":"t"}]},
            {"id":"p3","title":"C","updated_at_ms":300,"entries":[]}
        ]);
        let recent = sort_playlists_by_mode(&playlists, "recently_updated");
        assert_eq!(recent[0]["id"], "p2");
        assert_eq!(recent[1]["id"], "p3");
        assert_eq!(recent[2]["id"], "p1");
        let alpha = sort_playlists_by_mode(&playlists, "alphabetical_asc");
        assert_eq!(alpha[0]["id"], "p2");
        let desc = sort_playlists_by_mode(&playlists, "alphabetical_desc");
        assert_eq!(desc[0]["id"], "p3");
        let count = sort_playlists_by_mode(&playlists, "track_count");
        assert_eq!(count[0]["id"], "p2");
    }

    #[test]
    fn encodes_library_state_and_index() {
        let state = parse_library_state_json(Some(
            r#"{"favorites":[{"source":"s","title":"t"}],"playlists":[{"id":"p1","title":"P","entries":[]}],"folders":[]}"#,
        ));
        let encoded = encode_library_state(
            &state["favorites"],
            &state["playlists"],
            &state["folders"],
        );
        assert_eq!(encoded["playlists"][0]["id"], "p1");
        let index = encode_library_index(&state["playlists"], &state["folders"], |id| {
            format!("{id}.json")
        });
        assert_eq!(index["playlists"][0]["file"], "p1.json");
    }
}
