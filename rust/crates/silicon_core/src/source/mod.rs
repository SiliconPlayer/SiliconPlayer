pub mod http;
pub mod http_transport;
pub mod smb;

pub use http::{
    build_http_display_uri, build_http_request_uri, build_http_source_id, build_http_source_spec,
    http_authority_key, http_directory_scope, http_scope_matches, normalize_http_directory_path,
    normalize_http_path, parse_http_source_spec, HttpSourceSpec,
};
pub use smb::{
    build_smb_request_uri, build_smb_source_id, build_smb_source_spec, normalize_smb_path_for_share,
    parse_smb_source_spec, smb_exact_key, smb_host_key, SmbSourceSpec,
};
