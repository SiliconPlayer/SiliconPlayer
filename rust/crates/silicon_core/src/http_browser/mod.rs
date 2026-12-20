//! HTTP directory-listing HTML parsing and redirect resolution.

use serde_json::{json, Value};

use crate::source::{
    build_http_request_uri, build_http_source_id, normalize_http_directory_path,
    normalize_http_path, parse_http_source_spec, HttpSourceSpec,
};

const USER_AGENT: &str = "SiliconPlayer/1.0 (Android)";
const ACCEPT: &str = "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8";

pub fn user_agent() -> &'static str {
    USER_AGENT
}

pub fn accept_header() -> &'static str {
    ACCEPT
}

fn decode_html_entities(value: &str) -> String {
    value
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&darr;", "↓")
        .replace("&uarr;", "↑")
        .replace("&nbsp;", " ")
}

fn strip_tags(value: &str) -> String {
    let mut out = String::new();
    let mut inside = false;
    for ch in value.chars() {
        match ch {
            '<' => inside = true,
            '>' => inside = false,
            _ if !inside => out.push(ch),
            _ => {}
        }
    }
    out
}

fn normalize_listing_label(raw: &str) -> String {
    decode_html_entities(raw)
        .split_whitespace()
        .collect::<Vec<_>>()
        .join(" ")
        .trim()
        .trim_end_matches(':')
        .to_lowercase()
}

const LISTING_HEADER_LABELS: [&str; 9] = [
    "name",
    "file name",
    "file size",
    "size",
    "date",
    "last modified",
    "description",
    "darr",
    "uarr",
];

const DECORATIVE_ARROW_LABELS: [&str; 6] = ["↓", "↑", "darr", "uarr", "&darr;", "&uarr;"];

fn should_ignore_entry(
    normalized_href: &str,
    absolute_spec: &HttpSourceSpec,
    base_spec: &HttpSourceSpec,
    normalized_label: &str,
) -> bool {
    if normalized_label.is_empty() {
        return false;
    }
    if normalized_label == "parent directory" {
        return true;
    }
    if DECORATIVE_ARROW_LABELS.contains(&normalized_label) {
        return true;
    }
    let same_path = normalize_http_directory_path(Some(&absolute_spec.path))
        == normalize_http_directory_path(Some(&base_spec.path));
    if !same_path {
        return false;
    }
    if LISTING_HEADER_LABELS.contains(&normalized_label) {
        return true;
    }
    if normalized_href.starts_with('?') {
        return true;
    }
    if let Some(query) = absolute_spec.query.as_deref().filter(|q| !q.trim().is_empty()) {
        let lower = query.to_lowercase();
        if lower.contains("c=")
            || lower.contains("o=")
            || lower.contains("sort")
            || lower.contains("order")
        {
            return true;
        }
    }
    false
}

/// Resolves one listing URL against the base request spec, following the
/// same "keep credentials when the redirect has none" rule.
pub fn resolve_redirect(
    current_spec: &HttpSourceSpec,
    location: &str,
) -> Option<(HttpSourceSpec, String)> {
    let location = location.trim();
    if location.is_empty() {
        return None;
    }
    let base_uri = build_http_request_uri(current_spec);
    let base = url::Url::parse(&base_uri).ok()?;
    let resolved = base.join(location).ok()?;
    let resolved_text = resolved.to_string();
    let mut redirected = parse_http_source_spec(&resolved_text)?;
    let has_credentials = redirected
        .username
        .as_deref()
        .map(|v| !v.trim().is_empty())
        .unwrap_or(false)
        || redirected
            .password
            .as_deref()
            .map(|v| !v.trim().is_empty())
            .unwrap_or(false);
    if !has_credentials && base.origin() == resolved.origin() {
        redirected.username = current_spec.username.clone();
        redirected.password = current_spec.password.clone();
    }
    Some((redirected, resolved_text))
}

fn percent_decode_lossy(value: &str) -> String {
    crate::source::http::java_url_decode(value)
}

