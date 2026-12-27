package com.example.licensing

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.example.R
import com.example.automation.CrashLogStore
import com.example.automation.LogCategory
import com.example.automation.LogLevel
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory

private const val TAG = "AppCheckInit"

private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"

object AppCheckInitStatus {
  @Volatile
  var isFirebaseInitialized: Boolean = false
    internal set

  @Volatile
  var isAppCheckConfigured: Boolean = false
    internal set

  @Volatile
  var buildMode: String = if (BuildConfig.DEBUG) "DEBUG" else "RELEASE"
    internal set

  @Volatile
  var hasDebugIntentToken: Boolean = false
    internal set

  @Volatile
  var diagnosticError: String? = null
    internal set

  @Volatile
  var tokenPreflightError: String? = null
    internal set

  @Volatile
  var signingSha256: String = ""
    internal set

  fun formatAppCheckDiagnosticSuffix(): String {
    val preflight = tokenPreflightError
    return buildString {
      if (!preflight.isNullOrBlank()) {
        append(" (Pré-vérif SDK : ").append(preflight).append(')')
      }
      if (signingSha256.isNotBlank()) {
        append(" • SHA-256 APK : ").append(signingSha256)
      }
      if (buildMode == "DEBUG" && !hasDebugIntentToken) {
        append(" — APK Debug sans jeton FIREBASE_APPCHECK_DEBUG_TOKEN enregistré dans Firebase Console.")
      } else if (buildMode == "RELEASE") {
        append(" — En APK Release installé manuellement (GitHub APK), enregistre ce SHA-256 + clé reCAPTCHA dans Firebase Console pour com.aistudio.prturbo.w7k3nx, ou utilise l'aperçu AI Studio.")
      }
    }
  }
}

fun configureAppCheck(context: Context, intent: Intent?) {
  try {
    val appCtx = context.applicationContext ?: context
    AppCheckInitStatus.buildMode = if (BuildConfig.DEBUG) "DEBUG" else "RELEASE"
    AppCheckInitStatus.tokenPreflightError = null
    AppCheckInitStatus.signingSha256 = readApkSigningSha256(appCtx)

    val firebaseApp = if (FirebaseApp.getApps(appCtx).isEmpty()) {
      FirebaseApp.initializeApp(appCtx)
    } else {
      FirebaseApp.getInstance()
    }

    if (firebaseApp == null) {
      val appIdRes = appCtx.resources.getIdentifier("google_app_id", "string", appCtx.packageName)
      val appIdVal = if (appIdRes != 0) runCatching { appCtx.getString(appIdRes) }.getOrNull() else null
      val reason = if (appIdRes == 0 || appIdVal.isNullOrBlank()) {
        "Configuration Firebase absente de l'APK (ressource google_app_id introuvable — vérifie que app/google-services.json est présent dans le build GitHub)."
      } else {
        "FirebaseApp.initializeApp a retourné null malgré la présence de google_app_id."
      }
      AppCheckInitStatus.isFirebaseInitialized = false
      AppCheckInitStatus.isAppCheckConfigured = false
      AppCheckInitStatus.diagnosticError = reason
      Log.e(TAG, reason)
      CrashLogStore.appendSessionLine(LogLevel.ERROR, LogCategory.SYSTEM, "Firebase init failed", reason)
      return
    }

    AppCheckInitStatus.isFirebaseInitialized = true
    AppCheckInitStatus.diagnosticError = null

    val appCheck = FirebaseAppCheck.getInstance()
    if (BuildConfig.DEBUG) {
      val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)
      AppCheckInitStatus.hasDebugIntentToken = !debugToken.isNullOrBlank()
      if (!debugToken.isNullOrEmpty()) {
        val persistenceKey = firebaseApp.persistenceKey
        val prefs = appCtx.getSharedPreferences(
          "$DEBUG_STORE_PREFIX$persistenceKey",
          Context.MODE_PRIVATE,
        )
        // Synchronous .commit() ensures DebugAppCheckProviderFactory reads the secret immediately.
        prefs.edit()
          .putString(DEBUG_SECRET_KEY, debugToken)
          .commit()
        Log.d(TAG, "App Check debug secret configured successfully.")
      } else {
        Log.w(TAG, "No debug token found in Intent extra.")
      }

      appCheck.installAppCheckProviderFactory(
        DebugAppCheckProviderFactory.getInstance(),
      )
      AppCheckInitStatus.isAppCheckConfigured = true
      Log.d(TAG, "DebugAppCheckProviderFactory installed.")
      runAppCheckPreflight(appCheck)
    } else {
      val resId = appCtx.resources.getIdentifier("recaptcha_site_key", "string", appCtx.packageName)
      val siteKey = if (resId != 0) {
        runCatching { appCtx.getString(resId) }.getOrDefault("").trim()
      } else {
        runCatching { appCtx.getString(R.string.recaptcha_site_key) }.getOrDefault("").trim()
      }
      if (siteKey.isNotEmpty() && siteKey != "recaptcha-site-key-pending-publish") {
        appCheck.installAppCheckProviderFactory(
          RecaptchaAppCheckProviderFactory.getInstance(siteKey),
        )
        AppCheckInitStatus.isAppCheckConfigured = true
        Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
        runAppCheckPreflight(appCheck)
      } else {
        val reason = if (siteKey == "recaptcha-site-key-pending-publish") {
          "Clé reCAPTCHA App Check en attente de publication (recaptcha-site-key-pending-publish)."
        } else {
          "Clé reCAPTCHA App Check introuvable ou vide dans l'APK (recaptcha_site_key)."
        }
        AppCheckInitStatus.isAppCheckConfigured = false
        AppCheckInitStatus.diagnosticError = reason
        Log.e(TAG, reason)
        CrashLogStore.appendSessionLine(LogLevel.ERROR, LogCategory.SYSTEM, "App Check init failed", reason)
      }
    }
  } catch (e: Exception) {
    AppCheckInitStatus.isFirebaseInitialized = runCatching { FirebaseApp.getApps(context).isNotEmpty() }.getOrDefault(false)
    AppCheckInitStatus.isAppCheckConfigured = false
    AppCheckInitStatus.diagnosticError = "Erreur d'initialisation Firebase/App Check : ${e.localizedMessage ?: e.javaClass.simpleName}"
    Log.e(TAG, "Failed to initialize Firebase App Check", e)
    CrashLogStore.recordThrowable("FIREBASE_INIT", e)
  }
}

