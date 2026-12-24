package com.example.licensing

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Coffre-fort local chiffré via Android Keystore (AES-256-GCM) :
 * - Chiffre le jeton bot_token afin qu'il ne reste jamais exposé en clair sur l'appareil.
 * - Calcule une empreinte anonymisée SHA-256 sans exposer le code d'activation ni l'ANDROID_ID brut.
 */
class PrTurboSecureVault(context: Context) {
  private val appContext = context.applicationContext
  private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

  val isHardwareKeystoreReady: Boolean
    get() = runCatching { getOrCreateSecretKey() != null }.getOrDefault(false)

  fun saveBotToken(rawToken: String) {
    val clean = rawToken.trim()
    if (clean.isEmpty()) {
      clearBotToken()
      return
    }
    val encrypted = encryptString(clean)
    if (encrypted != null) {
      prefs.edit().putString(KEY_ENC_BOT_TOKEN, encrypted).commit()
    }
  }

  fun loadBotToken(): String {
    val stored = prefs.getString(KEY_ENC_BOT_TOKEN, null) ?: return ""
    return decryptString(stored).orEmpty()
  }

  fun clearBotToken() {
    prefs.edit().remove(KEY_ENC_BOT_TOKEN).commit()
  }

  fun saveMaskedCode(code: String) {
    val clean = code.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }.take(12)
    val masked = if (clean.length == 12) {
      "${clean.substring(0, 4)}-****-${clean.substring(8)}"
    } else {
      "ACTIVÉ"
    }
    prefs.edit().putString(KEY_MASKED_CODE, masked).commit()
  }

  fun loadMaskedCode(): String = prefs.getString(KEY_MASKED_CODE, "").orEmpty()

  fun computeDeviceFingerprint(): String {
    val androidId = runCatching {
      android.provider.Settings.Secure.getString(
        appContext.contentResolver,
        android.provider.Settings.Secure.ANDROID_ID,
      )
    }.getOrNull().orEmpty()
    val seed = "${appContext.packageName}|${Build.BRAND}|${Build.MODEL}|$androidId"
    val digest = MessageDigest.getInstance("SHA-256").digest(seed.toByteArray(Charsets.UTF_8))
    return digest.joinToString("") { "%02x".format(it) }.take(32)
  }

  private fun getOrCreateSecretKey(): SecretKey? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return null
    return runCatching {
      val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
      val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
      if (existing != null) return@runCatching existing

      val spec = KeyGenParameterSpec.Builder(
        KEY_ALIAS,
        KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
      )
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        .setKeySize(256)
        .build()

      KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER).run {
        init(spec)
        generateKey()
      }
    }.getOrNull()
  }

  private fun encryptString(plainText: String): String? = runCatching {
    val key = getOrCreateSecretKey() ?: return@runCatching null
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.ENCRYPT_MODE, key)
    val iv = cipher.iv
    val ct = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
    val combined = ByteArray(1 + iv.size + ct.size)
    combined[0] = iv.size.toByte()
    System.arraycopy(iv, 0, combined, 1, iv.size)
    System.arraycopy(ct, 0, combined, 1 + iv.size, ct.size)
    Base64.encodeToString(combined, Base64.NO_WRAP)
  }.getOrNull()

  private fun decryptString(encoded: String): String? = runCatching {
    val key = getOrCreateSecretKey() ?: return@runCatching null
    val combined = Base64.decode(encoded, Base64.NO_WRAP)
    if (combined.size < 14) return@runCatching null
    val ivLen = combined[0].toInt() and 0xFF
    if (combined.size <= 1 + ivLen) return@runCatching null
    val iv = combined.copyOfRange(1, 1 + ivLen)
    val ct = combined.copyOfRange(1 + ivLen, combined.size)
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
    String(cipher.doFinal(ct), Charsets.UTF_8)
  }.getOrNull()

  companion object {
    private const val PREFS_NAME = "prturbo_secure_vault"
    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEY_ALIAS = "prturbo_token_aes_gcm_v1"
    private const val KEY_ENC_BOT_TOKEN = "enc_bot_token"
    private const val KEY_MASKED_CODE = "masked_code"
  }
}
