pub mod atomic;
pub mod preferences;

use serde_json::{Map, Value};
use std::collections::BTreeSet;
use std::io;
use std::path::{Path, PathBuf};

use atomic::{backup_path, delete_file_and_siblings, read_backup_bytes, write_atomic};

pub const SETTINGS_FILE_NAME: &str = "settings.json";

#[derive(Debug, Clone, PartialEq)]
pub enum SettingValue {
    String(String),
    Bool(bool),
    Int(i64),
    Float(f64),
    StringSet(BTreeSet<String>),
    Null,
}

impl SettingValue {
    fn from_json(value: &Value) -> Option<Self> {
        match value {
            Value::String(s) => Some(SettingValue::String(s.clone())),
            Value::Bool(b) => Some(SettingValue::Bool(*b)),
            Value::Number(n) => {
                if n.is_i64() || n.is_u64() {
                    Some(SettingValue::Int(n.as_i64().unwrap_or(i64::MAX)))
                } else {
                    n.as_f64().map(SettingValue::Float)
                }
            }
            Value::Array(items) => {
                let mut set = BTreeSet::new();
                for item in items {
                    let s = item.as_str()?;
                    set.insert(s.to_string());
                }
                Some(SettingValue::StringSet(set))
            }
            Value::Null => Some(SettingValue::Null),
            Value::Object(_) => None,
        }
    }

    fn to_json(&self) -> Value {
        match self {
            SettingValue::String(s) => Value::String(s.clone()),
            SettingValue::Bool(b) => Value::Bool(*b),
            SettingValue::Int(i) => Value::Number((*i).into()),
            SettingValue::Float(f) => serde_json::Number::from_f64(*f)
                .map(Value::Number)
                .unwrap_or(Value::Null),
            SettingValue::StringSet(set) => {
                Value::Array(set.iter().cloned().map(Value::String).collect())
            }
            SettingValue::Null => Value::Null,
        }
    }
}

/// Per-key settings map backed by a JSON object file with atomic `.tmp`/`.bak`
/// writes. Key names match the legacy `AppPreferenceKeys`.
#[derive(Debug, Clone, Default)]
pub struct SettingsStore {
    values: Map<String, Value>,
}

impl SettingsStore {
    pub fn new() -> Self {
        Self::default()
    }

    pub fn load(config_dir: &Path) -> io::Result<Self> {
        let path = config_dir.join(SETTINGS_FILE_NAME);
        for candidate in [path.clone(), backup_path(&path)] {
            let bytes = match std::fs::read(&candidate) {
                Ok(bytes) if !bytes.is_empty() => bytes,
                _ => continue,
            };
            if let Some(values) = parse_settings(&bytes) {
                return Ok(Self { values });
            }
        }
        Ok(Self::new())
    }

    pub fn save(&self, config_dir: &Path) -> io::Result<()> {
        let path = config_dir.join(SETTINGS_FILE_NAME);
        let text = serde_json::to_string_pretty(&Value::Object(self.values.clone()))
            .map_err(|err| io::Error::new(io::ErrorKind::InvalidData, err))?;
        write_atomic(&path, text.as_bytes())?;
        atomic::restrict_to_owner(&path)
    }

    pub fn contains(&self, key: &str) -> bool {
        self.values.contains_key(key)
    }

    pub fn all_keys(&self) -> Vec<String> {
        let mut keys: Vec<String> = self.values.keys().cloned().collect();
        keys.sort();
        keys
    }

    pub fn value(&self, key: &str) -> Option<SettingValue> {
        self.values.get(key).and_then(SettingValue::from_json)
    }

    pub fn get_string(&self, key: &str, default: Option<&str>) -> Option<String> {
        match self.values.get(key) {
            Some(Value::String(s)) => Some(s.clone()),
            _ => default.map(str::to_string),
        }
    }

    pub fn get_bool(&self, key: &str, default: bool) -> bool {
        match self.values.get(key) {
            Some(Value::Bool(b)) => *b,
            _ => default,
        }
    }

    pub fn get_int(&self, key: &str, default: i64) -> i64 {
        match self.values.get(key) {
            Some(Value::Number(n)) => n
                .as_i64()
                .or_else(|| n.as_f64().map(|f| f as i64))
                .unwrap_or(default),
            Some(Value::String(s)) => s.trim().parse().unwrap_or(default),
            _ => default,
        }
    }

