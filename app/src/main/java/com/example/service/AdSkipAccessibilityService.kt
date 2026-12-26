package com.example.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Path
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.util.DisplayMetrics
import android.util.Log
import android.view.Display
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.example.data.AppSettings
import com.example.data.LogEventType
import com.example.data.SettingsRepository
import com.example.domain.AdButtonDetector
import com.example.domain.CandidateKind
import com.example.domain.FreezeRecoveryTracker
import com.example.domain.HumanTapPlanner
import com.example.domain.SessionSafetyEvaluator
import com.example.domain.TapCandidate
import com.example.domain.TrapMemory
import com.example.domain.UiNodeSnapshot
import com.example.domain.VisualIconType
import com.example.domain.VisualTemplateMatcher
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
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

  private val coroutineExceptionHandler =
    CoroutineExceptionHandler { _, throwable ->
      Log.w(TAG, "Recovered from coroutine error in SkipTap service", throwable)
    }
  private val serviceScope =
    CoroutineScope(SupervisorJob() + Dispatchers.Default + coroutineExceptionHandler)
  private lateinit var repository: SettingsRepository
  private val trapMemory = TrapMemory(defaultTtlMs = 120_000L)
  private val freezeRecoveryTracker = FreezeRecoveryTracker()
  private val isScanning = AtomicBoolean(false)

  private var scanLoopJob: Job? = null
  private var pendingTapJob: Job? = null
  private var manualBackJob: Job? = null
  private var settingsWatchJob: Job? = null

  @Volatile private var mutedByService: Boolean = false
  @Volatile private var isPausedForLowBattery: Boolean = false
  @Volatile private var lastHeartbeatSentMs: Long = 0L
  @Volatile private var sessionStartedAtMs: Long = 0L
  @Volatile private var sessionActionCount: Int = 0
  @Volatile private var lastObservedDetectionEnabled: Boolean = false

  @Volatile private var lastScanTimeMs: Long = 0L
  @Volatile private var lastTapExecutedMs: Long = 0L
  @Volatile private var lastTapPackage: String = ""
  @Volatile private var lastTapX: Int = 0
  @Volatile private var lastTapY: Int = 0
  @Volatile private var lastTapLabel: String = ""
  @Volatile private var lastTapKind: CandidateKind? = null
  @Volatile private var lastHumanTapX: Int = -1
  @Volatile private var lastHumanTapY: Int = -1

  @Volatile private var lastAdDetectedMs: Long = 0L
  @Volatile private var lastAdActivitySeenMs: Long = 0L
  @Volatile private var adSessionStartMs: Long = 0L
  @Volatile private var lastRevealTouchMs: Long = 0L
  @Volatile private var revealTouchCountInSession: Int = 0
  @Volatile private var lastCountdownDetectedMs: Long = 0L
  @Volatile private var lastAutoBackMs: Long = 0L
  @Volatile private var lastHostPackage: String = ""
  @Volatile private var currentForegroundPackage: String = ""
  @Volatile private var lastBlockedSignature: String = ""
  @Volatile private var lastBlockedLoggedMs: Long = 0L
  @Volatile private var lastTrimaActionMs: Long = 0L
  @Volatile private var lastTrimaSignature: String = ""
  @Volatile private var lastTrimaRetryTappedMs: Long = 0L
  @Volatile private var trimaCardFallbackTappedForRetry: Boolean = false
  @Volatile private var lastTrimaDiagLogMs: Long = 0L
  @Volatile private var lastAttemptX: Int = 0
  @Volatile private var lastAttemptY: Int = 0
  @Volatile private var lastAttemptTimeMs: Long = 0L
  @Volatile private var sameCoordAttemptCount: Int = 0

  private val adActivityClassHints =
    listOf(
      "adactivity",
      "interstitial",
      "rewarded",
      "rewardvideo",
      "fullscreenvideo",
      "applovin",
      "ttreward",
      "ttfullscreen",
      "ttlanding",
      "pangle",
      "bytedance",
      "mbreward",
      "mbridge",
      "mintegral",
      "vungle",
      "ironsource",
      "unityads",
      "adview",
      "playable",
      "five",
      "maio",
      "nend",
      "imobile",
      "inmobi",
      "chartboost",
      "tapjoy",
      "fyber",
      "moloco",
      "adbrowser",
      "adoverlay",
    )

  override fun onServiceConnected() {
    super.onServiceConnected()
    repository = SettingsRepository.getInstance(applicationContext)
    val now = System.currentTimeMillis()
    val initialEnabled = repository.settings.value.isDetectionEnabled
    lastObservedDetectionEnabled = initialEnabled
    isPausedForLowBattery = false
    lastHeartbeatSentMs = now
    if (initialEnabled) {
      sessionStartedAtMs = now
      sessionActionCount = 0
    }
    repository.updateRuntimeState {
      it.copy(
        isAccessibilityConnected = true,
        isPausedForLowBattery = false,
        lastHeartbeatMs = now,
        lastStatusMessage = "ユーザー補助サービス接続完了（マルチウィンドウ対応）",
      )
    }
    repository.recordEvent(LogEventType.INFO, packageName, "SkipTap サービスが有効になりました")
    Log.d(TAG, "Service connected enabled=$initialEnabled filter=${repository.settings.value.filterMode}")
    observeSettingsChanges()
    startPeriodicScanner()
    observeManualBackRequests()
  }

  private fun observeSettingsChanges() {
    settingsWatchJob?.cancel()
    settingsWatchJob =
      serviceScope.launch {
        repository.settings.collectLatest { settings ->
          if (settings.isDetectionEnabled && !lastObservedDetectionEnabled) {
            sessionStartedAtMs = System.currentTimeMillis()
            sessionActionCount = 0
            isPausedForLowBattery = false
            freezeRecoveryTracker.reset()
            repository.updateRuntimeState {
              it.copy(
                autoPauseReason = "",
                isPausedForLowBattery = false,
                sessionElapsedMinutes = 0,
                sessionActionCount = 0,
              )
            }
          } else if (!settings.isDetectionEnabled && lastObservedDetectionEnabled) {
            isPausedForLowBattery = false
            updateAdAudioMute(false)
            freezeRecoveryTracker.reset()
          }
          if (settings.stopBelowBatteryPercent <= 0 && isPausedForLowBattery) {
            isPausedForLowBattery = false
            repository.updateRuntimeState {
              it.copy(isPausedForLowBattery = false, autoPauseReason = "")
            }
          }
          if (!settings.autoMuteDuringAds) {
            updateAdAudioMute(false)
          }
          if (scanLoopJob?.isActive != true) {
            startPeriodicScanner()
          }
          lastObservedDetectionEnabled = settings.isDetectionEnabled
        }
      }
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
    try {
      // Self-healing watchdog: revive the periodic scanner if it ever stopped
      if (scanLoopJob?.isActive != true) {
        startPeriodicScanner()
      }
      val settings = repository.settings.value
      if (!settings.isDetectionEnabled || isPausedForLowBattery) return
      if (!isScreenInteractive()) return

      val eventPkg = event.packageName?.toString().orEmpty()
      val isWindowStateChanged = event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED

      if (isWindowStateChanged) {
        val eventClass = event.className?.toString().orEmpty().lowercase()
        if (adActivityClassHints.any { eventClass.contains(it) }) {
          val now = System.currentTimeMillis()
          lastAdActivitySeenMs = now
          if (adSessionStartMs == 0L) {
            adSessionStartMs = now
            revealTouchCountInSession = 0
          }
        }
        if (eventPkg.isNotBlank() && eventPkg != packageName) {
          handleForegroundPackageChange(eventPkg, settings)
        }
      } else {
        // Ignore high-frequency content events from unmonitored apps to avoid battery/IPC drain & OEM kills
        if (
          eventPkg.isNotBlank() &&
            eventPkg != packageName &&
            !AdButtonDetector.shouldMonitorPackage(eventPkg, packageName, settings) &&
            !AdButtonDetector.isBrowserOrStorePackage(eventPkg)
        ) {
          return
        }
      }

      if (eventPkg == packageName) return

      val now = System.currentTimeMillis()
      normalizeFutureTimestamps(now)
      val burstInterval =
        if (settings.adaptiveBurstScan && now - lastCountdownDetectedMs < 8_000L) 220L
        else (settings.scanIntervalMs / 2).coerceAtLeast(220L)

      if (now - lastScanTimeMs >= burstInterval && !isScanning.get()) {
        serviceScope.launch {
          try {
            evaluateCurrentScreen(settings)
          } catch (e: CancellationException) {
            throw e
          } catch (t: Throwable) {
            Log.w(TAG, "Event-triggered scan failed", t)
          }
        }
      }
    } catch (t: Throwable) {
      Log.w(TAG, "Error handling accessibility event", t)
    }
  }

  override fun onInterrupt() {
    pendingTapJob?.cancel()
    updateAdAudioMute(false)
    if (::repository.isInitialized) {
      repository.updateRuntimeState {
        it.copy(lastStatusMessage = "ユーザー補助サービスが一時中断されました")
      }
    }
  }

  override fun onUnbind(intent: Intent?): Boolean {
    scanLoopJob?.cancel()
    pendingTapJob?.cancel()
    manualBackJob?.cancel()
    settingsWatchJob?.cancel()
    isPausedForLowBattery = false
    updateAdAudioMute(false)
    if (::repository.isInitialized) {
      repository.updateRuntimeState {
        it.copy(
          isAccessibilityConnected = false,
          isCountdownBurstActive = false,
          isAdMutedByService = false,
          isPausedForLowBattery = false,
          lastStatusMessage = "ユーザー補助サービスが切断されました（システム終了またはOFF）",
        )
      }
    }
    Log.d(TAG, "Service unbound")
    return false
  }

  override fun onDestroy() {
    Log.d(TAG, "Service destroyed")
    scanLoopJob?.cancel()
    pendingTapJob?.cancel()
    manualBackJob?.cancel()
    settingsWatchJob?.cancel()
    isPausedForLowBattery = false
    updateAdAudioMute(false)
    serviceScope.cancel()
    if (::repository.isInitialized) {
      repository.updateRuntimeState {
        it.copy(
          isAccessibilityConnected = false,
          isCountdownBurstActive = false,
          isAdMutedByService = false,
          isPausedForLowBattery = false,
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
          var nextDelay = 1200L
          try {
            val settings = repository.settings.value
            val now = System.currentTimeMillis()
            normalizeFutureTimestamps(now)

            if (now - lastHeartbeatSentMs >= 10_000L) {
              lastHeartbeatSentMs = now
              repository.updateRuntimeState { it.copy(lastHeartbeatMs = now) }
            }

            if (!isScreenInteractive()) {
              // Avoid hammering Accessibility IPC while the screen is off
              if (mutedByService) {
                updateAdAudioMute(false)
              }
              delay(3_000L)
              continue
            }

            val inBurst = settings.adaptiveBurstScan && (now - lastCountdownDetectedMs < 8_000L)
            if (settings.isDetectionEnabled) {
              if (sessionStartedAtMs == 0L || sessionStartedAtMs > now) {
                sessionStartedAtMs = now
              }
              val (batteryPct, isCharging) = readBatteryState()
              val elapsedMin = ((now - sessionStartedAtMs).coerceAtLeast(0L) / 60_000L).toInt()
              repository.updateRuntimeState {
                it.copy(
                  sessionElapsedMinutes = elapsedMin,
                  sessionActionCount = sessionActionCount,
                  batteryPercent = batteryPct,
                  isCharging = isCharging,
                )
              }

              if (isPausedForLowBattery) {
                val recovered =
                  settings.stopBelowBatteryPercent <= 0 ||
                    isCharging ||
                    batteryPct >= settings.stopBelowBatteryPercent + 5
                if (recovered) {
                  isPausedForLowBattery = false
                  repository.updateRuntimeState {
                    it.copy(
                      isPausedForLowBattery = false,
                      autoPauseReason = "",
                      lastStatusMessage = "バッテリー回復を検知し自動再開しました",
                    )
                  }
                  repository.recordEvent(
                    LogEventType.INFO,
                    currentForegroundPackage.ifBlank { packageName },
                    "充電またはバッテリー回復を検知し、監視を自動再開しました (${batteryPct}%)",
                  )
                } else {
                  delay(5_000L)
                  continue
                }
              }

              val safety =
                SessionSafetyEvaluator.evaluate(
                  settings = settings,
                  sessionStartedAtMs = sessionStartedAtMs,
                  nowMs = now,
                  sessionActionCount = sessionActionCount,
                  batteryPercent = batteryPct,
                  isCharging = isCharging,
                )
              if (safety.shouldPause) {
                pendingTapJob?.cancel()
                updateAdAudioMute(false)
                freezeRecoveryTracker.reset()
                val lowBatteryPause =
                  settings.stopBelowBatteryPercent > 0 &&
                    !isCharging &&
                    batteryPct <= settings.stopBelowBatteryPercent
                if (lowBatteryPause) {
                  // Do NOT overwrite DETECTION_ENABLED=false in DataStore; auto-resume after charging!
                  isPausedForLowBattery = true
                  repository.recordEvent(
                    LogEventType.INFO,
                    currentForegroundPackage.ifBlank { packageName },
                    "${safety.reason}（充電または残量回復で自動再開）",
                  )
                  repository.updateRuntimeState {
                    it.copy(
                      isPausedForLowBattery = true,
                      autoPauseReason = "${safety.reason}（充電または残量回復で自動再開）",
                      lastStatusMessage = "電池残量低下のため一時待機中",
                      isCountdownBurstActive = false,
                    )
                  }
                  delay(5_000L)
                  continue
                } else {
                  repository.setAutoPauseReason(safety.reason)
                  repository.setDetectionEnabled(false)
                  repository.recordEvent(
                    LogEventType.INFO,
                    currentForegroundPackage.ifBlank { packageName },
                    safety.reason,
                  )
                  repository.updateRuntimeState {
                    it.copy(
                      autoPauseReason = safety.reason,
                      lastStatusMessage = safety.reason,
                      isCountdownBurstActive = false,
                    )
                  }
                }
              } else {
                evaluateCurrentScreen(settings)
              }
            }

            val fg = currentForegroundPackage
            val isFgIdleUnmonitored =
              fg.isNotBlank() &&
                fg != packageName &&
                !AdButtonDetector.shouldMonitorPackage(fg, packageName, settings) &&
                !AdButtonDetector.isBrowserOrStorePackage(fg) &&
                (now - lastAdDetectedMs > 20_000L)
            nextDelay =
              if (isFgIdleUnmonitored) {
                1_800L
              } else {
                HumanTapPlanner.computeScanIntervalMs(settings.scanIntervalMs, inBurst)
              }
          } catch (e: CancellationException) {
            throw e
          } catch (t: Throwable) {
            Log.w(TAG, "Recovered from scanner loop error", t)
            nextDelay = 1_500L
          }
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
    adSessionStartMs = 0L
    revealTouchCountInSession = 0

    if (AdButtonDetector.isLauncherPackage(newPkg)) {
      lastHostPackage = ""
      lastTapExecutedMs = 0L
      lastTapKind = null
      updateAdAudioMute(false)
      freezeRecoveryTracker.reset()
      repository.updateRuntimeState {
        it.copy(currentForegroundPackage = newPkg, lastHostPackage = "")
      }
      return
    }

    val now = System.currentTimeMillis()
    val elapsedSinceAdOrTap = now - maxOf(lastTapExecutedMs, lastAdDetectedMs, lastAdActivitySeenMs)

    if (
      AdButtonDetector.shouldAutoReturnOnPackageChange(
        previousHostPackage = prevHost,
        newForegroundPackage = newPkg,
        ownPackageName = packageName,
        settings = settings,
        lastAdOrTapElapsedMs = elapsedSinceAdOrTap,
      )
    ) {
      learnTrapIfTriggeredShortlyAfterTap(settings, now, fromExternalPackageRedirect = true)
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

  private fun learnTrapIfTriggeredShortlyAfterTap(
    settings: AppSettings,
    nowMs: Long,
    fromExternalPackageRedirect: Boolean,
  ) {
    if (!settings.learnTrapCoordinates) return
    val tapKind = lastTapKind ?: return
    if (tapKind == CandidateKind.TRIMA_ACTION) {
      lastTapExecutedMs = 0L
      lastTapKind = null
      return
    }
    val elapsedMs = nowMs - lastTapExecutedMs
    if (elapsedMs in 0L..3_200L && lastTapPackage.isNotBlank() && lastTapX > 0 && lastTapY > 0) {
      val pkg = lastTapPackage
      val x = lastTapX
      val y = lastTapY
      val label = lastTapLabel

      // Consume the tap attribution immediately so one redirect/back cycle can never double-count
      lastTapExecutedMs = 0L
      lastTapKind = null

      val confirmedPersistent =
        trapMemory.recordSuspiciousHit(
          packageName = pkg,
          centerX = x,
          centerY = y,
          label = label,
          nowMs = nowMs,
          confirmThreshold = 2,
        )

      if (fromExternalPackageRedirect && confirmedPersistent) {
        val screen = readRealScreenBounds()
        if (screen.width > 0 && screen.height > 0) {
          repository.recordLearnedTrapZone(
            packageName = pkg,
            normX = x.toFloat() / screen.width,
            normY = y.toFloat() / screen.height,
            label = label,
          )
        }
        repository.recordEvent(
          LogEventType.TRAP_LEARNED,
          pkg,
          "誤遷移トラップ学習（再発確認）: 「$label」($x, $y) を今後ブロック",
        )
      } else {
        repository.recordEvent(
          LogEventType.INFO,
          pkg,
          "一時回避: 「$label」($x, $y) 直後の遷移を検知（誤学習防止のため再発時のみ永続登録）",
        )
      }
      repository.updateRuntimeState {
        it.copy(activeTrapsCount = trapMemory.activeCount(nowMs))
      }
    }
  }

  private suspend fun evaluateCurrentScreen(settings: AppSettings) {
    if (!isScanning.compareAndSet(false, true)) return
    try {
      evaluateCurrentScreenLocked(settings)
    } finally {
      isScanning.set(false)
    }
  }

  private suspend fun evaluateCurrentScreenLocked(settings: AppSettings) {
    val now = System.currentTimeMillis()
    normalizeFutureTimestamps(now)
    lastScanTimeMs = now

    if (now - lastTapExecutedMs < 900L || now - lastAutoBackMs < 1100L) return

    val activeWinPkg =
      try {
        rootInActiveWindow?.let { r ->
          try {
            r.packageName?.toString().orEmpty()
          } finally {
            safeRecycle(r)
          }
        }.orEmpty()
      } catch (_: Throwable) {
        ""
      }

    val (imeVisible, imeTopY) = inspectImeWindowState()
    val candidateRoots = collectCandidateWindowRoots()
    if (candidateRoots.isEmpty()) return

    val topAppWindowPkg =
      try {
        candidateRoots.firstOrNull()?.packageName?.toString().orEmpty()
      } catch (_: Throwable) {
        ""
      }
    // Never scan when SkipTap's own UI is the active foreground application window
    if (topAppWindowPkg == packageName || (topAppWindowPkg.isBlank() && activeWinPkg == packageName)) {
      currentForegroundPackage = packageName
      updateAdAudioMute(false)
      freezeRecoveryTracker.reset()
      for (root in candidateRoots) {
        safeRecycle(root)
      }
      return
    }
    val observedForeground = topAppWindowPkg.ifBlank { activeWinPkg }
    if (
      observedForeground.isNotBlank() &&
        observedForeground != currentForegroundPackage &&
        !AdButtonDetector.isKeyboardPackage(observedForeground) &&
        observedForeground != "com.android.systemui"
    ) {
      handleForegroundPackageChange(observedForeground, settings)
    }

    val screen = readRealScreenBounds()
    val metrics = screen.toLegacyCompat()
    var matchedSomething = false
    var anyCountdown = false
    var anyAdContext = (now - lastAdActivitySeenMs <= 20_000L)
    var primarySnapshot: Map<Int, UiNodeSnapshot>? = null
    var primaryPkg = currentForegroundPackage.ifBlank { lastHostPackage }

    try {
      for (root in candidateRoots) {
        val rawRootPkg =
          try {
            root.packageName?.toString().orEmpty()
          } catch (_: Throwable) {
            ""
          }
        val activePkg = rawRootPkg.ifBlank { activeWinPkg }
        if (activePkg.isBlank() || activePkg == packageName) {
          continue
        }
        if (!AdButtonDetector.shouldMonitorPackage(activePkg, packageName, settings)) {
          continue
        }

        val snapshot = AdButtonDetector.captureSnapshot(root)
        if (primarySnapshot == null && snapshot.isNotEmpty()) {
          primarySnapshot = snapshot
          primaryPkg = activePkg
        }

        val elapsedSinceAdOrTap = now - maxOf(lastTapExecutedMs, lastAdDetectedMs, lastAdActivitySeenMs)

        if (
          AdButtonDetector.isInAppExternalLandingPage(
            nodes = snapshot,
            currentPackage = activePkg,
            screenHeight = metrics.heightPixels,
            settings = settings,
            lastAdOrTapElapsedMs = elapsedSinceAdOrTap,
          )
        ) {
          learnTrapIfTriggeredShortlyAfterTap(settings, now, fromExternalPackageRedirect = false)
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
            activePackage = activePkg,
            inAdContextHint = (now - lastAdActivitySeenMs <= 25_000L),
            recentTrimaRetryHint = (now - lastTrimaRetryTappedMs <= 90_000L),
            isCoordinateTrapped = { x, y ->
              trapMemory.isTrapped(activePkg, x, y, nowMs = now) ||
                AdButtonDetector.isPersistentTrapMatch(
                  packageName = activePkg,
                  centerX = x,
                  centerY = y,
                  screenWidth = metrics.widthPixels,
                  screenHeight = metrics.heightPixels,
                  zones = settings.learnedTrapZones,
                )
            },
          )

        if (evaluation.adContextDetected) {
          lastAdDetectedMs = now
          anyAdContext = true
          if (adSessionStartMs == 0L) {
            adSessionStartMs = now
            revealTouchCountInSession = 0
          }
        }
        if (evaluation.countdownDetected) {
          anyCountdown = true
          lastCountdownDetectedMs = now
        }

        var loggedNewBlock = false
        for (blocked in evaluation.blockedFakeCloses) {
          val signature = "${blocked.label}@${blocked.bounds.left},${blocked.bounds.top}"
          if (signature != lastBlockedSignature || now - lastBlockedLoggedMs > 4000L) {
            lastBlockedSignature = signature
            lastBlockedLoggedMs = now
            loggedNewBlock = true
            Log.d(
              TAG,
              "Ad BLOCKED pkg=$activePkg label='${blocked.label}' reason='${blocked.reason}' bounds=${blocked.bounds.left},${blocked.bounds.top}-${blocked.bounds.right},${blocked.bounds.bottom}",
            )
            repository.recordEvent(
              LogEventType.BLOCKED_FAKE_CLOSE,
              activePkg,
              "「${blocked.label}」をブロック (${blocked.reason})",
            )
          }
        }
        if (loggedNewBlock && evaluation.matchedBlockRuleIds.isNotEmpty()) {
          repository.incrementBlockRuleHits(evaluation.matchedBlockRuleIds)
        }

        val candidate = evaluation.bestCandidate
        if (candidate != null) {
          if (
            candidate.kind == CandidateKind.TRIMA_ACTION &&
              ((candidate.actionTag == lastTrimaSignature && now - lastTrimaActionMs < 3500L) ||
                now - lastTrimaActionMs < 1600L)
          ) {
            continue
          }
          matchedSomething = true
          if (AdButtonDetector.isTrimaPackage(activePkg) || evaluation.adContextDetected) {
            if (candidate.kind == CandidateKind.TRIMA_ACTION) {
              Log.d(
                TAG,
                "Trima MATCHED tag=${candidate.actionTag} score=${candidate.score} label='${candidate.label}' bounds=${candidate.bounds.left},${candidate.bounds.top}-${candidate.bounds.right},${candidate.bounds.bottom} clickable=${candidate.clickableNodeId}",
              )
            } else {
              Log.d(
                TAG,
                "Ad MATCHED pkg=$activePkg kind=${candidate.kind} score=${candidate.score} label='${candidate.label}' bounds=${candidate.bounds.left},${candidate.bounds.top}-${candidate.bounds.right},${candidate.bounds.bottom} clickable=${candidate.clickableNodeId} gesture=${candidate.useGestureTap}",
              )
            }
          }
          scheduleDelayedNodeTap(
            activePkg = activePkg,
            initialCandidate = candidate,
            delayMs = settings.tapDelayMs,
          )
          break
        } else if (
          ((AdButtonDetector.isTrimaPackage(activePkg) && settings.trimaAutoPlayEnabled) ||
            evaluation.adContextDetected) &&
            now - lastTrimaDiagLogMs >= 5_000L
        ) {
          val clues =
            snapshot.values
              .asSequence()
              .filter { n ->
                if (!n.isVisibleToUser || n.bounds.height <= 4 || n.bounds.width <= 4) return@filter false
                val raw = "${n.text} ${n.contentDescription}".trim()
                val lower = raw.lowercase()
                raw.isNotEmpty() &&
                  (raw.contains("60") ||
                    raw.contains("動画") ||
                    raw.contains("広告") ||
                    raw.contains("カプセル") ||
                    raw.contains("ガチャ") ||
                    raw.contains("獲得") ||
                    raw.contains("タンク") ||
                    raw.contains("?") ||
                    raw.contains("？") ||
                    raw.contains("閉じる") ||
                    raw.contains("×") ||
                    raw.contains("シェア") ||
                    raw.contains("トランプ") ||
                    raw.contains("当たり") ||
                    raw.contains("ハズレ") ||
                    raw.contains("倍") ||
                    lower.contains("skip") ||
                    lower.contains("meta") ||
                    lower.contains("ad 1") ||
                    lower.contains("ad 2") ||
                    lower.contains("ad 3") ||
                    raw.contains("詳しくはこちら") ||
                    raw.contains("詳細を表示"))
              }
              .take(10)
              .map { n ->
                "['${n.text}'/'${n.contentDescription}' c=${n.isClickable} e=${n.isEnabled} ${n.bounds.left},${n.bounds.top}-${n.bounds.right},${n.bounds.bottom}]"
              }
              .toList()
          if (clues.isNotEmpty() || evaluation.adContextDetected) {
            lastTrimaDiagLogMs = now
            Log.d(
              TAG,
              "Trima unmatched pkg=$activePkg screen=${metrics.widthPixels}x${metrics.heightPixels} nodes=${snapshot.size} adCtx=${evaluation.adContextDetected} cd=${evaluation.countdownDetected} watch=${settings.trimaAutoWatchCapsule} collect=${settings.trimaAutoCollectMileage} retry=${settings.trimaAutoRetry} clues=${clues.joinToString(" ")}",
            )
            val topMaxY = (metrics.heightPixels * 0.26f).toInt()
            val topMinX = (metrics.widthPixels * 0.45f).toInt()
            val topCornerNodes =
              snapshot.values
                .asSequence()
                .filter { n ->
                  if (!n.isVisibleToUser || n.bounds.height <= 4 || n.bounds.width <= 4) return@filter false
                  val lower = "${n.text} ${n.contentDescription} ${n.viewIdResourceName}".lowercase()
                  val clsLower = n.className.lowercase()
                  lower.contains("skip") ||
                    (n.bounds.centerY <= topMaxY &&
                      n.bounds.centerX >= topMinX &&
                      (n.isClickable ||
                        clsLower.contains("image") ||
                        clsLower.contains("button") ||
                        n.text.isNotBlank() ||
                        n.contentDescription.isNotBlank() ||
                        n.viewIdResourceName.isNotBlank()))
                }
                .take(16)
                .map { n ->
                  val cls = n.className.substringAfterLast('.')
                  val vid = n.viewIdResourceName.substringAfterLast('/')
                  val txt = n.text.replace("\n", " ").take(20)
                  val dsc = n.contentDescription.replace("\n", " ").take(20)
                  "{$cls id=$vid '$txt'/'$dsc' c=${n.isClickable} e=${n.isEnabled} ${n.bounds.left},${n.bounds.top}-${n.bounds.right},${n.bounds.bottom}}"
                }
                .toList()
            if (topCornerNodes.isNotEmpty()) {
              Log.d(TAG, "Trima topCorner: ${topCornerNodes.joinToString(" ")}")
            }
            val yMin = (metrics.heightPixels * 0.42f).toInt()
            val yMax = (metrics.heightPixels * 0.88f).toInt()
            val lowerNodes =
              snapshot.values
                .asSequence()
                .filter { n ->
                  n.isVisibleToUser &&
                    n.bounds.height > 8 &&
                    n.bounds.width > 8 &&
                    n.bounds.centerY in yMin..yMax &&
                    (n.isClickable ||
                      n.text.isNotBlank() ||
                      n.contentDescription.isNotBlank() ||
                      n.viewIdResourceName.isNotBlank())
                }
                .take(24)
                .map { n ->
                  val cls = n.className.substringAfterLast('.')
                  val vid = n.viewIdResourceName.substringAfterLast('/')
                  val txt = n.text.replace("\n", " ").take(20)
                  val dsc = n.contentDescription.replace("\n", " ").take(20)
                  "{$cls id=$vid '$txt'/'$dsc' c=${n.isClickable} ${n.bounds.left},${n.bounds.top}-${n.bounds.right},${n.bounds.bottom}}"
                }
                .toList()
            if (lowerNodes.isNotEmpty()) {
              Log.d(TAG, "Trima lowerNodes: ${lowerNodes.joinToString(" ")}")
            }
          }
        }
      }

      if (!anyAdContext && !anyCountdown) {
        adSessionStartMs = 0L
        revealTouchCountInSession = 0
      }

      val shouldMuteNow =
        settings.isDetectionEnabled && settings.autoMuteDuringAds && (anyAdContext || anyCountdown)
      updateAdAudioMute(shouldMuteNow)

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

      // Visual template matching fallback
      if (!matchedSomething && !anyCountdown && settings.visualFallbackEnabled && ScreenCaptureService.isCapturing()) {
        if (AdButtonDetector.shouldMonitorPackage(primaryPkg, packageName, settings)) {
          val bitmap = ScreenCaptureService.captureLatestBitmap()
          if (bitmap != null) {
            try {
              val match =
                VisualTemplateMatcher.findSkipOrCloseIcon(
                  screenshot = bitmap,
                  closeButtonMode = settings.closeButtonMode,
                  minConfidence = settings.visualMatchThreshold,
                  imeVisible = imeVisible,
                  isCoordinateTrapped = { x, y ->
                    trapMemory.isTrapped(primaryPkg, x, y, nowMs = now) ||
                      AdButtonDetector.isPersistentTrapMatch(
                        packageName = primaryPkg,
                        centerX = x,
                        centerY = y,
                        screenWidth = metrics.widthPixels,
                        screenHeight = metrics.heightPixels,
                        zones = settings.learnedTrapZones,
                      )
                  },
                )
              if (match != null) {
                matchedSomething = true
                scheduleDelayedGestureTap(
                  activePkg = primaryPkg,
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
      }

      // Trima 10x Penguin Card / Playing Card Game fallback: if cards are rendered without Accessibility nodes
      // after tapping "ガチャWチャンスに挑戦" (even if a video ad ran in between), tap a random cell in the 4x3 grid.
      if (
        !matchedSomething &&
          !anyCountdown &&
          !imeVisible &&
          (now - lastAdDetectedMs > 5_000L) &&
          AdButtonDetector.isTrimaPackage(primaryPkg) &&
          settings.trimaAutoPlayEnabled &&
          settings.trimaAutoCardGame &&
          pendingTapJob?.isActive != true &&
          primarySnapshot != null &&
          !trimaCardFallbackTappedForRetry &&
          (now - lastTrimaRetryTappedMs in 2_200L..12_000L) &&
          AdButtonDetector.isTrimaPlainCardFallbackEligible(primarySnapshot)
      ) {
        val cols = listOf(0.16f, 0.39f, 0.61f, 0.84f)
        val rows = listOf(0.35f, 0.49f, 0.63f)
        val jitterX = (kotlin.random.Random.nextFloat() * 2f - 1f) * 0.035f
        val jitterY = (kotlin.random.Random.nextFloat() * 2f - 1f) * 0.035f
        val col = (cols[kotlin.random.Random.nextInt(cols.size)] + jitterX).coerceIn(0.08f, 0.92f)
        val row = (rows[kotlin.random.Random.nextInt(rows.size)] + jitterY).coerceIn(0.25f, 0.72f)
        val cardX = metrics.widthPixels * col
        val cardY = metrics.heightPixels * row
        if (dispatchGestureTap(cardX, cardY)) {
          trimaCardFallbackTappedForRetry = true
          lastTapExecutedMs = now
          lastTapKind = CandidateKind.TRIMA_ACTION
          lastHumanTapX = cardX.toInt()
          lastHumanTapY = cardY.toInt()
          lastTrimaActionMs = now
          lastTrimaSignature = "card_game"
          sessionActionCount++
          repository.recordEvent(
            LogEventType.TRIMA_ACTION,
            primaryPkg,
            "トリマ自動操作: 「10倍トランプ (ランダム選択)」",
          )
        }
      }

      // Modern ads that hide × / Skip until the screen is touched:
      // If an ad context is active, no button is visible, no countdown is running, and >= 2.6s elapsed,
      // gently touch a safe non-CTA spot to reveal the hidden controls!
      if (
        !matchedSomething &&
          !anyCountdown &&
          !imeVisible &&
          anyAdContext &&
          settings.autoTouchToRevealClose &&
          pendingTapJob?.isActive != true &&
          primarySnapshot != null &&
          adSessionStartMs > 0L &&
          now - adSessionStartMs >= 2_600L &&
          now - lastRevealTouchMs >= 4_500L &&
          revealTouchCountInSession < 2
      ) {
        val revealAction =
          AdButtonDetector.findSafeRevealTouchPoint(
            nodes = primarySnapshot,
            screenWidth = metrics.widthPixels,
            screenHeight = metrics.heightPixels,
          )
        val dispatched =
          if (revealAction.useMicroSwipe) {
            dispatchMicroSwipe(revealAction.x, revealAction.y)
          } else {
            dispatchGestureTap(revealAction.x, revealAction.y)
          }
        if (dispatched) {
          lastRevealTouchMs = now
          revealTouchCountInSession++
          lastCountdownDetectedMs = now // Trigger fast follow-up scan right after touching
          repository.recordEvent(
            LogEventType.INFO,
            primaryPkg,
            "隠れた×/スキップ表示のため画面をタッチしました (${revealTouchCountInSession}回目)",
          )
        }
      }

      // Freeze / loading-stuck auto recovery
      val snapshotForFreeze = primarySnapshot
      if (
        snapshotForFreeze != null &&
          primaryPkg.isNotBlank() &&
          AdButtonDetector.shouldMonitorPackage(primaryPkg, packageName, settings)
      ) {
        val isLoadingWait = AdButtonDetector.isAdLoadingWaitScreen(snapshotForFreeze)
        val screenSig =
          freezeRecoveryTracker.buildScreenSignature(
            packageName = primaryPkg,
            nodes = snapshotForFreeze,
            isLoadingScreen = isLoadingWait,
          )
        val recoveryDecision =
          freezeRecoveryTracker.evaluate(
            nowMs = now,
            settings = settings,
            packageName = primaryPkg,
            screenSignature = screenSig,
            isLoadingWaitScreen = isLoadingWait,
            inAdContext = anyAdContext || adSessionStartMs > 0L,
            anyCountdown = anyCountdown,
            matchedSomething = matchedSomething,
            lastTapOrActionMs = maxOf(lastTapExecutedMs, lastTrimaActionMs, lastRevealTouchMs),
          )
        if (recoveryDecision.shouldRecover) {
          val backed = performGlobalAction(GLOBAL_ACTION_BACK)
          if (backed) {
            lastAutoBackMs = now
            pendingTapJob?.cancel()
            lastAdDetectedMs = 0L
            lastAdActivitySeenMs = 0L
            adSessionStartMs = 0L
            updateAdAudioMute(false)
            repository.recordEvent(LogEventType.INFO, primaryPkg, recoveryDecision.reason)
            repository.updateRuntimeState {
              it.copy(lastStatusMessage = "読み込み停止を検知し前の画面へ戻りました")
            }
          }
        }
      }
    } finally {
      for (root in candidateRoots) {
        safeRecycle(root)
      }
    }
  }

  private fun collectCandidateWindowRoots(): List<AccessibilityNodeInfo> {
    val roots = mutableListOf<AccessibilityNodeInfo>()
    val activeWindows = try {
      windows
    } catch (_: Throwable) {
      null
    }

    if (!activeWindows.isNullOrEmpty()) {
      val appWindows = mutableListOf<Pair<Int, AccessibilityWindowInfo>>()
      for (win in activeWindows) {
        try {
          if (win.type == AccessibilityWindowInfo.TYPE_APPLICATION) {
            val priority =
              (if (win.isActive) 1000 else 0) + (if (win.isFocused) 500 else 0) + win.layer
            appWindows.add(priority to win)
          }
        } catch (_: Throwable) {
        }
      }
      appWindows.sortByDescending { it.first }
      for ((_, win) in appWindows) {
        try {
          val r = win.root ?: continue
          roots.add(r)
        } catch (_: Throwable) {
        }
      }
    }

    if (roots.isEmpty()) {
      try {
        rootInActiveWindow?.let { roots.add(it) }
      } catch (_: Throwable) {
      }
    }
    return roots
  }

  private fun inspectImeWindowState(): Pair<Boolean, Int?> {
    val activeWindows = try {
      windows
    } catch (_: Throwable) {
      null
    } ?: return false to null

    var imeVisible = false
    var imeTop: Int? = null
    val rect = Rect()
    for (window in activeWindows) {
      try {
        if (window.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD) {
          imeVisible = true
          window.getBoundsInScreen(rect)
          if (rect.top > 0) {
            imeTop = imeTop?.let { minOf(it, rect.top) } ?: rect.top
          }
        }
      } catch (_: Throwable) {
      }
    }
    return imeVisible to imeTop
  }

  private fun scheduleDelayedNodeTap(
    activePkg: String,
    initialCandidate: TapCandidate,
    delayMs: Long,
  ) {
    if (pendingTapJob?.isActive == true) return
    pendingTapJob =
      serviceScope.launch {
        try {
          val effectiveDelayMs = HumanTapPlanner.computeTapDelayMs(delayMs, initialCandidate.kind)
          if (effectiveDelayMs > 0) delay(effectiveDelayMs)
          val settings = repository.settings.value
          if (!settings.isDetectionEnabled || isPausedForLowBattery) return@launch

          val (imeVisible, imeTopY) = inspectImeWindowState()
          val metrics = readRealScreenBounds().toLegacyCompat()
          val now = System.currentTimeMillis()
          val roots = collectCandidateWindowRoots()

          var liveCandidate: TapCandidate? = null
          var tappedPointX = initialCandidate.bounds.centerX.toFloat()
          var tappedPointY = initialCandidate.bounds.centerY.toFloat()
          var clicked = false

          try {
            for (freshRoot in roots) {
              val rawFreshPkg =
                try {
                  freshRoot.packageName?.toString().orEmpty()
                } catch (_: Throwable) {
                  ""
                }
              val freshPkg = rawFreshPkg.ifBlank { activePkg }
              if (freshPkg.isBlank() || freshPkg == packageName || freshPkg != activePkg) continue
              if (!AdButtonDetector.shouldMonitorPackage(freshPkg, packageName, settings)) continue

              val snapshot = AdButtonDetector.captureSnapshot(freshRoot)
              val freshEval =
                AdButtonDetector.evaluate(
                  nodes = snapshot,
                  screenWidth = metrics.widthPixels,
                  screenHeight = metrics.heightPixels,
                  density = metrics.density,
                  settings = settings,
                  imeVisible = imeVisible,
                  imeTopY = imeTopY,
                  activePackage = activePkg,
                  inAdContextHint = (now - lastAdActivitySeenMs <= 25_000L),
                  recentTrimaRetryHint = (now - lastTrimaRetryTappedMs <= 90_000L),
                  isCoordinateTrapped = { x, y ->
                    trapMemory.isTrapped(activePkg, x, y, nowMs = now) ||
                      AdButtonDetector.isPersistentTrapMatch(
                        packageName = activePkg,
                        centerX = x,
                        centerY = y,
                        screenWidth = metrics.widthPixels,
                        screenHeight = metrics.heightPixels,
                        zones = settings.learnedTrapZones,
                      )
                  },
                )

              val matched = freshEval.bestCandidate ?: continue
              liveCandidate = matched

              val cx = matched.bounds.centerX
              val cy = matched.bounds.centerY
              val isSameSpotRepeat =
                (now - lastAttemptTimeMs <= 6_000L) &&
                  kotlin.math.abs(cx - lastAttemptX) <= 32 &&
                  kotlin.math.abs(cy - lastAttemptY) <= 32
              if (isSameSpotRepeat) {
                sameCoordAttemptCount++
              } else {
                lastAttemptX = cx
                lastAttemptY = cy
                sameCoordAttemptCount = 0
              }
              lastAttemptTimeMs = now

              val humanPoint =
                HumanTapPlanner.computeTapPoint(
                  bounds = matched.bounds,
                  screenWidth = metrics.widthPixels,
                  screenHeight = metrics.heightPixels,
                  kind = matched.kind,
                  lastTapX = lastHumanTapX,
                  lastTapY = lastHumanTapY,
                )
              tappedPointX = humanPoint.x
              tappedPointY = humanPoint.y

              val tryActionClickFirst =
                (sameCoordAttemptCount % 2 == 1) &&
                  (!matched.useGestureTap || matched.kind == CandidateKind.TRIMA_ACTION) &&
                  matched.clickableNodeId != null
              if (tryActionClickFirst && matched.clickableNodeId != null) {
                val targetNode = AdButtonDetector.findClickableNode(freshRoot, matched.clickableNodeId)
                if (targetNode != null) {
                  try {
                    clicked = targetNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                  } catch (_: Throwable) {
                  } finally {
                    safeRecycle(targetNode)
                  }
                }
              }

              val matchedClickableId = matched.clickableNodeId
              val matchedLabel = matched.label
              if (!clicked) {
                clicked =
                  dispatchGestureTap(
                    x = tappedPointX,
                    y = tappedPointY,
                    onCancelled = {
                      handleCancelledGestureFallback(
                        activePkg = activePkg,
                        clickableNodeId = matchedClickableId,
                        label = matchedLabel,
                      )
                    },
                  )
              }

              if (!clicked && !tryActionClickFirst && matched.clickableNodeId != null) {
                val targetNode = AdButtonDetector.findClickableNode(freshRoot, matched.clickableNodeId)
                if (targetNode != null) {
                  try {
                    clicked = targetNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                  } catch (_: Throwable) {
                  } finally {
                    safeRecycle(targetNode)
                  }
                }
              }
              if (clicked) break
            }
          } finally {
            for (r in roots) {
              safeRecycle(r)
            }
          }

          val finalCandidate = liveCandidate ?: initialCandidate
          if (!clicked && liveCandidate != null) {
            clicked =
              dispatchGestureTap(
                x = tappedPointX,
                y = tappedPointY,
                onCancelled = {
                  handleCancelledGestureFallback(
                    activePkg = activePkg,
                    clickableNodeId = finalCandidate.clickableNodeId,
                    label = finalCandidate.label,
                  )
                },
              )
          }

          if (clicked) {
            val tappedNow = System.currentTimeMillis()
          sessionActionCount++
          lastTapExecutedMs = tappedNow
          lastTapPackage = activePkg
          lastTapX = finalCandidate.bounds.centerX
          lastTapY = finalCandidate.bounds.centerY
          lastTapLabel = finalCandidate.label
          lastTapKind = finalCandidate.kind
          lastHumanTapX = tappedPointX.toInt()
          lastHumanTapY = tappedPointY.toInt()
          if (finalCandidate.kind == CandidateKind.TRIMA_ACTION) {
            lastTrimaActionMs = tappedNow
            lastTrimaSignature = finalCandidate.actionTag
            if (finalCandidate.actionTag == "retry") {
              lastTrimaRetryTappedMs = tappedNow
              trimaCardFallbackTappedForRetry = false
            } else if (finalCandidate.actionTag == "card_game") {
              trimaCardFallbackTappedForRetry = true
              lastTrimaRetryTappedMs = 0L
            } else if (finalCandidate.actionTag == "watch_capsule") {
              lastTrimaRetryTappedMs = 0L
              trimaCardFallbackTappedForRetry = false
            }
          } else {
            // Ad skip/close dismissed the ad window; clear stale activity hint so post-ad Trima card screens are not blocked
            lastAdActivitySeenMs = 0L
          }

          val eventType =
            when (finalCandidate.kind) {
              CandidateKind.SKIP_BUTTON -> LogEventType.SKIPPED_BUTTON
              CandidateKind.VERIFIED_CLOSE_BUTTON -> LogEventType.CLOSED_VERIFIED
              CandidateKind.TRIMA_ACTION -> LogEventType.TRIMA_ACTION
            }
          val prefix =
            when (finalCandidate.kind) {
              CandidateKind.SKIP_BUTTON -> "スキップ実行"
              CandidateKind.VERIFIED_CLOSE_BUTTON -> "正規閉じるタップ"
              CandidateKind.TRIMA_ACTION -> "トリマ自動操作"
            }
          repository.recordEvent(eventType, activePkg, "$prefix: 「${finalCandidate.label}」")
          repository.updateRuntimeState {
            it.copy(
              lastStatusMessage = "$prefix: 「${finalCandidate.label}」",
              isCountdownBurstActive = false,
              sessionActionCount = sessionActionCount,
            )
          }
        }
        } catch (e: CancellationException) {
          throw e
        } catch (t: Throwable) {
          Log.w(TAG, "Delayed node tap failed", t)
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
        try {
          if (delayMs > 0) delay(delayMs)
          if (!repository.settings.value.isDetectionEnabled || isPausedForLowBattery) return@launch
          val dispatched = dispatchGestureTap(x, y)
          if (dispatched) {
            sessionActionCount++
            lastTapExecutedMs = System.currentTimeMillis()
            lastTapPackage = activePkg
            lastTapX = x.toInt()
            lastTapY = y.toInt()
            lastTapKind =
              if (matchType == VisualIconType.SKIP_CHEVRON) CandidateKind.SKIP_BUTTON
              else CandidateKind.VERIFIED_CLOSE_BUTTON
            lastTapLabel = if (matchType == VisualIconType.SKIP_CHEVRON) ">> (画像認識)" else "× (画像認識)"

            val pct = (confidence * 100).toInt()
            repository.recordEvent(
              LogEventType.VISUAL_GESTURE_TAP,
              activePkg,
              "画像認識タップ: $lastTapLabel (${x.toInt()}, ${y.toInt()}) 一致率${pct}%",
            )
          }
        } catch (e: CancellationException) {
          throw e
        } catch (t: Throwable) {
          Log.w(TAG, "Delayed gesture tap failed", t)
        }
      }
  }

  private fun triggerAutoBackWithRecovery(pkg: String, reason: String) {
    val now = System.currentTimeMillis()
    if (now - lastAutoBackMs < 1300L) return
    lastAutoBackMs = now
    pendingTapJob?.cancel()

    val success =
      try {
        performGlobalAction(GLOBAL_ACTION_BACK)
      } catch (_: Throwable) {
        false
      }
    if (success) {
      repository.recordEvent(LogEventType.RETURNED_FROM_REDIRECT, pkg, reason)
      repository.updateRuntimeState {
        it.copy(lastStatusMessage = "広告外ページを戻り保護で閉じました")
      }
      serviceScope.launch {
        try {
          delay(750L)
          val fg =
            try {
              rootInActiveWindow?.let { root ->
                try {
                  root.packageName?.toString().orEmpty()
                } finally {
                  safeRecycle(root)
                }
              }.orEmpty()
            } catch (_: Throwable) {
              ""
            }
          if (fg.isNotBlank() && AdButtonDetector.isBrowserOrStorePackage(fg) && fg == pkg) {
            try {
              performGlobalAction(GLOBAL_ACTION_BACK)
            } catch (_: Throwable) {
            }
          }
        } catch (e: CancellationException) {
          throw e
        } catch (t: Throwable) {
          Log.w(TAG, "Auto-back recovery failed", t)
        }
      }
    }
  }

  private fun handleCancelledGestureFallback(
    activePkg: String,
    clickableNodeId: Int?,
    label: String,
  ) {
    serviceScope.launch {
      var fallbackClicked = false
      if (clickableNodeId != null) {
        val roots = collectCandidateWindowRoots()
        try {
          for (root in roots) {
            val pkg = try { root.packageName?.toString().orEmpty() } catch (_: Throwable) { "" }
            if (pkg.isNotBlank() && pkg != activePkg) continue
            val targetNode = AdButtonDetector.findClickableNode(root, clickableNodeId)
            if (targetNode != null) {
              try {
                fallbackClicked = targetNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
              } catch (_: Throwable) {
              } finally {
                safeRecycle(targetNode)
              }
            }
            if (fallbackClicked) break
          }
        } finally {
          for (r in roots) safeRecycle(r)
        }
      }
      if (!fallbackClicked && ::repository.isInitialized) {
        repository.recordEvent(
          LogEventType.INFO,
          activePkg,
          "タップがシステムにキャンセルされました: 「$label」",
        )
      }
    }
  }

  private fun dispatchGestureTap(
    x: Float,
    y: Float,
    onCancelled: (() -> Unit)? = null,
  ): Boolean {
    if (x <= 0f || y <= 0f) return false
    return try {
      val strokeSpec = HumanTapPlanner.computeStroke(x, y)
      val path =
        Path().apply {
          moveTo(strokeSpec.startX, strokeSpec.startY)
          lineTo(strokeSpec.endX, strokeSpec.endY)
        }
      val stroke = GestureDescription.StrokeDescription(path, 0L, strokeSpec.durationMs)
      val gesture = GestureDescription.Builder().addStroke(stroke).build()
      val callback =
        if (onCancelled != null) {
          object : GestureResultCallback() {
            override fun onCancelled(gestureDescription: GestureDescription?) {
              onCancelled()
            }
          }
        } else {
          null
        }
      val handler = if (callback != null) Handler(Looper.getMainLooper()) else null
      dispatchGesture(gesture, callback, handler)
    } catch (t: Throwable) {
      Log.w(TAG, "dispatchGestureTap failed", t)
      false
    }
  }

  private data class ScreenBounds(
    val width: Int,
    val height: Int,
    val density: Float,
  ) {
    fun toLegacyCompat(): DisplayMetrics =
      DisplayMetrics().also {
        it.widthPixels = width
        it.heightPixels = height
        it.density = density
      }
  }

  private fun readRealScreenBounds(): ScreenBounds {
    val dm = resources.displayMetrics
    val density = dm.density
    return try {
      val wm = getSystemService(Context.WINDOW_SERVICE) as? WindowManager
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && wm != null) {
        val bounds = wm.currentWindowMetrics.bounds
        val w = bounds.width().takeIf { it > 0 } ?: dm.widthPixels
        val h = bounds.height().takeIf { it > 0 } ?: dm.heightPixels
        ScreenBounds(w, h, density)
      } else {
        val display =
          (getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager)
            ?.getDisplay(Display.DEFAULT_DISPLAY)
        val realMetrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        display?.getRealMetrics(realMetrics)
        val w = realMetrics.widthPixels.takeIf { it > 0 } ?: dm.widthPixels
        val h = realMetrics.heightPixels.takeIf { it > 0 } ?: dm.heightPixels
        ScreenBounds(w, h, density)
      }
    } catch (_: Throwable) {
      ScreenBounds(dm.widthPixels, dm.heightPixels, density)
    }
  }

  private fun dispatchMicroSwipe(x: Float, y: Float): Boolean {
    if (x <= 0f || y <= 0f) return false
    return try {
      val path =
        Path().apply {
          moveTo(x, y)
          lineTo(x + 28f, y + 6f)
        }
      val stroke = GestureDescription.StrokeDescription(path, 0L, 90L)
      val gesture = GestureDescription.Builder().addStroke(stroke).build()
      dispatchGesture(gesture, null, null)
    } catch (t: Throwable) {
      Log.w(TAG, "dispatchMicroSwipe failed", t)
      false
    }
  }

  private fun updateAdAudioMute(shouldMute: Boolean) {
    val audioManager =
      try {
        getSystemService(Context.AUDIO_SERVICE) as? AudioManager
      } catch (_: Exception) {
        null
      } ?: return

    if (shouldMute) {
      if (!mutedByService) {
        try {
          if (!audioManager.isStreamMute(AudioManager.STREAM_MUSIC)) {
            audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, 0)
            mutedByService = true
            if (::repository.isInitialized) {
              repository.updateRuntimeState { it.copy(isAdMutedByService = true) }
            }
          }
        } catch (_: Exception) {
        }
      }
    } else if (mutedByService) {
      try {
        audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0)
      } catch (_: Exception) {
      } finally {
        mutedByService = false
        if (::repository.isInitialized) {
          repository.updateRuntimeState { it.copy(isAdMutedByService = false) }
        }
      }
    }
  }

  private fun readBatteryState(): Pair<Int, Boolean> {
    return try {
      val batteryIntent =
        applicationContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
      if (batteryIntent != null) {
        val level = batteryIntent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = batteryIntent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val pct =
          if (level >= 0) ((level * 100f) / scale).toInt().coerceIn(0, 100)
          else 100
        val plugged = batteryIntent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
        val status = batteryIntent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val charging = plugged || status == BatteryManager.BATTERY_STATUS_CHARGING
        pct to charging
      } else {
        val bm = getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val pct = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.coerceIn(0, 100) ?: 100
        val charging = bm?.isCharging ?: false
        pct to charging
      }
    } catch (_: Throwable) {
      100 to false
    }
  }

  private fun isScreenInteractive(): Boolean {
    return try {
      val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
      pm?.isInteractive ?: true
    } catch (_: Throwable) {
      true
    }
  }

  private fun normalizeFutureTimestamps(now: Long) {
    if (lastScanTimeMs > now) lastScanTimeMs = 0L
    if (lastTapExecutedMs > now) lastTapExecutedMs = 0L
    if (lastAutoBackMs > now) lastAutoBackMs = 0L
    if (lastTrimaActionMs > now) lastTrimaActionMs = 0L
    if (lastTrimaRetryTappedMs > now) lastTrimaRetryTappedMs = 0L
    if (lastAdDetectedMs > now) lastAdDetectedMs = 0L
    if (lastAdActivitySeenMs > now) lastAdActivitySeenMs = 0L
    if (adSessionStartMs > now) adSessionStartMs = 0L
    if (lastRevealTouchMs > now) lastRevealTouchMs = 0L
    if (lastCountdownDetectedMs > now) lastCountdownDetectedMs = 0L
    if (lastAttemptTimeMs > now) lastAttemptTimeMs = 0L
    if (lastHeartbeatSentMs > now) lastHeartbeatSentMs = 0L
    if (sessionStartedAtMs > now) sessionStartedAtMs = now
  }

  private fun safeRecycle(node: AccessibilityNodeInfo?) {
    if (node == null) return
    try {
      @Suppress("DEPRECATION")
      node.recycle()
    } catch (_: Throwable) {
    }
  }

  companion object {
    private const val TAG = "SkipTapAccessibility"
  }
}
