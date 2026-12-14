//! Core YouTube Music protocol, stream resolver, and audio engine for ytms-desktop.

#[cfg(feature = "desktop-audio")]
pub mod audio;
pub mod challenge;
pub mod error;
pub mod innertube;
pub mod models;
pub mod pages;
pub mod session;
pub mod streams;
pub mod vault;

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
