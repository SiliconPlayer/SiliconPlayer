//! SMB source specs: parse, rebuild and path normalization. Mirrors
//! `SmbSourceSupport` / `SmbClientSupport` for identity purposes.

use super::http::{java_url_decode, java_url_encode};

#[derive(Clone, Debug, PartialEq, Eq)]
pub struct SmbSourceSpec {
    pub host: String,
    pub share: String,
    pub path: Option<String>,
    pub username: Option<String>,
    pub password: Option<String>,
}

fn trim_to_option(value: Option<&str>) -> Option<String> {
    value
        .map(str::trim)
        .filter(|text| !text.is_empty())
        .map(str::to_string)
}

pub(crate) fn is_legacy_null_credentials(username: Option<&str>, password: Option<&str>) -> bool {
    username.map(str::trim) == Some("null") && password.map(str::trim) == Some("null")
}

pub fn normalize_smb_path_for_share(raw: Option<&str>) -> Option<String> {
    let text = raw?;
    if text.trim().is_empty() {
        return None;
    }
    let normalized = text
        .replace('\\', "/")
        .split('/')
        .map(str::trim)
        .filter(|segment| !segment.is_empty() && *segment != ".")
        .collect::<Vec<_>>()
        .join("/");
    if normalized.is_empty() {
        None
    } else {
        Some(normalized)
    }
}

pub fn build_smb_source_spec(
    host: &str,
    share: &str,
    path: Option<&str>,
    username: Option<&str>,
    password: Option<&str>,
) -> Option<SmbSourceSpec> {
    let normalized_host = host.trim().to_ascii_lowercase();
    if normalized_host.is_empty() {
        return None;
    }
    let normalized_share = share.trim().trim_matches('/').trim_matches('\\').to_string();
    let normalized_path = if normalized_share.is_empty() {
        None
    } else {
        normalize_smb_path_for_share(path)
    };
    let (username, password) = if is_legacy_null_credentials(username, password) {
        (None, None)
    } else {
        (trim_to_option(username), trim_to_option(password))
    };
    Some(SmbSourceSpec {
        host: normalized_host,
        share: normalized_share,
        path: normalized_path,
        username,
        password,
    })
}

fn parse_user_info(raw: Option<&str>) -> (Option<String>, Option<String>) {
    let Some(value) = raw.filter(|text| !text.is_empty()) else {
        return (None, None);
    };
    let (user, password) = match value.split_once(':') {
        Some((user, password)) => (Some(user), Some(password)),
        None => (Some(value), None),
    };
    (
        trim_to_option(Some(&java_url_decode(user.unwrap_or_default()))),
        trim_to_option(password.map(java_url_decode).as_deref()),
    )
}

pub fn parse_smb_source_spec(input: &str) -> Option<SmbSourceSpec> {
    let trimmed = input.trim();
    if !trimmed.to_ascii_lowercase().starts_with("smb://") {
        return None;
    }
    let without_scheme = trimmed.split_once("://").map(|(_, rest)| rest)?;
    if without_scheme.is_empty() {
        return None;
    }
    let without_fragment = without_scheme.split('#').next().unwrap_or(without_scheme);
    let authority_and_path = without_fragment
        .split('?')
        .next()
        .unwrap_or(without_fragment);
    let authority = authority_and_path.split('/').next().unwrap_or("").trim();
    let raw_path = authority_and_path
        .split_once('/')
        .map(|(_, rest)| rest)
        .unwrap_or("")
        .trim();
    if authority.is_empty() {
        return None;
    }
    let (user_info, host_part) = match authority.rfind('@') {
        Some(index) => (Some(&authority[..index]), &authority[index + 1..]),
        None => (None, authority),
    };
    let host = host_part
        .trim()
        .trim_start_matches('[')
        .trim_end_matches(']')
        .trim();
    if host.is_empty() {
        return None;
    }
    let segments: Vec<String> = raw_path
        .replace('\\', "/")
        .split('/')
        .map(|segment| java_url_decode(segment).trim().to_string())
        .filter(|segment| !segment.is_empty())
        .collect();
    let share = segments.first().cloned().unwrap_or_default();
    let relative_path = if share.is_empty() {
        None
    } else {
        let joined = segments[1..].join("/");
        if joined.is_empty() {
            None
        } else {
            Some(joined)
        }
    };
    let (username, password) = parse_user_info(user_info);
    build_smb_source_spec(host, &share, relative_path.as_deref(), username.as_deref(), password.as_deref())
}

