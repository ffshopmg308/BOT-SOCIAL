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
  var diagnosticError: String? = null
    internal set
}

fun configureAppCheck(context: Context, intent: Intent?) {
  try {
    val appCtx = context.applicationContext ?: context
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

    if (BuildConfig.DEBUG) {
      val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)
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

      FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
        DebugAppCheckProviderFactory.getInstance(),
      )
      AppCheckInitStatus.isAppCheckConfigured = true
      Log.d(TAG, "DebugAppCheckProviderFactory installed.")
    } else {
      val siteKey = runCatching { appCtx.getString(R.string.recaptcha_site_key) }.getOrDefault("").trim()
      if (siteKey.isNotEmpty()) {
        FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
          RecaptchaAppCheckProviderFactory.getInstance(siteKey),
        )
        AppCheckInitStatus.isAppCheckConfigured = true
        Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
      } else {
        val reason = "Clé reCAPTCHA App Check introuvable ou vide dans l'APK (recaptcha_site_key)."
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
