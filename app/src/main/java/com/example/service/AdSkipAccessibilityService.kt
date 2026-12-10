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
import com.example.domain.TapCandidate
import com.example.domain.TrapMemory
import com.example.domain.UiNodeSnapshot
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
    if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
      val eventClass = event.className?.toString().orEmpty().lowercase()
      if (adActivityClassHints.any { eventClass.contains(it) }) {
        val now = System.currentTimeMillis()
        lastAdActivitySeenMs = now
        if (adSessionStartMs == 0L) {
          adSessionStartMs = now
          revealTouchCountInSession = 0
        }
      }
      if (eventPkg.isNotBlank()) {
        handleForegroundPackageChange(eventPkg, settings)
      }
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
    adSessionStartMs = 0L
    revealTouchCountInSession = 0

    if (AdButtonDetector.isLauncherPackage(newPkg)) {
      lastHostPackage = ""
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
    if (currentForegroundPackage == packageName) return

    val activeWinPkg =
      try {
        rootInActiveWindow?.let { r ->
          try {
            r.packageName?.toString().orEmpty()
          } finally {
            @Suppress("DEPRECATION")
            r.recycle()
          }
        }.orEmpty()
      } catch (_: Exception) {
        ""
      }
    if (activeWinPkg == packageName) return

    val (imeVisible, imeTopY) = inspectImeWindowState()
    val candidateRoots = collectCandidateWindowRoots()
    if (candidateRoots.isEmpty()) return

    val metrics = resources.displayMetrics
    var matchedSomething = false
    var anyCountdown = false
    var anyAdContext = (now - lastAdActivitySeenMs <= 20_000L)
    var primarySnapshot: Map<Int, UiNodeSnapshot>? = null
    var primaryPkg = currentForegroundPackage.ifBlank { lastHostPackage }

    try {
      for (root in candidateRoots) {
        val rawRootPkg = root.packageName?.toString().orEmpty()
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
            activePackage = activePkg,
            inAdContextHint = (now - lastAdActivitySeenMs <= 25_000L),
            recentTrimaRetryHint = (now - lastTrimaRetryTappedMs <= 90_000L),
            isCoordinateTrapped = { x, y -> trapMemory.isTrapped(activePkg, x, y, nowMs = now) },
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
          if (
            candidate.kind == CandidateKind.TRIMA_ACTION &&
              ((candidate.actionTag == lastTrimaSignature && now - lastTrimaActionMs < 3500L) ||
                now - lastTrimaActionMs < 1600L)
          ) {
            continue
          }
          matchedSomething = true
          scheduleDelayedNodeTap(
            activePkg = activePkg,
            initialCandidate = candidate,
            delayMs = settings.tapDelayMs,
          )
          break
        }
      }

      if (!anyAdContext && !anyCountdown) {
        adSessionStartMs = 0L
        revealTouchCountInSession = 0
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

      // Visual template matching fallback
      if (!matchedSomething && settings.visualFallbackEnabled && ScreenCaptureService.isCapturing()) {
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
                  isCoordinateTrapped = { x, y -> trapMemory.isTrapped(primaryPkg, x, y, nowMs = now) },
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
          (now - lastTrimaRetryTappedMs in 2_200L..90_000L) &&
          AdButtonDetector.isTrimaPlainCardFallbackEligible(primarySnapshot)
      ) {
        val cols = listOf(0.16f, 0.39f, 0.61f, 0.84f)
        val rows = listOf(0.35f, 0.49f, 0.63f)
        val col = cols[kotlin.random.Random.nextInt(cols.size)]
        val row = rows[kotlin.random.Random.nextInt(rows.size)]
        val cardX = metrics.widthPixels * col
        val cardY = metrics.heightPixels * row
        if (dispatchGestureTap(cardX, cardY)) {
          trimaCardFallbackTappedForRetry = true
          lastTapExecutedMs = now
          lastTrimaActionMs = now
          lastTrimaSignature = "card_game"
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
    initialCandidate: TapCandidate,
    delayMs: Long,
  ) {
    if (pendingTapJob?.isActive == true) return
    pendingTapJob =
      serviceScope.launch {
        if (delayMs > 0) delay(delayMs)
        val settings = repository.settings.value
        if (!settings.isDetectionEnabled) return@launch

        val (imeVisible, imeTopY) = inspectImeWindowState()
        val metrics = resources.displayMetrics
        val now = System.currentTimeMillis()
        val roots = collectCandidateWindowRoots()

        var liveCandidate: TapCandidate? = null
        var clicked = false

        try {
          for (freshRoot in roots) {
            val rawFreshPkg = freshRoot.packageName?.toString().orEmpty()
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
                isCoordinateTrapped = { x, y -> trapMemory.isTrapped(activePkg, x, y, nowMs = now) },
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

            if (matched.kind == CandidateKind.TRIMA_ACTION) {
              // For Trima controls, try ACTION_CLICK first, and alternate to physical dispatchGestureTap
              // on repeat or when node-based click fails / is flagged useGestureTap (e.g. custom/Flutter/WebView views).
              val preferGestureForTrima =
                matched.useGestureTap || (sameCoordAttemptCount % 2 == 1) || matched.clickableNodeId == null
              if (!preferGestureForTrima && matched.clickableNodeId != null) {
                val targetNode = AdButtonDetector.findClickableNode(freshRoot, matched.clickableNodeId)
                if (targetNode != null) {
                  try {
                    clicked = targetNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                  } finally {
                    @Suppress("DEPRECATION")
                    targetNode.recycle()
                  }
                }
              }
              if (!clicked) {
                clicked = dispatchGestureTap(cx.toFloat(), cy.toFloat())
              }
              if (!clicked && preferGestureForTrima && matched.clickableNodeId != null) {
                val targetNode = AdButtonDetector.findClickableNode(freshRoot, matched.clickableNodeId)
                if (targetNode != null) {
                  try {
                    clicked = targetNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                  } finally {
                    @Suppress("DEPRECATION")
                    targetNode.recycle()
                  }
                }
              }
            } else {
              // For ad Skip / × buttons, prefer physical touch gesture first (since WebViews,
              // Unity/Playable ads, Compose, and OnTouchListener ignore ACTION_CLICK).
              // If the exact same coordinate did not dismiss on a previous attempt, try ACTION_CLICK first.
              val tryActionClickFirst =
                (sameCoordAttemptCount % 2 == 1) && !matched.useGestureTap && matched.clickableNodeId != null
              if (tryActionClickFirst && matched.clickableNodeId != null) {
                val targetNode = AdButtonDetector.findClickableNode(freshRoot, matched.clickableNodeId)
                if (targetNode != null) {
                  try {
                    clicked = targetNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                  } finally {
                    @Suppress("DEPRECATION")
                    targetNode.recycle()
                  }
                }
              }

              if (!clicked) {
                clicked = dispatchGestureTap(cx.toFloat(), cy.toFloat())
              }

              if (!clicked && !tryActionClickFirst && matched.clickableNodeId != null) {
                val targetNode = AdButtonDetector.findClickableNode(freshRoot, matched.clickableNodeId)
                if (targetNode != null) {
                  try {
                    clicked = targetNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                  } finally {
                    @Suppress("DEPRECATION")
                    targetNode.recycle()
                  }
                }
              }
            }
            if (clicked) break
          }
        } finally {
          for (r in roots) {
            @Suppress("DEPRECATION")
            r.recycle()
          }
        }

        val finalCandidate = liveCandidate ?: initialCandidate
        if (!clicked && liveCandidate != null && initialCandidate.kind != CandidateKind.TRIMA_ACTION) {
          clicked =
            dispatchGestureTap(
              finalCandidate.bounds.centerX.toFloat(),
              finalCandidate.bounds.centerY.toFloat(),
            )
        }

        if (clicked) {
          val tappedNow = System.currentTimeMillis()
          lastTapExecutedMs = tappedNow
          lastTapPackage = activePkg
          lastTapX = finalCandidate.bounds.centerX
          lastTapY = finalCandidate.bounds.centerY
          lastTapLabel = finalCandidate.label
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
            )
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
    val stroke = GestureDescription.StrokeDescription(path, 0L, 75L)
    val gesture = GestureDescription.Builder().addStroke(stroke).build()
    return dispatchGesture(gesture, null, null)
  }

  private fun dispatchMicroSwipe(x: Float, y: Float): Boolean {
    if (x <= 0f || y <= 0f) return false
    val path =
      Path().apply {
        moveTo(x, y)
        lineTo(x + 28f, y + 6f)
      }
    val stroke = GestureDescription.StrokeDescription(path, 0L, 90L)
    val gesture = GestureDescription.Builder().addStroke(stroke).build()
    return dispatchGesture(gesture, null, null)
  }
}
