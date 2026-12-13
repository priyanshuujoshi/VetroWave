use serde::Serialize;

#[derive(Serialize)]
struct AppInfo {
    name: &'static str,
    version: &'static str,
    backend: &'static str,
}

#[tauri::command]
fn app_info() -> AppInfo {
    let core = ytm_core::core_info();
    AppInfo {
        name: "ytms",
        version: core.version,
        backend: core.crate_name,
    }
}

#[cfg_attr(mobile, tauri::mobile_entry_point)]
pub fn run() {
    tauri::Builder::default()
        .invoke_handler(tauri::generate_handler![app_info])
        .run(tauri::generate_context!())
        .expect("error while running tauri application");
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn app_info_matches_core() {
        let info = app_info();
        assert_eq!(info.name, "ytms");
        assert_eq!(info.backend, "ytm_core");
    }
}
