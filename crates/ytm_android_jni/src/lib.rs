//! Native JNI bridge exposing `ytm_core` to the Android Kotlin shell (`me.kasvith.ytms.android`).
//!
//! Security boundary: cookies, tokens, and user session details must never be logged here.

use std::path::PathBuf;
use std::sync::{Arc, OnceLock};

use jni::objects::{JClass, JString};
use jni::sys::jstring;
use jni::JNIEnv;
use serde_json::json;
use tokio::runtime::Runtime;
use ytm_core::innertube::YtmClient;
use ytm_core::models::RequestContext;
use ytm_core::vault::set_app_data_dir_override;

static RUNTIME: OnceLock<Runtime> = OnceLock::new();
static CLIENT: OnceLock<Arc<YtmClient>> = OnceLock::new();

fn runtime() -> &'static Runtime {
    RUNTIME.get_or_init(|| {
        tokio::runtime::Builder::new_multi_thread()
            .enable_all()
            .build()
            .expect("tokio runtime builds")
    })
}

fn client() -> &'static Arc<YtmClient> {
    CLIENT.get_or_init(|| Arc::new(YtmClient::new(RequestContext::default())))
}

fn to_jstring(env: &JNIEnv, value: &str) -> jstring {
    match env.new_string(value) {
        Ok(s) => s.into_raw(),
        Err(_) => std::ptr::null_mut(),
    }
}

fn get_string(env: &mut JNIEnv, input: &JString) -> Result<String, String> {
    env.get_string(input)
        .map(|s| s.into())
        .map_err(|e| format!("Invalid JNI string: {e}"))
}

#[no_mangle]
pub extern "system" fn Java_me_kasvith_ytms_android_bridge_NativeCore_init(
    mut env: JNIEnv,
    _class: JClass,
    app_data_dir: JString,
) -> jstring {
    match get_string(&mut env, &app_data_dir) {
        Ok(dir) => {
            set_app_data_dir_override(PathBuf::from(&dir));
            let _ = runtime();
            let _ = client();
            let payload = json!({
                "ok": true,
                "data": {
                    "initialized": true,
                    "appDataDir": dir,
                    "arch": std::env::consts::ARCH
                }
            })
            .to_string();
            to_jstring(&env, &payload)
        }
        Err(err) => {
            let payload = json!({
                "ok": false,
                "error": err
            })
            .to_string();
            to_jstring(&env, &payload)
        }
    }
}

#[no_mangle]
pub extern "system" fn Java_me_kasvith_ytms_android_bridge_NativeCore_coreInfo(
    env: JNIEnv,
    _class: JClass,
) -> jstring {
    let info = ytm_core::core_info();
    let payload = json!({
        "ok": true,
        "data": {
            "crateName": info.crate_name,
            "version": info.version,
            "arch": std::env::consts::ARCH,
            "os": std::env::consts::OS,
        }
    })
    .to_string();
    to_jstring(&env, &payload)
}
