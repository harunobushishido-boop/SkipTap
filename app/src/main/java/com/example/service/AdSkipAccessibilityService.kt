package com.example.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.example.data.AppSettings
import com.example.data.LogEventType
import com.example.data.SettingsRepository
import com.example.domain.AdButtonDetector
import com.example.domain.CandidateKind
import com.example.domain.TrapMemory
import com.example.domain.VisualIconType
import com.example.domain.VisualTemplateMatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class AdSkipAccessibilityService : AccessibilityService() {

  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
  private lateinit var repository: SettingsRepository
  private val trapMemory = TrapMemory(defaultTtlMs = 120_000L)

  private var scanLoopJob: Job? = null
  private var pendingTapJob: Job? = null
  private var manualBackJob: Job? = null

  @Volatile private var lastScanTimeMs: Long = 0L
  @Volatile private var lastTapExecutedMs: Long = 0L
  @Volatile private var lastTapPackage: String = ""
  @Volatile private var lastTapX: Int = 0
  @Volatile private var lastTapY: Int = 0
  @Volatile private var lastTapLabel: String = ""

  @Volatile private var lastAdDetectedMs: Long = 0L
  @Volatile private var lastCountdownDetectedMs: Long = 0L
  @Volatile private var lastAutoBackMs: Long = 0L
  @Volatile private var lastHostPackage: String = ""
  @Volatile private var currentForegroundPackage: String = ""
  @Volatile private var lastBlockedSignature: String = ""
  @Volatile private var lastBlockedLoggedMs: Long = 0L

  override fun onServiceConnected() {
    super.onServiceConnected()
    repository = SettingsRepository.getInstance(applicationContext)
    repository.updateRuntimeState {
      it.copy(
        isAccessibilityConnected = true,
        lastStatusMessage = "ユーザー補助サービス接続完了（マルチウィンドウ対応）",
      )
    }
    repository.recordEvent(LogEventType.INFO, packageName, "SkipTap サービスが有効になりました")
    startPeriodicScanner()
    observeManualBackRequests()
  }

  private fun observeManualBackRequests() {
    manualBackJob?.cancel()
    manualBackJob =
      serviceScope.launch {
        repository.manualBackRequests.collectLatest {
          pendingTapJob?.cancel()
          val ok = performGlobalAction(GLOBAL_ACTION_BACK)
          if (ok) {
            repository.recordEvent(
              LogEventType.INFO,
              currentForegroundPackage.ifBlank { packageName },
              "フローティングHUDから「戻る」を実行しました",
            )
          }
        }
      }
  }

  override fun onAccessibilityEvent(event: AccessibilityEvent?) {
    if (event == null || !::repository.isInitialized) return
    val settings = repository.settings.value
    if (!settings.isDetectionEnabled) return

    val eventPkg = event.packageName?.toString().orEmpty()
    if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && eventPkg.isNotBlank()) {
      handleForegroundPackageChange(eventPkg, settings)
    }

    val now = System.currentTimeMillis()
    val burstInterval =
      if (settings.adaptiveBurstScan && now - lastCountdownDetectedMs < 8_000L) 220L
      else (settings.scanIntervalMs / 2).coerceAtLeast(220L)

    if (now - lastScanTimeMs >= burstInterval) {
      serviceScope.launch { evaluateCurrentScreen(settings) }
    }
  }

  override fun onInterrupt() {
    pendingTapJob?.cancel()
    if (::repository.isInitialized) {
      repository.updateRuntimeState {
        it.copy(lastStatusMessage = "ユーザー補助サービスが一時中断されました")
      }
    }
  }

  override fun onDestroy() {
    scanLoopJob?.cancel()
    pendingTapJob?.cancel()
    manualBackJob?.cancel()
    serviceScope.cancel()
    if (::repository.isInitialized) {
      repository.updateRuntimeState {
        it.copy(
          isAccessibilityConnected = false,
          isCountdownBurstActive = false,
          lastStatusMessage = "ユーザー補助サービス切断",
        )
      }
    }
    super.onDestroy()
  }

  private fun startPeriodicScanner() {
    scanLoopJob?.cancel()
    scanLoopJob =
      serviceScope.launch {
        while (isActive) {
          val settings = repository.settings.value
          val now = System.currentTimeMillis()
          val inBurst = settings.adaptiveBurstScan && (now - lastCountdownDetectedMs < 8_000L)
          if (settings.isDetectionEnabled) {
            evaluateCurrentScreen(settings)
          }
          val nextDelay =
            if (inBurst) 320L.coerceAtMost(settings.scanIntervalMs)
            else settings.scanIntervalMs.coerceIn(250L, 3000L)
          delay(nextDelay)
        }
      }
  }

  private fun handleForegroundPackageChange(newPkg: String, settings: AppSettings) {
    if (AdButtonDetector.isKeyboardPackage(newPkg) || newPkg == "com.android.systemui") {
      return
    }
    if (newPkg == currentForegroundPackage) return

    val prevHost = lastHostPackage
    currentForegroundPackage = newPkg

    if (AdButtonDetector.isLauncherPackage(newPkg)) {
      lastHostPackage = ""
      repository.updateRuntimeState {
        it.copy(currentForegroundPackage = newPkg, lastHostPackage = "")
      }
      return
    }

    val now = System.currentTimeMillis()
    val elapsedSinceAdOrTap = now - maxOf(lastTapExecutedMs, lastAdDetectedMs)

    if (
      AdButtonDetector.shouldAutoReturnOnPackageChange(
        previousHostPackage = prevHost,
        newForegroundPackage = newPkg,
        ownPackageName = packageName,
        settings = settings,
        lastAdOrTapElapsedMs = elapsedSinceAdOrTap,
      )
    ) {
      learnTrapIfTriggeredShortlyAfterTap(settings, now)
      triggerAutoBackWithRecovery(
        pkg = newPkg,
        reason = "広告外サイト・ストア ($newPkg) への遷移を検知し、元の画面へ戻りました",
      )
      return
    }

    if (!AdButtonDetector.isBrowserOrStorePackage(newPkg) && newPkg != packageName) {
      lastHostPackage = newPkg
    }

    repository.updateRuntimeState {
      it.copy(
        currentForegroundPackage = newPkg,
        lastHostPackage = lastHostPackage,
      )
    }
  }

  private fun learnTrapIfTriggeredShortlyAfterTap(settings: AppSettings, nowMs: Long) {
    if (!settings.learnTrapCoordinates) return
    if (nowMs - lastTapExecutedMs <= 7_000L && lastTapPackage.isNotBlank() && lastTapX > 0 && lastTapY > 0) {
      trapMemory.recordTrap(
        packageName = lastTapPackage,
        centerX = lastTapX,
        centerY = lastTapY,
        label = lastTapLabel,
        nowMs = nowMs,
      )
      repository.recordEvent(
        LogEventType.TRAP_LEARNED,
        lastTapPackage,
        "誤遷移トラップ学習: 「$lastTapLabel」($lastTapX, $lastTapY) を今後ブロック",
      )
      repository.updateRuntimeState {
        it.copy(activeTrapsCount = trapMemory.activeCount(nowMs))
      }
    }
  }

  private suspend fun evaluateCurrentScreen(settings: AppSettings) {
    val now = System.currentTimeMillis()
    lastScanTimeMs = now

    if (now - lastTapExecutedMs < 900L || now - lastAutoBackMs < 1100L) return

    val (imeVisible, imeTopY) = inspectImeWindowState()
    val candidateRoots = collectCandidateWindowRoots()
    if (candidateRoots.isEmpty()) return

    val metrics = resources.displayMetrics
    var matchedSomething = false
    var anyCountdown = false

    try {
      for (root in candidateRoots) {
        val activePkg = root.packageName?.toString().orEmpty()
        if (!AdButtonDetector.shouldMonitorPackage(activePkg, packageName, settings)) {
          continue
        }

        val snapshot = AdButtonDetector.captureSnapshot(root)
        val elapsedSinceAdOrTap = now - maxOf(lastTapExecutedMs, lastAdDetectedMs)

        if (
          AdButtonDetector.isInAppExternalLandingPage(
            nodes = snapshot,
            currentPackage = activePkg,
            screenHeight = metrics.heightPixels,
            settings = settings,
            lastAdOrTapElapsedMs = elapsedSinceAdOrTap,
          )
        ) {
          learnTrapIfTriggeredShortlyAfterTap(settings, now)
          triggerAutoBackWithRecovery(
            pkg = activePkg,
            reason = "アプリ内ブラウザ広告ページを検知したため前の画面へ戻りました",
          )
          return
        }

        val evaluation =
          AdButtonDetector.evaluate(
            nodes = snapshot,
            screenWidth = metrics.widthPixels,
            screenHeight = metrics.heightPixels,
            density = metrics.density,
            settings = settings,
            imeVisible = imeVisible,
            imeTopY = imeTopY,
            isCoordinateTrapped = { x, y -> trapMemory.isTrapped(activePkg, x, y, nowMs = now) },
          )

        if (evaluation.adContextDetected) {
          lastAdDetectedMs = now
        }
        if (evaluation.countdownDetected) {
          anyCountdown = true
          lastCountdownDetectedMs = now
        }

        for (blocked in evaluation.blockedFakeCloses) {
          val signature = "${blocked.label}@${blocked.bounds.left},${blocked.bounds.top}"
          if (signature != lastBlockedSignature || now - lastBlockedLoggedMs > 4000L) {
            lastBlockedSignature = signature
            lastBlockedLoggedMs = now
            repository.recordEvent(
              LogEventType.BLOCKED_FAKE_CLOSE,
              activePkg,
              "「${blocked.label}」をブロック (${blocked.reason})",
            )
          }
        }

        val candidate = evaluation.bestCandidate
        if (candidate != null) {
          matchedSomething = true
          scheduleDelayedNodeTap(
            activePkg = activePkg,
            clickableNodeId = candidate.clickableNodeId,
            label = candidate.label,
            kind = candidate.kind,
            fallbackX = candidate.bounds.centerX.toFloat(),
            fallbackY = candidate.bounds.centerY.toFloat(),
            delayMs = settings.tapDelayMs,
          )
          break
        }
      }

      val burstActive = anyCountdown && settings.adaptiveBurstScan
      repository.updateRuntimeState {
        it.copy(
          isCountdownBurstActive = burstActive,
          activeTrapsCount = trapMemory.activeCount(now),
          lastStatusMessage =
            if (burstActive) "カウントダウン終了待機（高速スキャン中）"
            else it.lastStatusMessage,
        )
      }

      if (!matchedSomething && settings.visualFallbackEnabled && ScreenCaptureService.isCapturing()) {
        val fallbackPkg = currentForegroundPackage.ifBlank { lastHostPackage }
        if (AdButtonDetector.shouldMonitorPackage(fallbackPkg, packageName, settings)) {
          val bitmap = ScreenCaptureService.captureLatestBitmap() ?: return
          try {
            val match =
              VisualTemplateMatcher.findSkipOrCloseIcon(
                screenshot = bitmap,
                closeButtonMode = settings.closeButtonMode,
                minConfidence = settings.visualMatchThreshold,
                imeVisible = imeVisible,
                isCoordinateTrapped = { x, y -> trapMemory.isTrapped(fallbackPkg, x, y, nowMs = now) },
              )
            if (match != null) {
              scheduleDelayedGestureTap(
                activePkg = fallbackPkg,
                matchType = match.type,
                x = match.screenX,
                y = match.screenY,
                confidence = match.confidence,
                delayMs = settings.tapDelayMs,
              )
            }
          } finally {
            bitmap.recycle()
          }
        }
      }
    } finally {
      for (root in candidateRoots) {
        @Suppress("DEPRECATION")
        root.recycle()
      }
    }
  }

  private fun collectCandidateWindowRoots(): List<AccessibilityNodeInfo> {
    val roots = mutableListOf<AccessibilityNodeInfo>()
    val activeWindows = try {
      windows
    } catch (_: Exception) {
      null
    }

    if (!activeWindows.isNullOrEmpty()) {
      // Highest layer / active / focused application windows first
      val sorted =
        activeWindows
          .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
          .sortedByDescending { (if (it.isActive) 1000 else 0) + (if (it.isFocused) 500 else 0) + it.layer }
      for (win in sorted) {
        val r = win.root ?: continue
        roots.add(r)
      }
    }

    if (roots.isEmpty()) {
      rootInActiveWindow?.let { roots.add(it) }
    }
    return roots
  }

  private fun inspectImeWindowState(): Pair<Boolean, Int?> {
    val activeWindows = try {
      windows
    } catch (_: Exception) {
      null
    } ?: return false to null

    var imeVisible = false
    var imeTop: Int? = null
    val rect = Rect()
    for (window in activeWindows) {
      if (window.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD) {
        imeVisible = true
        window.getBoundsInScreen(rect)
        if (rect.top > 0) {
          imeTop = imeTop?.let { minOf(it, rect.top) } ?: rect.top
        }
      }
    }
    return imeVisible to imeTop
  }

  private fun scheduleDelayedNodeTap(
    activePkg: String,
    clickableNodeId: Int,
    label: String,
    kind: CandidateKind,
    fallbackX: Float,
    fallbackY: Float,
    delayMs: Long,
  ) {
    if (pendingTapJob?.isActive == true) return
    pendingTapJob =
      serviceScope.launch {
        if (delayMs > 0) delay(delayMs)
        val settings = repository.settings.value
        if (!settings.isDetectionEnabled) return@launch

        var clicked = false
        val roots = collectCandidateWindowRoots()
        try {
          for (freshRoot in roots) {
            val freshPkg = freshRoot.packageName?.toString().orEmpty()
            if (freshPkg != activePkg) continue

            val targetNode = AdButtonDetector.findClickableNode(freshRoot, clickableNodeId)
            if (targetNode != null) {
              try {
                clicked = targetNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
              } finally {
                @Suppress("DEPRECATION")
                targetNode.recycle()
              }
              if (clicked) break
            }
          }
        } finally {
          for (r in roots) {
            @Suppress("DEPRECATION")
            r.recycle()
          }
        }

        if (!clicked) {
          clicked = dispatchGestureTap(fallbackX, fallbackY)
        }

        if (clicked) {
          lastTapExecutedMs = System.currentTimeMillis()
          lastTapPackage = activePkg
          lastTapX = fallbackX.toInt()
          lastTapY = fallbackY.toInt()
          lastTapLabel = label

          val eventType =
            if (kind == CandidateKind.SKIP_BUTTON) LogEventType.SKIPPED_BUTTON
            else LogEventType.CLOSED_VERIFIED
          val prefix =
            if (kind == CandidateKind.SKIP_BUTTON) "スキップ実行"
            else "正規閉じるタップ"
          repository.recordEvent(eventType, activePkg, "$prefix: 「$label」")
          repository.updateRuntimeState {
            it.copy(lastStatusMessage = "$prefix: 「$label」", isCountdownBurstActive = false)
          }
        }
      }
  }

  private fun scheduleDelayedGestureTap(
    activePkg: String,
    matchType: VisualIconType,
    x: Float,
    y: Float,
    confidence: Float,
    delayMs: Long,
  ) {
    if (pendingTapJob?.isActive == true) return
    pendingTapJob =
      serviceScope.launch {
        if (delayMs > 0) delay(delayMs)
        if (!repository.settings.value.isDetectionEnabled) return@launch
        val dispatched = dispatchGestureTap(x, y)
        if (dispatched) {
          lastTapExecutedMs = System.currentTimeMillis()
          lastTapPackage = activePkg
          lastTapX = x.toInt()
          lastTapY = y.toInt()
          lastTapLabel = if (matchType == VisualIconType.SKIP_CHEVRON) ">> (画像認識)" else "× (画像認識)"

          val pct = (confidence * 100).toInt()
          repository.recordEvent(
            LogEventType.VISUAL_GESTURE_TAP,
            activePkg,
            "画像認識タップ: $lastTapLabel (${x.toInt()}, ${y.toInt()}) 一致率${pct}%",
          )
        }
      }
  }

  private fun triggerAutoBackWithRecovery(pkg: String, reason: String) {
    val now = System.currentTimeMillis()
    if (now - lastAutoBackMs < 1300L) return
    lastAutoBackMs = now
    pendingTapJob?.cancel()

    val success = performGlobalAction(GLOBAL_ACTION_BACK)
    if (success) {
      repository.recordEvent(LogEventType.RETURNED_FROM_REDIRECT, pkg, reason)
      repository.updateRuntimeState {
        it.copy(lastStatusMessage = "広告外ページを戻り保護で閉じました")
      }
      // 2-step recovery check in case redirect pushed two browser/store history entries
      serviceScope.launch {
        delay(750L)
        val fg = rootInActiveWindow?.let { root ->
          try {
            root.packageName?.toString().orEmpty()
          } finally {
            @Suppress("DEPRECATION")
            root.recycle()
          }
        }.orEmpty()
        if (fg.isNotBlank() && AdButtonDetector.isBrowserOrStorePackage(fg) && fg == pkg) {
          performGlobalAction(GLOBAL_ACTION_BACK)
        }
      }
    }
  }

  private fun dispatchGestureTap(x: Float, y: Float): Boolean {
    if (x <= 0f || y <= 0f) return false
    val path = Path().apply { moveTo(x, y) }
    val stroke = GestureDescription.StrokeDescription(path, 0L, 45L)
    val gesture = GestureDescription.Builder().addStroke(stroke).build()
    return dispatchGesture(gesture, null, null)
  }
}