private fun runAppCheckPreflight(appCheck: FirebaseAppCheck) {
  runCatching {
    appCheck.getAppCheckToken(false)
      .addOnSuccessListener { tokenResult ->
        if (tokenResult.token.isBlank()) {
          AppCheckInitStatus.tokenPreflightError = "Jeton App Check vide renvoyé par le fournisseur local."
        } else {
          AppCheckInitStatus.tokenPreflightError = null
        }
      }
      .addOnFailureListener { err ->
        val msg = err.localizedMessage ?: err.javaClass.simpleName
        AppCheckInitStatus.tokenPreflightError = msg
        Log.w(TAG, "App Check token preflight failed: $msg", err)
        CrashLogStore.appendSessionLine(LogLevel.WARNING, LogCategory.SYSTEM, "App Check preflight error", msg)
      }
  }
}

@Suppress("DEPRECATION")
private fun readApkSigningSha256(context: Context): String = runCatching {
  val pm = context.packageManager
  val sigBytes: ByteArray? = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
    val pkgInfo = pm.getPackageInfo(
      context.packageName,
      android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES,
    )
    pkgInfo.signingInfo?.apkContentsSigners?.firstOrNull()?.toByteArray()
      ?: pkgInfo.signingInfo?.signingCertificateHistory?.firstOrNull()?.toByteArray()
  } else {
    val pkgInfo = pm.getPackageInfo(
      context.packageName,
      android.content.pm.PackageManager.GET_SIGNATURES,
    )
    pkgInfo.signatures?.firstOrNull()?.toByteArray()
  }
  if (sigBytes == null || sigBytes.isEmpty()) return@runCatching ""
  val digest = java.security.MessageDigest.getInstance("SHA-256").digest(sigBytes)
  digest.joinToString(":") { b -> "%02X".format(b) }
}.getOrDefault("")


