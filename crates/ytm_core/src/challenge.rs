use std::collections::HashMap;
use std::fs;
use std::path::PathBuf;
use std::time::{Duration, SystemTime, UNIX_EPOCH};

use boa_engine::{Context, Source};
use reqwest::Client;
use serde_json::Value;
use tokio::sync::Mutex;
use url::Url;

use crate::error::YtmError;
use crate::models::ClientProfile;
use crate::vault::player_cache_dir;

const EJS_LIB: &str = include_str!("../resources/ejs/yt.solver.lib.min.js");
const EJS_CORE: &str = include_str!("../resources/ejs/yt.solver.core.min.js");

const PLAYER_TTL_SECS: i64 = 3600;
const FAILURE_BACKOFF_SECS: i64 = 600;
const VARIANT: &str = "tv-player-ias.vflset/tv-player-ias.js";

struct SolverState {
    player_id: Option<String>,
    sts: u64,
    preprocessed_code: Option<String>,
    checked_at_unix: Option<i64>,
    failed_at_unix: Option<i64>,
}

/// Solves `n` and `sig` challenges on signed-in `WEB_REMIX` stream URLs using the
/// vendored `yt-dlp/ejs` solver running in `boa_engine`.
pub struct ChallengeSolver {
    http: Client,
    cache_dir: PathBuf,
    state: Mutex<SolverState>,
}

impl ChallengeSolver {
    pub fn new(http: Client) -> Self {
        Self::with_cache_dir(http, player_cache_dir())
    }

    pub fn with_cache_dir(http: Client, cache_dir: PathBuf) -> Self {
        Self {
            http,
            cache_dir,
            state: Mutex::new(SolverState {
                player_id: None,
                sts: 0,
                preprocessed_code: None,
                checked_at_unix: None,
                failed_at_unix: None,
            }),
        }
    }

    pub async fn signature_timestamp(&self) -> Result<u64, YtmError> {
        self.prepare().await?;
        Ok(self.state.lock().await.sts)
    }

    pub async fn solve(
        &self,
        n_challenges: &[String],
        sig_challenges: &[String],
    ) -> Result<HashMap<String, String>, YtmError> {
        self.prepare().await?;
        let code = self
            .state
            .lock()
            .await
            .preprocessed_code
            .clone()
            .ok_or_else(|| Self::failure("no solvers"))?;
        let n_list = n_challenges.to_vec();
        let s_list = sig_challenges.to_vec();
        tokio::task::spawn_blocking(move || Self::solve_with_code(&code, &n_list, &s_list))
            .await
            .map_err(|e| Self::failure(&e.to_string()))?
    }

    async fn prepare(&self) -> Result<(), YtmError> {
        let now = unix_now();
        {
            let guard = self.state.lock().await;
            if let Some(checked) = guard.checked_at_unix {
                if now - checked < PLAYER_TTL_SECS && guard.preprocessed_code.is_some() {
                    return Ok(());
                }
            }
            if let Some(failed) = guard.failed_at_unix {
                if now - failed < FAILURE_BACKOFF_SECS {
                    return Err(Self::failure("waiting after a failed player preparation"));
                }
            }
        }

        match self.load().await {
            Ok(()) => {
                let mut guard = self.state.lock().await;
                guard.checked_at_unix = Some(unix_now());
                guard.failed_at_unix = None;
                Ok(())
            }
            Err(e) => {
                self.state.lock().await.failed_at_unix = Some(unix_now());
                Err(e)
            }
        }
    }

    async fn load(&self) -> Result<(), YtmError> {
        let iframe_js = self.fetch_text("https://www.youtube.com/iframe_api").await?;
        let id = Self::player_id_in_iframe_api(&iframe_js)
            .ok_or_else(|| Self::failure("no player id"))?;

        {
            let guard = self.state.lock().await;
            if guard.player_id.as_deref() == Some(&id) && guard.preprocessed_code.is_some() {
                return Ok(());
            }
        }

        let cache_file = self.cache_dir.join(format!("{id}.js"));
        let (sts, code) = if let Ok(cached) = fs::read_to_string(&cache_file) {
            if let Some((s, c)) = Self::split_cache(&cached) {
                (s, c)
            } else {
                self.download_and_preprocess(&id, &cache_file).await?
            }
        } else {
            self.download_and_preprocess(&id, &cache_file).await?
        };

        // Validate preprocessed script evaluates cleanly before caching in memory.
        let code_check = code.clone();
        tokio::task::spawn_blocking(move || Self::validate_solvers(&code_check))
            .await
            .map_err(|e| Self::failure(&e.to_string()))??;

        let mut guard = self.state.lock().await;
        guard.player_id = Some(id);
        guard.sts = sts;
        guard.preprocessed_code = Some(code);
        Ok(())
    }

