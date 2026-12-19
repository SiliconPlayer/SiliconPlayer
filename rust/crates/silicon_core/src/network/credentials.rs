//! `credentials.json` model: SMB host/share entries, HTTP authority + path
//! scoped entries, merge precedence and the in-memory store rules from
//! `NetworkCredentialStore`.

use crate::source::{
    build_http_source_spec, http_authority_key, http_directory_scope, http_scope_matches,
    normalize_http_directory_path, parse_http_source_spec, parse_smb_source_spec, smb_exact_key,
    smb_host_key, HttpSourceSpec, SmbSourceSpec,
};
use crate::source::smb::is_legacy_null_credentials;
use serde_json::{json, Value};

pub const CREDENTIALS_STORE_VERSION: i64 = 1;
pub const HTTP_ROOT_SCOPE: &str = "/";

#[derive(Clone, Debug, Default, PartialEq, Eq)]
pub struct StoredCredential {
    pub username: Option<String>,
    pub password: Option<String>,
}

impl StoredCredential {
    pub fn is_empty(&self) -> bool {
        self.username.is_none() && self.password.is_none()
    }
}

#[derive(Clone, Debug, Default, PartialEq, Eq)]
pub struct CredentialStoreModel {
    /// Keyed by `host|share` (lowercased), in legacy insertion order.
    pub smb_keys: Vec<(String, StoredCredential)>,
    /// Keyed by `scheme|host|port`, then path scope.
    pub http: Vec<(String, Vec<(String, StoredCredential)>)>,
}

fn normalize_credential(username: Option<&str>, password: Option<&str>) -> StoredCredential {
    StoredCredential {
        username: username
            .map(str::trim)
            .filter(|value| !value.is_empty())
            .map(str::to_string),
        password: password
            .map(str::trim)
            .filter(|value| !value.is_empty())
            .map(str::to_string),
    }
}

fn map_get<'a>(
    entries: &'a [(String, StoredCredential)],
    key: &str,
) -> Option<&'a StoredCredential> {
    entries
        .iter()
        .find(|(existing, _)| existing == key)
        .map(|(_, value)| value)
}

fn map_set(entries: &mut Vec<(String, StoredCredential)>, key: &str, value: StoredCredential) {
    if let Some((_, existing)) = entries.iter_mut().find(|(existing, _)| existing == key) {
        *existing = value;
    } else {
        entries.push((key.to_string(), value));
    }
}

fn map_remove(entries: &mut Vec<(String, StoredCredential)>, key: &str) {
    entries.retain(|(existing, _)| existing != key);
}

impl CredentialStoreModel {
    pub fn from_json(raw: Option<&str>) -> Self {
        let mut model = Self::default();
        let Some(text) = raw.map(str::trim).filter(|value| !value.is_empty()) else {
            return model;
        };
        let Ok(Value::Object(root)) = serde_json::from_str::<Value>(text) else {
            return model;
        };
        let version = root
            .get("version")
            .and_then(Value::as_i64)
            .unwrap_or(CREDENTIALS_STORE_VERSION);
        if version != CREDENTIALS_STORE_VERSION {
            return model;
        }
        if let Some(Value::Array(smb)) = root.get("smb") {
            for item in smb {
                let Some(object) = item.as_object() else {
                    continue;
                };
                let host = object
                    .get("host")
                    .and_then(Value::as_str)
                    .unwrap_or("")
                    .trim()
                    .to_ascii_lowercase();
                if host.is_empty() {
                    continue;
                }
                let share = object
                    .get("share")
                    .and_then(Value::as_str)
                    .unwrap_or("")
                    .trim()
                    .to_ascii_lowercase();
                let username = object.get("username").and_then(Value::as_str);
                let password = object.get("password").and_then(Value::as_str);
                if is_legacy_null_credentials(username, password) {
                    continue;
                }
                let credential = normalize_credential(username, password);
                if credential.is_empty() {
                    continue;
                }
                map_set(&mut model.smb_keys, &format!("{host}|{share}"), credential);
            }
        }
        if let Some(Value::Array(http)) = root.get("http") {
            for item in http {
                let Some(object) = item.as_object() else {
                    continue;
                };
                let scheme = object
                    .get("scheme")
                    .and_then(Value::as_str)
                    .unwrap_or("")
                    .trim()
                    .to_ascii_lowercase();
                let host = object
                    .get("host")
                    .and_then(Value::as_str)
                    .unwrap_or("")
                    .trim()
                    .to_ascii_lowercase();
                if (scheme != "http" && scheme != "https") || host.is_empty() {
                    continue;
                }
                let port = object
                    .get("port")
                    .and_then(Value::as_i64)
                    .filter(|value| *value > 0);
                let path_scope = normalize_http_directory_path(object
                    .get("pathScope")
                    .and_then(Value::as_str)
                    .or(Some(HTTP_ROOT_SCOPE)));
                let credential = normalize_credential(
                    object.get("username").and_then(Value::as_str),
                    object.get("password").and_then(Value::as_str),
                );
                if credential.is_empty() {
                    continue;
                }
                let authority_key = format!(
                    "{}|{}|{}",
                    scheme,
                    host,
                    port.unwrap_or(-1)
                );
                let scoped = model
                    .http
                    .iter_mut()
                    .find(|(key, _)| key == &authority_key)
                    .map(|(_, scoped)| scoped);
                let scoped = match scoped {
                    Some(scoped) => scoped,
                    None => {
                        model.http.push((authority_key, Vec::new()));
                        &mut model.http.last_mut().unwrap().1
                    }
                };
                map_set(scoped, &path_scope, credential);
            }
        }
        model
    }

