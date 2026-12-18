package com.example.automation

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.view.Display
import androidx.annotation.RequiresApi
import com.google.mlkit.common.sdkinternal.MlKitContext
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlin.math.roundToInt
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

class AFreeOcrHelper {
  @Volatile
  private var cachedRecognizer: TextRecognizer? = null

  private val screenshotExecutor =
    Executors.newSingleThreadExecutor { runnable ->
      Thread(runnable, "aeasybot-screenshot").apply { isDaemon = true }
    }

  private fun getOrCreateRecognizer(context: Context): TextRecognizer? {
    cachedRecognizer?.let { return it }
    return synchronized(this) {
      cachedRecognizer
        ?: runCatching {
          runCatching { MlKitContext.initializeIfNeeded(context.applicationContext) }
          TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        }.getOrNull()?.also { cachedRecognizer = it }
    }
  }

  fun warmUp(context: Context) {
    getOrCreateRecognizer(context)
  }

  @RequiresApi(Build.VERSION_CODES.R)
  suspend fun captureScreenBitmap(
    service: AccessibilityService,
    onError: ((Int) -> Unit)? = null,
  ): Bitmap? =
    withTimeoutOrNull(1_800L) {
      suspendCancellableCoroutine { cont ->
        runCatching {
          service.takeScreenshot(
            Display.DEFAULT_DISPLAY,
            screenshotExecutor,
            object : AccessibilityService.TakeScreenshotCallback {
              override fun onSuccess(screenshot: AccessibilityService.ScreenshotResult) {
                val hwBuffer = screenshot.hardwareBuffer
                val colorSpace = screenshot.colorSpace
                val softBitmap =
                  try {
                    val wrapped = Bitmap.wrapHardwareBuffer(hwBuffer, colorSpace)
                    wrapped?.copy(Bitmap.Config.ARGB_8888, false).also {
                      if (wrapped != null && wrapped !== it && !wrapped.isRecycled) wrapped.recycle()
                    }
                  } catch (_: Throwable) {
                    null
                  } finally {
                    runCatching { hwBuffer.close() }
                  }
                if (cont.isActive) cont.resume(softBitmap)
                else softBitmap?.recycle()
              }

              override fun onFailure(errorCode: Int) {
                onError?.invoke(errorCode)
                if (cont.isActive) cont.resume(null)
              }
            },
          )
        }.onFailure {
          if (cont.isActive) cont.resume(null)
        }
      }
    }

  /**
   * Reads only the bottom-left caption area (@author + title) of AFree Shorts
   * to generate a lightweight signature for duplicate video protection.
   */
  suspend fun extractBottomCaptionSignature(
    context: Context,
    fullBitmap: Bitmap,
  ): String? {
    if (fullBitmap.isRecycled || fullBitmap.width < 100 || fullBitmap.height < 200) return null
    val recognizer = getOrCreateRecognizer(context) ?: return null

    val cropX = 0
    val cropY = (fullBitmap.height * 0.66f).roundToInt().coerceIn(0, fullBitmap.height - 1)
    val cropW = (fullBitmap.width * 0.80f).roundToInt().coerceIn(1, fullBitmap.width)
    val cropH = (fullBitmap.height * 0.21f).roundToInt().coerceIn(1, fullBitmap.height - cropY)

    val cropped =
      runCatching { Bitmap.createBitmap(fullBitmap, cropX, cropY, cropW, cropH) }.getOrNull()
        ?: return null

    return try {
      val inputImage = InputImage.fromBitmap(cropped, 0)
      val textResult =
        withTimeoutOrNull(1_100L) {
          suspendCancellableCoroutine<String?> { cont ->
            recognizer.process(inputImage)
              .addOnSuccessListener { result ->
                if (cont.isActive) cont.resume(result.text)
              }
              .addOnFailureListener {
                if (cont.isActive) cont.resume(null)
              }
          }
        } ?: return null

      val lines = textResult.lines().map { it.trim() }.filter { it.length >= 2 }
      AFreeLikeEngine.extractSignatureFromLines(lines)
    } finally {
      if (!cropped.isRecycled) cropped.recycle()
    }
  }

  fun shutdown() {
    runCatching { cachedRecognizer?.close() }
    cachedRecognizer = null
    runCatching { screenshotExecutor.shutdownNow() }
  }
}
