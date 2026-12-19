//! `.spxs` settings porting wire format (v1):
//!
//! ```json
//! {
//!   "format": "siliconplayer.settings",
//!   "configVersion": 1,
//!   "appVersion": "0.8.3",
//!   "appPlatform": "desktop",
//!   "generatedAt": 1730000000000,
//!   "entries": {
//!     "audio.general": {
//!       "audio_master_volume_db": {"t": "b", "v": true}
//!     }
//!   }
//! }
//! ```

use serde_json::{json, Map, Value};

pub const SETTINGS_PORTING_CONFIG_VERSION: i32 = 1;
pub const SETTINGS_PORTING_FORMAT_ID: &str = "siliconplayer.settings";

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum PrefType {
    Int,
    Long,
    Float,
    Boolean,
    String,
    StringSet,
}

impl PrefType {
    pub fn tag(self) -> &'static str {
        match self {
            PrefType::Int => "i",
            PrefType::Long => "l",
            PrefType::Float => "f",
            PrefType::Boolean => "b",
            PrefType::String => "s",
            PrefType::StringSet => "ss",
        }
    }

    pub fn from_tag(tag: &str) -> Option<Self> {
        match tag {
            "i" => Some(PrefType::Int),
            "l" => Some(PrefType::Long),
            "f" => Some(PrefType::Float),
            "b" => Some(PrefType::Boolean),
            "s" => Some(PrefType::String),
            "ss" => Some(PrefType::StringSet),
            _ => None,
        }
    }
}

#[derive(Debug, Clone, PartialEq)]
pub enum RawValue {
    Known(PrefType, Value),
    Malformed(String),
}

impl RawValue {
    pub fn ty(&self) -> PrefType {
        match self {
            RawValue::Known(ty, _) => *ty,
            RawValue::Malformed(_) => PrefType::String,
        }
    }