    async fn download_and_preprocess(
        &self,
        id: &str,
        cache_file: &PathBuf,
    ) -> Result<(u64, String), YtmError> {
        let url = format!("https://www.youtube.com/s/player/{id}/{VARIANT}");
        let script = self.fetch_text(&url).await?;
        let sts = Self::signature_timestamp_in(&script)
            .ok_or_else(|| Self::failure(&format!("no STS in player {id}")))?;
        let preprocessed = tokio::task::spawn_blocking(move || Self::preprocess(&script))
            .await
            .map_err(|e| Self::failure(&e.to_string()))??;

        let _ = fs::remove_dir_all(&self.cache_dir);
        let _ = fs::create_dir_all(&self.cache_dir);
        let _ = fs::write(cache_file, format!("{sts}\n{preprocessed}"));
        Ok((sts, preprocessed))
    }

    async fn fetch_text(&self, url: &str) -> Result<String, YtmError> {
        let resp = self
            .http
            .get(url)
            .timeout(Duration::from_secs(30))
            .header("User-Agent", ClientProfile::SAFARI_UA)
            .send()
            .await
            .map_err(|e| YtmError::Transport(e.to_string()))?;
        let status = resp.status().as_u16();
        if status != 200 {
            return Err(YtmError::Http {
                status,
                message: url.to_string(),
            });
        }
        resp.text()
            .await
            .map_err(|e| YtmError::Transport(e.to_string()))
    }

    pub fn player_id_in_iframe_api(script: &str) -> Option<String> {
        let bytes = script.as_bytes();
        let needle = b"player";
        let mut i = 0;
        while i + needle.len() < bytes.len() {
            if &bytes[i..i + needle.len()] == needle {
                let mut j = i + needle.len();
                if bytes.get(j) == Some(&b'\\') {
                    j += 1;
                }
                if bytes.get(j) == Some(&b'/') {
                    j += 1;
                    if j + 8 <= bytes.len() {
                        let candidate = &script[j..j + 8];
                        if candidate.chars().all(|c| c.is_ascii_hexdigit() && !c.is_ascii_uppercase()) {
                            let rest = &bytes[j + 8..];
                            if rest.starts_with(b"/") || rest.starts_with(b"\\/") {
                                return Some(candidate.to_string());
                            }
                        }
                    }
                }
            }
            i += 1;
        }
        None
    }

    pub fn signature_timestamp_in(script: &str) -> Option<u64> {
        for key in ["signatureTimestamp", "sts"] {
            let mut idx = 0;
            while let Some(pos) = script[idx..].find(key) {
                let after = idx + pos + key.len();
                let prev_ok = idx + pos == 0
                    || !script.as_bytes()[idx + pos - 1].is_ascii_alphanumeric();
                if prev_ok {
                    let rest = script[after..].trim_start();
                    if let Some(after_colon) = rest.strip_prefix(':') {
                        let digits: String = after_colon
                            .trim_start()
                            .chars()
                            .take_while(|c| c.is_ascii_digit())
                            .collect();
                        if (5..=8).contains(&digits.len()) {
                            if let Ok(val) = digits.parse::<u64>() {
                                return Some(val);
                            }
                        }
                    }
                }
                idx = after;
            }
        }
        None
    }

    pub fn split_cache(text: &str) -> Option<(u64, String)> {
        let (first, rest) = text.split_once('\n')?;
        let sts = first.trim().parse::<u64>().ok()?;
        Some((sts, rest.to_string()))
    }

    fn init_ejs_context() -> Result<Context, YtmError> {
        let mut ctx = Context::default();
        ctx.eval(Source::from_bytes(EJS_LIB))
            .map_err(|e| Self::failure(&format!("EJS lib: {e}")))?;
        let shim = r#"
            function require(name) {
                const found = (lib && lib.lib ? lib.lib : lib)[name];
                if (!found) { throw new Error("Missing library: " + name); }
                return found;
            }
            if (typeof structuredClone !== "function") {
                globalThis.structuredClone = function(value) {
                    return JSON.parse(JSON.stringify(value));
                };
            }
        "#;
        ctx.eval(Source::from_bytes(shim))
            .map_err(|e| Self::failure(&format!("EJS shim: {e}")))?;
        ctx.eval(Source::from_bytes(EJS_CORE))
            .map_err(|e| Self::failure(&format!("EJS core: {e}")))?;
        Ok(ctx)
    }

