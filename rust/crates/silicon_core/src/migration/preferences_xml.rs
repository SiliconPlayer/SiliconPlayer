use quick_xml::events::{BytesStart, Event};
use quick_xml::Reader;
use serde_json::{Map, Value};
use std::fs;
use std::io;
use std::path::Path;

#[derive(Debug, Clone)]
struct Attrs(Vec<(String, String)>);

impl Attrs {
    fn get(&self, key: &str) -> Option<&str> {
        self.0
            .iter()
            .find(|(k, _)| k == key)
            .map(|(_, v)| v.as_str())
    }
}

fn read_attrs(e: &BytesStart<'_>) -> io::Result<Attrs> {
    let mut out = Vec::new();
    for attr in e.attributes() {
        let attr = attr.map_err(invalid)?;
        let key = String::from_utf8_lossy(attr.key.as_ref()).into_owned();
        let value = attr.unescape_value().map_err(invalid)?.into_owned();
        out.push((key, value));
    }
    Ok(Attrs(out))
}

fn local_name(raw: &[u8]) -> String {
    let text = String::from_utf8_lossy(raw);
    text.rsplit(':').next().unwrap_or(&text).to_string()
}

fn invalid(err: impl std::fmt::Display) -> io::Error {
    io::Error::new(io::ErrorKind::InvalidData, err.to_string())
}

/// Parses an Android SharedPreferences XML file into a JSON object map.
///
/// Handles `<string>` text and `value` forms, `<int>`, `<long>`, `<float>`,
/// `<boolean>`, and `<set>` of `<string>` children.
pub fn parse_android_prefs(path: &Path) -> io::Result<Map<String, Value>> {
    let bytes = fs::read(path)?;
    parse_android_prefs_bytes(&bytes)
}

pub fn parse_android_prefs_bytes(bytes: &[u8]) -> io::Result<Map<String, Value>> {
    let text = String::from_utf8_lossy(bytes);
    let mut reader = Reader::from_str(&text);
    reader.config_mut().trim_text(false);

    let mut map = Map::new();
    let mut set_key: Option<String> = None;
    let mut set_items: Vec<Value> = Vec::new();
    let mut scalar: Option<Scalar> = None;
    let mut buf = Vec::new();

    loop {
        match reader.read_event_into(&mut buf).map_err(invalid)? {
            Event::Eof => break,
            Event::Start(e) => {
                let name = local_name(e.name().as_ref());
                let attrs = read_attrs(&e)?;
                if name == "set" {
                    if let Some(key) = attrs.get("name") {
                        set_key = Some(key.to_string());
                        set_items.clear();
                    }
                } else if matches!(name.as_str(), "string" | "int" | "long" | "float" | "boolean") {
                    if set_key.is_some() && name == "string" && attrs.get("name").is_none() {
                        scalar = Some(Scalar {
                            tag: name,
                            key: String::new(),
                            value_attr: String::new(),
                            text: String::new(),
                            in_set: true,
                        });
                    } else {
                        let key = attrs.get("name").unwrap_or_default().to_string();
                        let value_attr = attrs.get("value").unwrap_or_default().to_string();
                        scalar = Some(Scalar {
                            tag: name,
                            key,
                            value_attr,
                            text: String::new(),
                            in_set: false,
                        });
                    }
                }
            }
            Event::Empty(e) => {
                let name = local_name(e.name().as_ref());
                let attrs = read_attrs(&e)?;
                if matches!(name.as_str(), "string" | "int" | "long" | "float" | "boolean") {
                    if set_key.is_some() && name == "string" && attrs.get("name").is_none() {
                        let value = attrs.get("value").unwrap_or_default();
                        set_items.push(Value::String(value.to_string()));
                        continue;
                    }
                    let key = attrs.get("name").unwrap_or_default();
                    if key.is_empty() {
                        continue;
                    }
                    let value = attrs.get("value").unwrap_or_default();
                    map.insert(key.to_string(), typed_value(&name, value));
                }
            }
            Event::Text(t) => {
                if let Some(active) = scalar.as_mut() {
                    let decoded = t.unescape().map_err(invalid)?.into_owned();
                    active.text.push_str(&decoded);
                }
            }
            Event::CData(t) => {
                if let Some(active) = scalar.as_mut() {
                    active.text.push_str(&String::from_utf8_lossy(t.as_ref()));
                }
            }
            Event::End(e) => {
                let name = local_name(e.name().as_ref());
                if name == "set" {
                    if let Some(key) = set_key.take() {
                        map.insert(key, Value::Array(std::mem::take(&mut set_items)));
                    }
                    continue;
                }
                if let Some(active) = scalar.take() {
                    if active.tag != name {
                        scalar = Some(active);
                        continue;
                    }
                    if active.in_set {
                        set_items.push(Value::String(active.text));
                    } else if !active.key.is_empty() {
                        let raw = if active.text.is_empty() {
                            active.value_attr
                        } else {
                            active.text
                        };
                        map.insert(active.key, typed_value(&active.tag, &raw));
                    }
                }
            }
            _ => {}
        }
        buf.clear();
    }
    Ok(map)
}

