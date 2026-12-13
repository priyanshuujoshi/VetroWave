use std::sync::Arc;
use std::time::{Duration, SystemTime, UNIX_EPOCH};

use cookie::Cookie;
use reqwest::header::HeaderMap;
use reqwest::Client;
use sha1::{Digest, Sha1};
use tokio::sync::Mutex;

use crate::error::YtmError;
use crate::models::ClientProfile;

pub const ROTATION_INTERVAL: Duration = Duration::from_secs(10 * 60);
pub const ROTATION_DEBOUNCE_SECS: i64 = 60;

type CookieChangeCallback = Arc<dyn Fn(&str) + Send + Sync>;

struct SessionState {
    jar: Vec<(String, String)>,
    rotated_at_unix: Option<i64>,
}

/// Signed-in Google session: holds the cookie jar, signs InnerTube requests with
/// `SAPISIDHASH`, merges every `Set-Cookie` back, and rotates via `RotateCookies`.
pub struct YouTubeSession {
    state: Mutex<SessionState>,
    auth_user: u32,
    page_id: Option<String>,
    http: Client,
    on_cookies_changed: CookieChangeCallback,
}

impl YouTubeSession {
    pub fn new(
        cookies: &str,
        auth_user: u32,
        page_id: Option<String>,
        http: Client,
        on_cookies_changed: CookieChangeCallback,
    ) -> Self {
        Self {
            state: Mutex::new(SessionState {
                jar: Self::parse(cookies),
                rotated_at_unix: None,
            }),
            auth_user,
            page_id,
            http,
            on_cookies_changed,
        }
    }

    pub fn auth_user(&self) -> u32 {
        self.auth_user
    }

    pub fn page_id(&self) -> Option<&str> {
        self.page_id.as_deref()
    }

    pub async fn cookie_header(&self) -> String {
        let guard = self.state.lock().await;
        Self::format_jar(&guard.jar)
    }

    fn format_jar(jar: &[(String, String)]) -> String {
        jar.iter()
            .map(|(k, v)| format!("{k}={v}"))
            .collect::<Vec<_>>()
            .join("; ")
    }

    pub async fn headers(&self, origin: &str) -> Result<Vec<(String, String)>, YtmError> {
        let guard = self.state.lock().await;
        let now = unix_now();
        let auth = Self::authorization(&guard.jar, origin, now)?;
        let mut out = vec![
            ("Cookie".to_string(), Self::format_jar(&guard.jar)),
            ("Authorization".to_string(), auth),
            ("X-Goog-AuthUser".to_string(), self.auth_user.to_string()),
        ];
        if let Some(ref pid) = self.page_id {
            out.push(("X-Goog-PageId".to_string(), pid.clone()));
        }
        Ok(out)
    }

    pub async fn received_headers(&self, headers: &HeaderMap) {
        let values: Vec<String> = headers
            .get_all(reqwest::header::SET_COOKIE)
            .iter()
            .filter_map(|v| v.to_str().ok().map(str::to_string))
            .collect();
        if !values.is_empty() {
            self.merge_set_cookie_lines(&values).await;
        }
    }

    pub async fn merge_set_cookie_lines(&self, lines: &[String]) {
        let now_offset = cookie::time::OffsetDateTime::now_utc();
        let mut parsed_cookies = Vec::new();
        for line in lines {
            if let Ok(c) = Cookie::parse(line.as_str()) {
                parsed_cookies.push(c.into_owned());
            }
        }
        if parsed_cookies.is_empty() {
            return;
        }

        let updated_header = {
            let mut guard = self.state.lock().await;
            let mut changed = false;
            for c in parsed_cookies {
                let domain = c.domain().unwrap_or("");
                let wide = domain == ".youtube.com" || domain == "youtube.com";
                let expired_max_age = c
                    .max_age()
                    .map(|d| d <= cookie::time::Duration::ZERO)
                    .unwrap_or(false);
                let expired_date = match c.expires() {
                    Some(cookie::Expiration::DateTime(dt)) => dt <= now_offset,
                    _ => false,
                };
                let deleted = c.value().is_empty() || expired_max_age || expired_date;
                if !wide || deleted {
                    continue;
                }
                if let Some(existing) = guard.jar.iter_mut().find(|(k, _)| k == c.name()) {
                    if existing.1 != c.value() {
                        existing.1 = c.value().to_string();
                        changed = true;
                    }
                } else {
                    guard.jar.push((c.name().to_string(), c.value().to_string()));
                    changed = true;
                }
            }
            if changed {
                Some(Self::format_jar(&guard.jar))
            } else {
                None
            }
        };

        if let Some(header) = updated_header {
            (self.on_cookies_changed)(&header);
        }
    }

