use std::fs;
use std::path::{Path, PathBuf};
use std::sync::OnceLock;

use base64::engine::general_purpose::STANDARD;
use base64::Engine;
use serde::{Deserialize, Serialize};

use crate::error::YtmError;

static APP_DATA_DIR_OVERRIDE: OnceLock<PathBuf> = OnceLock::new();

/// Sets the base directory for ytms persisted state and caches (used on Android via Context.filesDir).
pub fn set_app_data_dir_override(path: PathBuf) {
    let _ = APP_DATA_DIR_OVERRIDE.set(path);
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct PersistedSession {
    pub account_id: Option<String>,
    pub name: Option<String>,
    pub handle: Option<String>,
    pub photo: Option<String>,
    pub auth_user: u32,
    pub page_id: Option<String>,
    pub is_premium: Option<bool>,
    /// DPAPI-encrypted UTF-8 cookie header encoded as base64.
    pub encrypted_cookies_b64: String,
}

pub fn app_data_dir() -> PathBuf {
    if let Some(dir) = APP_DATA_DIR_OVERRIDE.get() {
        return dir.clone();
    }
    let base = dirs::data_local_dir().unwrap_or_else(|| PathBuf::from("."));
    base.join("ytms")
}

pub fn session_file_path() -> PathBuf {
    app_data_dir().join("session.json")
}

pub fn player_cache_dir() -> PathBuf {
    app_data_dir().join("cache").join("player")
}

#[cfg(windows)]
pub fn dpapi_protect(plaintext: &[u8]) -> Result<Vec<u8>, YtmError> {
    use std::ptr;
    use windows_sys::Win32::Foundation::LocalFree;
    use windows_sys::Win32::Security::Cryptography::{
        CryptProtectData, CRYPTPROTECT_UI_FORBIDDEN, CRYPT_INTEGER_BLOB,
    };

    if plaintext.is_empty() {
        return Ok(Vec::new());
    }
    let input = CRYPT_INTEGER_BLOB {
        cbData: plaintext.len() as u32,
        pbData: plaintext.as_ptr() as *mut u8,
    };
    let mut output = CRYPT_INTEGER_BLOB {
        cbData: 0,
        pbData: ptr::null_mut(),
    };
    let ok = unsafe {
        CryptProtectData(
            &input,
            ptr::null(),
            ptr::null(),
            ptr::null(),
            ptr::null(),
            CRYPTPROTECT_UI_FORBIDDEN,
            &mut output,
        )
    };
    if ok == 0 || output.pbData.is_null() {
        return Err(YtmError::BadResponse("Windows DPAPI encryption failed".into()));
    }
    let encrypted = unsafe { std::slice::from_raw_parts(output.pbData, output.cbData as usize) }.to_vec();
    unsafe {
        LocalFree(output.pbData as *mut core::ffi::c_void);
    }
    Ok(encrypted)
}

#[cfg(windows)]
pub fn dpapi_unprotect(ciphertext: &[u8]) -> Result<Vec<u8>, YtmError> {
    use std::ptr;
    use windows_sys::Win32::Foundation::LocalFree;
    use windows_sys::Win32::Security::Cryptography::{
        CryptUnprotectData, CRYPTPROTECT_UI_FORBIDDEN, CRYPT_INTEGER_BLOB,
    };

    if ciphertext.is_empty() {
        return Ok(Vec::new());
    }
    let input = CRYPT_INTEGER_BLOB {
        cbData: ciphertext.len() as u32,
        pbData: ciphertext.as_ptr() as *mut u8,
    };
    let mut output = CRYPT_INTEGER_BLOB {
        cbData: 0,
        pbData: ptr::null_mut(),
    };
    let ok = unsafe {
        CryptUnprotectData(
            &input,
            ptr::null_mut(),
            ptr::null(),
            ptr::null(),
            ptr::null(),
            CRYPTPROTECT_UI_FORBIDDEN,
            &mut output,
        )
    };
    if ok == 0 || output.pbData.is_null() {
        return Err(YtmError::SignedOut);
    }
    let decrypted = unsafe { std::slice::from_raw_parts(output.pbData, output.cbData as usize) }.to_vec();
    unsafe {
        LocalFree(output.pbData as *mut core::ffi::c_void);
    }
    Ok(decrypted)
}

#[cfg(target_os = "android")]
pub fn dpapi_protect(_plaintext: &[u8]) -> Result<Vec<u8>, YtmError> {
    Err(YtmError::BadResponse(
        "Use AndroidKeyStore vault on Android".into(),
    ))
}

#[cfg(target_os = "android")]
pub fn dpapi_unprotect(_ciphertext: &[u8]) -> Result<Vec<u8>, YtmError> {
    Err(YtmError::BadResponse(
        "Use AndroidKeyStore vault on Android".into(),
    ))
}

#[cfg(not(any(windows, target_os = "android")))]
pub fn dpapi_protect(plaintext: &[u8]) -> Result<Vec<u8>, YtmError> {
    Ok(plaintext.to_vec())
}

#[cfg(not(any(windows, target_os = "android")))]
pub fn dpapi_unprotect(ciphertext: &[u8]) -> Result<Vec<u8>, YtmError> {
    Ok(ciphertext.to_vec())
}

pub fn encrypt_cookie_string(cookies: &str) -> Result<String, YtmError> {
    let protected = dpapi_protect(cookies.as_bytes())?;
    Ok(STANDARD.encode(protected))
}

pub fn decrypt_cookie_string(b64: &str) -> Result<String, YtmError> {
    let bytes = STANDARD
        .decode(b64.trim())
        .map_err(|_| YtmError::SignedOut)?;
    let plain = dpapi_unprotect(&bytes)?;
    String::from_utf8(plain).map_err(|_| YtmError::SignedOut)
}

pub fn save_persisted_session_to(path: &Path, session: &PersistedSession) -> Result<(), YtmError> {
    if let Some(parent) = path.parent() {
        fs::create_dir_all(parent).map_err(|e| YtmError::Transport(e.to_string()))?;
    }
    let json = serde_json::to_string_pretty(session)
        .map_err(|e| YtmError::BadResponse(e.to_string()))?;
    fs::write(path, json).map_err(|e| YtmError::Transport(e.to_string()))
}

pub fn load_persisted_session_from(path: &Path) -> Result<Option<PersistedSession>, YtmError> {
    if !path.exists() {
        return Ok(None);
    }
    let raw = fs::read_to_string(path).map_err(|e| YtmError::Transport(e.to_string()))?;
    let parsed = serde_json::from_str(&raw).map_err(|_| YtmError::SignedOut)?;
    Ok(Some(parsed))
}

pub fn clear_persisted_session_at(path: &Path) {
    let _ = fs::remove_file(path);
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn dpapi_roundtrip_and_no_plaintext_on_disk() {
        let secret = "SAPISID=secret_value_123; __Secure-1PAPISID=abc";
        let enc = encrypt_cookie_string(secret).expect("dpapi encrypt");
        assert!(!enc.contains("secret_value_123"));
        let dec = decrypt_cookie_string(&enc).expect("dpapi decrypt");
        assert_eq!(dec, secret);

        let dir = std::env::temp_dir().join(format!("ytms_vault_test_{}", std::process::id()));
        let path = dir.join("session.json");
        let record = PersistedSession {
            account_id: Some("123".into()),
            name: Some("Test".into()),
            handle: Some("@test".into()),
            photo: None,
            auth_user: 0,
            page_id: None,
            is_premium: Some(true),
            encrypted_cookies_b64: enc,
        };
        save_persisted_session_to(&path, &record).expect("save session");
        let raw = fs::read_to_string(&path).expect("read raw file");
        assert!(!raw.contains("secret_value_123"));
        let loaded = load_persisted_session_from(&path)
            .expect("load session")
            .expect("some session");
        assert_eq!(loaded, record);
        assert_eq!(
            decrypt_cookie_string(&loaded.encrypted_cookies_b64).unwrap(),
            secret
        );
        clear_persisted_session_at(&path);
        let _ = fs::remove_dir_all(&dir);
    }
}