struct Scalar {
    tag: String,
    key: String,
    value_attr: String,
    text: String,
    in_set: bool,
}

fn typed_value(tag: &str, raw: &str) -> Value {
    match tag {
        "boolean" => Value::Bool(matches!(raw.trim(), "true" | "1")),
        "int" | "long" => raw
            .trim()
            .parse::<i64>()
            .map(|v| Value::Number(v.into()))
            .unwrap_or_else(|_| Value::String(raw.to_string())),
        "float" => raw
            .trim()
            .parse::<f64>()
            .ok()
            .and_then(serde_json::Number::from_f64)
            .map(Value::Number)
            .unwrap_or_else(|| Value::String(raw.to_string())),
        _ => Value::String(raw.to_string()),
    }
}

/// Parses a `java.util.prefs` XML export and returns entries for the node at
/// `node_path` (e.g. "com/flopster101/siliconplayer/silicon_player_settings").
pub fn parse_desktop_prefs(path: &Path, node_path: &str) -> io::Result<Option<Map<String, Value>>> {
    let bytes = fs::read(path)?;
    parse_desktop_prefs_bytes(&bytes, node_path)
}

pub fn parse_desktop_prefs_bytes(
    bytes: &[u8],
    node_path: &str,
) -> io::Result<Option<Map<String, Value>>> {
    let text = String::from_utf8_lossy(bytes);
    let mut reader = Reader::from_str(&text);
    let mut stack: Vec<String> = Vec::new();
    let mut map = Map::new();
    let mut found = false;
    let mut buf = Vec::new();

    loop {
        match reader.read_event_into(&mut buf).map_err(invalid)? {
            Event::Eof => break,
            Event::Start(e) => {
                let name = local_name(e.name().as_ref());
                if name == "node" {
                    let attrs = read_attrs(&e)?;
                    if let Some(n) = attrs.get("name") {
                        stack.push(n.to_string());
                    }
                }
                if name == "entry" {
                    // reader should deliver empty entries, handled below.
                }
            }
            Event::Empty(e) => {
                let name = local_name(e.name().as_ref());
                if name == "entry" {
                    let current = stack.join("/");
                    let wanted = node_path.trim_matches('/');
                    let current = current.trim_matches('/');
                    if current == wanted || current.ends_with(&format!("/{wanted}")) || current == format!("root/{wanted}") {
                        let attrs = read_attrs(&e)?;
                        if let (Some(k), Some(v)) = (attrs.get("key"), attrs.get("value")) {
                            found = true;
                            map.insert(k.to_string(), Value::String(v.to_string()));
                        }
                    }
                } else if name == "node" {
                    // Self-closing node: nothing to push.
                }
            }
            Event::End(e) => {
                let name = local_name(e.name().as_ref());
                if name == "node" {
                    stack.pop();
                }
            }
            _ => {}
        }
        buf.clear();
    }
    Ok(if found { Some(map) } else { None })
}
