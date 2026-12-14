package me.kasvith.ytms.android.auth

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import me.kasvith.ytms.android.model.AccountBundle

@Serializable
data class EncryptedSessionRecord(
  val accountId: String? = null,
  val name: String? = null,
  val handle: String? = null,
  val photo: String? = null,
  val authUser: Int = 0,
  val pageId: String? = null,
  val isPremium: Boolean? = null,
  val ivB64: String,
  val ciphertextB64: String,
)

data class DecryptedSession(
  val cookies: String,
  val authUser: Int,
  val pageId: String?,
  val name: String?,
  val handle: String?,
  val photo: String?,
  val isPremium: Boolean?,
)

/**
 * Hardware-backed Android Keystore AES-256-GCM cookie vault.
 * Plaintext cookies are never written to disk or logged.
 */
object AndroidSecureVault {
  private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
  private const val KEY_ALIAS = "vetrowave_cookie_vault_v1"
  private const val TRANSFORMATION = "AES/GCM/NoPadding"
  private const val GCM_TAG_BITS = 128
  private const val SESSION_FILE = "vetrowave_session.json"

  private val json = Json {
    ignoreUnknownKeys = true
    prettyPrint = true
  }

  private fun sessionFile(context: Context): File =
    File(context.applicationContext.filesDir, SESSION_FILE)

  private fun getOrCreateKey(): SecretKey {
    val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
    val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
    if (existing != null) return existing

    val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
    val spec =
      KeyGenParameterSpec.Builder(
        KEY_ALIAS,
        KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
      )
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        .setKeySize(256)
        .build()
    gen.init(spec)
    return gen.generateKey()
  }

  internal fun encryptGcm(secretKey: SecretKey, plaintext: ByteArray): Pair<String, String> {
    val cipher = Cipher.getInstance(TRANSFORMATION)
    cipher.init(Cipher.ENCRYPT_MODE, secretKey)
    val ciphertext = cipher.doFinal(plaintext)
    val iv = cipher.iv
    return Base64.encodeToString(iv, Base64.NO_WRAP) to
      Base64.encodeToString(ciphertext, Base64.NO_WRAP)
  }

  internal fun decryptGcm(secretKey: SecretKey, ivB64: String, ciphertextB64: String): ByteArray {
    val iv = Base64.decode(ivB64, Base64.NO_WRAP)
    val ciphertext = Base64.decode(ciphertextB64, Base64.NO_WRAP)
    val cipher = Cipher.getInstance(TRANSFORMATION)
    cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
    return cipher.doFinal(ciphertext)
  }

  @Synchronized
  fun saveSession(
    context: Context,
    cookies: String,
    authUser: Int,
    pageId: String?,
    bundle: AccountBundle,
  ) {
    val key = getOrCreateKey()
    val (ivB64, ciphertextB64) = encryptGcm(key, cookies.toByteArray(Charsets.UTF_8))
    val record =
      EncryptedSessionRecord(
        accountId = bundle.accounts.accountId,
        name = bundle.info.name,
        handle = bundle.info.handle,
        photo = bundle.info.photo,
        authUser = authUser,
        pageId = pageId,
        isPremium = bundle.info.isPremium,
        ivB64 = ivB64,
        ciphertextB64 = ciphertextB64,
      )
    sessionFile(context).writeText(json.encodeToString(EncryptedSessionRecord.serializer(), record))
  }

  @Synchronized
  fun updateCookies(context: Context, updatedCookies: String) {
    val file = sessionFile(context)
    if (!file.exists()) return
    val current =
      runCatching {
        json.decodeFromString(EncryptedSessionRecord.serializer(), file.readText())
      }.getOrNull() ?: return
    val key = getOrCreateKey()
    val (ivB64, ciphertextB64) = encryptGcm(key, updatedCookies.toByteArray(Charsets.UTF_8))
    val updated = current.copy(ivB64 = ivB64, ciphertextB64 = ciphertextB64)
    file.writeText(json.encodeToString(EncryptedSessionRecord.serializer(), updated))
  }

  @Synchronized
  fun loadSession(context: Context): DecryptedSession? {
    val file = sessionFile(context)
    if (!file.exists()) return null
    val record =
      runCatching {
        json.decodeFromString(EncryptedSessionRecord.serializer(), file.readText())
      }.getOrNull() ?: return null
    val key = getOrCreateKey()
    val cookiesBytes =
      runCatching { decryptGcm(key, record.ivB64, record.ciphertextB64) }.getOrNull()
        ?: return null
    val cookies = cookiesBytes.toString(Charsets.UTF_8)
    if (cookies.isBlank()) return null
    return DecryptedSession(
      cookies = cookies,
      authUser = record.authUser,
      pageId = record.pageId,
      name = record.name,
      handle = record.handle,
      photo = record.photo,
      isPremium = record.isPremium,
    )
  }

  @Synchronized
  fun clearSession(context: Context) {
    val file = sessionFile(context)
    if (file.exists()) {
      file.delete()
    }
  }
}
