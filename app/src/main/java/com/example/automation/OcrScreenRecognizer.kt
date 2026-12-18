package com.example.automation

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.os.Build
import android.view.Display
import androidx.annotation.RequiresApi
import com.google.mlkit.common.sdkinternal.MlKitContext
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

data class OcrAnalysisResult(
  val decision: ScreenDecision,
  val recognizedLineCount: Int,
  val orangeButtonY: Int?,
  val ocrNodes: List<UiNodeSnapshot> = emptyList(),
)

class OcrScreenRecognizer {

  @Volatile
  private var cachedRecognizer: TextRecognizer? = null

  private fun getOrCreateRecognizer(
    context: Context? = null,
    onOcrError: ((String) -> Unit)? = null,
  ): TextRecognizer? {
    cachedRecognizer?.let { return it }
    return synchronized(this) {
      cachedRecognizer
        ?: runCatching {
          context?.applicationContext?.let { appCtx ->
            runCatching { MlKitContext.initializeIfNeeded(appCtx) }
          }
          TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        }.onFailure { throwable ->
          runCatching {
            onOcrError?.invoke("Initialisation OCR ML Kit échouée (${throwable.javaClass.simpleName}).")
          }
        }.getOrNull()?.also { cachedRecognizer = it }
    }
  }

  fun warmUp(context: Context? = null) {
    getOrCreateRecognizer(context = context)
  }

  private val screenshotExecutor =
    java.util.concurrent.Executors.newSingleThreadExecutor { runnable ->
      Thread(runnable, "turbautom-screenshot").apply { isDaemon = true }
    }

  suspend fun captureAndAnalyze(
    service: AccessibilityService,
    packageName: String,
    screenWidth: Int,
    screenHeight: Int,
    hasFollowedCurrentTask: Boolean,
    preferInstagramLite: Boolean = false,
    isReturningViaRecents: Boolean = false,
    preferredBrowserPackage: String = AutomationConfig.CHROME_PACKAGE,
    preferredBrowserLabel: String? = null,
    recentlyTappedFollow: Boolean = false,
    lastFollowTapY: Int = -1,
    recentlyTappedLike: Boolean = false,
    lastLikeTapX: Int = -1,
    lastLikeTapY: Int = -1,
    taskType: InstagramTaskType = InstagramTaskType.FOLLOW_ACCOUNT,
    isBrowserOnInstagramHint: Boolean = false,
    isOnPrSocialHint: Boolean = false,
    pixelScanStridePx: Int = 3,
    ignoreOverlayRect: Rect? = null,
    expectedStage: TaskEventStage? = null,
    ignoreFullTaskToast: Boolean = false,
    onScreenshotError: ((Int) -> Unit)? = null,
    onOcrError: ((String) -> Unit)? = null,
  ): OcrAnalysisResult? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null