    pub async fn rotate_cookies(&self) -> Result<(), YtmError> {
        let now = unix_now();
        {
            let guard = self.state.lock().await;
            if let Some(last) = guard.rotated_at_unix {
                if now - last < ROTATION_DEBOUNCE_SECS {
                    return Ok(());
                }
            }
        }
        let origin = "https://accounts.youtube.com";
        let cookie_hdr = self.cookie_header().await;
        let resp = self
            .http
            .post(format!("{origin}/RotateCookies"))
            .header("User-Agent", ClientProfile::SAFARI_UA)
            .header("Origin", origin)
            .header("Content-Type", "application/json")
            .header("Cookie", cookie_hdr)
            .body(r#"[000,"-0000000000000000000"]"#)
            .send()
            .await
            .map_err(|e| YtmError::Transport(e.to_string()))?;

        let status = resp.status().as_u16();
        if status == 401 {
            return Err(YtmError::SignedOut);
        }
        if !(200..300).contains(&status) {
            return Err(YtmError::Http {
                status,
                message: String::new(),
            });
        }
        self.received_headers(resp.headers()).await;
        self.state.lock().await.rotated_at_unix = Some(unix_now());
        Ok(())
    }

    pub fn parse(header: &str) -> Vec<(String, String)> {
        header
            .split(';')
            .filter_map(|pair| {
                let trimmed = pair.trim();
                let (name, val) = trimmed.split_once('=')?;
                let name = name.trim();
                if name.is_empty() {
                    return None;
                }
                Some((name.to_string(), val.trim().to_string()))
            })
            .collect()
    }

    pub fn authorization(
        cookies: &[(String, String)],
        origin: &str,
        timestamp_unix: i64,
    ) -> Result<String, YtmError> {
        const SCHEMES: [(&str, &str); 3] = [
            ("SAPISIDHASH", "SAPISID"),
            ("SAPISID1PHASH", "__Secure-1PAPISID"),
            ("SAPISID3PHASH", "__Secure-3PAPISID"),
        ];
        let mut parts = Vec::new();
        for (scheme, cookie_name) in SCHEMES {
            if let Some((_, sid)) = cookies.iter().find(|(k, _)| k == cookie_name) {
                let input = format!("{timestamp_unix} {sid} {origin}");
                let mut hasher = Sha1::new();
                hasher.update(input.as_bytes());
                let digest = hasher.finalize();
                let hex: String = digest.iter().map(|b| format!("{b:02x}")).collect();
                parts.push(format!("{scheme} {timestamp_unix}_{hex}"));
            }
        }
        if parts.is_empty() {
            return Err(YtmError::SignedOut);
        }
        Ok(parts.join(" "))
    }
}

fn unix_now() -> i64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_secs() as i64)
        .unwrap_or(0)
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::sync::Mutex as StdMutex;

    const TEST_COOKIES: &str = "SOCS=CAISAiAD; SID=sid; SAPISID=abcDEF123/ghiJKL-456; __Secure-1PAPISID=onePAPISID_value; __Secure-3PAPISID=threePAPISID_value; SIDCC=old";

    #[test]
    fn sapisid_hash_matches_reference() {
        let jar = YouTubeSession::parse(TEST_COOKIES);
        let header = YouTubeSession::authorization(&jar, "https://music.youtube.com", 1_700_000_000)
            .expect("sapisid hash");
        assert_eq!(
            header,
            "SAPISIDHASH 1700000000_920661c8c7a1c70b758683d77e1eb63c39cbaa9d \
             SAPISID1PHASH 1700000000_ca63c3830d38401a95371d73a69868c8852abe52 \
             SAPISID3PHASH 1700000000_99b967d232ea8c95c276cf84d6d2bd71caa98e62"
        );
        let err = YouTubeSession::authorization(&YouTubeSession::parse("SOCS=x"), "o", 1_700_000_000);
        assert_eq!(err, Err(YtmError::SignedOut));
    }

    #[tokio::test]
    async fn headers_include_cookie_auth_user_and_page_id() {
        let session = YouTubeSession::new(
            TEST_COOKIES,
            1,
            Some("123".into()),
            Client::new(),
            Arc::new(|_| {}),
        );
        let hdrs = session
            .headers("https://music.youtube.com")
            .await
            .expect("headers");
        let get = |name: &str| hdrs.iter().find(|(k, _)| k == name).map(|(_, v)| v.as_str());
        assert_eq!(get("Cookie"), Some(TEST_COOKIES));
        assert!(get("Authorization")
            .unwrap()
            .starts_with("SAPISIDHASH "));
        assert_eq!(get("X-Goog-AuthUser"), Some("1"));
        assert_eq!(get("X-Goog-PageId"), Some("123"));
    }

    #[tokio::test]
    async fn set_cookie_merging_matches_reference() {
        let changes: Arc<StdMutex<Vec<String>>> = Arc::new(StdMutex::new(Vec::new()));
        let changes_clone = Arc::clone(&changes);
        let session = YouTubeSession::new(
            TEST_COOKIES,
            0,
            None,
            Client::new(),
            Arc::new(move |hdr| {
                changes_clone.lock().unwrap().push(hdr.to_string());
            }),
        );
        let later = "Wed, 09 Jun 2100 10:18:14 GMT";
        let lines = vec![
            format!("SIDCC=new; expires={later}; path=/; domain=.youtube.com; priority=high"),
            format!("__Secure-1PSIDTS=ts1; expires={later}; path=/; domain=.youtube.com; Secure; HttpOnly"),
            format!("SID=; expires={later}; path=/; domain=.youtube.com"),
            "SAPISID=gone; Max-Age=0; path=/; domain=.youtube.com".to_string(),
            format!("NID=other; expires={later}; path=/; domain=.google.com"),
            "YSC=hostonly; path=/".to_string(),
        ];
        session.merge_set_cookie_lines(&lines).await;
        let expected = "SOCS=CAISAiAD; SID=sid; SAPISID=abcDEF123/ghiJKL-456; __Secure-1PAPISID=onePAPISID_value; __Secure-3PAPISID=threePAPISID_value; SIDCC=new; __Secure-1PSIDTS=ts1";
        assert_eq!(session.cookie_header().await, expected);
        assert_eq!(*changes.lock().unwrap(), vec![expected.to_string()]);

        // Merging identical cookies again emits no callback.
        session.merge_set_cookie_lines(&lines).await;
        assert_eq!(changes.lock().unwrap().len(), 1);
    }
}
