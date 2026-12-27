package com.example.automation

enum class LogLevel(val label: String) {
  INFO("Info"),
  SUCCESS("OK"),
  WARNING("Alerte"),
  ERROR("Erreur"),
  CRASH("Crash"),
  DEBUG("Debug"),
}

enum class LogCategory(val shortLabel: String) {
  SYSTEM("Sys"),
  DOM("DOM"),
  WEB("Web"),
  IG_LITE("IG Lite"),
  SPEED("Vitesse"),
  ANTI_BOT("Anti-bot"),
  CRASH("Crash"),
  DEBUG("Debug"),
}

data class AutomationLogEntry(
  val id: Long,
  val timestampMs: Long,
  val level: LogLevel,
  val category: LogCategory = LogCategory.SYSTEM,
  val message: String,
  val details: String? = null,
)

data class CrashReport(
  val id: String,
  val timestampMs: Long,
  val source: String, // "UNCAUGHT", "WEBVIEW_RENDERER", "COROUTINE", "ACCESSIBILITY"
  val threadName: String,
  val exceptionClass: String,
  val message: String,
  val stackTrace: String,
  val deviceInfo: String,
  val appVersion: String,
  val activeSite: String,
  val activeUrl: String,
  val activePhase: String,
  val breadcrumbs: List<String>,
)
