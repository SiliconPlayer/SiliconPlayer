//! `network.json` node list model: folder/remote-source decoding, SMB/HTTP
//! source normalization, parent pruning and display/title resolution helpers.

use crate::source::{
    build_http_display_uri, build_http_request_uri, build_http_source_id, build_smb_request_uri,
    build_smb_source_id, build_smb_source_spec, normalize_http_directory_path,
    parse_http_source_spec, parse_smb_source_spec, SmbSourceSpec,
};
use serde_json::{json, Map, Value};

#[derive(Clone, Debug, PartialEq, Eq)]
pub enum NetworkNodeType {
    Folder,
    RemoteSource,
}

#[derive(Clone, Debug, PartialEq, Eq)]
pub enum NetworkSourceKind {
    Generic,
    Smb,
}

#[derive(Clone, Debug, PartialEq, Eq)]
pub struct NetworkNode {
    pub id: i64,
    pub parent_id: Option<i64>,
    pub node_type: NetworkNodeType,
    pub title: String,
    pub source: Option<String>,
    pub source_kind: NetworkSourceKind,
    pub smb_host: Option<String>,
    pub smb_share: Option<String>,
    pub smb_path: Option<String>,
    pub smb_username: Option<String>,
    pub smb_password: Option<String>,
    pub http_root_path: Option<String>,
    pub smb_discovered_host_name: Option<String>,
    pub http_discovered_site_name: Option<String>,
    pub metadata_title: Option<String>,
    pub metadata_artist: Option<String>,
}