    pub fn to_json(&self) -> String {
        let smb: Vec<Value> = self
            .smb_keys
            .iter()
            .map(|(key, credential)| {
                let (host, share) = key.split_once('|').unwrap_or((key.as_str(), ""));
                json!({
                    "host": host,
                    "share": share,
                    "username": credential.username.clone().unwrap_or_default(),
                    "password": credential.password.clone().unwrap_or_default(),
                })
            })
            .collect();
        let mut http: Vec<Value> = Vec::new();
        for (authority_key, scoped) in &self.http {
            let mut parts = authority_key.split('|');
            let scheme = parts.next().unwrap_or("");
            let host = parts.next().unwrap_or("");
            let port = parts.next().and_then(|value| value.parse::<i64>().ok());
            for (path_scope, credential) in scoped {
                http.push(json!({
                    "scheme": scheme,
                    "host": host,
                    "port": port.unwrap_or(-1),
                    "pathScope": path_scope,
                    "username": credential.username.clone().unwrap_or_default(),
                    "password": credential.password.clone().unwrap_or_default(),
                }));
            }
        }
        json!({
            "version": CREDENTIALS_STORE_VERSION,
            "smb": smb,
            "http": http,
        })
        .to_string()
    }

    pub fn remember_smb(
        &mut self,
        spec: &SmbSourceSpec,
        username: Option<&str>,
        password: Option<&str>,
    ) {
        let username = username.or(spec.username.as_deref());
        let password = password.or(spec.password.as_deref());
        if is_legacy_null_credentials(username, password) {
            return;
        }
        let credential = normalize_credential(username, password);
        let exact_key = smb_exact_key(spec);
        let host_key = smb_host_key(spec);
        if credential.is_empty() {
            map_remove(&mut self.smb_keys, &exact_key);
            map_remove(&mut self.smb_keys, &host_key);
        } else {
            map_set(&mut self.smb_keys, &exact_key, credential.clone());
            map_set(&mut self.smb_keys, &host_key, credential);
        }
    }

    pub fn remember_http(
        &mut self,
        spec: &HttpSourceSpec,
        username: Option<&str>,
        password: Option<&str>,
    ) {
        let credential = normalize_credential(
            username.or(spec.username.as_deref()),
            password.or(spec.password.as_deref()),
        );
        let authority_key = http_authority_key(&spec.scheme, &spec.host, spec.port);
        let scope = http_directory_scope(Some(&spec.path));
        if credential.is_empty() {
            let mut remove_authority = false;
            if let Some((_, scoped)) = self
                .http
                .iter_mut()
                .find(|(key, _)| key == &authority_key)
            {
                map_remove(scoped, &scope);
                map_remove(scoped, HTTP_ROOT_SCOPE);
                if scoped.is_empty() {
                    remove_authority = true;
                }
            }
            if remove_authority {
                self.http.retain(|(key, _)| key != &authority_key);
            }
        } else {
            if !self.http.iter().any(|(key, _)| key == &authority_key) {
                self.http.push((authority_key.clone(), Vec::new()));
            }
            let scoped = &mut self
                .http
                .iter_mut()
                .find(|(key, _)| key == &authority_key)
                .unwrap()
                .1;
            map_set(scoped, &scope, credential.clone());
            map_set(scoped, HTTP_ROOT_SCOPE, credential);
        }
    }

