package com.example.automation

import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * Pure-Kotlin serializer/formatter + thread-safe Android disk persistence for ALL crashes
 * (uncaught JVM exceptions, coroutine failures, WebView renderer crashes, Accessibility errors)
 * and a rolling session log that survives process restarts.
 */
object CrashLogStore {
  private const val MAX_CRASH_FILES = 30
  private const val MAX_BREADCRUMBS = 35
  private const val MAX_SESSION_LOG_BYTES = 256 * 1024L

  private const val CRASH_DIR_NAME = "crash_logs"
  private const val SESSION_LOG_DIR = "logs"
  private const val SESSION_LOG_FILE = "prturbo_session.log"

  private const val SEP = "\n---PRTURBO_FIELD---\n"

  @Volatile
  private var crashDir: File? = null

  @Volatile
  private var sessionLogFile: File? = null

  @Volatile
  private var cachedDeviceSummary: String = "Android ?"

  @Volatile
  private var cachedAppVersion: String = "1.0.5"

  @Volatile
  private var contextProvider: (() -> Triple<String, String, String>)? = null

  private val breadcrumbs = ArrayDeque<String>(MAX_BREADCRUMBS)
  private val lock = Any()

  fun init(
    context: Context,
    appVersion: String,
    activeContextProvider: () -> Triple<String, String, String>,
  ) {
    val appCtx = context.applicationContext
    crashDir = File(appCtx.filesDir, CRASH_DIR_NAME).apply { mkdirs() }
    val logDir = File(appCtx.filesDir, SESSION_LOG_DIR).apply { mkdirs() }
    sessionLogFile = File(logDir, SESSION_LOG_FILE)
    cachedAppVersion = appVersion
    cachedDeviceSummary =
      "${Build.MANUFACTURER} ${Build.MODEL} • Android ${Build.VERSION.RELEASE ?: "?"} (API ${Build.VERSION.SDK_INT})"
    contextProvider = activeContextProvider
  }

  /**
   * Initializes pure-JVM directory hooks for unit tests without Android Context.
   */
  internal fun initForTest(baseDir: File, appVersion: String = "test", deviceInfo: String = "JVM Test") {
    crashDir = File(baseDir, CRASH_DIR_NAME).apply { mkdirs() }
    val logDir = File(baseDir, SESSION_LOG_DIR).apply { mkdirs() }
    sessionLogFile = File(logDir, SESSION_LOG_FILE)
    cachedAppVersion = appVersion
    cachedDeviceSummary = deviceInfo
    synchronized(lock) { breadcrumbs.clear() }
  }

  fun addBreadcrumb(tag: String, message: String) {
    val ts = formatTime(System.currentTimeMillis())
    val line = "[$ts][$tag] ${message.take(220)}"
    synchronized(lock) {
      if (breadcrumbs.size >= MAX_BREADCRUMBS) breadcrumbs.removeFirst()
      breadcrumbs.addLast(line)
    }
  }

  fun appendSessionLine(level: LogLevel, category: LogCategory, message: String, details: String? = null) {
    val file = sessionLogFile ?: return
    val ts = formatDateTime(System.currentTimeMillis())
    val detailPart = if (!details.isNullOrBlank()) " | ${details.replace('\n', ' ').take(400)}" else ""
    val line = "[$ts][${level.name}][${category.name}] $message$detailPart\n"
    synchronized(lock) {
      runCatching {
        if (file.exists() && file.length() > MAX_SESSION_LOG_BYTES) {
          val tail = file.readText().takeLast((MAX_SESSION_LOG_BYTES / 2).toInt())
          file.writeText(tail)
        }
        file.appendText(line)
      }
    }
  }

  fun readSessionLogTail(maxChars: Int = 16_000): String {
    val file = sessionLogFile ?: return ""
    return synchronized(lock) {
      runCatching {
        if (!file.exists()) "" else file.readText().takeLast(maxChars)
      }.getOrDefault("")
    }
  }

  fun clearSessionLog() {
    val file = sessionLogFile ?: return
    synchronized(lock) {
      runCatching { if (file.exists()) file.writeText("") }
      breadcrumbs.clear()
    }
  }

  fun recordThrowable(
    source: String,
    throwable: Throwable,
    threadName: String = Thread.currentThread().name,
  ): CrashReport {
    val sw = StringWriter()
    PrintWriter(sw).use { pw -> throwable.printStackTrace(pw) }
    return recordCrash(
      source = source,
      threadName = threadName,
      exceptionClass = throwable.javaClass.name,
      message = throwable.message ?: "(sans message)",
      stackTrace = sw.toString().take(12_000),
    )
  }