    pub fn get_float(&self, key: &str, default: f64) -> f64 {
        match self.values.get(key) {
            Some(Value::Number(n)) => n.as_f64().unwrap_or(default),
            Some(Value::String(s)) => s.trim().parse().unwrap_or(default),
            _ => default,
        }
    }

    pub fn get_string_set(&self, key: &str, default: Option<BTreeSet<String>>) -> Option<BTreeSet<String>> {
        match self.values.get(key) {
            Some(Value::Array(items)) => {
                let mut set = BTreeSet::new();
                for item in items {
                    if let Some(s) = item.as_str() {
                        set.insert(s.to_string());
                    }
                }
                Some(set)
            }
            _ => default,
        }
    }

    pub fn put_json(&mut self, key: &str, value: Value) {
        if value.is_null() {
            self.values.remove(key);
        } else {
            self.values.insert(key.to_string(), value);
        }
    }

    pub fn json_value(&self, key: &str) -> Option<Value> {
        self.values.get(key).cloned()
    }

    pub fn put(&mut self, key: &str, value: SettingValue) {
        match value {
            SettingValue::Null => {
                self.values.remove(key);
            }
            other => {
                self.values.insert(key.to_string(), other.to_json());
            }
        }
    }

    pub fn put_string(&mut self, key: &str, value: Option<&str>) {
        match value {
            Some(v) => self.put(key, SettingValue::String(v.to_string())),
            None => self.remove(key),
        }
    }

    pub fn put_bool(&mut self, key: &str, value: bool) {
        self.put(key, SettingValue::Bool(value));
    }

    pub fn put_int(&mut self, key: &str, value: i64) {
        self.put(key, SettingValue::Int(value));
    }

    pub fn put_float(&mut self, key: &str, value: f64) {
        self.put(key, SettingValue::Float(value));
    }

    pub fn put_string_set(&mut self, key: &str, values: Option<BTreeSet<String>>) {
        match values {
            Some(set) => self.put(key, SettingValue::StringSet(set)),
            None => self.remove(key),
        }
    }

    pub fn remove(&mut self, key: &str) {
        self.values.remove(key);
    }

    pub fn clear(&mut self) {
        self.values.clear();
    }
}

fn parse_settings(bytes: &[u8]) -> Option<Map<String, Value>> {
    let parsed: Value = serde_json::from_slice(bytes).ok()?;
    parsed.as_object().cloned()
}

/// Writes a domain JSON text file atomically under `config_dir`.
pub fn write_domain_text(config_dir: &Path, file_name: &str, text: &str) -> io::Result<()> {
    let path = config_dir.join(file_name);
    write_atomic(&path, text.as_bytes())
}

pub fn read_domain_text(config_dir: &Path, file_name: &str) -> io::Result<Option<String>> {
    let path = config_dir.join(file_name);
    let primary = std::fs::read(&path).ok().filter(|bytes| !bytes.is_empty());
    if let Some(bytes) = primary {
        let text = String::from_utf8_lossy(&bytes).into_owned();
        if serde_json::from_str::<Value>(&text).is_ok() {
            return Ok(Some(text));
        }
    }
    Ok(read_backup_bytes(&path)?.map(|bytes| String::from_utf8_lossy(&bytes).into_owned()))
}

pub fn delete_domain_file(config_dir: &Path, file_name: &str) -> io::Result<()> {
    delete_file_and_siblings(&config_dir.join(file_name))
}

pub fn domain_file_for_key(config_dir: &Path, key: &str) -> PathBuf {
    let name = match key {
        "recent_folders" => "recent-folders.json",
        "recent_played_files" => "recent-files.json",
        "pinned_home_entries" => "pinned.json",
        other => return config_dir.join(format!("{other}.json")),
    };
    config_dir.join(name)
}

pub fn write_domain_key_text(config_dir: &Path, key: &str, text: &str) -> io::Result<()> {
    let path = domain_file_for_key(config_dir, key);
    write_atomic(&path, text.as_bytes())
}

pub fn read_domain_key_text(config_dir: &Path, key: &str) -> io::Result<Option<String>> {
    let path = domain_file_for_key(config_dir, key);
    let name = path
        .file_name()
        .and_then(|n| n.to_str())
        .unwrap_or_default()
        .to_string();
    read_domain_text(config_dir, &name)
}