    pub fn apply_smb(&self, spec: &SmbSourceSpec) -> SmbSourceSpec {
        let exact_key = smb_exact_key(spec);
        let host_key = smb_host_key(spec);
        let stored = map_get(&self.smb_keys, &exact_key)
            .or_else(|| map_get(&self.smb_keys, &host_key));
        let (username, password) = if is_legacy_null_credentials(spec.username.as_deref(), spec.password.as_deref()) {
            merge_credentials(None, None, stored)
        } else {
            merge_credentials(spec.username.as_deref(), spec.password.as_deref(), stored)
        };
        SmbSourceSpec {
            username,
            password,
            ..spec.clone()
        }
    }

    pub fn apply_http(&self, spec: &HttpSourceSpec) -> HttpSourceSpec {
        let authority_key = http_authority_key(&spec.scheme, &spec.host, spec.port);
        let target_scope = http_directory_scope(Some(&spec.path));
        let stored = self
            .http
            .iter()
            .find(|(key, _)| key == &authority_key)
            .and_then(|(_, scoped)| {
                scoped
                    .iter()
                    .filter(|(path_scope, _)| http_scope_matches(&target_scope, path_scope))
                    .max_by_key(|(path_scope, _)| path_scope.len())
                    .map(|(_, credential)| credential)
            });
        let (username, password) = merge_credentials(
            spec.username.as_deref(),
            spec.password.as_deref(),
            stored,
        );
        HttpSourceSpec {
            username,
            password,
            ..spec.clone()
        }
    }

    pub fn clear(&mut self) {
        self.smb_keys.clear();
        self.http.clear();
    }
}

pub fn merge_credentials(
    existing_username: Option<&str>,
    existing_password: Option<&str>,
    stored: Option<&StoredCredential>,
) -> (Option<String>, Option<String>) {
    let existing_username = existing_username
        .map(str::trim)
        .filter(|value| !value.is_empty())
        .map(str::to_string);
    let existing_password = existing_password
        .map(str::trim)
        .filter(|value| !value.is_empty())
        .map(str::to_string);
    let stored_username = stored
        .and_then(|value| value.username.as_deref())
        .map(str::trim)
        .filter(|value| !value.is_empty())
        .map(str::to_string);
    let stored_password = stored
        .and_then(|value| value.password.as_deref())
        .map(str::trim)
        .filter(|value| !value.is_empty())
        .map(str::to_string);

    if stored_username.is_none() && stored_password.is_none() {
        return (existing_username, existing_password);
    }
    if existing_username.is_none() && existing_password.is_none() {
        return (stored_username, stored_password);
    }
    if let (Some(existing), Some(stored_user)) = (&existing_username, &stored_username) {
        if !existing.eq_ignore_ascii_case(stored_user) {
            return (existing_username, existing_password);
        }
    }
    (
        existing_username.or(stored_username),
        existing_password.or(stored_password),
    )
}

fn credential_from_input_smb(input: &str) -> Option<SmbSourceSpec> {
    let spec = parse_smb_source_spec(input)?;
    if spec.username.is_none() && spec.password.is_none() {
        return None;
    }
    Some(spec)
}

fn credential_from_input_http(input: &str) -> Option<HttpSourceSpec> {
    let spec = parse_http_source_spec(input)?;
    if spec.username.is_none() && spec.password.is_none() {
        return None;
    }
    Some(spec)
}

/// `rememberFromInput`: records embedded credentials from a source string.
pub fn remember_from_input(store: &mut CredentialStoreModel, input: Option<&str>) {
    let Some(normalized) = input.map(str::trim).filter(|value| !value.is_empty()) else {
        return;
    };
    if let Some(spec) = credential_from_input_smb(normalized) {
        store.remember_smb(&spec, None, None);
        return;
    }
    if let Some(spec) = credential_from_input_http(normalized) {
        store.remember_http(&spec, None, None);
    }
}

