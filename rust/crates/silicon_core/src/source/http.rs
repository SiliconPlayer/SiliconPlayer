//! HTTP(S) source specs: parse, rebuild and scoping. Mirrors
//! `HttpSourceSupport` so normalized ids stay byte-identical.

#[derive(Clone, Debug, PartialEq, Eq)]
pub struct HttpSourceSpec {
    pub scheme: String,
    pub host: String,
    pub port: Option<u16>,
    pub path: String,
    pub query: Option<String>,
    pub username: Option<String>,
    pub password: Option<String>,
}

pub fn java_url_encode(value: &str) -> String {
    let mut out = String::new();
    for byte in value.bytes() {
        let ch = byte as char;
        if byte.is_ascii_alphanumeric() || matches!(ch, '.' | '-' | '*' | '_') {
            out.push(ch);
        } else if ch == ' ' {
            out.push('+');
        } else {
            out.push_str(&format!("%{byte:02X}"));
        }
    }
    out
}

pub fn java_url_decode(value: &str) -> String {
    let bytes = value.as_bytes();
    let mut out = Vec::with_capacity(bytes.len());
    let mut index = 0;
    while index < bytes.len() {
        match bytes[index] {
            b'+' => {
                out.push(b' ');
                index += 1;
            }
            b'%' if index + 2 < bytes.len() => {
                let hex = &value[index + 1..index + 3];
                if let Ok(decoded) = u8::from_str_radix(hex, 16) {
                    out.push(decoded);
                    index += 3;
                } else {
                    out.push(b'%');
                    index += 1;
                }
            }
            byte => {
                out.push(byte);
                index += 1;
            }
        }
    }
    String::from_utf8_lossy(&out).into_owned()
}

fn trim_to_option(value: Option<&str>) -> Option<String> {
    value
        .map(str::trim)
        .filter(|text| !text.is_empty())
        .map(str::to_string)
}

pub fn normalize_http_path(path: Option<&str>) -> String {
    let text = path.unwrap_or("").trim();
    if text.is_empty() {
        return "/".to_string();
    }
    let with_slash = if text.starts_with('/') {
        text.to_string()
    } else {
        format!("/{text}")
    };
    with_slash.replace('\\', "/")
}

pub fn normalize_http_directory_path(path: Option<&str>) -> String {
    let normalized = normalize_http_path(path);
    if normalized == "/" || normalized.ends_with('/') {
        normalized
    } else {
        format!("{normalized}/")
    }
}

pub fn http_directory_scope(path: Option<&str>) -> String {
    let normalized = normalize_http_path(path);
    if normalized.ends_with('/') {
        return normalize_http_directory_path(Some(&normalized));
    }
    let parent = match normalized.rfind('/') {
        Some(0) => "/",
        Some(index) => &normalized[..index],
        None => "/",
    };
    normalize_http_directory_path(Some(parent))
}

pub fn http_scope_matches(target_scope: &str, candidate_scope: &str) -> bool {
    if candidate_scope == "/" {
        return true;
    }
    target_scope == candidate_scope || target_scope.starts_with(candidate_scope)
}

pub fn http_authority_key(scheme: &str, host: &str, port: Option<u16>) -> String {
    format!(
        "{}|{}|{}",
        scheme.trim().to_ascii_lowercase(),
        host.trim().to_ascii_lowercase(),
        port.map(|value| value as i64).unwrap_or(-1)
    )
}

fn parse_user_info(raw: Option<&str>) -> (Option<String>, Option<String>) {
    let Some(value) = raw.map(str::trim).filter(|text| !text.is_empty()) else {
        return (None, None);
    };
    let decoded = java_url_decode(value);
    let (user, password) = match decoded.split_once(':') {
        Some((user, password)) => (Some(user), Some(password)),
        None => (Some(decoded.as_str()), None),
    };
    (trim_to_option(user), trim_to_option(password))
}