fn safe_uri_encode(value: &str) -> String {
    java_url_encode(value)
        .replace('+', "%20")
        .replace("%2F", "/")
}

fn authority_host(host: &str) -> String {
    let trimmed = host.trim();
    if trimmed.matches(':').count() == 1
        && trimmed.rsplit_once(':').is_some_and(|(_, port)| port.parse::<u16>().is_ok())
    {
        return trimmed.to_string();
    }
    if trimmed.contains(':') && !trimmed.starts_with('[') && !trimmed.ends_with(']') {
        format!("[{trimmed}]")
    } else {
        trimmed.to_string()
    }
}

fn build_smb_uri(spec: &SmbSourceSpec, include_password: bool) -> String {
    let (username, password) = if is_legacy_null_credentials(spec.username.as_deref(), spec.password.as_deref()) {
        (None, None)
    } else {
        (trim_to_option(spec.username.as_deref()), trim_to_option(spec.password.as_deref()))
    };
    let encoded_user_info = username.map(|user| {
        let mut out = safe_uri_encode(&user);
        if include_password {
            if let Some(secret) = &password {
                out.push(':');
                out.push_str(&safe_uri_encode(secret));
            }
        }
        out
    });
    let authority = match encoded_user_info {
        Some(user_info) => format!("{user_info}@{}", authority_host(&spec.host)),
        None => authority_host(&spec.host),
    };
    let mut path_segments: Vec<String> = Vec::new();
    let share = spec.share.trim();
    if !share.is_empty() {
        path_segments.push(safe_uri_encode(share));
        if let Some(path) = normalize_smb_path_for_share(spec.path.as_deref()) {
            for segment in path.split('/').filter(|segment| !segment.is_empty()) {
                path_segments.push(safe_uri_encode(segment));
            }
        }
    }
    let path = if path_segments.is_empty() {
        String::new()
    } else {
        format!("/{}", path_segments.join("/"))
    };
    format!("smb://{authority}{path}")
}

pub fn build_smb_source_id(spec: &SmbSourceSpec) -> String {
    build_smb_uri(
        &SmbSourceSpec {
            username: None,
            password: None,
            ..spec.clone()
        },
        false,
    )
}

pub fn build_smb_request_uri(spec: &SmbSourceSpec) -> String {
    build_smb_uri(spec, true)
}

pub fn smb_exact_key(spec: &SmbSourceSpec) -> String {
    format!(
        "{}|{}",
        spec.host.trim().to_ascii_lowercase(),
        spec.share.trim().to_ascii_lowercase()
    )
}

pub fn smb_host_key(spec: &SmbSourceSpec) -> String {
    format!("{}|", spec.host.trim().to_ascii_lowercase())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_and_normalizes_smb_ids() {
        let spec = parse_smb_source_spec("smb://user:pass@NAS/Music/Chiptunes/song.mod").unwrap();
        assert_eq!(spec.host, "nas");
        assert_eq!(spec.share, "Music");
        assert_eq!(spec.path.as_deref(), Some("Chiptunes/song.mod"));
        assert_eq!(
            build_smb_source_id(&spec),
            "smb://nas/Music/Chiptunes/song.mod"
        );
        assert_eq!(
            build_smb_request_uri(&spec),
            "smb://user:pass@nas/Music/Chiptunes/song.mod"
        );
    }

    #[test]
    fn encodes_share_segments_and_keeps_illegal_input_out() {
        let spec = build_smb_source_spec("NAS", "/My Share/", Some("a b/song.mod"), None, None)
            .unwrap();
        assert_eq!(spec.share, "My Share");
        assert_eq!(spec.path.as_deref(), Some("a b/song.mod"));
        assert_eq!(
            build_smb_source_id(&spec),
            "smb://nas/My%20Share/a%20b/song.mod"
        );
        assert!(build_smb_source_spec("  ", "share", None, None, None).is_none());
        assert!(parse_smb_source_spec("http://host/share").is_none());
    }

    #[test]
    fn normalizes_share_paths() {
        assert_eq!(
            normalize_smb_path_for_share(Some("\\a\\.\\b//c/")).as_deref(),
            Some("a/b/c")
        );
        assert_eq!(normalize_smb_path_for_share(Some("  ")), None);
    }
}
