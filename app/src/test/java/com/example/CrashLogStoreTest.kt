package com.example

import com.example.automation.CrashLogStore
import com.example.automation.LogCategory
import com.example.automation.LogLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CrashLogStoreTest {

  @get:Rule
  val tempFolder = TemporaryFolder()

  @Test
  fun `persists crash reports with breadcrumbs and formats cleanly`() {
    val dir = tempFolder.newFolder("crash_test")
    CrashLogStore.initForTest(dir, appVersion = "PR-Turbo 0.0.1-test", deviceInfo = "Pixel Test")
    CrashLogStore.clearAllReports()
    CrashLogStore.clearSessionLog()

    CrashLogStore.addBreadcrumb("WEB_START", "https://pr.social/tasks")
    CrashLogStore.appendSessionLine(LogLevel.INFO, LogCategory.DOM, "Scan lancé")

    val report = CrashLogStore.recordThrowable(
      source = "UNCAUGHT",
      throwable = IllegalStateException("Test crash boom"),
      threadName = "main",
    )

    val loaded = CrashLogStore.loadAllReports()
    assertTrue(loaded.isNotEmpty())
    val first = loaded.first { it.id == report.id }
    assertEquals("UNCAUGHT", first.source)
    assertEquals("java.lang.IllegalStateException", first.exceptionClass)
    assertEquals("Test crash boom", first.message)
    assertTrue(first.breadcrumbs.any { it.contains("pr.social/tasks") })

    val formatted = CrashLogStore.formatSingleReport(first)
    assertTrue(formatted.contains("CRASH REPORT PR-TURBO"))
    assertTrue(formatted.contains("Test crash boom"))
    assertTrue(formatted.contains("Fil d'ariane"))

    val tail = CrashLogStore.readSessionLogTail()
    assertTrue(tail.contains("Scan lancé"))
    assertTrue(tail.contains("CRASH"))

    CrashLogStore.clearAllReports()
    assertTrue(CrashLogStore.loadAllReports().isEmpty())
  }
}
