//! Platform-neutral core logic for SiliconPlayer.

pub const CORE_NAME: &str = "silicon_core";

pub fn version() -> &'static str {
    env!("CARGO_PKG_VERSION")
}

/// Simple runtime health check exposed through JNI to verify the library load path.
pub fn health_check() -> String {
    format!("ok:{CORE_NAME} {}", version())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn health_check_reports_name_and_version() {
        assert_eq!(health_check(), format!("ok:silicon_core {}", version()));
    }
}