/// Parses one HTML chunk's `<a href>` entries into an existing entries map
/// (`sourceId` -> entry JSON), matching the incremental Kotlin parser.
pub fn parse_directory_listing_into(
    html: &str,
    base_spec_json: &Value,
    entries: &mut Map,
) {
    let base_spec = spec_from_json(base_spec_json);
    let base_request_spec = HttpSourceSpec {
        path: normalize_http_directory_path(Some(&base_spec.path)),
        ..base_spec.clone()
    };
    let base_uri = build_http_request_uri(&base_request_spec);
    let base_url = match url::Url::parse(&base_uri) {
        Ok(url) => url,
        Err(_) => return,
    };
    for anchor in anchors(html) {
        let Some(href) = anchor.href else {
            continue;
        };
        let normalized_href = href.trim();
        if normalized_href.is_empty()
            || normalized_href.starts_with('#')
            || normalized_href.eq_ignore_ascii_case(".")
            || normalized_href.eq_ignore_ascii_case("..")
            || normalized_href.starts_with("../")
            || normalized_href.to_ascii_lowercase().starts_with("javascript:")
        {
            continue;
        }
        let Ok(absolute_url) = base_url.join(normalized_href) else {
            continue;
        };
        let Some(absolute_spec) = parse_http_source_spec(absolute_url.as_str()) else {
            continue;
        };
        let normalized_path = normalize_http_path(Some(&absolute_spec.path));
        let raw_leaf = normalized_path
            .rsplit_once('/')
            .map(|(_, leaf)| leaf.trim())
            .unwrap_or(normalized_path.as_str());
        if raw_leaf == ".." {
            continue;
        }
        let rendered_label = decode_html_entities(&strip_tags(&anchor.text)).trim().to_string();
        let normalized_label = normalize_listing_label(&rendered_label);
        if should_ignore_entry(normalized_href, &absolute_spec, &base_spec, &normalized_label) {
            continue;
        }
        let fallback_leaf = {
            let decoded = percent_decode_lossy(raw_leaf);
            if decoded.trim().is_empty() {
                absolute_spec.host.clone()
            } else {
                decoded
            }
        };
        let is_directory =
            normalized_href.ends_with('/') || rendered_label.ends_with('/');
        let display_name = {
            let from_label = rendered_label
                .trim_end_matches('/')
                .trim()
                .to_string();
            if !from_label.is_empty() {
                from_label
            } else if !fallback_leaf.trim_end_matches('/').trim().is_empty() {
                fallback_leaf.trim_end_matches('/').trim().to_string()
            } else {
                absolute_spec.host.clone()
            }
        };
        let normalized_spec = if is_directory {
            HttpSourceSpec {
                path: normalize_http_directory_path(Some(&absolute_spec.path)),
                ..absolute_spec
            }
        } else {
            HttpSourceSpec {
                path: normalize_http_path(Some(&absolute_spec.path)),
                ..absolute_spec
            }
        };
        let source_id = build_http_source_id(&normalized_spec);
        entries.insert(
            source_id.clone(),
            json!({
                "name": display_name,
                "sourceId": source_id,
                "requestUrl": build_http_request_uri(&normalized_spec),
                "isDirectory": is_directory,
            }),
        );
    }
}

struct Anchor {
    href: Option<String>,
    text: String,
}

fn anchors(html: &str) -> Vec<Anchor> {
    let lower = html.to_ascii_lowercase();
    let mut result = Vec::new();
    let mut search_from = 0;
    while let Some(start_rel) = lower[search_from..].find("<a") {
        let start = search_from + start_rel;
        let boundary_ok = lower.as_bytes().get(start + 2).map(|b| b.is_ascii_whitespace() || *b == b'>' || *b == b'/');
        if boundary_ok != Some(true) {
            search_from = start + 2;
            continue;
        }
        let Some(tag_end_rel) = html[start..].find('>') else {
            break;
        };
        let tag_end = start + tag_end_rel;
        let tag = &html[start..tag_end];
        let href = extract_attr(tag, "href");
        let closing = lower[tag_end..].find("</a>").map(|index| tag_end + index);
        let (text, next_search) = match closing {
            Some(close_start) => (&html[tag_end + 1..close_start], close_start + 4),
            None => break,
        };
        result.push(Anchor {
            href,
            text: text.to_string(),
        });
        search_from = next_search;
    }
    result
}