fn opt_string(object: &Map<String, Value>, key: &str) -> String {
    match object.get(key) {
        Some(Value::String(s)) => s.clone(),
        Some(Value::Number(n)) => n.to_string(),
        Some(Value::Bool(b)) => b.to_string(),
        _ => String::new(),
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

fn trimmed_or_none(value: String) -> Option<String> {
    let trimmed = value.trim().to_string();
    if trimmed.is_empty() {
        None
    } else {
        Some(trimmed)
    }
}

/// Decodes the node list, dropping orphaned parents. SMB/HTTP sources are
/// normalized through the shared source parsers.
pub fn decode_network_nodes(raw: Option<&str>) -> Value {
    let Some(text) = raw.map(str::trim).filter(|value| !value.is_empty()) else {
        return json!([]);
    };
    let Ok(Value::Array(array)) = serde_json::from_str::<Value>(text) else {
        return json!([]);
    };
    let mut parsed: Vec<Value> = Vec::new();
    for item in &array {
        let Some(object) = item.as_object() else {
            continue;
        };
        let id = opt_long(object, "id", -1);
        if id < 0 {
            continue;
        }
        let parent_id = opt_long(object, "parentId", -1);
        let parent_id = if parent_id >= 0 {
            Some(parent_id)
        } else {
            None
        };
        let title = opt_string(object, "title").trim().to_string();
        match opt_string(object, "type").as_str() {
            "folder" => {
                if title.is_empty() {
                    continue;
                }
                parsed.push(json!({
                    "id": id,
                    "parentId": parent_id,
                    "type": "folder",
                    "title": title,
                }));
            }
            "remote_source" => {
                let source = opt_string(object, "source").trim().to_string();
                let mut source_kind = if opt_string(object, "sourceKind").trim() == "smb" {
                    NetworkSourceKind::Smb
                } else {
                    NetworkSourceKind::Generic
                };
                if source_kind == NetworkSourceKind::Generic
                    && parse_smb_source_spec(&source).is_some()
                {
                    source_kind = NetworkSourceKind::Smb;
                }
                let metadata_title = trimmed_or_none(opt_string(object, "metadataTitle"));
                let metadata_artist = trimmed_or_none(opt_string(object, "metadataArtist"));
                let http_root_path = trimmed_or_none(opt_string(object, "httpRootPath"));
                let smb_discovered_host_name =
                    trimmed_or_none(opt_string(object, "smbDiscoveredHostName"));
                let http_discovered_site_name =
                    trimmed_or_none(opt_string(object, "httpDiscoveredSiteName"));

                let smb_spec = if source_kind == NetworkSourceKind::Smb {
                    let host = opt_string(object, "smbHost");
                    let share = opt_string(object, "smbShare");
                    let path = opt_string(object, "smbPath");
                    let username = opt_string(object, "smbUsername");
                    let password = opt_string(object, "smbPassword");
                    build_smb_source_spec(
                        &host,
                        &share,
                        Some(path.as_str()),
                        Some(username.as_str()),
                        Some(password.as_str()),
                    )
                    .or_else(|| parse_smb_source_spec(&source))
                    .map(|mut spec| {
                        if let Some(embedded) = parse_smb_source_spec(&source)
                            .filter(|embedded| embedded.host.eq_ignore_ascii_case(&spec.host) && embedded.share == spec.share)
                        {
                            let stored = super::credentials::StoredCredential {
                                username: embedded.username,
                                password: embedded.password,
                            };
                            (spec.username, spec.password) = super::credentials::merge_credentials(
                                spec.username.as_deref(), spec.password.as_deref(), Some(&stored),
                            );
                        }
                        spec
                    })
                } else {
                    None
                };
                let normalized_source = if source_kind == NetworkSourceKind::Smb {
                    smb_spec.as_ref().map(build_smb_source_id)
                } else {
                    parse_http_source_spec(&source)
                        .map(|spec| build_http_source_id(&spec))
                        .or_else(|| {
                            if source.is_empty() {
                                None
                            } else {
                                Some(source.clone())
                            }
                        })
                };
                let Some(normalized_source) = normalized_source else {
                    continue;
                };
                if normalized_source.is_empty() {
                    continue;
                }
                parsed.push(json!({
                    "id": id,
                    "parentId": parent_id,
                    "type": "remote_source",
                    "title": title,
                    "source": normalized_source,
                    "sourceKind": if source_kind == NetworkSourceKind::Smb { "smb" } else { "generic" },
                    "smbHost": smb_spec.as_ref().map(|spec| spec.host.clone()).unwrap_or_default(),
                    "smbShare": smb_spec.as_ref().map(|spec| spec.share.clone()).unwrap_or_default(),
                    "smbPath": smb_spec.as_ref().and_then(|spec| spec.path.clone()).unwrap_or_default(),
                    "smbUsername": smb_spec.as_ref().and_then(|spec| spec.username.clone()).unwrap_or_default(),
                    "smbPassword": smb_spec.as_ref().and_then(|spec| spec.password.clone()).unwrap_or_default(),
                    "httpRootPath": http_root_path.unwrap_or_default(),
                    "smbDiscoveredHostName": smb_discovered_host_name.unwrap_or_default(),
                    "httpDiscoveredSiteName": http_discovered_site_name.unwrap_or_default(),
                    "metadataTitle": metadata_title.unwrap_or_default(),
                    "metadataArtist": metadata_artist.unwrap_or_default(),
                }));
            }
            _ => {}
        }
    }
    let valid_ids: Vec<i64> = parsed
        .iter()
        .filter_map(|node| node.get("id").and_then(Value::as_i64))
        .collect();
    parsed.retain(|node| match node.get("parentId").and_then(Value::as_i64) {
        Some(parent_id) => valid_ids.contains(&parent_id),
        None => true,
    });
    Value::Array(parsed)
}

pub fn encode_network_nodes(nodes_json: &Value) -> Value {
    let Some(nodes) = nodes_json.as_array() else {
        return json!([]);
    };
    let mut array = Vec::new();
    for item in nodes {
        let Some(object) = item.as_object() else {
            continue;
        };
        let id = opt_long(object, "id", -1);
        if id < 0 {
            continue;
        }
        let parent_id = opt_long(object, "parentId", -1);
        let title = opt_string(object, "title");
        match opt_string(object, "type").as_str() {
            "folder" => {
                array.push(json!({
                    "id": id,
                    "parentId": parent_id,
                    "title": title,
                    "type": "folder",
                }));
            }
            "remote_source" => {
                let source_kind = opt_string(object, "sourceKind");
                let is_smb = source_kind == "smb";
                let source = opt_string(object, "source");
                let raw_smb = if is_smb {
                    build_smb_source_spec(
                        &opt_string(object, "smbHost"),
                        &opt_string(object, "smbShare"),
                        Some(opt_string(object, "smbPath").as_str()),
                        Some(opt_string(object, "smbUsername").as_str()),
                        Some(opt_string(object, "smbPassword").as_str()),
                    )
                    .or_else(|| parse_smb_source_spec(&source))
                } else {
                    None
                };
                let source_to_write = if is_smb {
                    raw_smb.as_ref().map(build_smb_source_id)
                } else {
                    let trimmed = source.trim().to_string();
                    if trimmed.is_empty() {
                        None
                    } else {
                        Some(
                            parse_http_source_spec(&trimmed)
                                .map(|spec| build_http_source_id(&spec))
                                .unwrap_or(trimmed),
                        )
                    }
                }
                .unwrap_or_default();
                array.push(json!({
                    "id": id,
                    "parentId": parent_id,
                    "title": title,
                    "type": "remote_source",
                    "source": source_to_write,
                    "sourceKind": if is_smb { "smb" } else { "generic" },
                    "smbHost": raw_smb.as_ref().map(|spec| spec.host.clone()).unwrap_or_default(),
                    "smbShare": raw_smb.as_ref().map(|spec| spec.share.clone()).unwrap_or_default(),
                    "smbPath": raw_smb.as_ref().and_then(|spec| spec.path.clone()).unwrap_or_default(),
                    "smbUsername": "",
                    "smbPassword": "",
                    "httpRootPath": opt_string(object, "httpRootPath"),
                    "smbDiscoveredHostName": opt_string(object, "smbDiscoveredHostName"),
                    "httpDiscoveredSiteName": opt_string(object, "httpDiscoveredSiteName"),
                    "metadataTitle": opt_string(object, "metadataTitle"),
                    "metadataArtist": opt_string(object, "metadataArtist"),
                }));
            }
            _ => {}
        }
    }
    Value::Array(array)
}

/// `resolveNetworkNodeSourceId` on the JSON node shape; returns `null` when
/// the node is not a remote source.
pub fn resolve_node_source_id(node: &Value) -> Value {
    let Some(object) = node.as_object() else {
        return Value::Null;
    };
    if opt_string(object, "type") != "remote_source" {
        return Value::Null;
    }
    let source_kind = opt_string(object, "sourceKind");
    let source = opt_string(object, "source");
    if source_kind == "smb" {
        let spec = build_smb_source_spec(
            &opt_string(object, "smbHost"),
            &opt_string(object, "smbShare"),
            Some(opt_string(object, "smbPath").as_str()),
            None,
            None,
        )
        .or_else(|| parse_smb_source_spec(&source));
        return spec
            .map(|spec| json!(build_smb_source_id(&spec)))
            .unwrap_or(Value::Null);
    }
    let trimmed = source.trim();
    if trimmed.is_empty() {
        return Value::Null;
    }
    match parse_http_source_spec(trimmed) {
        Some(spec) => json!(build_http_source_id(&spec)),
        None => json!(trimmed),
    }
}

pub fn resolve_node_open_input(node: &Value) -> Value {
    let Some(object) = node.as_object() else {
        return Value::Null;
    };
    if opt_string(object, "type") != "remote_source" {
        return Value::Null;
    }
    let source_kind = opt_string(object, "sourceKind");
    let source = opt_string(object, "source");
    if source_kind == "smb" {
        let spec = build_smb_source_spec(
            &opt_string(object, "smbHost"),
            &opt_string(object, "smbShare"),
            Some(opt_string(object, "smbPath").as_str()),
            None,
            None,
        )
        .or_else(|| parse_smb_source_spec(&source));
        return spec
            .map(|spec| json!(build_smb_request_uri(&spec)))
            .unwrap_or(Value::Null);
    }
    let trimmed = source.trim();
    if trimmed.is_empty() {
        return Value::Null;
    }
    match parse_http_source_spec(trimmed) {
        Some(spec) => json!(build_http_request_uri(&spec)),
        None => json!(trimmed),
    }
}

pub fn resolve_node_http_root_path(node: &Value) -> Value {
    let Some(object) = node.as_object() else {
        return Value::Null;
    };
    if opt_string(object, "type") != "remote_source"
        || opt_string(object, "sourceKind") == "smb"
    {
        return Value::Null;
    }
    let raw = trimmed_or_none(opt_string(object, "httpRootPath"));
    match raw {
        Some(path) => json!(normalize_http_directory_path(Some(&path))),
        None => Value::Null,
    }
}

pub fn resolve_node_display_source(node: &Value) -> Value {
    let Some(object) = node.as_object() else {
        return json!("");
    };
    if opt_string(object, "type") == "remote_source"
        && opt_string(object, "sourceKind") == "smb"
    {
        let spec = build_smb_source_spec(
            &opt_string(object, "smbHost"),
            &opt_string(object, "smbShare"),
            Some(opt_string(object, "smbPath").as_str()),
            None,
            None,
        )
        .or_else(|| parse_smb_source_spec(&opt_string(object, "source")));
        let Some(spec) = spec else {
            return json!("");
        };
        let decoded = |value: &str| crate::source::http::java_url_decode(value);
        let mut out = format!("smb://{}", spec.host.trim());
        let share = spec.share.trim();
        if !share.is_empty() {
            out.push('/');
            out.push_str(&decoded(share));
        }
        if let Some(path) = spec.path.as_deref().map(str::trim).filter(|v| !v.is_empty()) {
            out.push('/');
            let decoded_path = path
                .split('/')
                .filter(|segment| !segment.is_empty())
                .map(decoded)
                .collect::<Vec<_>>()
                .join("/");
            out.push_str(&decoded_path);
        }
        return json!(out);
    }
    let source = opt_string(object, "source");
    match parse_http_source_spec(&source) {
        Some(spec) => json!(build_http_display_uri(&spec)),
        None => json!(source),
    }
}

pub fn resolve_node_display_title(node: &Value) -> Value {
    let Some(object) = node.as_object() else {
        return json!("");
    };
    let node_type = opt_string(object, "type");
    let title = opt_string(object, "title");
    if node_type == "folder" {
        return json!(title);
    }
    if node_type != "remote_source" {
        return json!(title);
    }
    let source = opt_string(object, "source");
    let http_spec = parse_http_source_spec(&source);
    if opt_string(object, "sourceKind") != "smb" {
        let explicit = title.trim().to_string();
        let has_explicit = !explicit.is_empty()
            && !is_legacy_auto_http_title(&explicit, http_spec.as_ref());
        if has_explicit {
            return json!(explicit);
        }
        if let Some(discovered) = trimmed_or_none(opt_string(object, "httpDiscoveredSiteName")) {
            return json!(discovered);
        }
        return match http_spec {
            Some(spec) => json!(build_http_display_uri(&spec)),
            None => json!(source),
        };
    }
    let spec = build_smb_source_spec(
        &opt_string(object, "smbHost"),
        &opt_string(object, "smbShare"),
        Some(opt_string(object, "smbPath").as_str()),
        None,
        None,
    )
    .or_else(|| parse_smb_source_spec(&source));
    let explicit = title.trim().to_string();
    let has_explicit = !explicit.is_empty()
        && !is_legacy_auto_smb_title(&explicit, spec.as_ref());
    if has_explicit {
        return json!(explicit);
    }
    let host_label = normalize_smb_host_display_label(
        &trimmed_or_none(opt_string(object, "smbDiscoveredHostName"))
            .or_else(|| spec.as_ref().map(|value| value.host.clone()))
            .unwrap_or_default(),
    );
    let Some(spec) = spec else {
        return json!(source);
    };
    if spec.share.is_empty() {
        return json!(host_label);
    }
    if spec.path.as_deref().unwrap_or("").is_empty() {
        return json!(format!("{host_label}/{}", spec.share));
    }
    json!(format!(
        "{host_label}/{}/{}",
        spec.share,
        spec.path.unwrap_or_default()
    ))
}

fn is_legacy_auto_smb_title(title: &str, spec: Option<&SmbSourceSpec>) -> bool {
    let Some(spec) = spec else {
        return false;
    };
    let normalized = title.trim();
    if normalized.is_empty() {
        return false;
    }
    let mut candidates = vec![spec.host.clone()];
    if !spec.share.is_empty() {
        candidates.push(format!("{}/{}", spec.host, spec.share));
        if let Some(path) = spec.path.as_deref() {
            if !path.is_empty() {
                candidates.push(format!("{}/{}/{}", spec.host, spec.share, path));
            }
        }
    }
    candidates
        .iter()
        .any(|candidate| normalized.eq_ignore_ascii_case(candidate))
}

fn is_legacy_auto_http_title(
    title: &str,
    spec: Option<&crate::source::HttpSourceSpec>,
) -> bool {
    let Some(spec) = spec else {
        return false;
    };
    let normalized = title.trim();
    if normalized.is_empty() {
        return false;
    }
    let display = build_http_display_uri(spec);
    let decoded = crate::source::http::java_url_decode(&display);
    let strip_slash = |value: &str| value.strip_suffix('/').unwrap_or(value).to_string();
    let normalized_no_slash = strip_slash(normalized);
    let display_no_slash = strip_slash(&display);
    let decoded_no_slash = strip_slash(&decoded);
    normalized.eq_ignore_ascii_case(&display)
        || normalized.eq_ignore_ascii_case(&decoded)
        || normalized_no_slash.eq_ignore_ascii_case(&display_no_slash)
        || normalized_no_slash.eq_ignore_ascii_case(&decoded_no_slash)
}

fn normalize_smb_host_display_label(raw: &str) -> String {
    let host = raw.trim();
    if host.is_empty() {
        return host.to_string();
    }
    let without_suffix = host
        .strip_suffix(".local")
        .or_else(|| host.strip_suffix(".LOCAL"))
        .unwrap_or(host)
        .trim_end_matches('.');
    if without_suffix.is_empty() {
        host.to_string()
    } else {
        without_suffix.to_string()
    }
}

pub fn next_network_node_id(nodes: &[NetworkNode]) -> i64 {
    nodes.iter().map(|node| node.id).max().unwrap_or(0) + 1
}

pub fn merge_network_source_metadata(
    nodes_json: &Value,
    source_id: &str,
    title: Option<&str>,
    artist: Option<&str>,
) -> Value {
    let normalized_title = title.map(str::trim).filter(|value| !value.is_empty());
    let normalized_artist = artist.map(str::trim).filter(|value| !value.is_empty());
    if normalized_title.is_none() && normalized_artist.is_none() {
        return nodes_json.clone();
    }
    let Some(array) = nodes_json.as_array() else {
        return nodes_json.clone();
    };
    let mut changed = false;
    let updated: Vec<Value> = array
        .iter()
        .map(|node| {
            let Some(object) = node.as_object() else {
                return node.clone();
            };
            if opt_string(object, "type") != "remote_source" {
                return node.clone();
            }
            let node_source_id = match resolve_node_source_id(node) {
                Value::String(text) => text,
                _ => return node.clone(),
            };
            if !crate::recents::same_path(Some(&node_source_id), Some(source_id)) {
                return node.clone();
            }
            let current_title = trimmed_or_none(opt_string(object, "metadataTitle"));
            let current_artist = trimmed_or_none(opt_string(object, "metadataArtist"));
            let resolved_title = normalized_title
                .map(str::to_string)
                .or(current_title.clone());
            let resolved_artist = normalized_artist
                .map(str::to_string)
                .or(current_artist.clone());
            if resolved_title == current_title && resolved_artist == current_artist {
                return node.clone();
            }
            changed = true;
            let mut out = object.clone();
            out.insert(
                "metadataTitle".to_string(),
                json!(resolved_title.unwrap_or_default()),
            );
            out.insert(
                "metadataArtist".to_string(),
                json!(resolved_artist.unwrap_or_default()),
            );
            // Normalized nodes carry nullables; keep absent keys absent.
            Value::Object(out)
        })
        .collect();
    if changed {
        Value::Array(updated)
    } else {
        nodes_json.clone()
    }
}

/// `resolveNetworkNodeSmbSpec`+`resolveNetworkNodeHttpSpec` style refresh:
/// rewrite stored SMB sources with applied credentials (if any).
pub fn apply_credentials_to_node_json(
    node_json: &Value,
    store: &crate::network::credentials::CredentialStoreModel,
) -> Value {
    let Some(object) = node_json.as_object() else {
        return node_json.clone();
    };
    if opt_string(object, "type") != "remote_source" {
        return node_json.clone();
    }
    let source_kind = opt_string(object, "sourceKind");
    let source = opt_string(object, "source");
    if source_kind == "smb" {
        let spec = build_smb_source_spec(
            &opt_string(object, "smbHost"),
            &opt_string(object, "smbShare"),
            Some(opt_string(object, "smbPath").as_str()),
            None,
            None,
        )
        .or_else(|| parse_smb_source_spec(&source));
        let Some(spec) = spec else {
            return node_json.clone();
        };
        let resolved = store.apply_smb(&spec);
        let mut out = object.clone();
        out.insert(
            "smbHost".to_string(),
            json!(resolved.host.clone()),
        );
        out.insert(
            "smbShare".to_string(),
            json!(resolved.share.clone()),
        );
        out.insert(
            "smbPath".to_string(),
            json!(resolved.path.clone().unwrap_or_default()),
        );
        return Value::Object(out);
    }
    let Some(spec) = parse_http_source_spec(&source) else {
        return node_json.clone();
    };
    let resolved = store.apply_http(&spec);
    let mut out = object.clone();
    out.insert(
        "source".to_string(),
        json!(build_http_source_id(&resolved)),
    );
    Value::Object(out)
}

pub fn http_root_directory(node: &Value) -> Option<String> {
    match resolve_node_http_root_path(node) {
        Value::String(text) => Some(text),
        _ => None,
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn decode_emits_empty_strings_for_missing_optional_fields() {
        let decoded = decode_network_nodes(Some(
            r#"[{"id":1,"parentId":-1,"type":"remote_source","title":"Music","source":"smb://nas/music"}]"#,
        ));
        let node = &decoded[0];
        assert_eq!(node["sourceKind"], "smb");
        assert_eq!(node["source"], "smb://nas/music");
        for key in [
            "smbHost",
            "smbShare",
            "smbPath",
            "smbUsername",
            "smbPassword",
            "httpRootPath",
            "smbDiscoveredHostName",
            "httpDiscoveredSiteName",
            "metadataTitle",
            "metadataArtist",
        ] {
            assert!(
                node.get(key).map(Value::is_string).unwrap_or(false),
                "{key} must be a string, got {:?}",
                node.get(key)
            );
        }
    }

    #[test]
    fn decode_exposes_legacy_smb_credentials_for_migration() {
        let decoded = decode_network_nodes(Some(
            r#"[{"id":1,"type":"remote_source","source":"smb://user:secret@nas/music","smbHost":"nas","smbShare":"music","smbUsername":null,"smbPassword":null}]"#,
        ));
        assert_eq!(decoded[0]["source"], "smb://nas/music");
        assert_eq!(decoded[0]["smbUsername"], "user");
        assert_eq!(decoded[0]["smbPassword"], "secret");
        let encoded = encode_network_nodes(&decoded);
        assert_eq!(encoded[0]["smbUsername"], "");
        assert_eq!(encoded[0]["smbPassword"], "");
    }

    #[test]
    fn display_title_prefers_explicit_title_over_auto_name() {
        let node = serde_json::json!({
            "type": "remote_source",
            "title": "Music",
            "source": "smb://nas/music/song.mod",
            "sourceKind": "smb",
            "smbHost": "nas",
            "smbShare": "music",
        });
        assert_eq!(resolve_node_display_title(&node), "Music");
        let auto = serde_json::json!({
            "type": "remote_source",
            "title": "nas/music",
            "source": "smb://nas/music",
            "sourceKind": "smb",
            "smbHost": "nas",
            "smbShare": "music",
        });
        assert_eq!(resolve_node_display_title(&auto), "nas/music");
    }
}