pub fn resolve_credentialed_smb_spec(
    store: &mut CredentialStoreModel,
    input: &str,
    credential_hint: Option<&str>,
) -> Option<SmbSourceSpec> {
    let parsed = parse_smb_source_spec(input)?;
    remember_from_input(store, Some(input));
    remember_from_input(store, credential_hint);
    let hinted = credential_hint
        .and_then(parse_smb_source_spec)
        .filter(|hint| {
            hint.host.eq_ignore_ascii_case(&parsed.host) && hint.share == parsed.share
        });
    let hinted_credential = hinted.map(|hint| StoredCredential {
        username: hint.username,
        password: hint.password,
    });
    let (username, password) = merge_credentials(
        parsed.username.as_deref(),
        parsed.password.as_deref(),
        hinted_credential.as_ref(),
    );
    Some(store.apply_smb(&SmbSourceSpec {
        username,
        password,
        ..parsed
    }))
}

pub fn resolve_credentialed_http_spec(
    store: &mut CredentialStoreModel,
    input: &str,
    credential_hint: Option<&str>,
) -> Option<HttpSourceSpec> {
    let parsed = parse_http_source_spec(input)?;
    remember_from_input(store, Some(input));
    remember_from_input(store, credential_hint);
    let hinted = credential_hint
        .and_then(parse_http_source_spec)
        .filter(|hint| {
            hint.scheme.eq_ignore_ascii_case(&parsed.scheme)
                && hint.host.eq_ignore_ascii_case(&parsed.host)
                && hint.port == parsed.port
        });
    let hinted_credential = hinted.map(|hint| StoredCredential {
        username: hint.username,
        password: hint.password,
    });
    let (username, password) = merge_credentials(
        parsed.username.as_deref(),
        parsed.password.as_deref(),
        hinted_credential.as_ref(),
    );
    Some(store.apply_http(&HttpSourceSpec {
        username,
        password,
        ..parsed
    }))
}