pub fn parse_http_source_spec(input: &str) -> Option<HttpSourceSpec> {
    let trimmed = input.trim();
    if trimmed.is_empty() {
        return None;
    }
    let scheme_end = trimmed.find("://")?;
    let scheme = trimmed[..scheme_end].to_ascii_lowercase();
    if scheme != "http" && scheme != "https" {
        return None;
    }
    let after = &trimmed[scheme_end + 3..];
    let authority_end = after.find(['/', '?', '#']).unwrap_or(after.len());
    let authority = &after[..authority_end];
    let remainder = &after[authority_end..];
    if authority.is_empty() {
        return None;
    }
    let (user_info, host_port) = match authority.rfind('@') {
        Some(index) => (Some(&authority[..index]), &authority[index + 1..]),
        None => (None, authority),
    };
    if host_port.is_empty() {
        return None;
    }
    let (raw_host, port) = if let Some(rest) = host_port.strip_prefix('[') {
        let end = rest.find(']')?;
        let port_part = rest[end + 1..].strip_prefix(':');
        (
            rest[..end].to_string(),
            port_part.and_then(|value| value.parse::<u16>().ok()),
        )
    } else if let Some((host, port_text)) = host_port.rsplit_once(':') {
        if !port_text.is_empty() && port_text.chars().all(|c| c.is_ascii_digit()) {
            (host.to_string(), port_text.parse::<u16>().ok())
        } else {
            (host_port.to_string(), None)
        }
    } else {
        (host_port.to_string(), None)
    };
    let host = raw_host.trim().to_string();
    if host.is_empty() {
        return None;
    }
    let without_fragment = match remainder.find('#') {
        Some(index) => &remainder[..index],
        None => remainder,
    };
    let (raw_path, raw_query) = match without_fragment.find('?') {
        Some(index) => (&without_fragment[..index], Some(&without_fragment[index + 1..])),
        None => (without_fragment, None),
    };
    let path = normalize_http_path(Some(&java_url_decode(raw_path)));
    let query = raw_query
        .map(java_url_decode)
        .map(|value| value.trim().to_string())
        .filter(|value| !value.is_empty());
    let (username, password) = parse_user_info(user_info);
    Some(HttpSourceSpec {
        scheme,
        host: host.trim_start_matches('[').trim_end_matches(']').to_string(),
        port: port.filter(|value| *value > 0),
        path,
        query,
        username,
        password,
    })
}

fn encode_uri_part(value: &str, extra: &[char]) -> String {
    let mut out = String::new();
    for byte in value.bytes() {
        let ch = byte as char;
        let is_unreserved = byte.is_ascii_alphanumeric() || matches!(ch, '-' | '_' | '.' | '~');
        let is_kept = extra.contains(&ch);
        if is_unreserved || is_kept || ch == '%' {
            out.push(ch);
        } else {
            out.push_str(&format!("%{byte:02X}"));
        }
    }
    out
}

fn build_http_uri(spec: &HttpSourceSpec, include_password: bool) -> String {
    let scheme = spec.scheme.to_ascii_lowercase();
    let host = spec.host.trim().trim_start_matches('[').trim_end_matches(']');
    let username = trim_to_option(spec.username.as_deref());
    let password = trim_to_option(spec.password.as_deref());
    let user_info = match (&username, include_password, &password) {
        (Some(user), true, Some(secret)) => Some(format!("{user}:{secret}")),
        (Some(user), _, _) => Some(user.clone()),
        (None, true, Some(secret)) => Some(format!(":{secret}")),
        _ => None,
    };
    let mut out = format!("{scheme}://");
    if let Some(user_info) = user_info {
        let encoded = match user_info.split_once(':') {
            Some((user, secret)) => format!(
                "{}:{}",
                encode_uri_part(user, &[';', ':', '&', '=', '+', '$', ',']),
                encode_uri_part(secret, &[';', ':', '&', '=', '+', '$', ','])
            ),
            None => encode_uri_part(&user_info, &[';', ':', '&', '=', '+', '$', ',']),
        };
        out.push_str(&encoded);
        out.push('@');
    }
    out.push_str(host);
    if let Some(port) = spec.port {
        out.push(':');
        out.push_str(&port.to_string());
    }
    let path = normalize_http_path(Some(&spec.path));
    out.push_str(&encode_uri_part(
        &path,
        &[';', ':', '@', '&', '=', '+', '$', ',', '/'],
    ));
    if let Some(query) = spec.query.as_deref().map(str::trim).filter(|value| !value.is_empty()) {
        out.push('?');
        out.push_str(&encode_uri_part(
            query,
            &[';', ':', '@', '&', '=', '+', '$', ',', '/', '?'],
        ));
    }
    out
}

