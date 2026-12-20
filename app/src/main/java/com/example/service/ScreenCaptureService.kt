package com.example.service

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.data.LogEventType
import com.example.data.SettingsRepository

class ScreenCaptureService : Service() {

  private var mediaProjection: MediaProjection? = null
  private var virtualDisplay: VirtualDisplay? = null
  private var imageReader: ImageReader? = null
  private val handler = Handler(Looper.getMainLooper())

  private val projectionCallback =
    object : MediaProjection.Callback() {
      override fun onStop() {
        cleanupCapture()
        SettingsRepository.getInstance(applicationContext).updateRuntimeState {
          it.copy(isScreenCaptureActive = false)
        }
        stopSelf()
      }
    }

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    if (intent?.action == ACTION_STOP) {
      stopSelf()
      return START_NOT_STICKY
    }

    val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
      ?: Activity.RESULT_CANCELED
    val data: Intent? =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        intent?.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
      } else {
        @Suppress("DEPRECATION")
        intent?.getParcelableExtra(EXTRA_RESULT_DATA)
      }

    if (resultCode != Activity.RESULT_OK || data == null) {
      stopSelf()
      return START_NOT_STICKY
    }

    if (!startForegroundCompat()) {
      stopSelf()
      return START_NOT_STICKY
    }

    return try {
      val projectionManager =
        getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
      val projection = projectionManager.getMediaProjection(resultCode, data)
      if (projection == null) {
        stopSelf()
        return START_NOT_STICKY
      }

      cleanupCapture()
      mediaProjection = projection
      projection.registerCallback(projectionCallback, handler)

      val metrics = resources.displayMetrics
      val width = metrics.widthPixels.coerceAtLeast(360)
      val height = metrics.heightPixels.coerceAtLeast(640)
      val densityDpi = metrics.densityDpi

      val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
      imageReader = reader
      virtualDisplay =
        projection.createVirtualDisplay(
          "SkipTapVisualCapture",
          width,
          height,
          densityDpi,
          DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
          reader.surface,
          null,
          handler,
        )

      activeReader = reader
      SettingsRepository.getInstance(applicationContext).apply {
        updateRuntimeState { it.copy(isScreenCaptureActive = true) }
        recordEvent(LogEventType.INFO, packageName, "画面認識フォールバック（MediaProjection）を開始しました")
      }
      START_NOT_STICKY
    } catch (_: Throwable) {
      cleanupCapture()
      SettingsRepository.getInstance(applicationContext).updateRuntimeState {
        it.copy(isScreenCaptureActive = false)
      }
      stopSelf()
      START_NOT_STICKY
    }
  }

  private fun startForegroundCompat(): Boolean {
    return try {
      createNotificationChannel()
      val openIntent =
        PendingIntent.getActivity(
          this,
          102,
          Intent(this, MainActivity::class.java),
          PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
      val notification: Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
          .setContentTitle(getString(R.string.app_name))
          .setContentText("画像認識フォールバックが待機中")
          .setSmallIcon(android.R.drawable.ic_menu_view)
          .setOngoing(true)
          .setContentIntent(openIntent)
          .build()

      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        startForeground(
          NOTIFICATION_ID,
          notification,
          ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION,
        )
      } else {
        startForeground(NOTIFICATION_ID, notification)
      }
      true
    } catch (_: Throwable) {
      false
    }
  }

  private fun createNotificationChannel() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val manager = getSystemService(NotificationManager::class.java)
      val channel =
        NotificationChannel(
          CHANNEL_ID,
          getString(R.string.notification_channel_capture_name),
          NotificationManager.IMPORTANCE_LOW,
        ).apply {
          description = getString(R.string.notification_channel_capture_desc)
          setShowBadge(false)
        }
      manager.createNotificationChannel(channel)
    }
  }

  private fun cleanupCapture() {
    activeReader = null
    try {
      virtualDisplay?.release()
    } catch (_: Throwable) {
    }
    virtualDisplay = null
    try {
      imageReader?.close()
    } catch (_: Throwable) {
    }
    imageReader = null
    try {
      mediaProjection?.unregisterCallback(projectionCallback)
    } catch (_: Throwable) {
    }
    try {
      mediaProjection?.stop()
    } catch (_: Throwable) {
    }
    mediaProjection = null
  }

  override fun onDestroy() {
    cleanupCapture()
    SettingsRepository.getInstance(applicationContext).updateRuntimeState {
      it.copy(isScreenCaptureActive = false)
    }
    super.onDestroy()
  }

  companion object {
    private const val CHANNEL_ID = "skiptap_screen_capture"
    private const val NOTIFICATION_ID = 2002
    const val ACTION_STOP = "com.example.service.STOP_SCREEN_CAPTURE"
    const val EXTRA_RESULT_CODE = "extra_result_code"
    const val EXTRA_RESULT_DATA = "extra_result_data"

    @Volatile private var activeReader: ImageReader? = null

    fun isCapturing(): Boolean = activeReader != null

    fun captureLatestBitmap(): Bitmap? {
      val reader = activeReader ?: return null
      val image = try {
        reader.acquireLatestImage()
      } catch (_: Throwable) {
        null
      } ?: return null

      return try {
        val plane = image.planes[0]
        val buffer = plane.buffer
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        val rowPadding = rowStride - pixelStride * image.width
        val rawBitmap =
          Bitmap.createBitmap(
            image.width + rowPadding / pixelStride,
            image.height,
            Bitmap.Config.ARGB_8888,
          )
        rawBitmap.copyPixelsFromBuffer(buffer)
        if (rowPadding == 0) {
          rawBitmap
        } else {
          Bitmap.createBitmap(rawBitmap, 0, 0, image.width, image.height).also {
            rawBitmap.recycle()
          }
        }
      } catch (_: Throwable) {
        null
      } finally {
        try {
          image.close()
        } catch (_: Throwable) {
        }
      }
    }

    fun start(context: Context, resultCode: Int, data: Intent) {
      val intent =
        Intent(context, ScreenCaptureService::class.java).apply {
          putExtra(EXTRA_RESULT_CODE, resultCode)
          putExtra(EXTRA_RESULT_DATA, data)
        }
      try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
          context.startForegroundService(intent)
        } else {
          context.startService(intent)
        }
      } catch (_: Throwable) {
      }
    }

    fun stop(context: Context) {
      context.stopService(Intent(context, ScreenCaptureService::class.java))
    }
  }
}