fn extract_attr(tag: &str, attr: &str) -> Option<String> {
    let lower = tag.to_ascii_lowercase();
    let name_index = lower.find(attr)?;
    let after_name = &tag[name_index + attr.len()..];
    let trimmed_start = after_name.trim_start();
    let value_start = trimmed_start.strip_prefix('=')?;
    let trimmed = value_start.trim_start();
    let mut chars = trimmed.chars();
    let first = chars.next()?;
    if first == '"' || first == '\'' {
        let quote = first;
        let rest = &trimmed[1..];
        let end = rest.find(quote)?;
        Some(rest[..end].to_string())
    } else {
        let end = trimmed
            .find(|ch: char| ch.is_whitespace() || ch == '>')
            .unwrap_or(trimmed.len());
        Some(trimmed[..end].trim_end_matches('/').to_string())
    }
}

fn spec_from_json(value: &Value) -> HttpSourceSpec {
    let obj = value.as_object();
    let get_str = |key: &str| {
        obj.and_then(|map| map.get(key))
            .and_then(Value::as_str)
            .filter(|s| !s.is_empty())
            .map(str::to_string)
    };
    HttpSourceSpec {
        scheme: obj
            .and_then(|map| map.get("scheme"))
            .and_then(Value::as_str)
            .unwrap_or("http")
            .to_string(),
        host: obj
            .and_then(|map| map.get("host"))
            .and_then(Value::as_str)
            .unwrap_or_default()
            .to_string(),
        port: obj
            .and_then(|map| map.get("port"))
            .and_then(Value::as_i64)
            .filter(|port| *port > 0 && *port <= 65535)
            .map(|port| port as u16),
        path: obj
            .and_then(|map| map.get("path"))
            .and_then(Value::as_str)
            .unwrap_or("/")
            .to_string(),
        query: get_str("query"),
        username: get_str("username"),
        password: get_str("password"),
    }
}

pub fn spec_to_json(spec: &HttpSourceSpec) -> Value {
    json!({
        "scheme": spec.scheme,
        "host": spec.host,
        "port": spec.port.map(|port| port as i64).unwrap_or(-1),
        "path": spec.path,
        "query": spec.query,
        "username": spec.username,
        "password": spec.password,
    })
}

/// Returns the last complete `</a>` end index (0-based exclusive), or -1.
pub fn last_complete_anchor_end(html: &str) -> i32 {
    let lower = html.to_ascii_lowercase();
    match lower.rfind("</a>") {
        Some(index) => (index + 4) as i32,
        None => -1,
    }
}

/// Sorts entries directories-first, then case-insensitive by name, as JSON array.
pub fn sort_entries(entries_json: &Value) -> Value {
    let Some(array) = entries_json.as_array() else {
        return json!([]);
    };
    let mut entries: Vec<Value> = array.clone();
    entries.sort_by(|a, b| {
        let a_dir = a.get("isDirectory").and_then(Value::as_bool).unwrap_or(false);
        let b_dir = b.get("isDirectory").and_then(Value::as_bool).unwrap_or(false);
        let a_name = a
            .get("name")
            .and_then(Value::as_str)
            .unwrap_or_default()
            .to_lowercase();
        let b_name = b
            .get("name")
            .and_then(Value::as_str)
            .unwrap_or_default()
            .to_lowercase();
        (!a_dir)
            .cmp(&(!b_dir))
            .then_with(|| a_name.cmp(&b_name))
    });
    Value::Array(entries)
}

pub type Map = serde_json::Map<String, Value>;

/// Parses a whole listing document (each call starts from an empty map and
/// returns sorted entries plus the resolved directory spec).
pub fn parse_listing_document(base_spec_json: &Value, html: &str) -> Value {
    let mut entries = Map::new();
    parse_directory_listing_into(html, base_spec_json, &mut entries);
    let sorted = sort_entries(&Value::Array(entries.into_values().collect()));
    let base_spec = spec_from_json(base_spec_json);
    json!({
        "resolvedDirectorySpec": spec_to_json(&HttpSourceSpec {
            path: normalize_http_directory_path(Some(&base_spec.path)),
            ..base_spec
        }),
        "entries": sorted,
    })
}