pub fn build_http_source_id(spec: &HttpSourceSpec) -> String {
    build_http_uri(
        &HttpSourceSpec {
            username: None,
            password: None,
            ..spec.clone()
        },
        false,
    )
}

pub fn build_http_request_uri(spec: &HttpSourceSpec) -> String {
    build_http_uri(spec, true)
}

pub fn build_http_display_uri(spec: &HttpSourceSpec) -> String {
    build_http_source_id(spec)
}

pub fn build_http_source_spec(
    scheme: &str,
    host: &str,
    port: Option<u16>,
    path: &str,
    query: Option<&str>,
    username: Option<&str>,
    password: Option<&str>,
) -> Option<HttpSourceSpec> {
    let normalized_scheme = scheme.trim().to_ascii_lowercase();
    if normalized_scheme != "http" && normalized_scheme != "https" {
        return None;
    }
    let normalized_host = host
        .trim()
        .trim_start_matches('[')
        .trim_end_matches(']')
        .trim()
        .to_string();
    if normalized_host.is_empty() {
        return None;
    }
    Some(HttpSourceSpec {
        scheme: normalized_scheme,
        host: normalized_host,
        port: port.filter(|value| *value > 0),
        path: normalize_http_path(Some(path)),
        query: trim_to_option(query),
        username: trim_to_option(username),
        password: trim_to_option(password),
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_and_rebuilds_source_id_without_credentials() {
        let spec = parse_http_source_spec("http://user:pass@Example.com:8080/a/song.mp3?x=1#frag")
            .unwrap();
        assert_eq!(spec.host, "Example.com");
        assert_eq!(spec.port, Some(8080));
        assert_eq!(spec.username.as_deref(), Some("user"));
        assert_eq!(spec.password.as_deref(), Some("pass"));
        assert_eq!(build_http_source_id(&spec), "http://Example.com:8080/a/song.mp3?x=1");
        assert_eq!(
            build_http_request_uri(&spec),
            "http://user:pass@Example.com:8080/a/song.mp3?x=1"
        );
    }

    #[test]
    fn rejects_non_http_schemes() {
        assert!(parse_http_source_spec("smb://host/share").is_none());
        assert!(parse_http_source_spec("http://").is_none());
    }

    #[test]
    fn scope_matching_prefers_longest_directory() {
        assert_eq!(http_directory_scope(Some("/a/b/song.mp3")), "/a/b/");
        assert_eq!(http_directory_scope(Some("/song.mp3")), "/");
        assert_eq!(http_directory_scope(Some("/a/b/")), "/a/b/");
        assert!(http_scope_matches("/a/b/", "/"));
        assert!(http_scope_matches("/a/b/", "/a/"));
        assert!(!http_scope_matches("/a/b/", "/c/"));
    }

    #[test]
    fn encodes_spaces_in_paths() {
        let mut spec = parse_http_source_spec("http://example.com/a/my song.mp3").unwrap();
        assert_eq!(spec.path, "/a/my song.mp3");
        spec.query = Some("q=a b".to_string());
        assert_eq!(
            build_http_source_id(&spec),
            "http://example.com/a/my%20song.mp3?q=a%20b"
        );
    }
}