    pub fn preprocess(player_script: &str) -> Result<String, YtmError> {
        let mut ctx = Self::init_ejs_context()?;
        let player_json = serde_json::to_string(player_script)
            .map_err(|e| Self::failure(&e.to_string()))?;
        let call = format!(
            "(() => {{ const out = jsc.default({{ type: 'player', player: {player_json}, output_preprocessed: true, requests: [] }}); return out && out.preprocessed_player ? String(out.preprocessed_player) : ''; }})()"
        );
        let res = ctx
            .eval(Source::from_bytes(call.as_bytes()))
            .map_err(|e| Self::failure(&format!("EJS: {e}")))?;
        let code = res
            .to_string(&mut ctx)
            .map_err(|e| Self::failure(&e.to_string()))?
            .to_std_string_escaped();
        if code.is_empty() || code == "undefined" {
            return Err(Self::failure("EJS gave no preprocessed player"));
        }
        Ok(code)
    }

    fn eval_solvers(code: &str) -> Result<Context, YtmError> {
        let mut ctx = Context::default();
        let code_json =
            serde_json::to_string(code).map_err(|e| Self::failure(&e.to_string()))?;
        let setup = format!(
            "var _result = {{ n: null, sig: null }}; Function('_result', {code_json})(_result);"
        );
        ctx.eval(Source::from_bytes(setup.as_bytes()))
            .map_err(|e| Self::failure(&format!("preprocessed player: {e}")))?;
        Ok(ctx)
    }

    pub fn validate_solvers(code: &str) -> Result<(), YtmError> {
        Self::eval_solvers(code).map(|_| ())
    }

    pub fn solve_with_code(
        code: &str,
        n_challenges: &[String],
        sig_challenges: &[String],
    ) -> Result<HashMap<String, String>, YtmError> {
        let mut ctx = Self::eval_solvers(code)?;
        let mut answers = HashMap::new();
        for (name, challenges) in [("n", n_challenges), ("sig", sig_challenges)] {
            for challenge in challenges {
                let arg_json = serde_json::to_string(challenge)
                    .map_err(|e| Self::failure(&e.to_string()))?;
                let expr = format!(
                    "(() => {{ if (typeof _result['{name}'] !== 'function') throw new Error('missing {name} solver'); return String(_result['{name}']({arg_json})); }})()"
                );
                let val = ctx
                    .eval(Source::from_bytes(expr.as_bytes()))
                    .map_err(|e| Self::failure(&format!("{name}: {e}")))?;
                let text = val
                    .to_string(&mut ctx)
                    .map_err(|e| Self::failure(&e.to_string()))?
                    .to_std_string_escaped();
                answers.insert(challenge.clone(), text);
            }
        }
        Ok(answers)
    }

    fn failure(what: &str) -> YtmError {
        YtmError::BadResponse(format!("challenge solver: {what}"))
    }
}

#[derive(Debug, Clone)]
pub struct ChallengedUrl {
    pub url: Url,
    pub n: Option<String>,
    pub sig: Option<String>,
    pub sig_param: String,
}

impl ChallengedUrl {
    pub fn from_format(format: &Value) -> Option<Self> {
        let mut raw = format["url"].as_str().map(str::to_string);
        let mut sig: Option<String> = None;
        let mut sig_param = "sig".to_string();

        if let Some(cipher) = format["signatureCipher"].as_str() {
            let parsed_cipher = Url::parse(&format!("https://example.invalid/?{cipher}")).ok()?;
            for (k, v) in parsed_cipher.query_pairs() {
                match k.as_ref() {
                    "url" => raw = Some(v.into_owned()),
                    "s" => sig = Some(v.into_owned()),
                    "sp" => sig_param = v.into_owned(),
                    _ => {}
                }
            }
        }

        let raw_str = raw?;
        let url = Url::parse(&raw_str).ok()?;
        let n = url
            .query_pairs()
            .find(|(k, _)| k == "n")
            .map(|(_, v)| v.into_owned());

        Some(Self {
            url,
            n,
            sig,
            sig_param,
        })
    }

