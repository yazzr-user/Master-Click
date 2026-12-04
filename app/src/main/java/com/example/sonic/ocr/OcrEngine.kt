package com.example.sonic.ocr

import android.graphics.Bitmap
import android.os.SystemClock
import com.example.sonic.conditions.DetectedElement
import com.example.sonic.core.ScreenRegion
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs
import kotlin.math.roundToInt

data class OcrBatchResult(
  val elements: List<DetectedElement>,
  val fullText: String,
  val ocrDurationMs: Long,
  val skippedUnchangedFrame: Boolean
)

class OcrEngine {

  private var initialized = false
  private val recognizer by lazy {
    initialized = true
    TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
  }

  // Reusable small signature buffer for lightweight frame-change detection
  private val sampleBuffer = IntArray(256)
  private val previousSampleBuffer = IntArray(256)
  private var hasPreviousSignature = false

  /**
   * Checks a 16x16 grid inside active regions to skip redundant ML Kit OCR when screen pixels
   * have not changed noticeably.
   */
  fun hasFrameChanged(bitmap: Bitmap, regions: List<ScreenRegion>): Boolean {
    val active = regions.filter { it.enabled }
    val w = bitmap.width
    val h = bitmap.height
    if (w < 16 || h < 16) return true

    val sampleRegion = active.firstOrNull()
    val startX = ((sampleRegion?.leftNorm ?: 0f) * w).toInt().coerceIn(0, w - 1)
    val endX = ((sampleRegion?.rightNorm ?: 1f) * w).toInt().coerceIn(startX + 1, w)
    val startY = ((sampleRegion?.topNorm ?: 0f) * h).toInt().coerceIn(0, h - 1)
    val endY = ((sampleRegion?.bottomNorm ?: 1f) * h).toInt().coerceIn(startY + 1, h)

    val stepX = ((endX - startX) / 16).coerceAtLeast(1)
    val stepY = ((endY - startY) / 16).coerceAtLeast(1)

    var idx = 0
    var diffCount = 0
    for (gy in 0 until 16) {
      val py = (startY + gy * stepY).coerceIn(0, h - 1)
      for (gx in 0 until 16) {
        val px = (startX + gx * stepX).coerceIn(0, w - 1)
        val pixel = bitmap.getPixel(px, py)
        sampleBuffer[idx] = pixel
        if (hasPreviousSignature) {
          val prev = previousSampleBuffer[idx]
          val rDiff = abs(((pixel shr 16) and 0xFF) - ((prev shr 16) and 0xFF))
          val gDiff = abs(((pixel shr 8) and 0xFF) - ((prev shr 8) and 0xFF))
          val bDiff = abs((pixel and 0xFF) - (prev and 0xFF))
          if (rDiff + gDiff + bDiff > 24) {
            diffCount++
          }
        }
        idx++
      }
    }

    System.arraycopy(sampleBuffer, 0, previousSampleBuffer, 0, 256)
    if (!hasPreviousSignature) {
      hasPreviousSignature = true
      return true
    }
    return diffCount >= 4
  }

  fun resetFrameSignature() {
    hasPreviousSignature = false
  }

  suspend fun recognizeRegions(
    fullBitmap: Bitmap,
    regions: List<ScreenRegion>,
    scaleFactor: Float,
    forceScanIfUnchanged: Boolean = false
  ): OcrBatchResult {
    val startMs = SystemClock.elapsedRealtime()
    val enabledRegions = regions.filter { it.enabled }

    if (!forceScanIfUnchanged && !hasFrameChanged(fullBitmap, enabledRegions)) {
      return OcrBatchResult(
        elements = emptyList(),
        fullText = "",
        ocrDurationMs = SystemClock.elapsedRealtime() - startMs,
        skippedUnchangedFrame = true
      )
    }

    val safeScale = scaleFactor.coerceIn(0.35f, 1.0f)
    val fullW = fullBitmap.width.toFloat().coerceAtLeast(1f)
    val fullH = fullBitmap.height.toFloat().coerceAtLeast(1f)
    val detected = mutableListOf<DetectedElement>()

    val targetRegions = if (enabledRegions.isEmpty()) {
      listOf(ScreenRegion("full", "Full Screen", 0f, 0f, 1f, 1f, true))
    } else enabledRegions

    for (region in targetRegions) {
      val rx = (region.leftNorm * fullW).roundToInt().coerceIn(0, fullBitmap.width - 1)
      val ry = (region.topNorm * fullH).roundToInt().coerceIn(0, fullBitmap.height - 1)
      val rw = ((region.rightNorm - region.leftNorm) * fullW).roundToInt().coerceIn(8, fullBitmap.width - rx)
      val rh = ((region.bottomNorm - region.topNorm) * fullH).roundToInt().coerceIn(8, fullBitmap.height - ry)

      val cropped = Bitmap.createBitmap(fullBitmap, rx, ry, rw, rh)
      val scaled = if (safeScale < 0.98f) {
        val sw = (rw * safeScale).roundToInt().coerceAtLeast(32)
        val sh = (rh * safeScale).roundToInt().coerceAtLeast(32)
        Bitmap.createScaledBitmap(cropped, sw, sh, true).also {
          if (it !== cropped) cropped.recycle()
        }
      } else cropped

      try {
        val image = InputImage.fromBitmap(scaled, 0)
        val visionText = awaitTextRecognition(image)
        val scaleInv = 1f / safeScale
        for (block in visionText.textBlocks) {
          for (line in block.lines) {
            val lineText = line.text.trim()
            if (lineText.isEmpty()) continue
            val box = line.boundingBox
            val leftPx = rx + (box?.left ?: 0) * scaleInv
            val topPx = ry + (box?.top ?: 0) * scaleInv
            val rightPx = rx + (box?.right ?: scaled.width) * scaleInv
            val bottomPx = ry + (box?.bottom ?: scaled.height) * scaleInv
            detected.add(
              DetectedElement(
                text = lineText,
                leftNorm = (leftPx / fullW).coerceIn(0f, 1f),
                topNorm = (topPx / fullH).coerceIn(0f, 1f),
                rightNorm = (rightPx / fullW).coerceIn(0f, 1f),
                bottomNorm = (bottomPx / fullH).coerceIn(0f, 1f),
                containerId = "ocr_region_${region.id}",
                source = "OCR",
                clickable = false
              )
            )
          }
        }
      } finally {
        scaled.recycle()
      }
    }

    val elapsed = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(1L)
    return OcrBatchResult(
      elements = detected,
      fullText = detected.joinToString(" | ") { it.text },
      ocrDurationMs = elapsed,
      skippedUnchangedFrame = false
    )
  }

  private suspend fun awaitTextRecognition(image: InputImage) =
    suspendCancellableCoroutine { cont ->
      recognizer.process(image)
        .addOnSuccessListener { result ->
          if (cont.isActive) cont.resume(result)
        }
        .addOnFailureListener { err ->
          if (cont.isActive) cont.resumeWithException(err)
        }
    }

  fun close() {
    if (initialized) {
      recognizer.close()
    }
  }
}