    pub fn value(&self) -> Value {
        match self {
            RawValue::Known(_, value) => value.clone(),
            RawValue::Malformed(_) => Value::Null,
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct PortingFileMeta {
    pub config_version: i32,
    pub app_version: String,
    pub app_platform: String,
    pub generated_at: i64,
}

impl PortingFileMeta {
    pub fn unreadable() -> Self {
        Self {
            config_version: -1,
            app_version: String::new(),
            app_platform: String::new(),
            generated_at: 0,
        }
    }
}

pub fn read_meta(text: &str) -> Option<PortingFileMeta> {
    let Ok(Value::Object(object)) = serde_json::from_str::<Value>(text) else {
        return None;
    };
    if object.get("format").and_then(Value::as_str) != Some(SETTINGS_PORTING_FORMAT_ID) {
        return None;
    }
    let config_version = match object.get("configVersion") {
        Some(value) => opt_int(value).unwrap_or(-1),
        None => -1,
    };
    Some(PortingFileMeta {
        config_version,
        app_version: opt_string(object.get("appVersion"), ""),
        app_platform: opt_string(object.get("appPlatform"), ""),
        generated_at: opt_long(object.get("generatedAt"), 0),
    })
}

fn opt_string(value: Option<&Value>, default: &str) -> String {
    match value {
        Some(Value::String(s)) => s.clone(),
        Some(Value::Number(n)) => n.to_string(),
        Some(Value::Bool(b)) => b.to_string(),
        _ => default.to_string(),
    }
}

fn opt_int(value: &Value) -> Option<i32> {
    match value {
        Value::Number(n) => n
            .as_i64()
            .map(|v| v as i32)
            .or_else(|| n.as_f64().map(|f| f as i32)),
        Value::String(s) => s.trim().parse::<i32>().ok(),
        _ => None,
    }
}

fn opt_long(value: Option<&Value>, default: i64) -> i64 {
    match value {
        Some(Value::Number(n)) => n
            .as_i64()
            .or_else(|| n.as_f64().map(|f| f as i64))
            .unwrap_or(default),
        Some(Value::String(s)) => s.trim().parse::<i64>().unwrap_or(default),
        _ => default,
    }
}

fn parse_slot(slot: &Map<String, Value>) -> RawValue {
    let tag = opt_string(slot.get("t"), "");
    let Some(ty) = PrefType::from_tag(&tag) else {
        return RawValue::Malformed(format!("unknown type '{tag}'"));
    };
    let Some(raw) = slot.get("v") else {
        return RawValue::Malformed("missing value".to_string());
    };
    match ty {
        PrefType::Int => match raw {
            Value::Number(n) => {
                // org.json narrows integral literals to Int when they fit.
                match n.as_i64() {
                    Some(v) if v >= i32::MIN as i64 && v <= i32::MAX as i64 => {
                        RawValue::Known(ty, Value::from(v as i32))
                    }
                    _ => RawValue::Malformed("not an integer".to_string()),
                }
            }
            _ => RawValue::Malformed("not an integer".to_string()),
        },
        PrefType::Long => match raw {
            Value::Number(n) => match n.as_i64() {
                Some(v) if v > i32::MAX as i64 || v < i32::MIN as i64 => {
                    RawValue::Known(ty, Value::from(v))
                }
                _ => RawValue::Malformed("not a long".to_string()),
            },
            _ => RawValue::Malformed("not a long".to_string()),
        },
        PrefType::Float => match raw {
            Value::Number(n) => match n.as_f64() {
                Some(f) => RawValue::Known(ty, json!(f as f32)),
                None => RawValue::Malformed("not a float".to_string()),
            },
            _ => RawValue::Malformed("not a float".to_string()),
        },
        PrefType::Boolean => match raw {
            Value::Bool(b) => RawValue::Known(ty, Value::Bool(*b)),
            _ => RawValue::Malformed("not a boolean".to_string()),
        },
        PrefType::String => match raw {
            Value::String(s) => RawValue::Known(ty, Value::String(s.clone())),
            _ => RawValue::Malformed("not a string".to_string()),
        },
        PrefType::StringSet => match raw {
            Value::Array(items) => {
                let mut set = Vec::with_capacity(items.len());
                for item in items {
                    match item {
                        Value::String(s) => set.push(Value::String(s.clone())),
                        _ => return RawValue::Malformed("array contains a non-string".to_string()),
                    }
                }
                RawValue::Known(ty, Value::Array(set))
            }
            _ => RawValue::Malformed("not an array".to_string()),
        },
    }
}

/// Iterates `(entry_id, key, raw_value)` in file order. Returns `false` when
/// the document is not valid JSON or has no `entries` object.
pub fn iterate_entries(text: &str, mut action: impl FnMut(&str, &str, RawValue)) -> bool {
    let Ok(Value::Object(root)) = serde_json::from_str::<Value>(text) else {
        return false;
    };
    let Some(Value::Object(entries)) = root.get("entries") else {
        return false;
    };
    for (entry_id, entry_value) in entries {
        let Value::Object(entry_keys) = entry_value else {
            continue;
        };
        for (key, slot_value) in entry_keys {
            let Value::Object(slot) = slot_value else {
                continue;
            };
            action(entry_id, key, parse_slot(slot));
        }
    }
    true
}

/// Serializes a document, preserving entry/key insertion order.
pub fn write_file(
    meta: &PortingFileMeta,
    entry_values: &[(String, Vec<(String, PrefType, Value)>)],
) -> String {
    let mut root = Map::new();
    root.insert(
        "format".to_string(),
        Value::String(SETTINGS_PORTING_FORMAT_ID.to_string()),
    );
    root.insert(
        "configVersion".to_string(),
        Value::from(meta.config_version),
    );
    root.insert(
        "appVersion".to_string(),
        Value::String(meta.app_version.clone()),
    );
    root.insert(
        "appPlatform".to_string(),
        Value::String(meta.app_platform.clone()),
    );
    root.insert("generatedAt".to_string(), Value::from(meta.generated_at));
    let mut entries = Map::new();
    for (entry_id, keys) in entry_values {
        if keys.is_empty() {
            continue;
        }
        let mut entry = Map::new();
        for (key, ty, value) in keys {
            let mut slot = Map::new();
            slot.insert("t".to_string(), Value::String(ty.tag().to_string()));
            slot.insert("v".to_string(), value.clone());
            entry.insert(key.clone(), Value::Object(slot));
        }
        entries.insert(entry_id.clone(), Value::Object(entry));
    }
    root.insert("entries".to_string(), Value::Object(entries));
    serde_json::to_string_pretty(&Value::Object(root)).unwrap_or_else(|_| "{}".to_string())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn meta_and_entries_roundtrip() {
        let meta = PortingFileMeta {
            config_version: 1,
            app_version: "1.0".to_string(),
            app_platform: "desktop".to_string(),
            generated_at: 42,
        };
        let entries = vec![(
            "ui.theme".to_string(),
            vec![
                ("theme_mode".to_string(), PrefType::String, json!("dark")),
                ("theme_use_monet".to_string(), PrefType::Boolean, json!(true)),
                (
                    "visualization_enabled_modes".to_string(),
                    PrefType::StringSet,
                    json!(["bars", "osc"]),
                ),
            ],
        )];
        let text = write_file(&meta, &entries);
        assert_eq!(read_meta(&text), Some(meta));
        let mut seen = Vec::new();
        assert!(iterate_entries(&text, |entry, key, raw| {
            seen.push((entry.to_string(), key.to_string(), raw));
        }));
        assert_eq!(seen.len(), 3);
        assert!(seen.contains(&(
            "ui.theme".to_string(),
            "theme_mode".to_string(),
            RawValue::Known(PrefType::String, json!("dark"))
        )));
    }

    #[test]
    fn malformed_slots_are_reported() {
        let text = r#"{
          "format": "siliconplayer.settings",
          "entries": {
            "misc": {
              "ghost": {"t": "z", "v": 1},
              "no_value": {"t": "b"},
              "bad_int": {"t": "i", "v": "1"},
              "bad_set": {"t": "ss", "v": ["a", 2]}
            }
          }
        }"#;
        assert_eq!(read_meta(text).unwrap().config_version, -1);
        let mut reasons = Vec::new();
        assert!(iterate_entries(text, |_, key, raw| {
            if let RawValue::Malformed(reason) = raw {
                reasons.push((key.to_string(), reason));
            }
        }));
        assert_eq!(reasons.len(), 4);
        assert!(reasons.contains(&("ghost".to_string(), "unknown type 'z'".to_string())));
    }

    #[test]
    fn malformed_reason_messages_match_legacy() {
        let text = r#"{"entries":{"misc":{
            "a":{"t":"z","v":1},
            "b":{"t":"b"},
            "c":{"t":"i","v":"1"},
            "d":{"t":"l","v":1},
            "e":{"t":"ss","v":["x",2]}
        }}}"#;
        let mut reasons = std::collections::HashMap::new();
        iterate_entries(text, |_, key, raw| {
            if let RawValue::Malformed(reason) = raw {
                reasons.insert(key.to_string(), reason);
            }
        });
        assert_eq!(reasons["a"], "unknown type 'z'");
        assert_eq!(reasons["b"], "missing value");
        assert_eq!(reasons["c"], "not an integer");
        assert_eq!(reasons["d"], "not a long");
        assert_eq!(reasons["e"], "array contains a non-string");
    }

    #[test]
    fn invalid_documents_do_not_parse() {
        assert!(read_meta("{ not json").is_none());
        assert_eq!(read_meta(r#"{"format":"other"}"#), None);
        assert!(!iterate_entries("[]", |_, _, _| {}));
        assert!(!iterate_entries(r#"{"format":"x"}"#, |_, _, _| {}));
    }
}
