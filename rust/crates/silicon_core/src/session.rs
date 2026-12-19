//! Session resume snapshot codec (`session_resume.json`), matching the legacy
//! `org.json` reading/writing rules.

use serde_json::{json, Map, Value};

pub const SESSION_RESUME_POSITION_EPSILON_SECONDS: f64 = 0.05;

fn opt_string(object: &Map<String, Value>, key: &str) -> Option<String> {
    match object.get(key) {
        Some(Value::String(s)) => Some(s.clone()),
        Some(Value::Number(n)) => Some(n.to_string()),
        Some(Value::Bool(b)) => Some(b.to_string()),
        _ => None,
    }
}

fn opt_trimmed_non_blank(object: &Map<String, Value>, key: &str) -> Option<String> {
    opt_string(object, key)
        .map(|s| s.trim().to_string())
        .filter(|s| !s.is_empty())
}

fn opt_f64(object: &Map<String, Value>, key: &str, default: f64) -> f64 {
    match object.get(key) {
        Some(Value::Number(n)) => n.as_f64().unwrap_or(default),
        Some(Value::String(s)) => s.trim().parse::<f64>().unwrap_or(default),
        _ => default,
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

fn opt_i64(object: &Map<String, Value>, key: &str, default: i64) -> i64 {
    match object.get(key) {
        Some(Value::Number(n)) => n
            .as_i64()
            .or_else(|| n.as_f64().map(|f| f as i64))
            .unwrap_or(default),
        Some(Value::String(s)) => s.trim().parse::<i64>().unwrap_or(default),
        _ => default,
    }
}

fn parse_object(raw: &str) -> Option<Map<String, Value>> {
    match serde_json::from_str::<Value>(raw) {
        Ok(Value::Object(map)) => Some(map),
        _ => None,
    }
}

/// Decodes a stored snapshot into canonical JSON, or `"null"` when the input
/// is unreadable or lacks a non-blank `sourceId`.
pub fn decode_snapshot_json(raw: &str) -> String {
    let Some(object) = parse_object(raw) else {
        return "null".to_string();
    };
    let Some(source_id) = opt_trimmed_non_blank(&object, "sourceId") else {
        return "null".to_string();
    };
    let subtune = opt_i64(&object, "subtuneIndex", -1);
    let encode_optional_string = |key: &str| -> Value {
        match opt_trimmed_non_blank(&object, key) {
            Some(value) => Value::String(value),
            None => Value::String(String::new()),
        }
    };
    let snapshot = json!({
        "sourceId": source_id,
        "positionSeconds": opt_f64(&object, "positionSeconds", 0.0),
        "durationSeconds": opt_f64(&object, "durationSeconds", 0.0),
        "playlistId": encode_optional_string("playlistId"),
        "entryId": encode_optional_string("entryId"),
        "shuffleActive": opt_bool(&object, "shuffleActive", false),
        "playlistSource": encode_optional_string("playlistSource"),
        "entrySource": encode_optional_string("entrySource"),
        "subtuneIndex": if subtune >= 0 { Value::from(subtune) } else { Value::from(-1) },
    });
    snapshot.to_string()
}

/// Encodes a snapshot JSON payload into the file format. Null/blank optional
/// fields are omitted, matching the legacy `JSONObject` writer.
pub fn encode_snapshot_json(snapshot_json: &str) -> Option<String> {
    let object = parse_object(snapshot_json)?;
    let source_id = opt_trimmed_non_blank(&object, "sourceId")?;
    let mut root = Map::new();
    root.insert("sourceId".to_string(), Value::String(source_id));
    root.insert(
        "positionSeconds".to_string(),
        json!(opt_f64(&object, "positionSeconds", 0.0)),
    );
    root.insert(
        "durationSeconds".to_string(),
        json!(opt_f64(&object, "durationSeconds", 0.0)),
    );
    for key in ["playlistId", "entryId"] {
        if let Some(value) = opt_trimmed_non_blank(&object, key) {
            root.insert(key.to_string(), Value::String(value));
        }
    }
    if opt_bool(&object, "shuffleActive", false) {
        root.insert("shuffleActive".to_string(), Value::Bool(true));
    }
    for key in ["playlistSource", "entrySource"] {
        if let Some(value) = opt_trimmed_non_blank(&object, key) {
            root.insert(key.to_string(), Value::String(value));
        }
    }
    let subtune = opt_i64(&object, "subtuneIndex", -1);
    if subtune >= 0 {
        root.insert("subtuneIndex".to_string(), Value::from(subtune));
    }
    Some(Value::Object(root).to_string())
}

pub fn has_valid_position(position_seconds: f64, duration_seconds: f64) -> bool {
    duration_seconds > 0.0
        && position_seconds >= 0.0
        && position_seconds <= duration_seconds + SESSION_RESUME_POSITION_EPSILON_SECONDS
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::Value;

    #[test]
    fn roundtrip_preserves_fields() {
        let snapshot = json!({
            "sourceId": "/music/track.mod",
            "positionSeconds": 42.5,
            "durationSeconds": 180.0,
            "playlistId": "playlist-1",
            "entryId": "entry-7",
            "shuffleActive": false,
            "playlistSource": null,
            "entrySource": null,
            "subtuneIndex": null,
        });
        let encoded = encode_snapshot_json(&snapshot.to_string()).unwrap();
        let decoded: Value = serde_json::from_str(&decode_snapshot_json(&encoded)).unwrap();
        assert_eq!(decoded["sourceId"], "/music/track.mod");
        assert_eq!(decoded["positionSeconds"], 42.5);
        assert_eq!(decoded["durationSeconds"], 180.0);
        assert_eq!(decoded["playlistId"], "playlist-1");
        assert_eq!(decoded["entryId"], "entry-7");
        assert_eq!(decoded["shuffleActive"], false);
        assert_eq!(decoded["subtuneIndex"], -1);
        assert_eq!(decoded["playlistSource"], "");
        assert_eq!(decoded["entrySource"], "");
    }

    #[test]
    fn blank_source_id_reads_as_null() {
        assert_eq!(
            decode_snapshot_json(r#"{"sourceId":"  ","positionSeconds":1,"durationSeconds":2}"#),
            "null"
        );
    }

    #[test]
    fn encode_omits_false_shuffle_and_null_fields() {
        let encoded = encode_snapshot_json(
            &json!({
                "sourceId": " /a.mp3 ",
                "positionSeconds": 1.5,
                "durationSeconds": 3.0,
                "shuffleActive": false,
                "playlistId": "  ",
                "subtuneIndex": 2,
            })
            .to_string(),
        )
        .unwrap();
        let value: Value = serde_json::from_str(&encoded).unwrap();
        assert_eq!(value["sourceId"], "/a.mp3");
        assert!(value.get("shuffleActive").is_none());
        assert!(value.get("playlistId").is_none());
        assert_eq!(value["subtuneIndex"], 2);
    }

    #[test]
    fn position_bounds_follow_legacy_epsilon() {
        assert!(has_valid_position(180.04, 180.0));
        assert!(!has_valid_position(180.06, 180.0));
        assert!(!has_valid_position(-0.1, 180.0));
        assert!(!has_valid_position(1.0, 0.0));
    }
}