    pub fn solved(&self, answers: &HashMap<String, String>) -> Option<String> {
        let mut pairs: Vec<(String, String)> = self
            .url
            .query_pairs()
            .map(|(k, v)| (k.into_owned(), v.into_owned()))
            .collect();

        if let Some(ref n_chal) = self.n {
            let answer = answers.get(n_chal)?;
            for (k, v) in &mut pairs {
                if k == "n" {
                    *v = answer.clone();
                }
            }
        }
        if let Some(ref sig_chal) = self.sig {
            let answer = answers.get(sig_chal)?;
            pairs.push((self.sig_param.clone(), answer.clone()));
        }

        let mut out = self.url.clone();
        {
            let mut ser = out.query_pairs_mut();
            ser.clear();
            for (k, v) in pairs {
                ser.append_pair(&k, &v);
            }
        }
        Some(out.to_string())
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
    use serde_json::json;

    #[test]
    fn player_scripts_and_sts_parsing() {
        let iframe = r#"var scriptUrl = 'https:\/\/www.youtube.com\/s\/player\/05692067\/www-widgetapi.vflset\/www-widgetapi.js';"#;
        assert_eq!(
            ChallengeSolver::player_id_in_iframe_api(iframe).as_deref(),
            Some("05692067")
        );
        assert_eq!(ChallengeSolver::player_id_in_iframe_api("nothing here"), None);
        assert_eq!(
            ChallengeSolver::signature_timestamp_in("x={signatureTimestamp:20788,y:1}"),
            Some(20788)
        );
        assert_eq!(
            ChallengeSolver::signature_timestamp_in("sts: 20788001"),
            Some(20788001)
        );
        assert_eq!(
            ChallengeSolver::split_cache("20788\nvar a;\nvar b;"),
            Some((20788, "var a;\nvar b;".into()))
        );
        assert_eq!(ChallengeSolver::split_cache("var a;"), None);
    }

    #[test]
    fn ciphered_url_resolution() {
        let base = "https://rr1---sn-x.googlevideo.com/videoplayback?expire=1796591652&itag=140&sparams=expire%2Citag%2Cn&n=nChallenge&c=WEB_REMIX";
        let encoded_url: String = url::form_urlencoded::byte_serialize(base.as_bytes()).collect();
        let cipher = format!("s=AB%3DCD&sp=sig&url={encoded_url}");
        let link = ChallengedUrl::from_format(&json!({
            "itag": 140,
            "signatureCipher": cipher
        }))
        .expect("ciphered url");
        assert_eq!(link.n.as_deref(), Some("nChallenge"));
        assert_eq!(link.sig.as_deref(), Some("AB=CD"));
        assert_eq!(link.sig_param, "sig");

        let partial = HashMap::from([("nChallenge".into(), "nAnswer".into())]);
        assert!(link.solved(&partial).is_none());

        let full = HashMap::from([
            ("nChallenge".into(), "nAnswer".into()),
            ("AB=CD".into(), "sig/Answer=".into()),
        ]);
        let solved = link.solved(&full).expect("solved url");
        assert_eq!(
            solved,
            "https://rr1---sn-x.googlevideo.com/videoplayback?expire=1796591652&itag=140&sparams=expire%2Citag%2Cn&n=nAnswer&c=WEB_REMIX&sig=sig%2FAnswer%3D"
        );

        let plain = ChallengedUrl::from_format(&json!({ "url": base })).expect("plain url");
        assert!(plain.sig.is_none());
        let plain_solved = plain
            .solved(&HashMap::from([("nChallenge".into(), "x".into())]))
            .expect("plain solved");
        assert!(plain_solved.contains("&n=x&"));
    }

    #[test]
    fn ejs_scripts_load_and_solver_runs_in_boa() {
        let mut ctx = ChallengeSolver::init_ejs_context().expect("ejs loads in boa");
        let has_jsc = ctx
            .eval(Source::from_bytes("typeof jsc.default"))
            .expect("eval typeof")
            .to_string(&mut ctx)
            .unwrap()
            .to_std_string_escaped();
        assert_eq!(has_jsc, "function");

        let code = "_result.n = (x) => 'n_' + x; _result.sig = (s) => s.split('').reverse().join('');";
        let answers = ChallengeSolver::solve_with_code(
            code,
            &["abc".into()],
            &["1234".into()],
        )
        .expect("solve");
        assert_eq!(answers.get("abc").map(String::as_str), Some("n_abc"));
        assert_eq!(answers.get("1234").map(String::as_str), Some("4321"));
    }
}
