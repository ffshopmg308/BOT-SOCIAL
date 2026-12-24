package com.example.afree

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
 * - Chiffre le bot_token en local afin qu'il ne soit jamais stocké en clair dans SharedPreferences.
 * - Fournit l'empreinte d'appareil anonymisée (SHA-256) sans jamais exposer le code d'activation en clair.
 */
class AFreeSecureVault(context: Context) {
  private val appContext = context.applicationContext
  private val prefs = appContext.getSharedPreferences("afree_secure_vault", Context.MODE_PRIVATE)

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
    val clean = code.uppercase().replace(Regex("[^A-Z0-9]"), "")
    val masked = if (clean.length == 12) {
      "${clean.substring(0, 4)}-****-${clean.substring(8)}"
    } else {
      "ACTIVÉ"
    }
    prefs.edit().putString(KEY_MASKED_CODE, masked).commit()
  }

  fun loadMaskedCode(): String = prefs.getString(KEY_MASKED_CODE, "MODE-LOCAL").orEmpty()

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
    "${Base64.encodeToString(iv, Base64.NO_WRAP)}:${Base64.encodeToString(ct, Base64.NO_WRAP)}"
  }.getOrNull()

  private fun decryptString(payload: String): String? = runCatching {
    val parts = payload.split(':')
    if (parts.size != 2) return@runCatching null
    val key = getOrCreateSecretKey() ?: return@runCatching null
    val iv = Base64.decode(parts[0], Base64.NO_WRAP)
    val ct = Base64.decode(parts[1], Base64.NO_WRAP)
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
    String(cipher.doFinal(ct), Charsets.UTF_8)
  }.getOrNull()

  private companion object {
    const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    const val KEY_ALIAS = "afree_bot_vault_key_v1"
    const val KEY_ENC_BOT_TOKEN = "enc_bot_token"
    const val KEY_MASKED_CODE = "masked_code"
  }
}