pub fn resolve_redirect_json(current_spec_json: &Value, location: &str) -> Value {
    let current = spec_from_json(current_spec_json);
    match resolve_redirect(&current, location) {
        Some((spec, request_url)) => json!({
            "ok": true,
            "spec": spec_to_json(&spec),
            "requestUrl": request_url,
        }),
        None => json!({"ok": false}),
    }
}

pub fn extract_base_listing_anchor(href: &str, text: &str) -> Value {
    let rendered = decode_html_entities(&strip_tags(text));
    json!({
        "href": href.trim(),
        "label": rendered.trim(),
    })
}

pub fn parse_entries_into_json(base_spec_json: &Value, html: &str) -> Value {
    let mut entries = Map::new();
    parse_directory_listing_into(html, base_spec_json, &mut entries);
    let sorted = sort_entries(&Value::Array(entries.into_values().collect()));
    sorted
}

pub fn metadata_for_spec(spec_json: &Value) -> Value {
    let spec = spec_from_json(spec_json);
    json!({
        "requestUrl": build_http_request_uri(&spec),
        "sourceId": build_http_source_id(&spec),
        "userAgent": USER_AGENT,
        "accept": ACCEPT,
    })
}

pub fn call(op: &str, args: &Value) -> Value {
    match op {
        "parseListing" => {
            let base = args.get("baseSpec").cloned().unwrap_or(Value::Null);
            let html = args.get("html").and_then(Value::as_str).unwrap_or_default();
            parse_listing_document(&base, html)
        }
        "parseEntries" => {
            let base = args.get("baseSpec").cloned().unwrap_or(Value::Null);
            let html = args.get("html").and_then(Value::as_str).unwrap_or_default();
            parse_entries_into_json(&base, html)
        }
        "resolveRedirect" => {
            let current = args.get("spec").cloned().unwrap_or(Value::Null);
            let location = args.get("location").and_then(Value::as_str).unwrap_or_default();
            resolve_redirect_json(&current, location)
        }
        "lastCompleteAnchorEnd" => {
            let html = args.get("html").and_then(Value::as_str).unwrap_or_default();
            json!(last_complete_anchor_end(html))
        }
        "metadataForSpec" => metadata_for_spec(args.get("spec").unwrap_or(&Value::Null)),
        _ => Value::Null,
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn base_spec() -> Value {
        json!({"scheme":"http","host":"example.test","port":-1,"path":"/music/","query":null,"username":null,"password":null})
    }

    #[test]
    fn parses_listing_entries_and_sorts_directories_first() {
        let html = r#"
            <a href="sub/">Sub/</a>
            <a href="song.mod">Song</a>
            <a href="other.sid">Other</a>
            <a href="?C=N;O=D">Name</a>
            <a href="../">Parent Directory</a>
        "#;
        let result = parse_listing_document(&base_spec(), html);
        let entries = result["entries"].as_array().unwrap();
        assert_eq!(entries.len(), 3);
        assert_eq!(entries[0]["name"], "Sub");
        assert_eq!(entries[0]["isDirectory"], true);
        assert_eq!(entries[1]["name"], "Other");
        assert_eq!(entries[2]["sourceId"], "http://example.test/music/song.mod");
    }

    #[test]
    fn resolves_redirect_and_keeps_credentials_when_missing() {
        let current = json!({"scheme":"http","host":"example.test","port":-1,"path":"/music/","query":null,
            "username":"user","password":"pass"});
        let resolved = resolve_redirect_json(&current, "/other/");
        assert_eq!(resolved["ok"], true);
        assert_eq!(resolved["spec"]["username"], "user");
        assert_eq!(resolved["spec"]["path"], "/other/");
        assert_eq!(resolved["requestUrl"], "http://user:pass@example.test/other/");
    }

    #[test]
    fn last_anchor_end_uses_the_trailing_close_tag() {
        assert_eq!(last_complete_anchor_end("<a>1</a> <a>2"), 8);
        assert_eq!(last_complete_anchor_end("no anchors"), -1);
    }
}
