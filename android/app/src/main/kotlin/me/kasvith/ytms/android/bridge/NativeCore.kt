package me.kasvith.ytms.android.bridge

import android.content.Context
import org.json.JSONObject

data class CoreInfoResult(
  val ok: Boolean,
  val crateName: String = "",
  val version: String = "",
  val arch: String = "",
  val os: String = "",
  val appDataDir: String = "",
  val error: String? = null,
)

/**
 * JNI gateway to the Rust `ytm_core` library compiled as `libytm_android_jni.so`.
 */
object NativeCore {
  @Volatile private var libraryLoaded = false
  @Volatile private var initialized = false

  private fun ensureLibraryLoaded() {
    if (!libraryLoaded) {
      synchronized(this) {
        if (!libraryLoaded) {
          System.loadLibrary("ytm_android_jni")
          libraryLoaded = true
        }
      }
    }
  }

  private external fun init(appDataDir: String): String
  private external fun coreInfo(): String

  fun ensureInitialized(context: Context): CoreInfoResult {
    return try {
      ensureLibraryLoaded()
      val dir = context.filesDir.absolutePath
      if (!initialized) {
        val initJson = JSONObject(init(dir))
        if (!initJson.optBoolean("ok", false)) {
          return CoreInfoResult(
            ok = false,
            error = initJson.optString("error", "Failed to initialize Rust ytm_core"),
          )
        }
        initialized = true
      }
      val infoJson = JSONObject(coreInfo())
      if (!infoJson.optBoolean("ok", false)) {
        return CoreInfoResult(
          ok = false,
          error = infoJson.optString("error", "coreInfo returned error"),
        )
      }
      val data = infoJson.getJSONObject("data")
      CoreInfoResult(
        ok = true,
        crateName = data.optString("crateName"),
        version = data.optString("version"),
        arch = data.optString("arch"),
        os = data.optString("os"),
        appDataDir = dir,
      )
    } catch (t: Throwable) {
      CoreInfoResult(ok = false, error = t.message ?: t::class.java.simpleName)
    }
  }
}