    val bitmap = captureSoftwareBitmap(service, onScreenshotError, onOcrError) ?: return null
    return try {
      analyzeBitmap(
        bitmap = bitmap,
        context = service.applicationContext,
        packageName = packageName,
        screenWidth = screenWidth,
        screenHeight = screenHeight,
        hasFollowedCurrentTask = hasFollowedCurrentTask,
        preferInstagramLite = preferInstagramLite,
        isReturningViaRecents = isReturningViaRecents,
        preferredBrowserPackage = preferredBrowserPackage,
        preferredBrowserLabel = preferredBrowserLabel,
        recentlyTappedFollow = recentlyTappedFollow,
        lastFollowTapY = lastFollowTapY,
        recentlyTappedLike = recentlyTappedLike,
        lastLikeTapX = lastLikeTapX,
        lastLikeTapY = lastLikeTapY,
        taskType = taskType,
        isBrowserOnInstagramHint = isBrowserOnInstagramHint,
        isOnPrSocialHint = isOnPrSocialHint,
        pixelScanStridePx = pixelScanStridePx,
        ignoreOverlayRect = ignoreOverlayRect,
        expectedStage = expectedStage,
        allowTopEdge = false,
        ignoreFullTaskToast = ignoreFullTaskToast,
        onOcrError = onOcrError,
      )
    } finally {
      if (!bitmap.isRecycled) {
        bitmap.recycle()
      }
    }
  }

  @RequiresApi(Build.VERSION_CODES.R)
  suspend fun captureScreenBitmap(
    service: AccessibilityService,
    onScreenshotError: ((Int) -> Unit)? = null,
    onOcrError: ((String) -> Unit)? = null,
  ): Bitmap? = captureSoftwareBitmap(service, onScreenshotError, onOcrError)

  suspend fun analyzeBitmap(
    bitmap: Bitmap,
    context: Context? = null,
    packageName: String,
    screenWidth: Int,
    screenHeight: Int,
    hasFollowedCurrentTask: Boolean,
    preferInstagramLite: Boolean = false,
    isReturningViaRecents: Boolean = false,
    preferredBrowserPackage: String = AutomationConfig.CHROME_PACKAGE,
    preferredBrowserLabel: String? = null,
    recentlyTappedFollow: Boolean = false,
    lastFollowTapY: Int = -1,
    recentlyTappedLike: Boolean = false,
    lastLikeTapX: Int = -1,
    lastLikeTapY: Int = -1,
    taskType: InstagramTaskType = InstagramTaskType.FOLLOW_ACCOUNT,
    isBrowserOnInstagramHint: Boolean = false,
    isOnPrSocialHint: Boolean = false,
    pixelScanStridePx: Int = 3,
    ignoreOverlayRect: Rect? = null,
    expectedStage: TaskEventStage? = null,
    allowTopEdge: Boolean = false,
    useCalibrationCache: Boolean = true,
    forceBrowserContext: Boolean = false,
    ignoreFullTaskToast: Boolean = false,
    onOcrError: ((String) -> Unit)? = null,
  ): OcrAnalysisResult? {
    if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return null
    val actualW = bitmap.width.coerceAtLeast(screenWidth)
    val actualH = bitmap.height.coerceAtLeast(screenHeight)
    val (ocrBitmap, scaleX, scaleY) = createOcrBitmapIfNeeded(bitmap)
    val visionText =
      try {
        recognizeText(ocrBitmap, context = context, onOcrError = onOcrError)
      } finally {
        if (ocrBitmap !== bitmap && !ocrBitmap.isRecycled) {
          ocrBitmap.recycle()
        }
      }

    val pad = (actualW * 0.010f).toInt().coerceAtLeast(6)
    val paddedIgnore =
      ignoreOverlayRect?.let {
        Rect(it.left - pad, it.top - pad, it.right + pad, it.bottom + pad)
      }
    val ocrNodes =
      if (visionText != null) {
        extractUiNodesFromOcr(
          visionText = visionText,
          screenWidth = actualW,
          screenHeight = actualH,
          ignoreRect = paddedIgnore,
          scaleX = scaleX,
          scaleY = scaleY,
          allowTopEdge = allowTopEdge,
        )
      } else {
        if (!isBrowserOnInstagramHint && !isOnPrSocialHint && packageName !in AutomationConfig.INSTAGRAM_PACKAGES) {
          return null
        }
        emptyList()
      }

    if (isReturningViaRecents) {
      val recentsHit =
        NodeCalibrator.findBrowserInRecents(
          nodes = ocrNodes,
          preferredBrowserPackage = preferredBrowserPackage,
          screenWidth = actualW,
          screenHeight = actualH,
          preferredBrowserLabel = preferredBrowserLabel,
        )
      if (recentsHit != null) {
        return OcrAnalysisResult(
          decision = recentsHit,
          recognizedLineCount = ocrNodes.size,
          orangeButtonY = null,
          ocrNodes = ocrNodes,
        )
      }
    }

    val stride = pixelScanStridePx.coerceIn(1, 4)
    val (decision, orangeCenterY) =
      decideFromOcrAndColor(
        packageName = packageName,
        ocrNodes = ocrNodes,
        bitmap = bitmap,
        screenWidth = actualW,
        screenHeight = actualH,
        hasFollowedCurrentTask = hasFollowedCurrentTask,
        preferInstagramLite = preferInstagramLite,
        recentlyTappedFollow = recentlyTappedFollow,
        lastFollowTapY = lastFollowTapY,
        recentlyTappedLike = recentlyTappedLike,
        lastLikeTapX = lastLikeTapX,
        lastLikeTapY = lastLikeTapY,
        taskType = taskType,
        isBrowserOnInstagramHint = isBrowserOnInstagramHint,
        isOnPrSocialHint = isOnPrSocialHint,
        pixelScanStridePx = stride,
        ignoreRect = paddedIgnore,
        expectedStage = expectedStage,
        useCalibrationCache = useCalibrationCache,
        forceBrowserContext = forceBrowserContext,
        ignoreFullTaskToast = ignoreFullTaskToast,
      )
    return OcrAnalysisResult(
      decision = decision,
      recognizedLineCount = ocrNodes.size,
      orangeButtonY = orangeCenterY,
      ocrNodes = ocrNodes,
    )
  }

  private data class ScaledOcrInput(
    val bitmap: Bitmap,
    val scaleX: Float,
    val scaleY: Float,
  )

  private fun createOcrBitmapIfNeeded(source: Bitmap): ScaledOcrInput {
    val maxOcrWidth = 960
    if (source.isRecycled || source.width <= 0 || source.height <= 0 || source.width <= maxOcrWidth) {
      return ScaledOcrInput(source, 1f, 1f)
    }
    val ratio = maxOcrWidth.toFloat() / source.width.toFloat()
    val targetH = (source.height * ratio).toInt().coerceAtLeast(1)
    val scaled =
      runCatching { Bitmap.createScaledBitmap(source, maxOcrWidth, targetH, true) }
        .getOrNull() ?: return ScaledOcrInput(source, 1f, 1f)
    return ScaledOcrInput(
      bitmap = scaled,
      scaleX = source.width.toFloat() / scaled.width.toFloat(),
      scaleY = source.height.toFloat() / scaled.height.toFloat(),
    )
  }

  @RequiresApi(Build.VERSION_CODES.R)
  private suspend fun captureSoftwareBitmap(
    service: AccessibilityService,
    onScreenshotError: ((Int) -> Unit)? = null,
    onOcrError: ((String) -> Unit)? = null,
  ): Bitmap? {
    var callbackReceived = false
    val captured =
      withTimeoutOrNull(2_200L) {
        suspendCancellableCoroutine { cont ->
          runCatching {
            service.takeScreenshot(
              Display.DEFAULT_DISPLAY,
              screenshotExecutor,
              object : AccessibilityService.TakeScreenshotCallback {
                override fun onSuccess(screenshot: AccessibilityService.ScreenshotResult) {
                  callbackReceived = true
                  val hwBuffer = screenshot.hardwareBuffer
                  var copyFailureReason: String? = null
                  val softwareBitmap =
                    try {
                      val hwBitmap = Bitmap.wrapHardwareBuffer(hwBuffer, screenshot.colorSpace)
                      val copy = hwBitmap?.copy(Bitmap.Config.ARGB_8888, false)
                      hwBitmap?.recycle()
                      if (copy == null) {
                        copyFailureReason = "Conversion bitmap OCR impossible."
                      }
                      copy
                    } catch (t: Throwable) {
                      copyFailureReason = "Conversion bitmap OCR échouée (${t.javaClass.simpleName})."
                      null
                    } finally {
                      runCatching { hwBuffer.close() }
                    }
                  if (softwareBitmap == null && copyFailureReason != null) {
                    runCatching { onOcrError?.invoke(copyFailureReason) }
                  }
                  if (cont.isActive) {
                    cont.resume(softwareBitmap)
                  } else {
                    softwareBitmap?.recycle()
                  }
                }

                override fun onFailure(errorCode: Int) {
                  callbackReceived = true
                  runCatching { onScreenshotError?.invoke(errorCode) }
                  if (cont.isActive) cont.resume(null)
                }
              },
            )
          }.onFailure { throwable ->
            callbackReceived = true
            runCatching {
              onOcrError?.invoke("Appel capture écran impossible (${throwable.javaClass.simpleName}).")
            }
            if (cont.isActive) cont.resume(null)
          }
        }
      }
    if (captured == null && !callbackReceived) {
      runCatching { onOcrError?.invoke("Timeout capture écran Android.") }
    }
    return captured
  }

  private suspend fun recognizeText(
    bitmap: Bitmap,
    context: Context? = null,
    onOcrError: ((String) -> Unit)? = null,
  ): Text? {
    val client = getOrCreateRecognizer(context = context, onOcrError = onOcrError) ?: return null
    if (bitmap.isRecycled) return null
    var callbackReceived = false
    val result =
      withTimeoutOrNull(4_000L) {
        suspendCancellableCoroutine { cont ->
          runCatching {
            val image = InputImage.fromBitmap(bitmap, 0)
            client
              .process(image)
              .addOnSuccessListener { parsed ->
                callbackReceived = true
                if (cont.isActive) cont.resume(parsed)
              }
              .addOnFailureListener { throwable ->
                callbackReceived = true
                runCatching {
                  onOcrError?.invoke("Analyse OCR ML Kit échouée (${throwable.javaClass.simpleName}).")
                }
                if (cont.isActive) cont.resume(null)
              }
              .addOnCanceledListener {
                callbackReceived = true
                if (cont.isActive) cont.resume(null)
              }
          }.onFailure { throwable ->
            callbackReceived = true
            runCatching {
              onOcrError?.invoke("Préparation image OCR échouée (${throwable.javaClass.simpleName}).")
            }
            if (cont.isActive) cont.resume(null)
          }
        }
      }
    if (result == null && !callbackReceived) {
      runCatching { onOcrError?.invoke("Timeout analyse OCR ML Kit.") }
    }
    return result
  }

  private fun overlapsIgnoreRect(box: Rect, ignoreRect: Rect?): Boolean {
    if (ignoreRect == null) return false
    if (ignoreRect.contains(box.centerX(), box.centerY())) return true
    val interLeft = maxOf(box.left, ignoreRect.left)
    val interTop = maxOf(box.top, ignoreRect.top)
    val interRight = minOf(box.right, ignoreRect.right)
    val interBottom = minOf(box.bottom, ignoreRect.bottom)
    if (interRight <= interLeft || interBottom <= interTop) return false
    val interArea = (interRight - interLeft).toLong() * (interBottom - interTop).toLong()
    val boxArea = (box.width().toLong() * box.height().toLong()).coerceAtLeast(1L)
    return interArea * 100L / boxArea >= 35L
  }

  private fun extractUiNodesFromOcr(
    visionText: Text,
    screenWidth: Int,
    screenHeight: Int,
    ignoreRect: Rect?,
    scaleX: Float = 1f,
    scaleY: Float = 1f,
    allowTopEdge: Boolean = false,
  ): List<UiNodeSnapshot> {
    val result = mutableListOf<UiNodeSnapshot>()
    var id = 10_000
    val statusBarCutoff = if (allowTopEdge) 0 else (screenHeight * 0.045f).toInt()
    val navBarCutoff = if (allowTopEdge) screenHeight else (screenHeight * 0.988f).toInt()

    fun toClampedBounds(rawBox: Rect): NodeBounds? {
      val box =
        if (scaleX == 1f && scaleY == 1f) {
          rawBox
        } else {
          Rect(
            (rawBox.left * scaleX).toInt(),
            (rawBox.top * scaleY).toInt(),
            (rawBox.right * scaleX).toInt(),
            (rawBox.bottom * scaleY).toInt(),
          )
        }
      if (box.top < statusBarCutoff || box.bottom > navBarCutoff) return null
      if (overlapsIgnoreRect(box, ignoreRect)) return null
      val clamped =
        NodeBounds(
          left = box.left.coerceIn(0, screenWidth),
          top = box.top.coerceIn(0, screenHeight),
          right = box.right.coerceIn(0, screenWidth),
          bottom = box.bottom.coerceIn(0, screenHeight),
        )
      return if (clamped.isValid()) clamped else null
    }

    for (block in visionText.textBlocks) {
      for (line in block.lines) {
        val rawBox = line.boundingBox ?: continue
        val clamped = toClampedBounds(rawBox) ?: continue

        result.add(
          UiNodeSnapshot(
            id = id++,
            parentId = null,
            viewIdResourceName = null,
            className = "ocr.Line",
            text = line.text,
            contentDescription = null,
            bounds = clamped,
            isClickable = true,
            isVisibleToUser = true,
            isEnabled = true,
            depth = 1,
          ),
        )

        val normLine = NodeCalibrator.normalize(line.text)
        val shouldSplitWords =
          line.elements.size > 1 &&
            (normLine.contains("continuer") ||
              normLine.contains("continue") ||
              normLine.contains("suivre") ||
              normLine.contains("follow") ||
              normLine.contains("abonner") ||
              normLine.contains("suivi") ||
              normLine.contains("j'aime") ||
              normLine.contains("jaime"))
        if (shouldSplitWords) {
          for (element in line.elements) {
            val eText = element.text.trim()
            if (eText.length < 4) continue
            val eNorm = NodeCalibrator.normalize(eText)
            val isKeyWord =
              eNorm == "continuer" ||
                eNorm == "continue" ||
                eNorm == "suivre" ||
                eNorm == "follow" ||
                eNorm == "followed" ||
                eNorm == "following" ||
                eNorm == "suivi" ||
                eNorm == "suivi(e)" ||
                eNorm == "abonné" ||
                eNorm == "abonne" ||
                NodeCalibrator.isSabonnerFollowText(eNorm)
            if (!isKeyWord) continue
            val eBox = element.boundingBox ?: continue
            val eClamped = toClampedBounds(eBox) ?: continue
            result.add(
              UiNodeSnapshot(
                id = id++,
                parentId = null,
                viewIdResourceName = null,
                className = "ocr.Word",
                text = eText,
                contentDescription = null,
                bounds = eClamped,
                isClickable = true,
                isVisibleToUser = true,
                isEnabled = true,
                depth = 2,
              ),
            )
          }
        }
      }
    }
    return result
  }

  private data class ButtonBand(val top: Int, val bottom: Int) {
    val centerY: Int
      get() = top + (bottom - top) / 2
  }

  private fun findOrangeActionButtonBand(
    bitmap: Bitmap,
    ignoreRect: Rect?,
    stridePx: Int = 3,
  ): ButtonBand? {
    val w = bitmap.width
    val h = bitmap.height
    val startY = (h * 0.54f).toInt()
    val endY = (h * 0.994f).toInt()
    val sampleXs =
      intArrayOf(
        (w * 0.15f).toInt(),
        (w * 0.28f).toInt(),
        (w * 0.42f).toInt(),
        (w * 0.58f).toInt(),
        (w * 0.72f).toInt(),
        (w * 0.85f).toInt(),
      )

    var bandStart = -1
    var bestBand: ButtonBand? = null

    var y = startY
    while (y < endY) {
      var orangeHits = 0
      var turboLeftHits = 0
      var turboRightHits = 0
      var turboMidHits = 0
      var creamHits = 0
      var visibleSamples = 0
      for (x in sampleXs) {
        if (ignoreRect?.contains(x, y) == true) continue
        visibleSamples++
        val px = bitmap.getPixel(x, y)
        if (isPaleCreamCardPixel(px)) {
          creamHits++
        }
        if (isPrSocialOrange(px)) {
          orangeHits++
        } else {
          if (isTurboGradientLeft(px)) turboLeftHits++
          if (isTurboGradientRight(px)) turboRightHits++
          if (isTurboGradientMid(px)) turboMidHits++
        }
      }
      val minNeeded = if (visibleSamples >= 4) 4 else maxOf(2, visibleSamples - 1)
      val turboGradientHits = turboLeftHits + turboMidHits + turboRightHits
      val isActionRow =
        orangeHits >= minNeeded ||
          (creamHits == 0 && turboLeftHits >= 1 && turboRightHits >= 1 && turboGradientHits >= maxOf(3, visibleSamples - 1))
      if (isActionRow) {
        if (bandStart == -1) bandStart = y
      } else if (bandStart != -1) {
        val bandHeight = y - bandStart
        if (bandHeight >= (h * 0.024f).toInt()) {
          val candidate = ButtonBand(bandStart, y)
          if (bestBand == null || (candidate.bottom - candidate.top) > (bestBand.bottom - bestBand.top)) {
            bestBand = candidate
          }
        }
        bandStart = -1
      }
      y += stridePx
    }
    if (bandStart != -1) {
      val bandHeight = endY - bandStart
      if (bandHeight >= (h * 0.024f).toInt()) {
        val candidate = ButtonBand(bandStart, endY)
        if (bestBand == null || (candidate.bottom - candidate.top) > (bestBand.bottom - bestBand.top)) {
          bestBand = candidate
        }
      }
    }
    return bestBand
  }

  private data class BlueButtonBand(val top: Int, val bottom: Int, val isFullWidth: Boolean) {
    val centerY: Int
      get() = top + (bottom - top) / 2
  }

  private fun findInstagramBlueFollowButtonBand(
    bitmap: Bitmap,
    minY: Int,
    maxY: Int,
    ignoreRect: Rect?,
    stridePx: Int = 3,
  ): BlueButtonBand? {
    val w = bitmap.width
    val h = bitmap.height
    val startY = minY.coerceIn(0, h - 1)
    val endY = maxY.coerceIn(startY, h - 1)
    if (endY - startY < (h * 0.022f).toInt()) return null

    val leftXs = intArrayOf((w * 0.07f).toInt(), (w * 0.12f).toInt(), (w * 0.18f).toInt())
    val midRightXs = intArrayOf((w * 0.24f).toInt(), (w * 0.29f).toInt(), (w * 0.34f).toInt(), (w * 0.40f).toInt())
    val farRightXs = intArrayOf((w * 0.68f).toInt(), (w * 0.76f).toInt(), (w * 0.84f).toInt())

    var bandStart = -1
    var fullWidthHits = 0
    var bandRows = 0
    var bestBand: BlueButtonBand? = null
    val minBlueHeight = (h * 0.015f).toInt().coerceAtLeast(18)

    var y = startY
    while (y < endY) {
      var leftHits = 0
      var leftChecked = 0
      var midRightHits = 0
      var midRightChecked = 0
      var farRightHits = 0
      var farRightChecked = 0
      for (x in leftXs) {
        val cx = x.coerceIn(0, w - 1)
        if (ignoreRect?.contains(cx, y) == true) continue
        leftChecked++
        if (isInstagramBlue(bitmap.getPixel(cx, y))) leftHits++
      }
      for (x in midRightXs) {
        val cx = x.coerceIn(0, w - 1)
        if (ignoreRect?.contains(cx, y) == true) continue
        midRightChecked++
        if (isInstagramBlue(bitmap.getPixel(cx, y))) midRightHits++
      }
      for (x in farRightXs) {
        val cx = x.coerceIn(0, w - 1)
        if (ignoreRect?.contains(cx, y) == true) continue
        farRightChecked++
        if (isInstagramBlue(bitmap.getPixel(cx, y))) farRightHits++
      }

      val isFullWidthRow =
        (leftHits >= 2 && farRightHits >= 2) ||
          (leftHits >= 2 && midRightHits >= 2 && farRightHits >= 1) ||
          (leftChecked == 0 && midRightHits >= 2 && farRightHits >= 2) ||
          (leftChecked == 0 && midRightChecked == 0 && farRightChecked >= 2 && farRightHits >= 2)
      val isHalfWidthRow = leftHits >= 1 && midRightHits >= 1 && (leftHits + midRightHits) >= 3

      if (isFullWidthRow || isHalfWidthRow) {
        if (bandStart == -1) {
          bandStart = y
          fullWidthHits = 0
          bandRows = 0
        }
        bandRows++
        if (isFullWidthRow) fullWidthHits++
      } else if (bandStart != -1) {
        val bandHeight = y - bandStart
        if (bandHeight >= minBlueHeight && bestBand == null) {
          bestBand = BlueButtonBand(bandStart, y, isFullWidth = fullWidthHits * 2 >= bandRows)
        }
        bandStart = -1
      }
      y += stridePx
    }
    if (bandStart != -1) {
      val bandHeight = endY - bandStart
      if (bandHeight >= minBlueHeight && bestBand == null) {
        bestBand = BlueButtonBand(bandStart, endY, isFullWidth = fullWidthHits * 2 >= bandRows.coerceAtLeast(1))
      }
    }
    return bestBand
  }

  private fun hasBluePillAroundPoint(bitmap: Bitmap, cx: Int, cy: Int): Boolean {
    val w = bitmap.width
    val h = bitmap.height
    val dx1 = (w * 0.06f).toInt().coerceAtLeast(22)
    val dx2 = (w * 0.11f).toInt().coerceAtLeast(42)
    val dy = (h * 0.014f).toInt().coerceAtLeast(12)
    val sampleOffsets =
      listOf(
        -dx1 to 0,
        dx1 to 0,
        -dx2 to 0,
        dx2 to 0,
        -dx1 to -dy,
        dx1 to dy,
        0 to -dy,
        0 to dy,
      )
    var hits = 0
    for ((ox, oy) in sampleOffsets) {
      val px = (cx + ox).coerceIn(0, w - 1)
      val py = (cy + oy).coerceIn(0, h - 1)
      if (isInstagramBlue(bitmap.getPixel(px, py))) hits++
    }
    return hits >= 3
  }

  private fun isPrSocialOrange(pixel: Int): Boolean {
    val r = Color.red(pixel)
    val g = Color.green(pixel)
    val b = Color.blue(pixel)
    return r >= 180 && g in 50..150 && b <= 70 && (r - b) >= 120
  }

  private fun isPaleCreamCardPixel(pixel: Int): Boolean {
    val r = Color.red(pixel)
    val g = Color.green(pixel)
    val b = Color.blue(pixel)
    return r > 218 && g > 208 && b > 175
  }

  private fun isTurboGradientLeft(pixel: Int): Boolean {
    val r = Color.red(pixel)
    val g = Color.green(pixel)
    val b = Color.blue(pixel)
    return b >= 145 && r in 55..175 && g in 65..175 && (b - r) >= 22
  }

  private fun isTurboGradientRight(pixel: Int): Boolean {
    val r = Color.red(pixel)
    val g = Color.green(pixel)
    val b = Color.blue(pixel)
    return r >= 170 && g in 110..215 && b <= 145 && (r - b) >= 48 && !isPaleCreamCardPixel(pixel)
  }

  private fun isTurboGradientMid(pixel: Int): Boolean {
    val r = Color.red(pixel)
    val g = Color.green(pixel)
    val b = Color.blue(pixel)
    return !isPaleCreamCardPixel(pixel) && r >= 90 && g in 75..190 && b in 75..195
  }

  private fun isInstagramBlue(pixel: Int): Boolean {
    val r = Color.red(pixel)
    val g = Color.green(pixel)
    val b = Color.blue(pixel)
    return r <= 160 && g in 25..210 && b >= 135 && (b - r) >= 35 && (b - g) >= 10
  }

  private fun isInstagramRedHeart(pixel: Int): Boolean {
    val r = Color.red(pixel)
    val g = Color.green(pixel)
    val b = Color.blue(pixel)
    return r >= 195 && g <= 85 && b <= 105 && (r - g) >= 115 && (r - b) >= 100
  }

  private fun hasCompactRedHeartInRegion(
    bitmap: Bitmap,
    ignoreRect: Rect?,
    minX: Int,
    maxX: Int,
    minY: Int,
    maxY: Int,
    stepX: Int,
    stepY: Int,
  ): Boolean {
    val w = bitmap.width
    val h = bitmap.height
    val maxCompactSpan = (w * 0.11f).toInt()
    val minRowsHeight = (h * 0.008f).toInt().coerceAtLeast(12)

    var consecutiveRows = 0
    var totalCompactRows = 0
    var y = minY.coerceIn(0, h - 1)
    val endY = maxY.coerceIn(y, h - 1)
    while (y <= endY) {
      var rowHits = 0
      var firstHitX = -1
      var lastHitX = -1
      var x = minX.coerceIn(0, w - 1)
      val endX = maxX.coerceIn(x, w - 1)
      while (x <= endX) {
        if (ignoreRect?.contains(x, y) != true && isInstagramRedHeart(bitmap.getPixel(x, y))) {
          rowHits++
          if (firstHitX == -1) firstHitX = x
          lastHitX = x
        }
        x += stepX
      }
      val rowCompact = rowHits >= 2 && (lastHitX - firstHitX) <= maxCompactSpan
      if (rowCompact) {
        consecutiveRows++
        totalCompactRows++
        if (consecutiveRows * stepY >= minRowsHeight && totalCompactRows >= 4) {
          return true
        }
      } else {
        consecutiveRows = 0
      }
      y += stepY
    }
    return false
  }

  private fun hasInstagramRedHeartIndicator(
    bitmap: Bitmap,
    ignoreRect: Rect?,
    stridePx: Int,
    checkLeftPostZone: Boolean,
    lastLikeTapX: Int = -1,
    lastLikeTapY: Int = -1,
  ): Boolean {
    val w = bitmap.width
    val h = bitmap.height
    val stepX = (stridePx * 2).coerceIn(4, 10)
    val stepY = (stridePx * 2).coerceIn(4, 10)

    // 1. Exact vicinity of the recently tapped heart button (works at any scroll height on Web & IG)
    if (checkLeftPostZone && lastLikeTapX > 0 && lastLikeTapY > 0) {
      val radX = (w * 0.09f).toInt()
      val radY = (h * 0.06f).toInt()
      if (
        hasCompactRedHeartInRegion(
          bitmap = bitmap,
          ignoreRect = ignoreRect,
          minX = (lastLikeTapX - radX).coerceIn(0, w - 1),
          maxX = (lastLikeTapX + radX).coerceIn(0, w - 1),
          minY = (lastLikeTapY - radY).coerceIn(0, h - 1),
          maxY = (lastLikeTapY + radY).coerceIn(0, h - 1),
          stepX = 2,
          stepY = 2,
        )
      ) {
        return true
      }
    }

    // 2. Reels right action column (heart sits at x ~ 84..98.5%, y ~ 32..78%)
    val inReelRightColumn =
      hasCompactRedHeartInRegion(
        bitmap = bitmap,
        ignoreRect = ignoreRect,
        minX = (w * 0.84f).toInt(),
        maxX = (w * 0.985f).toInt(),
        minY = (h * 0.32f).toInt(),
        maxY = (h * 0.78f).toInt(),
        stepX = stepX,
        stepY = stepY,
      )
    if (inReelRightColumn) return true

    // 3. Standard Post / Web IG action row below media after scrolling or tapping Like
    if (checkLeftPostZone) {
      return hasCompactRedHeartInRegion(
        bitmap = bitmap,
        ignoreRect = ignoreRect,
        minX = (w * 0.02f).toInt(),
        maxX = (w * 0.28f).toInt(),
        minY = (h * 0.18f).toInt(),
        maxY = (h * 0.90f).toInt(),
        stepX = stepX,
        stepY = stepY,
      )
    }
    return false
  }

  private fun decideFromOcrAndColor(
    packageName: String,
    ocrNodes: List<UiNodeSnapshot>,
    bitmap: Bitmap,
    screenWidth: Int,
    screenHeight: Int,
    hasFollowedCurrentTask: Boolean,
    preferInstagramLite: Boolean,
    recentlyTappedFollow: Boolean,
    lastFollowTapY: Int,
    recentlyTappedLike: Boolean,
    lastLikeTapX: Int,
    lastLikeTapY: Int,
    taskType: InstagramTaskType,
    isBrowserOnInstagramHint: Boolean,
    isOnPrSocialHint: Boolean,
    pixelScanStridePx: Int,
    ignoreRect: Rect?,
    expectedStage: TaskEventStage? = null,
    useCalibrationCache: Boolean = true,
    forceBrowserContext: Boolean = false,
    ignoreFullTaskToast: Boolean = false,
  ): Pair<ScreenDecision, Int?> {
    // 1. Primary calibrated analysis on OCR text lines
    val textDecision =
      NodeCalibrator.analyzeScreen(
        packageName = packageName,
        nodes = ocrNodes,
        screenWidth = screenWidth,
        screenHeight = screenHeight,
        hasFollowedCurrentTask = hasFollowedCurrentTask,
        preferInstagramLite = preferInstagramLite,
        expectedStage = expectedStage,
        taskType = taskType,
        forceBrowserContext = forceBrowserContext,
        ignoreFullTaskToast = ignoreFullTaskToast,
      )

    val hasPrSocialModal = NodeCalibrator.hasPrSocialModalMarkers(ocrNodes)
    val effectiveTaskType = NodeCalibrator.detectModalTaskType(ocrNodes) ?: taskType
    val effectiveOnPrSocial =
      (isOnPrSocialHint ||
        hasPrSocialModal ||
        ocrNodes.any { AutomationConfig.isTargetTasksDomain(NodeCalibrator.normalize(it.text)) }) &&
        packageName !in AutomationConfig.INSTAGRAM_PACKAGES

    val ocrLooksLikeIg =
      !effectiveOnPrSocial &&
        (NodeCalibrator.hasInstagramProfileStructure(ocrNodes, screenHeight) ||
          NodeCalibrator.hasInstagramMediaStructure(ocrNodes, screenHeight) ||
          ocrNodes.any {
            val l = NodeCalibrator.normalize(it.text)
            (it.bounds.top < (screenHeight * 0.18f).toInt() && (l.contains("instagram.com") || l.contains("ig.me"))) ||
              l.contains("envoyer un message") ||
              l == "contacter" ||
              l == "publications" ||
              l.endsWith("publications") ||
              l == "posts" ||
              l.endsWith(" posts") ||
              l == "followers" ||
              l.endsWith("followers") ||
              l.endsWith(" following") ||
              l == "suivi(e)s" ||
              l.endsWith("suivi(e)s") ||
              l == "abonnés" ||
              l.endsWith("abonnés") ||
              l == "abonnes" ||
              l.endsWith("abonnes") ||
              l == "abonnements" ||
              l.endsWith("abonnements") ||
              l.contains("suggestions pour vous") ||
              l.contains("comptes à découvrir") ||
              l.contains("comptes a decouvrir") ||
              l.contains("utiliser instagram lite") ||
              l.contains("ce compte est privé") ||
              l.contains("ce compte est prive") ||
              l.contains("private account")
          })

    val allowIgDecisions =
      expectedStage == null ||
        expectedStage == TaskEventStage.FOLLOW_PROFILE ||
        (expectedStage == TaskEventStage.OPEN_PROFILE_LINK &&
          (packageName in AutomationConfig.INSTAGRAM_PACKAGES || isBrowserOnInstagramHint || ocrLooksLikeIg))

    val hasProfileHintsEarly =
      ocrNodes.any {
        val l = NodeCalibrator.normalize(it.text)
        l.contains("abonnés :") ||
          l.contains("abonnes :") ||
          l.contains("suivi par") ||
          l.contains("followed by") ||
          l.contains("personnes suivent") ||
          l.contains("other followers") ||
          l == "highlights" ||
          l == "à la une" ||
          l == "a la une" ||
          l == "suivi(e)s" ||
          l.endsWith("suivi(e)s") ||
          l.contains("ce compte est privé") ||
          l.contains("compte privé") ||
          l.contains("compte prive") ||
          l.contains("private account")
      }

    if (effectiveTaskType == InstagramTaskType.FOLLOW_ACCOUNT &&
      textDecision is ScreenDecision.TapFollowButton &&
      allowIgDecisions &&
      !effectiveOnPrSocial
    ) {
      val alignedWithMsg =
        ocrNodes.any {
          val l = NodeCalibrator.normalize(it.text)
          (l == "contacter" || l == "envoyer un message" || l == "message") &&
            abs(it.bounds.centerY - textDecision.tapY) <= (screenHeight * 0.032f).toInt()
        }
      val exactFollowWord =
        NodeCalibrator.normalize(textDecision.node.text ?: textDecision.node.contentDescription).let { txt ->
          txt == "suivre" ||
            txt == "follow" ||
            NodeCalibrator.isSabonnerFollowText(txt) ||
            txt == "suivre en retour" ||
            txt == "s'abonner en retour" ||
            txt == "s’abonner en retour" ||
            txt == "follow back"
        }
      val hasStatsAbove =
        ocrNodes.any { node ->
          val t = NodeCalibrator.normalize(node.text)
          node.bounds.bottom < textDecision.tapY &&
            (t == "publications" ||
              t.endsWith("publications") ||
              t == "followers" ||
              t.endsWith("followers") ||
              t == "posts" ||
              t.endsWith(" posts") ||
              t == "following" ||
              t.endsWith(" following") ||
              t == "abonnés" ||
              t.endsWith("abonnés") ||
              t == "suivi(e)s" ||
              t.endsWith("suivi(e)s") ||
              t == "abonnements" ||
              t.endsWith("abonnements"))
        }
      if (alignedWithMsg ||
        hasBluePillAroundPoint(bitmap, textDecision.tapX, textDecision.tapY) ||
        (exactFollowWord && (hasStatsAbove || hasProfileHintsEarly || packageName in AutomationConfig.INSTAGRAM_PACKAGES))
      ) {
        if (CalibrationCache.followButton?.let { abs(it.second - textDecision.tapY) <= (screenHeight * 0.032f).toInt() } == true) {
          CalibrationCache.recordCacheHit()
        }
        return textDecision to null
      }
      // If textDecision was plain text inside a bio without blue pill, stats structure, or message button alignment, don't misclick!
    }

    if ((textDecision is ScreenDecision.TapOpenInInstagramPrompt &&
        (expectedStage == null ||
          expectedStage == TaskEventStage.OPEN_PROFILE_LINK ||
          expectedStage == TaskEventStage.FOLLOW_PROFILE)) ||
      (textDecision is ScreenDecision.FollowVerified &&
        allowIgDecisions &&
        !effectiveOnPrSocial &&
        textDecision.matchedLabel.contains("Menu Suivi", ignoreCase = true)) ||
      textDecision is ScreenDecision.TapResumeActiveTask ||
      textDecision is ScreenDecision.TapOpenOtherTask ||
      textDecision is ScreenDecision.TapRetryStartTask ||
      textDecision is ScreenDecision.TapKeepTask ||
      textDecision is ScreenDecision.DismissWrongTaskModal ||
      (textDecision is ScreenDecision.DismissFullTaskNotice && !ignoreFullTaskToast) ||
      textDecision is ScreenDecision.AlertInstagramBlockedOrLogin
    ) {
      return textDecision to null
    }

    if (effectiveTaskType == InstagramTaskType.LIKE_POST && allowIgDecisions && !effectiveOnPrSocial) {
      if (textDecision is ScreenDecision.LikeVerified) {
        return textDecision to null
      }
      val redHeartDetected =
        hasInstagramRedHeartIndicator(
          bitmap = bitmap,
          ignoreRect = ignoreRect,
          stridePx = pixelScanStridePx,
          checkLeftPostZone = recentlyTappedLike,
          lastLikeTapX = lastLikeTapX,
          lastLikeTapY = lastLikeTapY,
        )
      if (redHeartDetected && (recentlyTappedLike || packageName in AutomationConfig.INSTAGRAM_PACKAGES)) {
        return ScreenDecision.LikeVerified("Cœur rouge ♥") to null
      }
      if (textDecision is ScreenDecision.TapLikeButton || textDecision is ScreenDecision.ScrollToFindLikeHeart) {
        return textDecision to null
      }
    }

    val skipOrangeScan =
      expectedStage == TaskEventStage.FOLLOW_PROFILE ||
        expectedStage == TaskEventStage.RETURN_TO_BROWSER ||
        (expectedStage == TaskEventStage.SELECT_TASK &&
          textDecision is ScreenDecision.WaitingForScreen &&
          textDecision.reason.contains("Tâche en cours", ignoreCase = true))
    val orangeBand =
      if (skipOrangeScan) null else findOrangeActionButtonBand(bitmap, ignoreRect, pixelScanStridePx)

    // 2. Refine pr.social modal button tap coordinates using detected orange button band
    val allText = ocrNodes.joinToString(" ") { NodeCalibrator.normalize(it.text) }
    val tooFastOcr = NodeCalibrator.hasTooFastWarningMarkers(ocrNodes)
    val hasOtherTaskModal =
      NodeCalibrator.hasOtherTaskInProgressMarkers(ocrNodes) ||
        allText.contains("vous avez une autre tâche") ||
        allText.contains("vous avez une autre tache") ||
        allText.contains("ouvrir l'autre tâche") ||
        allText.contains("ouvrir l'autre tache")
    val hasStartCountdown =
      ocrNodes.any { NodeCalibrator.isStartCountdownLabel(NodeCalibrator.normalize(it.text)) }
    val hasNextTaskCountdown =
      ocrNodes.any { NodeCalibrator.isNextTaskCountdownLabel(NodeCalibrator.normalize(it.text)) }
    val hasStep3Markers =
      !hasOtherTaskModal &&
        (allText.contains("le lien apparaît une fois") ||
          allText.contains("le lien apparait une fois") ||
          allText.contains("le lien s'ouvre une fois") ||
          allText.contains("le lien s’ouvre une fois") ||
          allText.contains("places restantes") ||
          allText.contains("ouvre le profil et abonne-toi") ||
          allText.contains("ouvre la publication et aime") ||
          ocrNodes.any { NodeCalibrator.isStartActionLabel(NodeCalibrator.normalize(it.text)) })

    val hasStep4Markers =
      ocrNodes.any {
        val n = NodeCalibrator.normalize(it.text)
        NodeCalibrator.looksLikeInstagramUrlText(n) &&
          it.bounds.top in (screenHeight * 0.28f).toInt()..(orangeBand?.top?.minus((screenHeight * 0.02f).toInt()) ?: (screenHeight * 0.80f).toInt())
      } ||
        allText.contains("vérifier mon abonnement") ||
        allText.contains("verifier mon abonnement") ||
        allText.contains("confirme ton abonnement") ||
        allText.contains("vérifier mon j'aime") ||
        allText.contains("verifier mon j'aime") ||
        allText.contains("vérifier mon j’aime") ||
        allText.contains("verifier mon j’aime") ||
        allText.contains("vérifier mon like") ||
        allText.contains("verifier mon like") ||
        allText.contains("vérifier le like") ||
        allText.contains("verifier le like") ||
        allText.contains("confirmez votre j'aime") ||
        allText.contains("confirmez votre j’aime") ||
        allText.contains("confirme ton j'aime") ||
        allText.contains("confirme ton j’aime") ||
        allText.contains("confirmez votre like") ||
        allText.contains("confirme ton like") ||
        allText.contains("ouvre la publication et like") ||
        allText.contains("garde le j'aime") ||
        allText.contains("pas de capture") ||
        allText.contains("revérifier") ||
        allText.contains("reverifier") ||
        allText.contains("un peu trop vite") ||
        allText.contains("annuler la tâche") ||
        allText.contains("annuler la tache") ||
        allText.contains("termine ou annule d'abord") ||
        allText.contains("termine ou annule d’abord") ||
        allText.contains("depuis le compte") ||
        allText.contains("le lien ne fonctionne pas") ||
        allText.contains("le lien ne marche pas") ||
        (ocrNodes.any {
          val n = NodeCalibrator.normalize(it.text)
          (n == "en cours" || n.startsWith("en cours ·") || n.startsWith("en cours ")) &&
            it.bounds.top >= (screenHeight * 0.24f).toInt()
        } && !hasStep3Markers)

    if (orangeBand != null &&
      expectedStage != TaskEventStage.FOLLOW_PROFILE &&
      expectedStage != TaskEventStage.RETURN_TO_BROWSER
    ) {
      val centeredX = screenWidth / 2
      val centeredY = orangeBand.centerY
      val rewardUsd = NodeCalibrator.extractRewardUsd(ocrNodes, screenHeight)

      when (textDecision) {
        is ScreenDecision.TapStartTask -> {
          if (hasStartCountdown) {
            return ScreenDecision.WaitingForScreen("Attente du compte à rebours (« Commencer dans… »)") to orangeBand.centerY
          }
          if (!hasStep4Markers && abs(centeredY - textDecision.tapY) <= (screenHeight * 0.08f).toInt()) {
            if (CalibrationCache.matchesOrangeBand(CalibrationCache.startButton, centeredY, screenHeight)) {
              CalibrationCache.recordCacheHit()
            }
            return textDecision.copy(
              tapX = centeredX,
              tapY = centeredY,
              rewardUsd = textDecision.rewardUsd ?: rewardUsd,
            ) to orangeBand.centerY
          }
        }
        is ScreenDecision.TapProfileLink -> {
          return textDecision.copy(rewardUsd = textDecision.rewardUsd ?: rewardUsd) to orangeBand.centerY
        }
        is ScreenDecision.TapVerifySubscription -> {
          if (abs(centeredY - textDecision.tapY) <= (screenHeight * 0.08f).toInt()) {
            if (CalibrationCache.matchesOrangeBand(CalibrationCache.verifyButton, centeredY, screenHeight)) {
              CalibrationCache.recordCacheHit()
            }
            return textDecision.copy(
              tapX = centeredX,
              tapY = centeredY,
              isTooFastRetry = textDecision.isTooFastRetry || tooFastOcr,
            ) to orangeBand.centerY
          }
        }
        is ScreenDecision.WaitAndTapNextTask -> {
          if (!tooFastOcr) {
            if (abs(centeredY - textDecision.tapY) <= (screenHeight * 0.08f).toInt()) {
              if (CalibrationCache.matchesOrangeBand(CalibrationCache.nextTaskButton, centeredY, screenHeight)) {
                CalibrationCache.recordCacheHit()
              }
              return textDecision.copy(tapX = centeredX, tapY = centeredY) to orangeBand.centerY
            }
            return textDecision to orangeBand.centerY
          }
        }
        is ScreenDecision.TapNextTaskImmediate -> {
          if (abs(centeredY - textDecision.tapY) <= (screenHeight * 0.08f).toInt()) {
            if (CalibrationCache.matchesOrangeBand(CalibrationCache.nextTaskButton, centeredY, screenHeight)) {
              CalibrationCache.recordCacheHit()
            }
            return textDecision.copy(tapX = centeredX, tapY = centeredY) to orangeBand.centerY
          }
          return textDecision to orangeBand.centerY
        }
        else -> Unit
      }

      val targetHandle =
        if (effectiveTaskType == InstagramTaskType.LIKE_POST) null
        else NodeCalibrator.extractTargetHandle(ocrNodes, screenHeight)

      val synthButton =
        UiNodeSnapshot(
          id = 19_999,
          parentId = null,
          viewIdResourceName = null,
          className = "color.OrangeButton",
          text = "OrangeActionButton",
          contentDescription = null,
          bounds = NodeBounds((screenWidth * 0.05f).toInt(), orangeBand.top, (screenWidth * 0.95f).toInt(), orangeBand.bottom),
          isClickable = true,
          isVisibleToUser = true,
          isEnabled = true,
          depth = 1,
        )

      val wrongModal = NodeCalibrator.hasNonInstagramTaskModal(ocrNodes, screenHeight, screenWidth)

      when {
        wrongModal != null -> {
          val closeBtn = NodeCalibrator.findModalCloseButton(ocrNodes, screenWidth, screenHeight)
          return ScreenDecision.DismissWrongTaskModal(
            node = closeBtn,
            tapX = closeBtn?.bounds?.centerX ?: (screenWidth * 0.90f).toInt(),
            tapY = closeBtn?.bounds?.centerY ?: (screenHeight * 0.36f).toInt(),
            detectedLabel = wrongModal,
          ) to orangeBand.centerY
        }

        NodeCalibrator.hasCancelConfirmationMarkers(ocrNodes) ||
          allText.contains("garder la tâche") ||
          allText.contains("garder la tache") -> {
          val keepNode =
            ocrNodes.firstOrNull {
              val n = NodeCalibrator.normalize(it.text)
              n.contains("garder la tâche") || n.contains("garder la tache") || n.contains("keep task")
            }
          return (if (keepNode != null) {
            ScreenDecision.TapKeepTask(keepNode, keepNode.bounds.centerX, keepNode.bounds.centerY)
          } else {
            ScreenDecision.WaitingForScreen("Confirmation d'annulation détectée — maintien de la tâche…")
          }) to orangeBand.centerY
        }

        hasOtherTaskModal -> {
          return ScreenDecision.TapOpenOtherTask(synthButton, centeredX, centeredY) to orangeBand.centerY
        }

        !ignoreFullTaskToast &&
          (NodeCalibrator.hasTaskFailedOrUnavailableMarkers(ocrNodes) ||
            allText.contains("toutes les places sont prises") ||
            allText.contains("dernière place")) -> {
          val nextNode =
            ocrNodes.firstOrNull {
              NodeCalibrator.isNextTaskActionLabel(NodeCalibrator.normalize(it.text)) &&
                it.bounds.top >= (screenHeight * 0.42f).toInt()
            }
          if (nextNode != null) {
            return ScreenDecision.TapNextTaskImmediate(synthButton, centeredX, centeredY) to orangeBand.centerY
          }
          val modalOpen = NodeCalibrator.hasOpenModalWithoutFullToast(ocrNodes)
          val closeBtn =
            if (modalOpen) NodeCalibrator.findModalCloseButton(ocrNodes, screenWidth, screenHeight) else null
          return ScreenDecision.DismissFullTaskNotice(
            closeNode = closeBtn,
            tapX = closeBtn?.bounds?.centerX ?: (screenWidth * 0.92f).toInt(),
            tapY = closeBtn?.bounds?.centerY ?: (screenHeight * 0.36f).toInt(),
            hasOpenModal = modalOpen,
          ) to orangeBand.centerY
        }

        !tooFastOcr &&
          (expectedStage == null ||
            expectedStage == TaskEventStage.VERIFY_SUBSCRIPTION ||
            expectedStage == TaskEventStage.POST_VERIFY_AND_NEXT) &&
          (NodeCalibrator.hasVerificationSubmittedMarkers(ocrNodes) ||
            hasNextTaskCountdown ||
            allText.contains("ouvrir « mes tâches") ||
            (allText.contains("mes tâches") && (allText.contains("tâche suivante") || hasNextTaskCountdown)) ||
            (useCalibrationCache &&
              CalibrationCache.matchesOrangeBand(CalibrationCache.nextTaskButton, centeredY, screenHeight) &&
              (allText.contains("vérification") || allText.contains("on vérifie") || hasNextTaskCountdown))) -> {
          if (useCalibrationCache) CalibrationCache.recordCacheHit()
          val confirmed = !NodeCalibrator.hasTaskFailedOrUnavailableMarkers(ocrNodes)
          val countdownOnly =
            hasNextTaskCountdown &&
              !ocrNodes.any { NodeCalibrator.isNextTaskActionLabel(NodeCalibrator.normalize(it.text)) }
          return ScreenDecision.WaitAndTapNextTask(
            node = synthButton,
            tapX = centeredX,
            tapY = centeredY,
            isConfirmedVerification = confirmed,
            isCountdownActive = countdownOnly,
          ) to orangeBand.centerY
        }

        hasStep4Markers ||
          (useCalibrationCache &&
            hasFollowedCurrentTask &&
            !hasStep3Markers &&
            CalibrationCache.matchesOrangeBand(CalibrationCache.verifyButton, centeredY, screenHeight) &&
            allText.contains("annuler")) -> {
          val allowVerifyStage =
            expectedStage == null ||
              expectedStage == TaskEventStage.VERIFY_SUBSCRIPTION ||
              expectedStage == TaskEventStage.POST_VERIFY_AND_NEXT
          val allowLinkStage =
            expectedStage == null ||
              expectedStage == TaskEventStage.OPEN_PROFILE_LINK ||
              expectedStage == TaskEventStage.START_TASK ||
              expectedStage == TaskEventStage.SELECT_TASK

          if (!hasFollowedCurrentTask && allowLinkStage) {
            val linkNode =
              ocrNodes.firstOrNull {
                val n = NodeCalibrator.normalize(it.text)
                NodeCalibrator.looksLikeInstagramUrlText(n) &&
                  it.bounds.top in (screenHeight * 0.22f).toInt()..(orangeBand.top - (screenHeight * 0.02f).toInt())
              }
            if (linkNode != null) {
              val calibratedX = NodeCalibrator.calibratedProfileLinkTapX(linkNode, screenWidth)
              return ScreenDecision.TapProfileLink(
                node = linkNode,
                tapX = calibratedX,
                tapY = linkNode.bounds.centerY,
                targetHandle = targetHandle,
                rewardUsd = rewardUsd,
              ) to orangeBand.centerY
            }
            return ScreenDecision.WaitingForScreen("Attente du lien Instagram…") to orangeBand.centerY
          }
          if (hasFollowedCurrentTask && allowVerifyStage) {
            if (useCalibrationCache && CalibrationCache.matchesOrangeBand(CalibrationCache.verifyButton, centeredY, screenHeight)) {
              CalibrationCache.recordCacheHit()
            }
            return ScreenDecision.TapVerifySubscription(
              node = synthButton,
              tapX = centeredX,
              tapY = centeredY,
              isTooFastRetry = tooFastOcr,
            ) to orangeBand.centerY
          }
          return ScreenDecision.WaitingForScreen(
            if (allowVerifyStage) "Recherche du bouton « Vérifier »…"
            else "Attente du lien Instagram…",
          ) to orangeBand.centerY
        }

        (expectedStage == null ||
          expectedStage == TaskEventStage.START_TASK ||
          expectedStage == TaskEventStage.SELECT_TASK) &&
          !hasStep4Markers &&
          !hasStartCountdown &&
          (hasStep3Markers ||
            (!hasFollowedCurrentTask &&
              (!useCalibrationCache || CalibrationCache.matchesOrangeBand(CalibrationCache.startButton, centeredY, screenHeight)) &&
              (allText.contains("récompense") || allText.contains("places")))) -> {
          if (useCalibrationCache && CalibrationCache.matchesOrangeBand(CalibrationCache.startButton, centeredY, screenHeight)) {
            CalibrationCache.recordCacheHit()
          }
          return ScreenDecision.TapStartTask(synthButton, centeredX, centeredY, targetHandle, rewardUsd) to orangeBand.centerY
        }
      }
    }

    // If OCR saw "Commencer" or "Vérifier" without an orange button around it (grey loading or countdown state),
    // never click it — wait for www.instagram.com, verification result, or orange readiness.
    if (textDecision is ScreenDecision.TapStartTask) {
      if (hasStartCountdown) {
        return ScreenDecision.WaitingForScreen("Attente du compte à rebours (« Commencer dans… »)") to orangeBand?.centerY
      }
      if (hasStep4Markers) {
        return ScreenDecision.WaitingForScreen("Transition vers la tâche en cours…") to orangeBand?.centerY
      }
      val hasOrangeAtStart =
        orangeBand != null &&
          abs(orangeBand.centerY - textDecision.tapY) <= (screenHeight * 0.08f).toInt()
      if (!hasOrangeAtStart) {
        return ScreenDecision.WaitingForScreen("« Commencer » gris — chargement du lien…") to orangeBand?.centerY
      }
    }

    if (textDecision is ScreenDecision.TapVerifySubscription) {
      val hasOrangeAtVerify =
        orangeBand != null &&
          abs(orangeBand.centerY - textDecision.tapY) <= (screenHeight * 0.08f).toInt()
      if (!hasOrangeAtVerify) {
        return ScreenDecision.WaitingForScreen("« Vérifier » gris — vérification en cours…") to orangeBand?.centerY
      }
    }

    // 3. Instagram color + layout assisted detection (ONLY when in an Instagram-capable event and NOT on pr.social!)
    val isIgContext =
      allowIgDecisions &&
        !effectiveOnPrSocial &&
        (isBrowserOnInstagramHint ||
          packageName in AutomationConfig.INSTAGRAM_PACKAGES ||
          ocrLooksLikeIg)

    if (isIgContext) {
      if (effectiveTaskType == InstagramTaskType.LIKE_POST) {
        if (textDecision is ScreenDecision.LikeVerified) {
          return textDecision to orangeBand?.centerY
        }
        val redHeartDetected =
          hasInstagramRedHeartIndicator(
            bitmap = bitmap,
            ignoreRect = ignoreRect,
            stridePx = pixelScanStridePx,
            checkLeftPostZone = recentlyTappedLike,
            lastLikeTapX = lastLikeTapX,
            lastLikeTapY = lastLikeTapY,
          )
        if (redHeartDetected && (recentlyTappedLike || packageName in AutomationConfig.INSTAGRAM_PACKAGES)) {
          return ScreenDecision.LikeVerified("Cœur rouge ♥") to orangeBand?.centerY
        }
        return textDecision to orangeBand?.centerY
      }

      val suggestionsTop =
        ocrNodes
          .filter {
            val t = NodeCalibrator.normalize(it.text)
            t.startsWith("suggestions") ||
              t.contains("suggestions pour vous") ||
              t.contains("comptes à découvrir") ||
              t.contains("comptes a decouvrir") ||
              t.contains("discover people") ||
              t == "voir tout" ||
              t == "afficher tout" ||
              t == "see all" ||
              t.startsWith("suggested")
          }
          .minOfOrNull { it.bounds.top } ?: (screenHeight * 0.80f).toInt()

      val msgPreNodes =
        ocrNodes.filter {
          val l = NodeCalibrator.normalize(it.text)
          (l == "envoyer un message" || l == "contacter" || l == "message") &&
            it.bounds.top in (screenHeight * 0.16f).toInt()..minOf(suggestionsTop - (screenHeight * 0.004f).toInt(), (screenHeight * 0.86f).toInt())
        }
      val msgPreTol = (screenHeight * 0.025f).toInt()
      fun onOcrMessageActionRow(node: UiNodeSnapshot): Boolean =
        msgPreNodes.any { msg -> abs(node.bounds.centerY - msg.bounds.centerY) <= msgPreTol }

      val singularStatWithCountRegex = Regex("""^\d[\d\s.,]*\s*(?:publication|post|abonné|abonne|abonnement|suivi|following)\b""")
      val primaryStatsNodes =
        ocrNodes.filter {
          val t = NodeCalibrator.normalize(it.text)
          !onOcrMessageActionRow(it) &&
            it.bounds.top in (screenHeight * 0.08f).toInt()..(screenHeight * 0.44f).toInt() &&
            (t == "publications" ||
              t.endsWith("publications") ||
              t == "publication" ||
              t == "posts" ||
              t.endsWith(" posts") ||
              t == "followers" ||
              t.endsWith("followers") ||
              t.endsWith(" following") ||
              t == "suivi(e)s" ||
              t.endsWith("suivi(e)s") ||
              t == "suivis" ||
              t.endsWith(" suivis") ||
              t == "abonnés" ||
              t.endsWith("abonnés") ||
              t == "abonnes" ||
              t.endsWith("abonnes") ||
              t == "abonnements" ||
              t.endsWith("abonnements") ||
              t == "abonnement" ||
              singularStatWithCountRegex.containsMatchIn(t))
        }
      val statsNodes =
        if (primaryStatsNodes.isEmpty()) {
          emptyList()
        } else {
          val statRowTol = (screenHeight * 0.030f).toInt()
          ocrNodes.filter { node ->
            if (node in primaryStatsNodes) return@filter true
            if (onOcrMessageActionRow(node)) return@filter false
            val t = NodeCalibrator.normalize(node.text)
            (t == "following" || t == "suivi(e)" || t == "suivi") &&
              primaryStatsNodes.any { stat -> abs(node.bounds.centerY - stat.bounds.centerY) <= statRowTol }
          }
        }

      val hasRealStats = statsNodes.isNotEmpty()
      val statsBottom =
        statsNodes.maxOfOrNull { it.bounds.bottom } ?: (screenHeight * 0.22f).toInt()

      val minFollowY =
        if (hasRealStats) {
          maxOf(statsBottom + (screenHeight * 0.010f).toInt(), (screenHeight * 0.17f).toInt())
        } else {
          (screenHeight * 0.17f).toInt()
        }
      val rowTolerance = (screenHeight * 0.032f).toInt()
      val preMsgMaxY = minOf(suggestionsTop - (screenHeight * 0.004f).toInt(), (screenHeight * 0.86f).toInt())

      val msgNode =
        ocrNodes.firstOrNull {
          val l = NodeCalibrator.normalize(it.text)
          (l == "envoyer un message" || l == "contacter" || l == "message") &&
            it.bounds.top in (screenHeight * 0.16f).toInt()..preMsgMaxY
        }

      val hasProfileHints =
        ocrNodes.any {
          val l = NodeCalibrator.normalize(it.text)
          l.contains("abonnés :") ||
            l.contains("abonnes :") ||
            l.contains("suivi par") ||
            l.contains("followed by") ||
            l.contains("ce compte est privé") ||
            l.contains("compte privé") ||
            l.contains("compte prive") ||
            l.contains("private account") ||
            l.contains("personnes suivent") ||
            l.contains("other followers") ||
            l == "highlights" ||
            l == "à la une"
        }

      val hasProfileStructureLoaded = hasRealStats || msgNode != null || hasProfileHints

      // If Envoyer un message / Contacter is present, clamp follow/followed detection strictly to that row!
      val maxFollowY =
        if (msgNode != null) {
          minOf(preMsgMaxY, msgNode.bounds.bottom + (screenHeight * 0.022f).toInt())
        } else {
          preMsgMaxY
        }

      val msgRowFollowedLabel =
        if (msgNode != null) {
          ocrNodes.firstOrNull {
            it.bounds.left < (screenWidth * 0.64f).toInt() &&
              abs(it.bounds.centerY - msgNode.bounds.centerY) < rowTolerance &&
              NodeCalibrator.isFollowedButtonLabel(NodeCalibrator.normalize(it.text))
          }
        } else {
          null
        }
      if (msgRowFollowedLabel != null && textDecision !is ScreenDecision.TapFollowButton) {
        return ScreenDecision.FollowVerified(msgRowFollowedLabel.text ?: "Suivi(e)") to orangeBand?.centerY
      }

      // 3a. Scan for an unclicked blue/indigo "Suivre" / "S'abonner" / "Follow" pill once profile structure or IG hint is loaded!
      val blueSearchMinY =
        if (msgNode != null) maxOf(minFollowY, msgNode.bounds.top - (screenHeight * 0.025f).toInt())
        else minFollowY
      val allowBlueFollowFallback =
        hasProfileStructureLoaded ||
          isBrowserOnInstagramHint ||
          (packageName in AutomationConfig.INSTAGRAM_PACKAGES && !allText.contains("reels"))
      val blueBand =
        if (allowBlueFollowFallback) {
          findInstagramBlueFollowButtonBand(
            bitmap = bitmap,
            minY = blueSearchMinY,
            maxY = maxFollowY,
            ignoreRect = ignoreRect,
            stridePx = pixelScanStridePx,
          )
        } else {
          null
        }

      if (blueBand != null) {
        val baseTapX =
          if (blueBand.isFullWidth) (screenWidth * 0.46f).toInt()
          else (screenWidth * 0.24f).toInt()
        val tapY = blueBand.centerY
        val safeTapX =
          if (blueBand.isFullWidth && ignoreRect?.contains(baseTapX, tapY) == true) {
            val leftCandidate = (screenWidth * 0.20f).toInt()
            val rightCandidate = (screenWidth * 0.78f).toInt()
            if (ignoreRect.contains(leftCandidate, tapY)) rightCandidate else leftCandidate
          } else {
            baseTapX
          }
        val rightBound =
          if (blueBand.isFullWidth) (screenWidth * 0.88f).toInt()
          else (screenWidth * 0.45f).toInt()
        val synthFollow =
          UiNodeSnapshot(
            id = 19_998,
            parentId = null,
            viewIdResourceName = null,
            className = "color.InstagramFollow",
            text = "Suivre",
            contentDescription = null,
            bounds = NodeBounds((screenWidth * 0.03f).toInt(), blueBand.top, rightBound, blueBand.bottom),
            isClickable = true,
            isVisibleToUser = true,
            isEnabled = true,
            depth = 1,
          )
        return ScreenDecision.TapFollowButton(synthFollow, safeTapX, tapY, confidence = 290) to orangeBand?.centerY
      }

      // 3b. Only when NO blue Follow button AND NO TapFollowButton exist, AND profile structure is loaded, verify explicit Followed text.
      if (hasProfileStructureLoaded && textDecision !is ScreenDecision.TapFollowButton) {
        if (msgNode != null) {
          val leftLabel =
            ocrNodes.firstOrNull {
              it.bounds.left < (screenWidth * 0.64f).toInt() &&
                abs(it.bounds.centerY - msgNode.bounds.centerY) < rowTolerance &&
                NodeCalibrator.isFollowedButtonLabel(NodeCalibrator.normalize(it.text))
            }
          if (leftLabel != null) {
            return ScreenDecision.FollowVerified(leftLabel.text ?: "Abonné") to orangeBand?.centerY
          }
        } else if (textDecision is ScreenDecision.FollowVerified) {
          return textDecision to orangeBand?.centerY
        }
      }

      if (textDecision is ScreenDecision.FollowVerified && hasProfileStructureLoaded) {
        return textDecision to orangeBand?.centerY
      }
      return ScreenDecision.WaitingForScreen("Chargement du profil Instagram…") to orangeBand?.centerY
    }

    return textDecision to orangeBand?.centerY
  }
}
