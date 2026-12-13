//! Core YouTube Music protocol and parser crate for ytms-desktop.

/// Metadata returned for shell health checks.
#[derive(Debug, Clone, PartialEq, Eq, serde::Serialize)]
pub struct CoreInfo {
    pub crate_name: &'static str,
    pub version: &'static str,
}

/// Returns basic crate identification.
pub fn core_info() -> CoreInfo {
    CoreInfo {
        crate_name: env!("CARGO_PKG_NAME"),
        version: env!("CARGO_PKG_VERSION"),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn reports_core_info() {
        let info = core_info();
        assert_eq!(info.crate_name, "ytm_core");
        assert_eq!(info.version, "0.1.0");
    }
}
