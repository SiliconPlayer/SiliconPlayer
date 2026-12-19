//! Catalog-driven settings export/import engine.
//!
//! The platform hands over a flattened catalog plus its current preference
//! values as JSON; everything else (defaults comparison, skip rules, reset
//! semantics) is decided here so both platforms behave identically.

use super::document::{
    iterate_entries, write_file, PortingFileMeta, PrefType, RawValue,
    SETTINGS_PORTING_CONFIG_VERSION,
};
use super::keys::dynamic_key;
use serde_json::{json, Map, Value};

pub struct PortingEnv {
    pub config_version: i32,
    pub app_version: String,
    pub app_platform: String,
    pub generated_at: i64,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct PortingSelection {
    pub entry_ids: Vec<String>,
}

impl PortingSelection {
    pub fn new(ids: impl IntoIterator<Item = String>) -> Self {
        Self {
            entry_ids: ids.into_iter().collect(),
        }
    }

    fn contains(&self, entry_id: &str) -> bool {
        self.entry_ids.iter().any(|id| id == entry_id)
    }
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct SkippedItem {
    pub section_label: String,
    pub entry_label: String,
    pub section_id: String,
    pub entry_id: String,
    pub key: String,
    pub reason: String,
}

impl SkippedItem {
    pub fn to_json(&self) -> Value {
        json!({
            "sectionLabel": self.section_label,
            "entryLabel": self.entry_label,
            "sectionId": self.section_id,
            "entryId": self.entry_id,
            "key": self.key,
            "reason": self.reason,
        })
    }
}

struct KeySpec {
    key: String,
    ty: PrefType,
    default: Value,
}

struct EntrySpec {
    id: String,
    label: String,
    section_id: String,
    section_label: String,
    keys: Vec<KeySpec>,
    dynamic: bool,
}

struct Catalog {
    entries: Vec<EntrySpec>,
}

fn parse_pref_type(tag: &str) -> PrefType {
    PrefType::from_tag(tag).unwrap_or(PrefType::String)
}

fn parse_catalog(json_text: &str) -> Catalog {
    let Ok(Value::Object(root)) = serde_json::from_str::<Value>(json_text) else {
        return Catalog {
            entries: Vec::new(),
        };
    };
    let mut section_labels = Map::new();
    if let Some(Value::Array(sections)) = root.get("sections") {
        for section in sections {
            let Value::Object(section) = section else {
                continue;
            };
            let id = section.get("id").and_then(Value::as_str).unwrap_or_default();
            let label = section
                .get("label")
                .and_then(Value::as_str)
                .unwrap_or_default();
            section_labels.insert(id.to_string(), Value::String(label.to_string()));
        }
    }
    let mut entries = Vec::new();
    let Some(Value::Array(entry_list)) = root.get("entries") else {
        return Catalog { entries };
    };
    for entry in entry_list {
        let Value::Object(entry) = entry else {
            continue;
        };
        let id = entry.get("id").and_then(Value::as_str).unwrap_or_default();
        if id.is_empty() {
            continue;
        }
        let section_id = entry
            .get("sectionId")
            .and_then(Value::as_str)
            .unwrap_or_default()
            .to_string();
        let section_label = section_labels
            .get(&section_id)
            .and_then(Value::as_str)
            .unwrap_or_default()
            .to_string();
        let mut keys = Vec::new();
        if let Some(Value::Array(key_list)) = entry.get("keys") {
            for key in key_list {
                let Value::Object(key) = key else {
                    continue;
                };
                let Some(name) = key.get("key").and_then(Value::as_str) else {
                    continue;
                };
                if name.is_empty() {
                    continue;
                }
                let ty = parse_pref_type(key.get("t").and_then(Value::as_str).unwrap_or("s"));
                keys.push(KeySpec {
                    key: name.to_string(),
                    ty,
                    default: key.get("default").cloned().unwrap_or(Value::Null),
                });
            }
        }
        entries.push(EntrySpec {
            id: id.to_string(),
            label: entry
                .get("label")
                .and_then(Value::as_str)
                .unwrap_or(id)
                .to_string(),
            section_id,
            section_label,
            keys,
            dynamic: entry
                .get("dynamic")
                .and_then(Value::as_bool)
                .unwrap_or(false),
        });
    }
    Catalog { entries }
}

fn parse_values(json_text: &str) -> Map<String, Value> {
    match serde_json::from_str::<Value>(json_text) {
        Ok(Value::Object(map)) => map,
        _ => Map::new(),
    }
}

fn is_integral(value: &Value) -> bool {
    match value {
        Value::Number(n) => n.is_i64() || n.is_u64(),
        _ => false,
    }
}

/// Mirrors the legacy typed getters: a value stored under another type is
/// unreadable and the key is skipped instead of failing the whole export.
fn read_typed(values: &Map<String, Value>, ty: PrefType, key: &str) -> Option<Value> {
    let value = values.get(key)?;
    let ok = match ty {
        PrefType::Boolean => value.is_boolean(),
        PrefType::String => value.is_string(),
        PrefType::StringSet => match value {
            Value::Array(items) => items.iter().all(Value::is_string),
            _ => false,
        },
        PrefType::Int | PrefType::Long => is_integral(value),
        PrefType::Float => value.is_number(),
    };
    if ok {
        Some(value.clone())
    } else {
        None
    }
}

fn values_equal(a: &Value, b: &Value) -> bool {
    match (a, b) {
        (Value::Number(x), Value::Number(y)) => {
            let xf = x.as_f64();
            let yf = y.as_f64();
            let xi = x.as_i64();
            let yi = y.as_i64();
            match (xi, yi) {
                (Some(xi), Some(yi)) => xi == yi,
                _ => match (xf, yf) {
                    (Some(xf), Some(yf)) => xf == yf,
                    _ => false,
                },
            }
        }
        (Value::Array(x), Value::Array(y)) => {
            let to_set = |items: &[Value]| -> Option<std::collections::BTreeSet<String>> {
                items
                    .iter()
                    .map(|item| item.as_str().map(str::to_string))
                    .collect()
            };
            match (to_set(x), to_set(y)) {
                (Some(xs), Some(ys)) => xs == ys,
                _ => x == y,
            }
        }
        _ => a == b,
    }
}



impl Catalog {
    fn entry(&self, entry_id: &str) -> Option<&EntrySpec> {
        self.entries.iter().find(|entry| entry.id == entry_id)
    }