/// Simple combined view used by the JNI layer: parse both schemes (SMB first,
/// matching `rememberFromInput` order).
pub fn parse_credentialed_input_specs(
    input: &str,
) -> Option<(&'static str, HttpSourceSpec, Option<SmbSourceSpec>)> {
    if let Some(smb) = parse_smb_source_spec(input) {
        let synthetic = build_http_source_spec(
            "http",
            &smb.host,
            None,
            "/",
            None,
            smb.username.as_deref(),
            smb.password.as_deref(),
        )?;
        return Some(("smb", synthetic, Some(smb)));
    }
    let http = parse_http_source_spec(input)?;
    Some(("http", http, None))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn legacy_null_pair_does_not_override_saved_smb_credentials() {
        let mut store = CredentialStoreModel::from_json(Some(
            r#"{"version":1,"smb":[{"host":"nas","share":"music","username":"null","password":"null"},{"host":"nas","share":"","username":"user","password":"secret"}]}"#,
        ));
        let source = parse_smb_source_spec("smb://null:null@nas/music/song.mod").unwrap();
        assert!(source.username.is_none());
        assert!(source.password.is_none());
        store.remember_smb(&source, Some("null"), Some("null"));
        let applied = resolve_credentialed_smb_spec(&mut store, "smb://null:null@nas/music/song.mod", None).unwrap();
        assert_eq!(applied.username.as_deref(), Some("user"));
        assert_eq!(applied.password.as_deref(), Some("secret"));
        let guest = CredentialStoreModel::default().apply_smb(&source);
        assert_eq!(crate::source::build_smb_request_uri(&guest), "smb://nas/music/song.mod");
        let valid = parse_smb_source_spec("smb://user:null@nas/music/song.mod").unwrap();
        assert_eq!(valid.password.as_deref(), Some("null"));
    }

    #[test]
    fn roundtrips_credentials_and_scopes() {
        let mut store = CredentialStoreModel::default();
        let smb = parse_smb_source_spec("smb://nas/music").unwrap();
        store.remember_smb(&smb, Some("user"), Some("secret"));
        let http = parse_http_source_spec("https://example.com/music/track.mp3").unwrap();
        store.remember_http(&http, Some("huser"), Some("hpass"));
        let encoded = store.to_json();
        assert!(encoded.contains("\"version\":1"));
        let reloaded = CredentialStoreModel::from_json(Some(&encoded));
        let applied_smb = reloaded.apply_smb(&parse_smb_source_spec("smb://nas/music").unwrap());
        assert_eq!(applied_smb.username.as_deref(), Some("user"));
        assert_eq!(applied_smb.password.as_deref(), Some("secret"));
        // Host fallback also resolves for a different share.
        let other_share =
            reloaded.apply_smb(&parse_smb_source_spec("smb://nas/other").unwrap());
        assert_eq!(other_share.username.as_deref(), Some("user"));
        let applied_http =
            reloaded.apply_http(&parse_http_source_spec("https://example.com/music/other.mp3").unwrap());
        assert_eq!(applied_http.username.as_deref(), Some("huser"));
        let other_scheme = reloaded.apply_http(&parse_http_source_spec("http://example.com/music/x.mp3").unwrap());
        assert_eq!(other_scheme.username, None);
        // A different directory does not inherit the scoped credential unless root is set;
        // remember_http always writes root, so it resolves.
    }

    #[test]
    fn forget_clears_exact_and_host_keys() {
        let mut store = CredentialStoreModel::default();
        let smb = parse_smb_source_spec("smb://nas/music").unwrap();
        store.remember_smb(&smb, Some("user"), Some("secret"));
        store.remember_smb(&smb, None, None);
        assert!(store.smb_keys.is_empty());
        let http = parse_http_source_spec("https://example.com/music/track.mp3").unwrap();
        store.remember_http(&http, Some("user"), Some("secret"));
        store.remember_http(&http, None, None);
        assert!(store.http.is_empty());
    }

    #[test]
    fn merge_prefers_existing_credentials_but_fills_gaps() {
        let stored = StoredCredential {
            username: Some("stored".into()),
            password: Some("storedpass".into()),
        };
        assert_eq!(
            merge_credentials(Some("typed"), Some("typedpass"), Some(&stored)),
            (Some("typed".into()), Some("typedpass".into()))
        );
        assert_eq!(
            merge_credentials(Some("other"), None, Some(&stored)),
            (Some("other".into()), None)
        );
        assert_eq!(
            merge_credentials(Some("stored"), None, Some(&stored)),
            (Some("stored".into()), Some("storedpass".into()))
        );
    }

    #[test]
    fn ignores_unknown_versions_and_empty_entries() {
        let store = CredentialStoreModel::from_json(Some(r#"{"version":2,"smb":[]}"#));
        assert!(store.smb_keys.is_empty());
        let store = CredentialStoreModel::from_json(Some(
            r#"{"version":1,"smb":[{"host":"nas","share":"music","username":"","password":""}]}"#,
        ));
        assert!(store.smb_keys.is_empty());
        assert_eq!(
            CredentialStoreModel::from_json(Some(r#"{"version":1,"smb":[{"host":"NAS","share":"Music","username":"u","password":"p"},{"host":"nas","share":"music","username":"u2","password":"p2"}]}"#)).smb_keys.len(),
            1
        );
    }

    #[test]
    fn remembers_embedded_credentials_and_resolves_hints() {
        let mut store = CredentialStoreModel::default();
        remember_from_input(&mut store, Some("smb://user:pass@nas/music"));
        let resolved = resolve_credentialed_smb_spec(&mut store, "smb://nas/music", None).unwrap();
        assert_eq!(resolved.username.as_deref(), Some("user"));
        assert_eq!(resolved.password.as_deref(), Some("pass"));
        let resolved_http = resolve_credentialed_http_spec(
            &mut store,
            "http://example.com/a.mp3",
            Some("http://hintuser:hintpass@example.com/"),
        )
        .unwrap();
        assert_eq!(resolved_http.username.as_deref(), Some("hintuser"));
        assert_eq!(resolved_http.password.as_deref(), Some("hintpass"));
        assert_eq!(
            crate::source::build_http_source_id(&resolved_http),
            "http://example.com/a.mp3"
        );
    }

    #[test]
    fn credential_pair_lookup_returns_none_when_empty() {
        let mut store = CredentialStoreModel::default();
        let _ = &mut store;
        let spec = SmbSourceSpec {
            host: "nas".into(),
            share: "music".into(),
            path: None,
            username: None,
            password: None,
        };
        let applied = store.apply_smb(&spec);
        assert!(applied.username.is_none() && applied.password.is_none());
    }
}