  fun recordCrash(
    source: String,
    threadName: String,
    exceptionClass: String,
    message: String,
    stackTrace: String,
  ): CrashReport {
    val now = System.currentTimeMillis()
    val ctx = runCatching { contextProvider?.invoke() }.getOrNull() ?: Triple("—", "—", "—")
    val crumbSnapshot = synchronized(lock) { breadcrumbs.toList() }
    val report =
      CrashReport(
        id = "crash_${now}_${UUID.randomUUID().toString().take(6)}",
        timestampMs = now,
        source = source,
        threadName = threadName,
        exceptionClass = exceptionClass,
        message = message.take(1_000),
        stackTrace = stackTrace.take(12_000),
        deviceInfo = cachedDeviceSummary,
        appVersion = cachedAppVersion,
        activeSite = ctx.first,
        activeUrl = ctx.second,
        activePhase = ctx.third,
        breadcrumbs = crumbSnapshot,
      )
    persistReportSync(report)
    appendSessionLine(LogLevel.CRASH, LogCategory.CRASH, "$source: $exceptionClass — $message")
    return report
  }

  fun loadAllReports(): List<CrashReport> {
    val dir = crashDir ?: return emptyList()
    return synchronized(lock) {
      val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".crash") } ?: return@synchronized emptyList()
      files.sortedByDescending { it.lastModified() }
        .mapNotNull { file -> runCatching { deserialize(file.readText()) }.getOrNull() }
    }
  }

  fun clearAllReports() {
    val dir = crashDir ?: return
    synchronized(lock) {
      dir.listFiles { f -> f.isFile && f.name.endsWith(".crash") }?.forEach { runCatching { it.delete() } }
    }
  }

  fun formatSingleReport(report: CrashReport): String = buildString {
    appendLine("=== CRASH REPORT PR-TURBO ===")
    appendLine("ID: ${report.id}")
    appendLine("Date: ${formatDateTime(report.timestampMs)}")
    appendLine("Source: ${report.source} • Thread: ${report.threadName}")
    appendLine("App: ${report.appVersion}")
    appendLine("Appareil: ${report.deviceInfo}")
    appendLine("Site actif: ${report.activeSite}")
    appendLine("URL active: ${report.activeUrl}")
    appendLine("Phase: ${report.activePhase}")
    appendLine("Exception: ${report.exceptionClass}")
    appendLine("Message: ${report.message}")
    if (report.breadcrumbs.isNotEmpty()) {
      appendLine("--- Fil d'ariane (dernières actions) ---")
      report.breadcrumbs.forEach { appendLine(it) }
    }
    appendLine("--- Stack Trace ---")
    appendLine(report.stackTrace)
  }

  private fun persistReportSync(report: CrashReport) {
    val dir = crashDir ?: return
    synchronized(lock) {
      runCatching {
        dir.mkdirs()
        val file = File(dir, "${report.id}.crash")
        file.writeText(serialize(report))
        val all = dir.listFiles { f -> f.isFile && f.name.endsWith(".crash") }?.sortedByDescending { it.lastModified() }.orEmpty()
        if (all.size > MAX_CRASH_FILES) {
          all.drop(MAX_CRASH_FILES).forEach { runCatching { it.delete() } }
        }
      }
    }
  }

  internal fun serialize(report: CrashReport): String =
    listOf(
      report.id,
      report.timestampMs.toString(),
      report.source,
      report.threadName,
      report.exceptionClass,
      report.message,
      report.deviceInfo,
      report.appVersion,
      report.activeSite,
      report.activeUrl,
      report.activePhase,
      report.breadcrumbs.joinToString("\n"),
      report.stackTrace,
    ).joinToString(SEP)

  internal fun deserialize(raw: String): CrashReport? {
    val parts = raw.split(SEP)
    if (parts.size < 13) return null
    return CrashReport(
      id = parts[0],
      timestampMs = parts[1].toLongOrNull() ?: 0L,
      source = parts[2],
      threadName = parts[3],
      exceptionClass = parts[4],
      message = parts[5],
      deviceInfo = parts[6],
      appVersion = parts[7],
      activeSite = parts[8],
      activeUrl = parts[9],
      activePhase = parts[10],
      breadcrumbs = parts[11].lines().filter { it.isNotBlank() },
      stackTrace = parts[12],
    )
  }

  fun formatTime(ms: Long): String = SimpleDateFormat("HH:mm:ss.SSS", Locale.getDefault()).format(Date(ms))
  fun formatDateTime(ms: Long): String = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date(ms))
}
