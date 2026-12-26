package com.example.service

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.data.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlin.math.abs

class OverlayControllerService : Service() {

  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private lateinit var repository: SettingsRepository
  private var windowManager: WindowManager? = null
  private var floatingView: View? = null
  private var statusDotView: View? = null
  private var statusLabelView: TextView? = null
  private var drawerContainer: LinearLayout? = null
  private var layoutParams: WindowManager.LayoutParams? = null
  private var idleDimJob: Job? = null
  private var isDrawerExpanded = false

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onCreate() {
    super.onCreate()
    repository = SettingsRepository.getInstance(applicationContext)
    windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager

    if (!startForegroundCompat()) {
      stopSelf()
      return
    }

    if (!Settings.canDrawOverlays(this)) {
      stopSelf()
      return
    }

    attachOverlayView()
    observeState()
    scheduleIdleDim()
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    if (intent?.action == ACTION_STOP) {
      stopSelf()
      return START_NOT_STICKY
    }
    return START_STICKY
  }

  private fun startForegroundCompat(): Boolean {
    return try {
      createNotificationChannel()
      val openAppIntent =
        PendingIntent.getActivity(
          this,
          101,
          Intent(this, MainActivity::class.java),
          PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
      val notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
          .setContentTitle(getString(R.string.app_name))
          .setContentText("フローティングHUDコントローラーを表示中")
          .setSmallIcon(android.R.drawable.ic_media_ff)
          .setOngoing(true)
          .setContentIntent(openAppIntent)
          .build()

      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        startForeground(
          NOTIFICATION_ID,
          notification,
          ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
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
          getString(R.string.notification_channel_overlay_name),
          NotificationManager.IMPORTANCE_LOW,
        ).apply {
          description = getString(R.string.notification_channel_overlay_desc)
          setShowBadge(false)
        }
      manager.createNotificationChannel(channel)
    }
  }

  @SuppressLint("ClickableViewAccessibility")
  private fun attachOverlayView() {
    val wm = windowManager ?: return
    val density = resources.displayMetrics.density
    val dp = { value: Int -> (value * density).toInt() }

    val rootColumn =
      LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.END
      }

    val pillRow =
      LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(48)
        setPadding(dp(12), dp(6), dp(8), dp(6))
        background =
          GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(24).toFloat()
            setColor(Color.parseColor("#EA0F172A"))
            setStroke(dp(1), Color.parseColor("#802DD4BF"))
          }
        elevation = dp(8).toFloat()
      }

    val dot =
      View(this).apply {
        layoutParams = LinearLayout.LayoutParams(dp(10), dp(10)).apply { marginEnd = dp(8) }
        background =
          GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.parseColor("#2DD4BF"))
          }
      }
    statusDotView = dot

    val label =
      TextView(this).apply {
        text = getString(R.string.overlay_status_active)
        setTextColor(Color.WHITE)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
        setPadding(0, 0, dp(6), 0)
      }
    statusLabelView = label

    val drawer =
      LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        visibility = View.GONE
        setPadding(dp(8), dp(4), dp(8), dp(4))
        layoutParams =
          LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
          ).apply { topMargin = dp(6) }
        background =
          GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(18).toFloat()
            setColor(Color.parseColor("#EA0F172A"))
            setStroke(dp(1), Color.parseColor("#66334155"))
          }
        elevation = dp(8).toFloat()
      }
    drawerContainer = drawer

    val forceBackBtn =
      TextView(this).apply {
        text = "戻る"
        setTextColor(Color.parseColor("#38BDF8"))
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
        minimumHeight = dp(40)
        gravity = Gravity.CENTER
        setPadding(dp(10), dp(4), dp(10), dp(4))
        contentDescription = "前の画面に戻る"
        setOnClickListener {
          wakeOverlay()
          repository.requestManualBack()
          isDrawerExpanded = false
          drawer.visibility = View.GONE
        }
      }

    val openSettingsBtn =
      TextView(this).apply {
        text = "設定"
        setTextColor(Color.parseColor("#CBD5E1"))
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
        minimumHeight = dp(40)
        gravity = Gravity.CENTER
        setPadding(dp(10), dp(4), dp(10), dp(4))
        contentDescription = "SkipTap設定を開く"
        setOnClickListener {
          wakeOverlay()
          isDrawerExpanded = false
          drawer.visibility = View.GONE
          val launchIntent =
            Intent(this@OverlayControllerService, MainActivity::class.java).apply {
              addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
          startActivity(launchIntent)
        }
      }

    drawer.addView(forceBackBtn)
    drawer.addView(openSettingsBtn)

    val menuBtn =
      ImageButton(this).apply {
        setImageResource(android.R.drawable.ic_menu_more)
        setColorFilter(Color.parseColor("#CBD5E1"))
        background = null
        contentDescription = "クイックメニューを開く"
        layoutParams = LinearLayout.LayoutParams(dp(34), dp(34))
        setOnClickListener {
          wakeOverlay()
          isDrawerExpanded = !isDrawerExpanded
          drawer.visibility = if (isDrawerExpanded) View.VISIBLE else View.GONE
        }
      }

    pillRow.addView(dot)
    pillRow.addView(label)
    pillRow.addView(menuBtn)

    rootColumn.addView(pillRow)
    rootColumn.addView(drawer)

    val overlayType =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
      } else {
        @Suppress("DEPRECATION")
        WindowManager.LayoutParams.TYPE_PHONE
      }

    val params =
      WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.WRAP_CONTENT,
        overlayType,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
          WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.TRANSLUCENT,
      ).apply {
        gravity = Gravity.TOP or Gravity.START
        x = dp(12)
        y = dp(180)
      }
    layoutParams = params

    var initialX = 0
    var initialY = 0
    var initialTouchX = 0f
    var initialTouchY = 0f
    var isDragging = false

    pillRow.setOnTouchListener { _, event ->
      wakeOverlay()
      when (event.action) {
        MotionEvent.ACTION_DOWN -> {
          initialX = params.x
          initialY = params.y
          initialTouchX = event.rawX
          initialTouchY = event.rawY
          isDragging = false
          true
        }
        MotionEvent.ACTION_MOVE -> {
          val dx = (event.rawX - initialTouchX).toInt()
          val dy = (event.rawY - initialTouchY).toInt()
          if (abs(dx) > dp(6) || abs(dy) > dp(6)) {
            isDragging = true
          }
          if (isDragging) {
            params.x = initialX + dx
            params.y = initialY + dy
            try {
              wm.updateViewLayout(rootColumn, params)
            } catch (_: Throwable) {
            }
          }
          true
        }
        MotionEvent.ACTION_UP -> {
          if (!isDragging) {
            repository.toggleDetectionEnabled()
          } else {
            val screenW = resources.displayMetrics.widthPixels
            val centerX = params.x + rootColumn.width / 2
            val targetX =
              if (centerX < screenW / 2) dp(8)
              else (screenW - rootColumn.width - dp(8)).coerceAtLeast(dp(8))
            animateSnapToX(wm, rootColumn, params, params.x, targetX)
          }
          true
        }
        else -> false
      }
    }

    try {
      wm.addView(rootColumn, params)
      floatingView = rootColumn
      repository.updateRuntimeState { it.copy(isOverlayActive = true) }
    } catch (_: Throwable) {
      floatingView = null
      stopSelf()
    }
  }

  private fun animateSnapToX(
    wm: WindowManager,
    view: View,
    params: WindowManager.LayoutParams,
    startX: Int,
    endX: Int,
  ) {
    ValueAnimator.ofInt(startX, endX).apply {
      duration = 180L
      interpolator = DecelerateInterpolator()
      addUpdateListener { anim ->
        if (floatingView != null) {
          params.x = anim.animatedValue as Int
          try {
            wm.updateViewLayout(view, params)
          } catch (_: Exception) {
          }
        }
      }
      start()
    }
  }

  private fun wakeOverlay() {
    floatingView?.alpha = 1.0f
    scheduleIdleDim()
  }

  private fun scheduleIdleDim() {
    idleDimJob?.cancel()
    idleDimJob =
      serviceScope.launch {
        delay(4_000L)
        if (!isDrawerExpanded) {
          floatingView?.animate()?.alpha(0.65f)?.setDuration(300L)?.start()
        }
      }
  }

  private fun observeState() {
    serviceScope.launch {
      combine(repository.settings, repository.stats, repository.runtimeState) { settings, stats, runtime ->
        Triple(settings, stats, runtime)
      }.collectLatest { (settings, stats, runtime) ->
        if (!settings.isFloatingControllerEnabled) {
          stopSelf()
          return@collectLatest
        }
        val totalProtected = stats.skipTapCount + stats.fakeCloseBlockedCount + stats.redirectReturnedCount
        updatePillVisual(
          isActive = settings.isDetectionEnabled,
          isConnected = runtime.isAccessibilityConnected,
          isBurst = runtime.isCountdownBurstActive,
          totalCount = totalProtected,
        )
      }
    }
  }

  private fun updatePillVisual(
    isActive: Boolean,
    isConnected: Boolean,
    isBurst: Boolean,
    totalCount: Int,
  ) {
    val dotDrawable = statusDotView?.background as? GradientDrawable
    val pillRow = (floatingView as? LinearLayout)?.getChildAt(0)
    val bgDrawable = pillRow?.background as? GradientDrawable
    val density = resources.displayMetrics.density
    val suffix = if (totalCount > 0) " • $totalCount" else ""

    when {
      isActive && !isConnected -> {
        dotDrawable?.setColor(Color.parseColor("#EF4444"))
        bgDrawable?.setStroke((1.5f * density).toInt(), Color.parseColor("#80EF4444"))
        statusLabelView?.text = "未接続$suffix"
      }
      isActive && isBurst -> {
        dotDrawable?.setColor(Color.parseColor("#38BDF8"))
        bgDrawable?.setStroke((1.5f * density).toInt(), Color.parseColor("#A038BDF8"))
        statusLabelView?.text = "待機中(高速)$suffix"
      }
      isActive -> {
        dotDrawable?.setColor(Color.parseColor("#2DD4BF"))
        bgDrawable?.setStroke((1.5f * density).toInt(), Color.parseColor("#802DD4BF"))
        statusLabelView?.text = "${getString(R.string.overlay_status_active)}$suffix"
      }
      else -> {
        dotDrawable?.setColor(Color.parseColor("#F59E0B"))
        bgDrawable?.setStroke((1.5f * density).toInt(), Color.parseColor("#80F59E0B"))
        statusLabelView?.text = "${getString(R.string.overlay_status_paused)}$suffix"
      }
    }
  }

  override fun onDestroy() {
    idleDimJob?.cancel()
    serviceScope.cancel()
    floatingView?.let { view ->
      try {
        windowManager?.removeView(view)
      } catch (_: Exception) {
      }
    }
    floatingView = null
    repository.updateRuntimeState { it.copy(isOverlayActive = false) }
    super.onDestroy()
  }

  companion object {
    private const val CHANNEL_ID = "skiptap_overlay_controller"
    private const val NOTIFICATION_ID = 2001
    const val ACTION_STOP = "com.example.service.STOP_OVERLAY"

    fun start(context: Context) {
      if (!Settings.canDrawOverlays(context)) return
      val intent = Intent(context, OverlayControllerService::class.java)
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
      context.stopService(Intent(context, OverlayControllerService::class.java))
    }
  }
}