    fn has_known_key(&self, entry: &EntrySpec, key: &str) -> bool {
        if entry.keys.iter().any(|spec| spec.key == key) {
            return true;
        }
        entry.dynamic && dynamic_key(key).is_some()
    }
}

/// Builds a `.spxs` document from the selected entries, omitting values that
/// still equal their default.
pub fn build_export(
    env: &PortingEnv,
    catalog_json: &str,
    values_json: &str,
    selection: &PortingSelection,
) -> (String, usize) {
    let catalog = parse_catalog(catalog_json);
    let values = parse_values(values_json);
    let meta = PortingFileMeta {
        config_version: if env.config_version > 0 {
            env.config_version
        } else {
            SETTINGS_PORTING_CONFIG_VERSION
        },
        app_version: env.app_version.clone(),
        app_platform: env.app_platform.clone(),
        generated_at: env.generated_at,
    };
    let mut payload: Vec<(String, Vec<(String, PrefType, Value)>)> = Vec::new();
    let mut key_count = 0usize;
    for entry in &catalog.entries {
        if !selection.contains(&entry.id) {
            continue;
        }
        let mut keys = Vec::new();
        for spec in &entry.keys {
            let Some(current) = read_typed(&values, spec.ty, &spec.key) else {
                continue;
            };
            if values_equal(&current, &spec.default) {
                continue;
            }
            keys.push((spec.key.clone(), spec.ty, current));
            key_count += 1;
        }
        payload.push((entry.id.clone(), keys));
    }
    (write_file(&meta, &payload), key_count)
}

/// Import preview: what would be applied and what would fall back to
/// defaults for the selected entries.
pub fn prepare_import(catalog_json: &str, text: &str) -> Value {
    let catalog = parse_catalog(catalog_json);
    let Some(meta) = super::document::read_meta(text) else {
        return json!({ "unreadable": true, "meta": meta_json(&PortingFileMeta::unreadable()) });
    };
    let mut skipped = Vec::new();
    let mut applied: Vec<(String, Vec<(String, PrefType)>)> = Vec::new();
    let mut seen: Vec<(String, String)> = Vec::new();

    iterate_entries(text, |entry_id, key, raw| {
        let Some(entry) = catalog.entry(entry_id) else {
            skipped.push(
                SkippedItem {
                    section_label: "(unknown)".to_string(),
                    entry_label: entry_id.to_string(),
                    section_id: String::new(),
                    entry_id: entry_id.to_string(),
                    key: key.to_string(),
                    reason: "This version has no such entry".to_string(),
                }
                .to_json(),
            );
            return;
        };
        if !catalog.has_known_key(entry, key) {
            skipped.push(
                SkippedItem {
                    section_label: entry.section_label.clone(),
                    entry_label: entry.label.clone(),
                    section_id: entry.section_id.clone(),
                    entry_id: entry_id.to_string(),
                    key: key.to_string(),
                    reason: "This version has no such key".to_string(),
                }
                .to_json(),
            );
            return;
        }
        match raw {
            RawValue::Malformed(reason) => {
                skipped.push(
                    SkippedItem {
                        section_label: entry.section_label.clone(),
                        entry_label: entry.label.clone(),
                        section_id: entry.section_id.clone(),
                        entry_id: entry_id.to_string(),
                        key: key.to_string(),
                        reason: format!("Unsupported value: {reason}"),
                    }
                    .to_json(),
                );
            }
            RawValue::Known(ty, _) => {
                if !seen.contains(&(entry_id.to_string(), key.to_string())) {
                    seen.push((entry_id.to_string(), key.to_string()));
                }
                match applied.iter_mut().find(|(id, _)| id == entry_id) {
                    Some((_, keys)) => {
                        if !keys.iter().any(|(k, _)| k == key) {
                            keys.push((key.to_string(), ty));
                        }
                    }
                    None => applied.push((entry_id.to_string(), vec![(key.to_string(), ty)])),
                }
            }
        }
    });

    let mut sections = Vec::new();
    for (entry_id, keys) in &applied {
        let Some(entry) = catalog.entry(entry_id) else {
            continue;
        };
        let reset_to_default: Vec<Value> = entry
            .keys
            .iter()
            .filter(|spec| !keys.iter().any(|(k, _)| *k == spec.key))
            .map(|spec| json!([spec.key, spec.ty.tag()]))
            .collect();
        sections.push(json!({
            "sectionId": entry.section_id,
            "sectionLabel": entry.section_label,
            "entryId": entry.id,
            "entryLabel": entry.label,
            "toApply": keys
                .iter()
                .map(|(k, t)| json!([k, t.tag()]))
                .collect::<Vec<_>>(),
            "resetToDefault": reset_to_default,
        }));
    }
    json!({
        "unreadable": false,
        "meta": meta_json(&meta),
        "sections": sections,
        "skipped": skipped,
    })
}

/// Applies a document: returns the `writes`/`removes`/`skipped` plan so the
/// platform performs the actual store mutation.
pub fn apply_import(catalog_json: &str, text: &str, selection: &PortingSelection) -> Value {
    let catalog = parse_catalog(catalog_json);
    let mut skipped = Vec::new();
    let mut writes: Vec<Value> = Vec::new();
    let mut written: Vec<(String, String)> = Vec::new();

    iterate_entries(text, |entry_id, key, raw| {
        if !selection.contains(entry_id) {
            return;
        }
        let Some(entry) = catalog.entry(entry_id) else {
            return;
        };
        if !catalog.has_known_key(entry, key) {
            if let RawValue::Known(..) = raw {
                skipped.push(
                    SkippedItem {
                        section_label: entry.section_label.clone(),
                        entry_label: entry.label.clone(),
                        section_id: entry.section_id.clone(),
                        entry_id: entry_id.to_string(),
                        key: key.to_string(),
                        reason: "This version has no such key".to_string(),
                    }
                    .to_json(),
                );
            }
            return;
        }
        match raw {
            RawValue::Known(ty, value) => {
                writes.push(json!({
                    "entryId": entry_id,
                    "key": key,
                    "t": ty.tag(),
                    "value": value,
                }));
                written.push((entry_id.to_string(), key.to_string()));
            }
            RawValue::Malformed(reason) => {
                skipped.push(
                    SkippedItem {
                        section_label: entry.section_label.clone(),
                        entry_label: entry.label.clone(),
                        section_id: entry.section_id.clone(),
                        entry_id: entry_id.to_string(),
                        key: key.to_string(),
                        reason: format!("Unsupported value: {reason}"),
                    }
                    .to_json(),
                );
            }
        }
    });

    // Selected entries with no value in the file fall back to defaults.
    let mut removes: Vec<Value> = Vec::new();
    for entry in &catalog.entries {
        if !selection.contains(&entry.id) {
            continue;
        }
        for spec in &entry.keys {
            let is_written = written
                .iter()
                .any(|(id, k)| *id == entry.id && *k == spec.key);
            if !is_written {
                removes.push(json!(spec.key));
            }
        }
    }

    json!({
        "writes": writes,
        "removes": removes,
        "skipped": skipped,
    })
}

fn meta_json(meta: &PortingFileMeta) -> Value {
    json!({
        "configVersion": meta.config_version,
        "appVersion": meta.app_version,
        "appPlatform": meta.app_platform,
        "generatedAt": meta.generated_at,
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    fn catalog() -> String {
        json!({
            "sections": [
                {"id": "ui", "label": "UI"},
                {"id": "cores", "label": "Audio cores"},
            ],
            "entries": [
                {
                    "id": "ui.theme",
                    "label": "UI theme",
                    "sectionId": "ui",
                    "keys": [
                        {"key": "theme_mode", "t": "s", "default": "auto"},
                        {"key": "theme_use_monet", "t": "b", "default": false},
                    ],
                },
                {
                    "id": "cores.enabled",
                    "label": "Enabled state",
                    "sectionId": "cores",
                    "keys": [
                        {"key": "decoder_ftp_enabled", "t": "b", "default": true},
                    ],
                },
                {
                    "id": "audio.effects",
                    "label": "Audio effects",
                    "sectionId": "core",
                    "dynamic": true,
                    "keys": [],
                },
            ],
        })
        .to_string()
    }

    fn env() -> PortingEnv {
        PortingEnv {
            config_version: SETTINGS_PORTING_CONFIG_VERSION,
            app_version: "1.0".to_string(),
            app_platform: "desktop".to_string(),
            generated_at: 7,
        }
    }

    #[test]
    fn export_omits_values_at_default() {
        let values = json!({
            "theme_mode": "auto",
            "theme_use_monet": true,
            "decoder_ftp_enabled": false,
        })
        .to_string();
        let selection = PortingSelection::new(["ui.theme", "cores.enabled"].map(String::from));
        let (text, count) = build_export(&env(), &catalog(), &values, &selection);
        assert_eq!(count, 2);
        assert!(text.contains("theme_use_monet"));
        assert!(text.contains("decoder_ftp_enabled"));
        assert!(!text.contains("theme_mode"));
    }

    #[test]
    fn roundtrip_applies_and_resets() {
        let values = json!({"theme_use_monet": true, "decoder_ftp_enabled": false}).to_string();
        let selection = PortingSelection::new(["ui.theme", "cores.enabled"].map(String::from));
        let (text, _) = build_export(&env(), &catalog(), &values, &selection);
        let plan = apply_import(&catalog(), &text, &selection);
        let writes = plan["writes"].as_array().unwrap();
        assert_eq!(writes.len(), 2);
        assert!(writes.iter().any(|w| w["key"] == "theme_use_monet" && w["value"] == true));
        assert!(writes.iter().any(|w| w["key"] == "decoder_ftp_enabled" && w["value"] == false));
        let removes = plan["removes"].as_array().unwrap();
        assert!(removes.iter().any(|r| r == "theme_mode"));
        assert!(!removes.iter().any(|r| r == "theme_use_monet"));
    }

    #[test]
    fn unknown_entries_and_keys_are_reported_not_written() {
        let text = r#"{
          "format": "siliconplayer.settings",
          "configVersion": 1,
          "entries": {
            "ghost.entry": {"some_key": {"t": "b", "v": true}},
            "ui.theme": {"unknown_key": {"t": "b", "v": true}}
          }
        }"#;
        let preview = prepare_import(&catalog(), text);
        assert_eq!(preview["skipped"].as_array().unwrap().len(), 2);
        let selection = PortingSelection::new(["ui.theme"].map(String::from));
        let plan = apply_import(&catalog(), text, &selection);
        assert_eq!(plan["skipped"].as_array().unwrap().len(), 1);
        assert_eq!(plan["writes"].as_array().unwrap().len(), 0);
    }

    #[test]
    fn corrupt_file_is_unreadable() {
        let preview = prepare_import(&catalog(), "{ not json");
        assert_eq!(preview["unreadable"], true);
    }

    #[test]
    fn export_skips_value_stored_with_another_type() {
        let values = json!({"theme_use_monet": 1, "theme_mode": "dark"}).to_string();
        let selection = PortingSelection::new(["ui.theme"].map(String::from));
        let (text, count) = build_export(&env(), &catalog(), &values, &selection);
        assert_eq!(count, 1);
        assert!(!text.contains("theme_use_monet"));
        assert!(text.contains("theme_mode"));
    }

    #[test]
    fn value_equality_handles_numeric_and_set_types() {
        assert!(values_equal(&json!(1), &json!(1.0)));
        assert!(!values_equal(&json!("1"), &json!(1)));
        assert!(values_equal(&json!(["a", "b"]), &json!(["b", "a"])));
        assert!(!values_equal(&json!(["a"]), &json!(["a", "b"])));
    }
}
