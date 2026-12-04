package com.example.sonic.ocr

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import java.util.concurrent.atomic.AtomicBoolean

data class CapturedFrame(
  val bitmap: Bitmap,
  val captureDurationMs: Long,
  val droppedPrevious: Boolean
)

class ScreenCaptureManager(private val context: Context) {

  private var mediaProjection: MediaProjection? = null
  private var virtualDisplay: VirtualDisplay? = null
  private var imageReader: ImageReader? = null
  private var captureThread: HandlerThread? = null
  private var captureHandler: Handler? = null

  private var reusableBitmap: Bitmap? = null
  private var captureWidth: Int = 0
  private var captureHeight: Int = 0
  private val isAcquiring = AtomicBoolean(false)

  @Volatile
  var isReady: Boolean = false
    private set

  var onProjectionStopped: (() -> Unit)? = null

  fun startProjection(resultCode: Int, data: Intent, scaleFactor: Float = 0.75f): Boolean {
    if (resultCode != Activity.RESULT_OK) return false
    stopProjection()

    val mgr = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
    val projection = mgr.getMediaProjection(resultCode, data) ?: return false
    mediaProjection = projection

    val dm = context.resources.displayMetrics
    val safeScale = scaleFactor.coerceIn(0.35f, 1.0f)
    captureWidth = (dm.widthPixels * safeScale).toInt().coerceAtLeast(360)
    captureHeight = (dm.heightPixels * safeScale).toInt().coerceAtLeast(640)

    captureThread = HandlerThread("SonicCaptureThread").apply { start() }
    captureHandler = Handler(captureThread!!.looper)

    projection.registerCallback(object : MediaProjection.Callback() {
      override fun onStop() {
        isReady = false
        onProjectionStopped?.invoke()
      }
    }, captureHandler)

    imageReader = ImageReader.newInstance(
      captureWidth,
      captureHeight,
      PixelFormat.RGBA_8888,
      2 // Strictly bounded buffer to avoid queuing unlimited screenshots
    )

    virtualDisplay = projection.createVirtualDisplay(
      "SonicOcrDisplay",
      captureWidth,
      captureHeight,
      dm.densityDpi,
      DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
      imageReader!!.surface,
      null,
      captureHandler
    )
    isReady = true
    return true
  }

  /**
   * Acquires the latest frame without queueing stale images.
   * Reuses internal Bitmap buffer to prevent GC churn on 4GB RAM devices.
   */
  fun captureLatestFrame(): CapturedFrame? {
    val reader = imageReader ?: return null
    if (!isReady) return null
    if (!isAcquiring.compareAndSet(false, true)) {
      return null // Backpressure guard: drop frame while previous acquisition runs
    }

    val t0 = SystemClock.elapsedRealtime()
    var image: Image? = null
    return try {
      image = reader.acquireLatestImage() ?: return null
      val plane = image.planes.firstOrNull() ?: return null
      val buffer = plane.buffer
      val pixelStride = plane.pixelStride
      val rowStride = plane.rowStride
      val rowPadding = rowStride - pixelStride * image.width

      val paddedWidth = image.width + rowPadding / pixelStride
      val bmp = reusableBitmap?.takeIf {
        !it.isRecycled && it.width == paddedWidth && it.height == image.height
      } ?: Bitmap.createBitmap(paddedWidth, image.height, Bitmap.Config.ARGB_8888).also {
        reusableBitmap?.recycle()
        reusableBitmap = it
      }

      bmp.copyPixelsFromBuffer(buffer)
      val cropped = if (paddedWidth != image.width) {
        Bitmap.createBitmap(bmp, 0, 0, image.width, image.height)
      } else {
        bmp.copy(Bitmap.Config.ARGB_8888, false)
      }
      val elapsed = (SystemClock.elapsedRealtime() - t0).coerceAtLeast(1L)
      CapturedFrame(cropped, elapsed, droppedPrevious = false)
    } catch (_: Throwable) {
      null
    } finally {
      try {
        image?.close()
      } catch (_: Throwable) {}
      isAcquiring.set(false)
    }
  }

  fun stopProjection() {
    isReady = false
    try { virtualDisplay?.release() } catch (_: Throwable) {}
    try { imageReader?.close() } catch (_: Throwable) {}
    try { mediaProjection?.stop() } catch (_: Throwable) {}
    try { captureThread?.quitSafely() } catch (_: Throwable) {}
    try { reusableBitmap?.recycle() } catch (_: Throwable) {}
    virtualDisplay = null
    imageReader = null
    mediaProjection = null
    captureThread = null
    captureHandler = null
    reusableBitmap = null
  }
}
