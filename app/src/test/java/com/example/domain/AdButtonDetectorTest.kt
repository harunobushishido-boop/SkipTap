package com.example.domain

import com.example.data.AppSettings
import com.example.data.BlockMatchField
import com.example.data.BlockPatternCategory
import com.example.data.CloseButtonMode
import com.example.data.CustomBlockRule
import com.example.data.CustomBlockRuleCodec
import com.example.data.FilterMode
import com.example.data.LearnedTrapZone
import com.example.data.RedirectGuardMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdButtonDetectorTest {

  private val screenW = 1080
  private val screenH = 2400
  private val density = 3.0f

  @Test
  fun skipButtonIsPrioritizedOverCornerCloseButton() {
    val nodes =
      mapOf(
        1 to
          node(
            id = 1,
            text = "×",
            bounds = NodeRect(960, 80, 1044, 164),
            isClickable = true,
          ),
        2 to
          node(
            id = 2,
            text = "広告をスキップ",
            bounds = NodeRect(760, 1950, 1040, 2060),
            isClickable = true,
          ),
      )

    val eval =
      AdButtonDetector.evaluate(
        nodes = nodes,
        screenWidth = screenW,
        screenHeight = screenH,
        density = density,
        settings = AppSettings(),
      )

    assertNotNull(eval.bestCandidate)
    assertEquals(CandidateKind.SKIP_BUTTON, eval.bestCandidate?.kind)
    assertEquals(2, eval.bestCandidate?.clickableNodeId)
  }

  @Test
  fun realWebViewCornerCloseInsideAdContainerIsDetectedWithGestureTap() {
    val nodes =
      mapOf(
        1 to
          node(
            id = 1,
            className = "android.webkit.WebView",
            viewId = "com.example.game:id/ad_open_container",
            desc = "Sponsored",
            bounds = NodeRect(0, 0, 1080, 2400),
            isClickable = true,
            childIds = listOf(2, 3),
          ),
        2 to
          node(
            id = 2,
            className = "android.widget.TextView",
            text = "×",
            bounds = NodeRect(950, 110, 1034, 194),
            isClickable = false,
            parentId = 1,
          ),
        3 to
          node(
            id = 3,
            className = "android.widget.Button",
            text = "今すぐインストール",
            bounds = NodeRect(100, 1950, 980, 2120),
            isClickable = true,
            parentId = 1,
          ),
      )

    val eval =
      AdButtonDetector.evaluate(
        nodes = nodes,
        screenWidth = screenW,
        screenHeight = screenH,
        density = density,
        settings = AppSettings(),
      )

    assertNotNull(eval.bestCandidate)
    assertEquals(CandidateKind.VERIFIED_CLOSE_BUTTON, eval.bestCandidate?.kind)
    assertTrue(eval.bestCandidate?.useGestureTap == true)
    assertEquals(992, eval.bestCandidate?.bounds?.centerX)
    assertEquals(152, eval.bestCandidate?.bounds?.centerY)
  }

  @Test
  fun realModalDialogCloseAndTextCloseButtonAreDetected() {
    val nodes =
      mapOf(
        1 to
          node(
            id = 1,
            className = "android.widget.ImageView",
            viewId = "com.sdk.ads:id/close_icon",
            desc = "Close Interstitial",
            bounds = NodeRect(880, 480, 964, 564), // 20% Y (modal upper-right)
            isClickable = true,
          )
      )

    val eval =
      AdButtonDetector.evaluate(
        nodes = nodes,
        screenWidth = screenW,
        screenHeight = screenH,
        density = density,
        settings = AppSettings(),
      )

    assertNotNull(eval.bestCandidate)
    assertEquals(CandidateKind.VERIFIED_CLOSE_BUTTON, eval.bestCandidate?.kind)

    val textCloseNodes =
      mapOf(
        1 to
          node(
            id = 1,
            className = "android.widget.Button",
            text = "広告を閉じる",
            bounds = NodeRect(340, 2050, 740, 2180), // Bottom-center pill
            isClickable = true,
          )
      )

    val evalText =
      AdButtonDetector.evaluate(
        nodes = textCloseNodes,
        screenWidth = screenW,
        screenHeight = screenH,
        density = density,
        settings = AppSettings(),
      )
    assertNotNull(evalText.bestCandidate)
    assertEquals(CandidateKind.VERIFIED_CLOSE_BUTTON, evalText.bestCandidate?.kind)
  }

  @Test
  fun upperCornerUppercaseXWorksWhenKeyboardClosedButNotWhenKeyboardOpen() {
    val upperX =
      mapOf(
        1 to
          node(
            id = 1,
            text = "X",
            bounds = NodeRect(950, 90, 1034, 174),
            isClickable = true,
          )
      )

    val evalNoIme =
      AdButtonDetector.evaluate(
        nodes = upperX,
        screenWidth = screenW,
        screenHeight = screenH,
        density = density,
        settings = AppSettings(),
        imeVisible = false,
      )
    assertNotNull(evalNoIme.bestCandidate)

    val evalWithIme =
      AdButtonDetector.evaluate(
        nodes = upperX,
        screenWidth = screenW,
        screenHeight = screenH,
        density = density,
        settings = AppSettings(),
        imeVisible = true,
        imeTopY = 1400,
      )
    assertNull(evalWithIme.bestCandidate)
  }

  @Test
  fun countdownSkipTextSetsCountdownBurstFlagAndIsNotTapped() {
    val nodes =
      mapOf(
        1 to
          node(
            id = 1,
            text = "5秒後にスキップ",
            bounds = NodeRect(760, 1950, 1040, 2060),
            isClickable = true,
          )
      )

    val eval =
      AdButtonDetector.evaluate(
        nodes = nodes,
        screenWidth = screenW,
        screenHeight = screenH,
        density = density,
        settings = AppSettings(),
      )

    assertNull(eval.bestCandidate)
    assertTrue(eval.adContextDetected)
    assertTrue(eval.countdownDetected)

    // Trima home labels ("あと1回獲得できます", "あと635歩...") must NOT trigger ad countdown mode
    val trimaHomeCounters =
      mapOf(
        1 to
          node(
            id = 1,
            className = "android.widget.TextView",
            text = "あと1回獲得できます",
            bounds = NodeRect(245, 1100, 475, 1132),
            isClickable = false,
          ),
        2 to
          node(
            id = 2,
            className = "android.widget.TextView",
            text = "まだまだ歩ける！あと635歩で4,000歩のマイル獲得だよ！",
            bounds = NodeRect(32, 352, 420, 392),
            isClickable = false,
          ),
        3 to
          node(
            id = 3,
            className = "android.widget.TextView",
            text = "残り3回",
            bounds = NodeRect(200, 1150, 400, 1190),
            isClickable = false,
          ),
      )
    val evalTrima =
      AdButtonDetector.evaluate(
        nodes = trimaHomeCounters,
        screenWidth = screenW,
        screenHeight = screenH,
        density = density,
        settings = AppSettings(),
        activePackage = "jp.co.incrementp.milemobile",
      )
    assertFalse(evalTrima.countdownDetected)
  }

  @Test
  fun fakeCloseInScreenCenterIsBlocked() {
    val nodes =
      mapOf(
        1 to
          node(
            id = 1,
            text = "×",
            bounds = NodeRect(500, 1100, 590, 1190),
            isClickable = true,
          )
      )

    val eval =
      AdButtonDetector.evaluate(
        nodes = nodes,
        screenWidth = screenW,
        screenHeight = screenH,
        density = density,
        settings = AppSettings(),
      )

    assertNull(eval.bestCandidate)
    assertEquals(1, eval.blockedFakeCloses.size)
  }

  @Test
  fun fakeCloseButtonWithInstallSiblingInSameSmallWrapperIsBlocked() {
    val nodes =
      mapOf(
        1 to
          node(
            id = 1,
            viewId = "com.ad.sdk:id/cta_btn",
            bounds = NodeRect(760, 70, 1060, 170),
            isClickable = true,
            childIds = listOf(2, 3),
          ),
        2 to
          node(
            id = 2,
            text = "×",
            bounds = NodeRect(980, 80, 1044, 150),
            isClickable = false,
            parentId = 1,
          ),
        3 to
          node(
            id = 3,
            text = "無料ダウンロード",
            bounds = NodeRect(770, 80, 970, 150),
            isClickable = false,
            parentId = 1,
          ),
      )

    val eval =
      AdButtonDetector.evaluate(
        nodes = nodes,
        screenWidth = screenW,
        screenHeight = screenH,
        density = density,
        settings = AppSettings(),
      )

    assertNull(eval.bestCandidate)
    assertTrue(eval.blockedFakeCloses.isNotEmpty())
  }

  @Test
  fun keyboardXKeyAndImeNodesAreNeverTapped() {
    val nodes =
      mapOf(
        1 to
          node(
            id = 1,
            text = "x",
            bounds = NodeRect(240, 2100, 340, 2220),
            isClickable = true,
          ),
        2 to
          node(
            id = 2,
            className = "android.inputmethodservice.KeyboardView",
            viewId = "com.google.android.inputmethod.latin:id/key_pos_x",
            text = "×",
            bounds = NodeRect(960, 80, 1044, 164),
            isClickable = true,
          ),
        3 to
          node(
            id = 3,
            text = "×",
            bounds = NodeRect(960, 2100, 1044, 2184),
            isClickable = true,
          ),
      )

    val eval =
      AdButtonDetector.evaluate(
        nodes = nodes,
        screenWidth = screenW,
        screenHeight = screenH,
        density = density,
        settings = AppSettings(),
        imeVisible = true,
        imeTopY = 1400,
      )

    assertNull(eval.bestCandidate)
    assertFalse(
      AdButtonDetector.shouldMonitorPackage(
        "com.google.android.inputmethod.latin",
        "com.example",
        AppSettings(),
      )
    )
  }

  @Test
  fun findSafeRevealTouchPointAvoidsSmallCtaButtons() {
    val nodes =
      mapOf(
        1 to
          node(
            id = 1,
            className = "android.widget.VideoView",
            bounds = NodeRect(0, 0, 1080, 2400),
            isClickable = false,
          ),
        2 to
          node(
            id = 2,
            className = "android.widget.Button",
            text = "インストール",
            bounds = NodeRect(80, 1800, 1000, 2000),
            isClickable = true,
          ),
      )

    val action = AdButtonDetector.findSafeRevealTouchPoint(nodes, screenW, screenH)
    assertFalse(action.useMicroSwipe)
    assertTrue(action.y < 1800f)
  }

  @Test
  fun trapMemoryPreventsRepeatedTapOnSameCoordinateAndExpires() {
    val memory = TrapMemory(defaultTtlMs = 5_000L)
    val t0 = 1_000L
    memory.recordTrap("com.game.app", 1000, 120, "×", nowMs = t0)

    assertTrue(memory.isTrapped("com.game.app", 1015, 110, nowMs = t0 + 1_000L))
    assertFalse(memory.isTrapped("com.other.app", 1015, 110, nowMs = t0 + 1_000L))

    val nodes =
      mapOf(
        1 to
          node(
            id = 1,
            text = "×",
            bounds = NodeRect(960, 80, 1044, 164),
            isClickable = true,
          )
      )
    val eval =
      AdButtonDetector.evaluate(
        nodes = nodes,
        screenWidth = screenW,
        screenHeight = screenH,
        density = density,
        settings = AppSettings(learnTrapCoordinates = true),
        isCoordinateTrapped = { x, y -> memory.isTrapped("com.game.app", x, y, nowMs = t0 + 1_000L) },
      )
    assertNull(eval.bestCandidate)
    assertEquals(1, eval.blockedFakeCloses.size)

    assertFalse(memory.isTrapped("com.game.app", 1015, 110, nowMs = t0 + 6_000L))
  }

  @Test
  fun inAppUrlBarDetectsExternalLandingPage() {
    val nodes =
      mapOf(
        1 to
          node(
            id = 1,
            text = "https://promo.example.com/offer",
            bounds = NodeRect(120, 80, 900, 150),
            isClickable = false,
          )
      )

    assertTrue(
      AdButtonDetector.isInAppExternalLandingPage(
        nodes = nodes,
        currentPackage = "com.game.app",
        screenHeight = screenH,
        settings = AppSettings(redirectGuardMode = RedirectGuardMode.ALWAYS_GUARD_HOST_APP),
        lastAdOrTapElapsedMs = 2_000L,
      )
    )
  }

  @Test
  fun skipOnlyModeBlocksEvenLegitimateCornerClose() {
    val nodes =
      mapOf(
        1 to
          node(
            id = 1,
            text = "×",
            bounds = NodeRect(960, 80, 1044, 164),
            isClickable = true,
          )
      )

    val eval =
      AdButtonDetector.evaluate(
        nodes = nodes,
        screenWidth = screenW,
        screenHeight = screenH,
        density = density,
        settings = AppSettings(closeButtonMode = CloseButtonMode.SKIP_ONLY_NO_CLOSE),
      )

    assertNull(eval.bestCandidate)
    assertEquals(1, eval.blockedFakeCloses.size)
  }

  @Test
  fun autoReturnTriggersForExternalRedirectFromHostGameButNotFromLauncher() {
    val settings =
      AppSettings(
        filterMode = FilterMode.ALL_APPS,
        redirectGuardMode = RedirectGuardMode.ALWAYS_GUARD_HOST_APP,
      )

    assertTrue(
      AdButtonDetector.shouldAutoReturnOnPackageChange(
        previousHostPackage = "com.example.puzzle.game",
        newForegroundPackage = "com.android.vending",
        ownPackageName = "com.aistudio.skiptap.mrxqkp",
        settings = settings,
        lastAdOrTapElapsedMs = 3_000L,
      )
    )

    assertFalse(
      AdButtonDetector.shouldAutoReturnOnPackageChange(
        previousHostPackage = "com.google.android.apps.nexuslauncher",
        newForegroundPackage = "com.android.chrome",
        ownPackageName = "com.aistudio.skiptap.mrxqkp",
        settings = settings,
        lastAdOrTapElapsedMs = 3_000L,
      )
    )
  }

  @Test
  fun trimaOnlyModeMonitorsTrimaAndIgnoresSkipTapAndOtherApps() {
    val settings = AppSettings() // default is FilterMode.TRIMA_ONLY
    val ownPkg = "com.aistudio.skiptap.mrxqkp"

    assertTrue(AdButtonDetector.shouldMonitorPackage("jp.co.incrementp.milemobile", ownPkg, settings))
    assertTrue(AdButtonDetector.shouldMonitorPackage("com.geo_technologies.walking", ownPkg, settings))
    assertTrue(AdButtonDetector.shouldMonitorPackage("jp.co.incrementp.walking", ownPkg, settings))
    assertTrue(AdButtonDetector.shouldMonitorPackage("jp.co.incrementp.trima", ownPkg, settings))
    assertFalse(AdButtonDetector.shouldMonitorPackage(ownPkg, ownPkg, settings))
    assertFalse(AdButtonDetector.shouldMonitorPackage("com.example.othergame", ownPkg, settings))
    assertFalse(AdButtonDetector.shouldMonitorPackage("com.android.chrome", ownPkg, settings))

    // Redirect back from Play Store / Chrome to Trima still works
    assertTrue(
      AdButtonDetector.shouldAutoReturnOnPackageChange(
        previousHostPackage = "jp.co.incrementp.milemobile",
        newForegroundPackage = "com.android.vending",
        ownPackageName = ownPkg,
        settings = settings,
        lastAdOrTapElapsedMs = 4_000L,
      )
    )
  }

  @Test
  fun visualTemplateMatcherDetectsSynthesizedSkipChevron() {
    val gridW = 60
    val gridH = 60
    val luma = FloatArray(gridW * gridH) { 0.1f }
    val tmpl = VisualTemplateMatcher.buildSkipChevronTemplate()
    val offsetX = 16
    val offsetY = 18
    for (ty in 0 until 20) {
      for (tx in 0 until 20) {
        luma[(offsetY + ty) * gridW + (offsetX + tx)] = 0.1f + tmpl[ty * 20 + tx] * 0.85f
      }
    }

    val match =
      VisualTemplateMatcher.scanSyntheticGrayGrid(
        luma = luma,
        gridW = gridW,
        gridH = gridH,
        allowSkip = true,
        allowClose = false,
        minConfidence = 0.72f,
      )

    assertNotNull(match)
    assertEquals(VisualIconType.SKIP_CHEVRON, match?.type)
  }

  @Test
  fun trimaWatchCapsuleButtonSingleAndSplitTextViewsAreDetected() {
    val singleButton =
      mapOf(
        1 to
          node(
            id = 1,
            className = "android.widget.Button",
            text = "動画を見て60+カプセル獲得",
            bounds = NodeRect(120, 1400, 960, 1540),
            isClickable = true,
          )
      )

    val evalSingle =
      AdButtonDetector.evaluate(
        nodes = singleButton,
        screenWidth = screenW,
        screenHeight = screenH,
        density = density,
        settings = AppSettings(),
        activePackage = "jp.co.incrementp.trima",
      )
    assertNotNull(evalSingle.bestCandidate)
    assertEquals(CandidateKind.TRIMA_ACTION, evalSingle.bestCandidate?.kind)
    assertEquals("watch_capsule", evalSingle.bestCandidate?.actionTag)

    val splitContainer =
      mapOf(
        1 to
          node(
            id = 1,
            className = "android.widget.LinearLayout",
            bounds = NodeRect(120, 1400, 960, 1560),
            isClickable = true,
            childIds = listOf(2, 3),
          ),
        2 to
          node(
            id = 2,
            className = "android.widget.TextView",
            text = "動画を見て",
            bounds = NodeRect(200, 1420, 880, 1470),
            isClickable = false,
            parentId = 1,
          ),
        3 to
          node(
            id = 3,
            className = "android.widget.TextView",
            text = "60+カプセル獲得",
            bounds = NodeRect(200, 1480, 880, 1540),
            isClickable = false,
            parentId = 1,
          ),
      )

    val evalSplit =
      AdButtonDetector.evaluate(
        nodes = splitContainer,
        screenWidth = screenW,
        screenHeight = screenH,
        density = density,
        settings = AppSettings(),
        activePackage = "jp.co.incrementp.trima",
      )
    assertNotNull(evalSplit.bestCandidate)
    assertEquals(CandidateKind.TRIMA_ACTION, evalSplit.bestCandidate?.kind)
    assertEquals("watch_capsule", evalSplit.bestCandidate?.actionTag)
    assertEquals(1, evalSplit.bestCandidate?.clickableNodeId)
  }

  @Test
  fun trimaRetryButtonIsTappedWhileNegativeOptionIsIgnored() {
    val nodes =
      mapOf(
        1 to
          node(
            id = 1,
            text = "再チャレンジしない",
            bounds = NodeRect(140, 1750, 940, 1860),
            isClickable = true,
          ),
        2 to
          node(
            id = 2,
            text = "再チャレンジ",
            bounds = NodeRect(140, 1550, 940, 1690),
            isClickable = true,
          ),
      )

    val eval =
      AdButtonDetector.evaluate(
        nodes = nodes,
        screenWidth = screenW,
        screenHeight = screenH,
        density = density,
        settings = AppSettings(),
        activePackage = "jp.co.incrementp.trima",
      )

    assertNotNull(eval.bestCandidate)
    assertEquals(CandidateKind.TRIMA_ACTION, eval.bestCandidate?.kind)
    assertEquals("retry", eval.bestCandidate?.actionTag)
    assertEquals(2, eval.bestCandidate?.clickableNodeId)
  }

  @Test
  fun trimaTenXCardGamePicksRandomCardTileAndRespectsSkipPriority() {
    val cardGameNodes =
      mapOf(
        1 to
          node(
            id = 1,
            className = "android.widget.TextView",
            text = "10倍カードを選ぼう！",
            bounds = NodeRect(140, 320, 940, 420),
            isClickable = false,
          ),
        2 to
          node(
            id = 2,
            className = "android.widget.ImageView",
            bounds = NodeRect(100, 900, 380, 1300),
            isClickable = true,
          ),
        3 to
          node(
            id = 3,
            className = "android.widget.ImageView",
            bounds = NodeRect(400, 900, 680, 1300),
            isClickable = true,
          ),
        4 to
          node(
            id = 4,
            className = "android.widget.ImageView",
            bounds = NodeRect(700, 900, 980, 1300),
            isClickable = true,
          ),
      )

    val evalCard =
      AdButtonDetector.evaluate(
        nodes = cardGameNodes,
        screenWidth = screenW,
        screenHeight = screenH,
        density = density,
        settings = AppSettings(),
        activePackage = "jp.co.incrementp.trima",
        randomCardPicker = { _ -> 1 },
      )

    assertNotNull(evalCard.bestCandidate)
    assertEquals(CandidateKind.TRIMA_ACTION, evalCard.bestCandidate?.kind)
    assertEquals("card_game", evalCard.bestCandidate?.actionTag)
    assertEquals(3, evalCard.bestCandidate?.clickableNodeId)

    // If an actual ad skip button is also present, ad skip always takes priority
    val withAdSkip =
      cardGameNodes +
        (5 to
          node(
            id = 5,
            text = "広告をスキップ",
            bounds = NodeRect(760, 1950, 1040, 2060),
            isClickable = true,
          ))
    val evalSkipPriority =
      AdButtonDetector.evaluate(
        nodes = withAdSkip,
        screenWidth = screenW,
        screenHeight = screenH,
        density = density,
        settings = AppSettings(),
        activePackage = "jp.co.incrementp.trima",
      )
    assertEquals(CandidateKind.SKIP_BUTTON, evalSkipPriority.bestCandidate?.kind)
  }

  @Test
  fun unlabeledCornerIconsAreIgnoredDuringVideoAdsButWorkOnTrimaResultModal() {
    val videoCornerNodes =
      mapOf(
        1 to
          node(
            id = 1,
            className = "android.widget.ImageView",
            viewId = "com.bytedance.sdk:id/mute_btn",
            bounds = NodeRect(780, 90, 870, 180),
            isClickable = true,
          ),
        2 to
          node(
            id = 2,
            className = "android.widget.ImageView",
            viewId = "com.bytedance.sdk:id/icon_a",
            bounds = NodeRect(950, 90, 1040, 180),
            isClickable = true,
          ),
      )

    // During active video ads, unlabeled icons must NOT be guessed (prevents ad playback redirects)
    val evalInAd =
      AdButtonDetector.evaluate(
        nodes = videoCornerNodes,
        screenWidth = screenW,
        screenHeight = screenH,
        density = density,
        settings = AppSettings(),
        inAdContextHint = true,
      )
    assertNull(evalInAd.bestCandidate)

    // On Trima's own reward result modal ("計 20 獲得！"), a completely unlabeled mystery icon
    // (which could be "?" / help) must NOT be tapped blindly; only explicit close symbols are tapped.
    val resultModalNodes =
      videoCornerNodes +
        (3 to
          node(
            id = 3,
            className = "android.widget.TextView",
            text = "計 20 獲得！",
            bounds = NodeRect(260, 420, 820, 500),
            isClickable = false,
          ))
    val evalModalUnlabeled =
      AdButtonDetector.evaluate(
        nodes = resultModalNodes,
        screenWidth = screenW,
        screenHeight = screenH,
        density = density,
        settings = AppSettings(),
        activePackage = "jp.co.incrementp.trima",
      )
    assertNull(evalModalUnlabeled.bestCandidate)

    val evalModalExplicitClose =
      AdButtonDetector.evaluate(
        nodes =
          resultModalNodes +
            (4 to
              node(
                id = 4,
                className = "android.widget.TextView",
                text = "×",
                bounds = NodeRect(940, 100, 1030, 190),
                isClickable = true,
              )),
        screenWidth = screenW,
        screenHeight = screenH,
        density = density,
        settings = AppSettings(),
        activePackage = "jp.co.incrementp.trima",
      )
    assertNotNull(evalModalExplicitClose.bestCandidate)
    assertEquals(CandidateKind.VERIFIED_CLOSE_BUTTON, evalModalExplicitClose.bestCandidate?.kind)
    assertEquals(4, evalModalExplicitClose.bestCandidate?.clickableNodeId)
  }

  @Test
  fun trimaHomeWatchButtonBeatsBottomBannerCloseAndIgnoresDetailCta() {
    val trimaHomeWithBanner =
      mapOf(
        1 to
          node(
            id = 1,
            className = "android.widget.TextView",
            text = "マイページ",
            bounds = NodeRect(860, 2220, 1050, 2320),
            isClickable = true,
          ),
        2 to
          node(
            id = 2,
            className = "android.widget.LinearLayout",
            bounds = NodeRect(60, 1140, 1020, 1290),
            isClickable = true,
            childIds = listOf(3, 4, 5),
          ),
        3 to
          node(
            id = 3,
            className = "android.widget.TextView",
            text = "動画を見て",
            bounds = NodeRect(240, 1170, 480, 1250),
            parentId = 2,
          ),
        4 to
          node(
            id = 4,
            className = "android.widget.TextView",
            text = "60+",
            bounds = NodeRect(540, 1170, 660, 1250),
            parentId = 2,
          ),
        5 to
          node(
            id = 5,
            className = "android.widget.TextView",
            text = "獲得",
            bounds = NodeRect(720, 1170, 860, 1250),
            parentId = 2,
          ),
        6 to
          node(
            id = 6,
            className = "android.widget.ImageButton",
            text = "×",
            bounds = NodeRect(960, 1850, 1040, 1930),
            isClickable = true,
          ),
      )

    val evalHome =
      AdButtonDetector.evaluate(
        nodes = trimaHomeWithBanner,
        screenWidth = screenW,
        screenHeight = screenH,
        density = density,
        settings = AppSettings(),
        activePackage = "com.geo_technologies.walking",
      )
    assertNotNull(evalHome.bestCandidate)
    assertEquals(CandidateKind.TRIMA_ACTION, evalHome.bestCandidate?.kind)
    assertEquals("watch_capsule", evalHome.bestCandidate?.actionTag)
    assertEquals(2, evalHome.bestCandidate?.clickableNodeId)

    // Watch button with image contentDescriptions expanding subtree text between 50 and 90 chars
    val trimaHomeLongDesc =
      trimaHomeWithBanner +
        (7 to
          node(
            id = 7,
            className = "android.widget.ImageView",
            desc = "リワード動画アイコンとカプセルボーナス進捗インジケーター表示",
            bounds = NodeRect(120, 1170, 220, 1250),
            parentId = 2,
          )) +
        (2 to
          node(
            id = 2,
            className = "android.widget.LinearLayout",
            bounds = NodeRect(60, 1140, 1020, 1290),
            isClickable = true,
            childIds = listOf(3, 4, 5, 7),
          ))
    val evalLongDesc =
      AdButtonDetector.evaluate(
        nodes = trimaHomeLongDesc,
        screenWidth = screenW,
        screenHeight = screenH,
        density = density,
        settings = AppSettings(),
        activePackage = "com.geo_technologies.walking",
      )
    assertNotNull(evalLongDesc.bestCandidate)
    assertEquals(CandidateKind.TRIMA_ACTION, evalLongDesc.bestCandidate?.kind)
    assertEquals("watch_capsule", evalLongDesc.bestCandidate?.actionTag)

    // Ensure "詳細 >" CTA at the bottom of an ad is never treated as a close or skip button
    val adDetailButton =
      mapOf(
        1 to
          node(
            id = 1,
            className = "android.widget.Button",
            text = "詳細 >",
            bounds = NodeRect(760, 2180, 1040, 2300),
            isClickable = true,
          )
      )
    val evalCta =
      AdButtonDetector.evaluate(
        nodes = adDetailButton,
        screenWidth = screenW,
        screenHeight = screenH,
        density = density,
        settings = AppSettings(),
        activePackage = "jp.co.incrementp.trima",
      )
    assertNull(evalCta.bestCandidate)
  }

  @Test
  fun modalCornerCloseBottomCircularCloseAndZeroSecondTimerAreDetected() {
    // Modal dialog corner × at 32% Y + "残り0秒"
    val modalNodes =
      mapOf(
        1 to
          node(
            id = 1,
            className = "android.widget.TextView",
            text = "残り0秒",
            bounds = NodeRect(40, 90, 200, 150),
            isClickable = false,
          ),
        2 to
          node(
            id = 2,
            className = "android.widget.ImageView",
            viewId = "com.sdk:id/tt_video_ad_close",
            text = "×",
            bounds = NodeRect(900, 740, 990, 830),
            isClickable = true,
          ),
      )
    val evalModal =
      AdButtonDetector.evaluate(
        nodes = modalNodes,
        screenWidth = screenW,
        screenHeight = screenH,
        density = density,
        settings = AppSettings(),
      )
    assertFalse(evalModal.countdownDetected)
    assertNotNull(evalModal.bestCandidate)
    assertEquals(CandidateKind.VERIFIED_CLOSE_BUTTON, evalModal.bestCandidate?.kind)

    // Bottom-center circular × below a dialog
    val bottomCircleNodes =
      mapOf(
        1 to
          node(
            id = 1,
            className = "android.widget.ImageButton",
            viewId = "com.app:id/btnClose",
            desc = "閉じる",
            bounds = NodeRect(490, 1850, 590, 1950),
            isClickable = true,
          )
      )
    val evalBottom =
      AdButtonDetector.evaluate(
        nodes = bottomCircleNodes,
        screenWidth = screenW,
        screenHeight = screenH,
        density = density,
        settings = AppSettings(),
      )
    assertNotNull(evalBottom.bestCandidate)
    assertEquals(CandidateKind.VERIFIED_CLOSE_BUTTON, evalBottom.bestCandidate?.kind)
  }

  @Test
  fun visualTemplateMatcherDetectsCircledCloseXIcon() {
    val gridW = 60
    val gridH = 60
    val luma = FloatArray(gridW * gridH) { 0.12f }
    val tmpl = VisualTemplateMatcher.buildCircledCloseXTemplate()
    val offsetX = 18
    val offsetY = 18
    for (ty in 0 until 20) {
      for (tx in 0 until 20) {
        luma[(offsetY + ty) * gridW + (offsetX + tx)] = 0.12f + tmpl[ty * 20 + tx] * 0.82f
      }
    }

    val match =
      VisualTemplateMatcher.scanSyntheticGrayGrid(
        luma = luma,
        gridW = gridW,
        gridH = gridH,
        allowSkip = false,
        allowClose = true,
        minConfidence = 0.72f,
      )

    assertNotNull(match)
    assertEquals(VisualIconType.CORNER_CLOSE_X, match?.type)
  }

  @Test
  fun adLoadingModalSuppressesCloseWhilePlaybackErrorModalCloses() {
    val loadingNodes =
      mapOf(
        1 to
          node(
            id = 1,
            className = "android.widget.TextView",
            text = "広告を読み込み中です...",
            bounds = NodeRect(200, 1000, 880, 1080),
            isClickable = false,
          ),
        2 to
          node(
            id = 2,
            className = "android.widget.ImageButton",
            text = "×",
            bounds = NodeRect(480, 1780, 600, 1900),
            isClickable = true,
          ),
      )

    val evalLoading =
      AdButtonDetector.evaluate(
        nodes = loadingNodes,
        screenWidth = screenW,
        screenHeight = screenH,
        density = density,
        settings = AppSettings(),
        activePackage = "jp.co.incrementp.trima",
      )
    assertNull(evalLoading.bestCandidate)
    assertFalse(evalLoading.adContextDetected)

    val errorNodes =
      mapOf(
        1 to
          node(
            id = 1,
            className = "android.widget.TextView",
            text = "広告再生が正常に完了しませんでした。以下ボタンより終了してください。",
            bounds = NodeRect(150, 1500, 930, 1650),
            isClickable = false,
          ),
        2 to
          node(
            id = 2,
            className = "android.widget.ImageButton",
            text = "×",
            bounds = NodeRect(480, 1780, 600, 1900),
            isClickable = true,
          ),
      )
    val evalError =
      AdButtonDetector.evaluate(
        nodes = errorNodes,
        screenWidth = screenW,
        screenHeight = screenH,
        density = density,
        settings = AppSettings(),
        activePackage = "jp.co.incrementp.trima",
      )
    assertNotNull(evalError.bestCandidate)
    assertEquals(CandidateKind.VERIFIED_CLOSE_BUTTON, evalError.bestCandidate?.kind)
  }

  @Test
  fun trimaGachaWChanceOverridesCloseButtonAndPlays12CardGrid() {
    val wChanceDialog =
      mapOf(
        1 to
          node(
            id = 1,
            className = "android.widget.TextView",
            text = "10獲得！ 当選マイルが最大10倍！ ガチャWチャンスに挑戦できます",
            bounds = NodeRect(150, 500, 930, 650),
            isClickable = false,
          ),
        2 to
          node(
            id = 2,
            className = "android.widget.Button",
            text = "ガチャWチャンスに挑戦",
            bounds = NodeRect(150, 1450, 930, 1580),
            isClickable = true,
          ),
        3 to
          node(
            id = 3,
            className = "android.widget.Button",
            text = "閉じる",
            bounds = NodeRect(150, 1620, 930, 1740),
            isClickable = true,
          ),
      )

    val evalDialog =
      AdButtonDetector.evaluate(
        nodes = wChanceDialog,
        screenWidth = screenW,
        screenHeight = screenH,
        density = density,
        settings = AppSettings(),
        activePackage = "jp.co.incrementp.trima",
      )
    assertNotNull(evalDialog.bestCandidate)
    assertEquals(CandidateKind.TRIMA_ACTION, evalDialog.bestCandidate?.kind)
    assertEquals("retry", evalDialog.bestCandidate?.actionTag)
    assertEquals(2, evalDialog.bestCandidate?.clickableNodeId)

    // 12-card (4x3) penguin grid with NO text header (screen 00:52)
    val twelveCards = mutableMapOf<Int, UiNodeSnapshot>()
    var id = 10
    for (row in 0 until 3) {
      for (col in 0 until 4) {
        val left = 70 + col * 240
        val top = 760 + row * 280
        twelveCards[id] =
          node(
            id = id,
            className = "android.widget.ImageView",
            bounds = NodeRect(left, top, left + 200, top + 250),
            isClickable = true,
          )
        id++
      }
    }

    val evalCards =
      AdButtonDetector.evaluate(
        nodes = twelveCards,
        screenWidth = screenW,
        screenHeight = screenH,
        density = density,
        settings = AppSettings(),
        activePackage = "jp.co.incrementp.trima",
        recentTrimaRetryHint = true,
        randomCardPicker = { _ -> 5 },
      )
    assertNotNull(evalCards.bestCandidate)
    assertEquals(CandidateKind.TRIMA_ACTION, evalCards.bestCandidate?.kind)
    assertEquals("card_game", evalCards.bestCandidate?.actionTag)
    assertEquals(15, evalCards.bestCandidate?.clickableNodeId)

    // Once "閉じる" appears after revealing the card (screen 00:54), close button is chosen instead of cards
    val afterReveal =
      twelveCards +
        (99 to
          node(
            id = 99,
            className = "android.widget.Button",
            text = "閉じる",
            bounds = NodeRect(150, 1820, 930, 1950),
            isClickable = true,
          ))
    val evalAfter =
      AdButtonDetector.evaluate(
        nodes = afterReveal,
        screenWidth = screenW,
        screenHeight = screenH,
        density = density,
        settings = AppSettings(),
        activePackage = "jp.co.incrementp.milemobile",
      )
    assertEquals(CandidateKind.VERIFIED_CLOSE_BUTTON, evalAfter.bestCandidate?.kind)
    assertEquals(99, evalAfter.bestCandidate?.clickableNodeId)
  }

  @Test
  fun trimaPlayingCardsTrumpPromptAndNonClickableImageGridWaitForPreviewThenPickCard() {
    val promptNodes =
      mapOf(
        1 to
          node(
            id = 1,
            className = "android.widget.TextView",
            text = "当選マイルが10倍！トランプを1枚引いてね！",
            bounds = NodeRect(100, 260, 980, 380),
            isClickable = false,
          )
      )

    // Preview phase ("x10", "x4", "x2") must wait before drawing
    val previewPhase =
      promptNodes +
        mapOf(
          2 to node(id = 2, className = "android.widget.TextView", text = "×10", bounds = NodeRect(120, 820, 280, 920)),
          3 to node(id = 3, className = "android.widget.TextView", text = "×4", bounds = NodeRect(360, 820, 520, 920)),
        )
    val evalPreview =
      AdButtonDetector.evaluate(
        nodes = previewPhase,
        screenWidth = screenW,
        screenHeight = screenH,
        density = density,
        settings = AppSettings(),
        activePackage = "jp.co.incrementp.milemobile",
      )
    assertNull(evalPreview.bestCandidate)
    assertFalse(AdButtonDetector.isTrimaPlainCardFallbackEligible(previewPhase))

    // Non-clickable ImageView playing cards (e.g. WebView/Compose cards) should be detected and tapped via gesture
    val nonClickableCards = promptNodes.toMutableMap()
    var cardId = 10
    for (row in 0 until 3) {
      for (col in 0 until 4) {
        val left = 70 + col * 240
        val top = 760 + row * 280
        nonClickableCards[cardId] =
          node(
            id = cardId,
            className = "android.widget.ImageView",
            bounds = NodeRect(left, top, left + 200, top + 250),
            isClickable = false,
          )
        cardId++
      }
    }
    val evalTrumpCards =
      AdButtonDetector.evaluate(
        nodes = nonClickableCards,
        screenWidth = screenW,
        screenHeight = screenH,
        density = density,
        settings = AppSettings(),
        activePackage = "jp.co.incrementp.milemobile",
        randomCardPicker = { _ -> 3 },
      )
    assertNotNull(evalTrumpCards.bestCandidate)
    assertEquals(CandidateKind.TRIMA_ACTION, evalTrumpCards.bestCandidate?.kind)
    assertEquals("card_game", evalTrumpCards.bestCandidate?.actionTag)
    assertTrue(evalTrumpCards.bestCandidate?.useGestureTap == true)

    // Plain canvas fallback should remain eligible even when the prompt mentions "マイル"
    assertTrue(AdButtonDetector.isTrimaPlainCardFallbackEligible(promptNodes))
  }

  @Test
  fun trimaGachaStartAndNonClickableWatchVideoButtonsAreDetectedWhileBottomTabIsIgnored() {
    // Non-clickable TextView "動画を見て" (e.g. Compose / Flutter / OnTouchListener) uses gesture tap
    val nonClickableWatch =
      mapOf(
        1 to
          node(
            id = 1,
            className = "android.widget.TextView",
            text = "動画を見て 60+ 獲得",
            bounds = NodeRect(120, 1280, 960, 1410),
            isClickable = false,
          )
      )
    val evalWatch =
      AdButtonDetector.evaluate(
        nodes = nonClickableWatch,
        screenWidth = screenW,
        screenHeight = screenH,
        density = density,
        settings = AppSettings(),
        activePackage = "jp.co.incrementp.milemobile",
      )
    assertNotNull(evalWatch.bestCandidate)
    assertEquals(CandidateKind.TRIMA_ACTION, evalWatch.bestCandidate?.kind)
    assertEquals("watch_capsule", evalWatch.bestCandidate?.actionTag)
    assertTrue(evalWatch.bestCandidate?.useGestureTap == true)

    // Bottom navigation tab "ガチャ" must NOT be tapped; center "ガチャを引く" button IS tapped
    val gachaScreen =
      mapOf(
        1 to
          node(
            id = 1,
            className = "android.widget.TextView",
            text = "ガチャ",
            bounds = NodeRect(430, 2220, 650, 2340), // bottom nav bar (>86% Y)
            isClickable = true,
          ),
        2 to
          node(
            id = 2,
            className = "android.widget.Button",
            text = "ガチャを引く",
            bounds = NodeRect(160, 1520, 920, 1660),
            isClickable = true,
          ),
      )
    val evalGacha =
      AdButtonDetector.evaluate(
        nodes = gachaScreen,
        screenWidth = screenW,
        screenHeight = screenH,
        density = density,
        settings = AppSettings(),
        activePackage = "jp.co.incrementp.milemobile",
      )
    assertNotNull(evalGacha.bestCandidate)
    assertEquals(CandidateKind.TRIMA_ACTION, evalGacha.bestCandidate?.kind)
    assertEquals(2, evalGacha.bestCandidate?.clickableNodeId)

    // Bottom nav tab alone must never trigger a tap
    val bottomTabOnly = mapOf(1 to gachaScreen[1]!!)
    val evalTabOnly =
      AdButtonDetector.evaluate(
        nodes = bottomTabOnly,
        screenWidth = screenW,
        screenHeight = screenH,
        density = density,
        settings = AppSettings(),
        activePackage = "jp.co.incrementp.milemobile",
      )
    assertNull(evalTabOnly.bestCandidate)
  }

  @Test
  fun trimaWatch60PlusBeatsHomeBannerSkipAndHumanTapPlannerJittersInsideBounds() {
    val homeWithBannerSkip =
      mapOf(
        1 to
          node(
            id = 1,
            className = "android.widget.TextView",
            text = "マイページ",
            bounds = NodeRect(860, 2220, 1050, 2320),
            isClickable = true,
          ),
        2 to
          node(
            id = 2,
            className = "android.widget.TextView",
            text = "60+ 獲得",
            bounds = NodeRect(120, 1280, 960, 1410),
            isClickable = false,
          ),
        3 to
          node(
            id = 3,
            className = "android.widget.Button",
            text = ">>",
            bounds = NodeRect(900, 1860, 1040, 1940),
            isClickable = true,
          ),
      )

    val eval =
      AdButtonDetector.evaluate(
        nodes = homeWithBannerSkip,
        screenWidth = screenW,
        screenHeight = screenH,
        density = density,
        settings = AppSettings(),
        activePackage = "jp.co.incrementp.milemobile",
      )
    assertNotNull(eval.bestCandidate)
    assertEquals(CandidateKind.TRIMA_ACTION, eval.bestCandidate?.kind)
    assertEquals("watch_capsule", eval.bestCandidate?.actionTag)
    assertTrue(eval.bestCandidate?.useGestureTap == true)

    val buttonBounds = NodeRect(120, 1280, 960, 1410)
    val pt1 =
      HumanTapPlanner.computeTapPoint(
        bounds = buttonBounds,
        screenWidth = screenW,
        screenHeight = screenH,
        kind = CandidateKind.TRIMA_ACTION,
        lastTapX = buttonBounds.centerX,
        lastTapY = buttonBounds.centerY,
      )
    assertTrue(pt1.x.toInt() in (buttonBounds.left + 4)..(buttonBounds.right - 4))
    assertTrue(pt1.y.toInt() in (buttonBounds.top + 4)..(buttonBounds.bottom - 4))
    assertTrue(
      kotlin.math.abs(pt1.x - buttonBounds.centerX) >= 7f ||
        kotlin.math.abs(pt1.y - buttonBounds.centerY) >= 7f
    )

    val stroke = HumanTapPlanner.computeStroke(pt1.x, pt1.y)
    assertTrue(stroke.durationMs in 52L..145L)
  }

  @Test
  fun adBadgeIsNeverTappedAsCornerCloseWhileCornerArrowSkipIsDetected() {
    val videoWithBadge =
      mapOf(
        1 to
          node(
            id = 1,
            className = "android.widget.TextView",
            text = "広告",
            bounds = NodeRect(910, 320, 1040, 385),
            isClickable = true,
          )
      )
    val evalBadge =
      AdButtonDetector.evaluate(
        nodes = videoWithBadge,
        screenWidth = screenW,
        screenHeight = screenH,
        density = density,
        settings = AppSettings(),
        inAdContextHint = true,
      )
    assertNull(evalBadge.bestCandidate)

    val endcardWithArrow =
      videoWithBadge +
        (2 to
          node(
            id = 2,
            className = "android.widget.ImageButton",
            desc = "➔",
            bounds = NodeRect(940, 90, 1030, 180),
            isClickable = true,
          ))
    val evalArrow =
      AdButtonDetector.evaluate(
        nodes = endcardWithArrow,
        screenWidth = screenW,
        screenHeight = screenH,
        density = density,
        settings = AppSettings(),
        inAdContextHint = true,
      )
    assertNotNull(evalArrow.bestCandidate)
    assertEquals(CandidateKind.SKIP_BUTTON, evalArrow.bestCandidate?.kind)
    assertEquals(2, evalArrow.bestCandidate?.clickableNodeId)
  }

  @Test
  fun interactiveAdEndcardsAndFakeSkipControlsAreNeverTappedToDownload() {
    // 1. Video/playable ad inside Trima with app screenshots, ▶, 次へ, いいえ, Skippy, 詳細 >>, active countdown + corner ×
    val adDuringPlayback =
      mapOf(
        1 to
          node(
            id = 1,
            className = "android.widget.VideoView",
            bounds = NodeRect(0, 0, 1080, 2400),
            isClickable = false,
          ),
        2 to
          node(
            id = 2,
            className = "android.widget.TextView",
            text = "5秒後にスキップ",
            bounds = NodeRect(720, 90, 1030, 170),
            isClickable = true,
          ),
        3 to
          node(
            id = 3,
            className = "android.widget.ImageButton",
            text = "×",
            bounds = NodeRect(40, 90, 120, 170),
            isClickable = true,
          ),
        4 to
          node(
            id = 4,
            className = "android.widget.Button",
            text = "▶",
            bounds = NodeRect(480, 1100, 600, 1220),
            isClickable = true,
          ),
        5 to
          node(
            id = 5,
            className = "android.widget.Button",
            text = "次へ",
            bounds = NodeRect(780, 1950, 1020, 2070),
            isClickable = true,
          ),
        6 to
          node(
            id = 6,
            className = "android.widget.Button",
            text = "詳細 >>",
            bounds = NodeRect(760, 2120, 1030, 2240),
            isClickable = true,
          ),
        7 to
          node(
            id = 7,
            className = "android.widget.Button",
            text = "Skippy Game",
            bounds = NodeRect(100, 1600, 500, 1720),
            isClickable = true,
          ),
        8 to
          node(
            id = 8,
            className = "android.widget.ImageView",
            bounds = NodeRect(80, 800, 360, 1180),
            isClickable = true,
          ),
        9 to
          node(
            id = 9,
            className = "android.widget.ImageView",
            bounds = NodeRect(400, 800, 680, 1180),
            isClickable = true,
          ),
        10 to
          node(
            id = 10,
            className = "android.widget.ImageView",
            bounds = NodeRect(720, 800, 1000, 1180),
            isClickable = true,
          ),
      )

    val evalPlayback =
      AdButtonDetector.evaluate(
        nodes = adDuringPlayback,
        screenWidth = screenW,
        screenHeight = screenH,
        density = density,
        settings = AppSettings(),
        activePackage = "jp.co.incrementp.milemobile",
        recentTrimaRetryHint = true,
      )
    assertNull(evalPlayback.bestCandidate)
    assertTrue(evalPlayback.countdownDetected)
    assertFalse(AdButtonDetector.isTrimaPlainCardFallbackEligible(adDuringPlayback))

    // 2. Interactive/WebView ad endcard with carousel tiles and Download button (no countdown, retry hint active)
    val webViewEndcard =
      mapOf(
        1 to
          node(
            id = 1,
            className = "android.webkit.WebView",
            bounds = NodeRect(0, 0, 1080, 2400),
            isClickable = false,
            childIds = listOf(2, 3, 4, 5),
          ),
        2 to
          node(
            id = 2,
            className = "android.widget.ImageView",
            bounds = NodeRect(80, 760, 380, 1120),
            isClickable = true,
            parentId = 1,
          ),
        3 to
          node(
            id = 3,
            className = "android.widget.ImageView",
            bounds = NodeRect(400, 760, 700, 1120),
            isClickable = true,
            parentId = 1,
          ),
        4 to
          node(
            id = 4,
            className = "android.widget.ImageView",
            bounds = NodeRect(720, 760, 1020, 1120),
            isClickable = true,
            parentId = 1,
          ),
        5 to
          node(
            id = 5,
            className = "android.widget.Button",
            text = "Download",
            bounds = NodeRect(140, 1860, 940, 2020),
            isClickable = true,
            parentId = 1,
          ),
      )

    val evalEndcard =
      AdButtonDetector.evaluate(
        nodes = webViewEndcard,
        screenWidth = screenW,
        screenHeight = screenH,
        density = density,
        settings = AppSettings(),
        activePackage = "jp.co.incrementp.milemobile",
        recentTrimaRetryHint = true,
      )
    assertNull(evalEndcard.bestCandidate)
    assertFalse(AdButtonDetector.isTrimaPlainCardFallbackEligible(webViewEndcard))
  }

  @Test
  fun arrowSkipVariantsAndVisualTemplatesAreDetectedSafely() {
    // Top-right ">" and "▶" and unlabeled "next" arrow ImageButton during an ad are detected as SKIP_BUTTON
    val symbols = listOf(">", "›", "»", "▶", "→")
    for (sym in symbols) {
      val nodes =
        mapOf(
          1 to
            node(
              id = 1,
              className = "android.webkit.WebView",
              bounds = NodeRect(0, 0, 1080, 2400),
              isClickable = false,
              childIds = listOf(2),
            ),
          2 to
            node(
              id = 2,
              className = "android.widget.TextView",
              text = sym,
              bounds = NodeRect(950, 95, 1035, 175),
              isClickable = true,
              parentId = 1,
            ),
        )
      val eval =
        AdButtonDetector.evaluate(
          nodes = nodes,
          screenWidth = screenW,
          screenHeight = screenH,
          density = density,
          settings = AppSettings(),
          activePackage = "jp.co.incrementp.milemobile",
        )
      assertNotNull("Expected skip for corner arrow '$sym'", eval.bestCandidate)
      assertEquals(CandidateKind.SKIP_BUTTON, eval.bestCandidate?.kind)
    }

    // ImageButton with desc = "Next" in top-right corner of ad
    val iconArrowNodes =
      mapOf(
        1 to
          node(
            id = 1,
            className = "android.widget.ImageButton",
            desc = "Next",
            bounds = NodeRect(940, 110, 1035, 195),
            isClickable = true,
          )
      )
    val evalIcon =
      AdButtonDetector.evaluate(
        nodes = iconArrowNodes,
        screenWidth = screenW,
        screenHeight = screenH,
        density = density,
        settings = AppSettings(),
        inAdContextHint = true,
      )
    assertNotNull(evalIcon.bestCandidate)
    assertEquals(CandidateKind.SKIP_BUTTON, evalIcon.bestCandidate?.kind)

    // "Skip →" text button
    val skipWithArrow =
      mapOf(
        1 to
          node(
            id = 1,
            className = "android.widget.Button",
            text = "Skip →",
            bounds = NodeRect(820, 110, 1040, 190),
            isClickable = true,
          )
      )
    val evalSkipArrow =
      AdButtonDetector.evaluate(
        nodes = skipWithArrow,
        screenWidth = screenW,
        screenHeight = screenH,
        density = density,
        settings = AppSettings(),
      )
    assertEquals(CandidateKind.SKIP_BUTTON, evalSkipArrow.bestCandidate?.kind)

    // Top-right ">" on Trima home screen (not an ad) must NOT be tapped as skip
    val trimaHomeWithRightArrow =
      mapOf(
        1 to
          node(
            id = 1,
            className = "android.widget.TextView",
            text = "マイページ",
            bounds = NodeRect(860, 2220, 1050, 2320),
            isClickable = true,
          ),
        2 to
          node(
            id = 2,
            className = "android.widget.TextView",
            text = ">",
            bounds = NodeRect(960, 100, 1040, 180),
            isClickable = true,
          ),
      )
    val evalHome =
      AdButtonDetector.evaluate(
        nodes = trimaHomeWithRightArrow,
        screenWidth = screenW,
        screenHeight = screenH,
        density = density,
        settings = AppSettings(),
        activePackage = "jp.co.incrementp.milemobile",
      )
    assertNull(evalHome.bestCandidate)

    // Visual template matcher detects single '>' and circled '→'
    val gridW = 60
    val gridH = 60
    for (tmpl in listOf(
      VisualTemplateMatcher.buildSingleChevronTemplate(),
      VisualTemplateMatcher.buildCircledRightArrowTemplate(),
    )) {
      val luma = FloatArray(gridW * gridH) { 0.1f }
      for (ty in 0 until 20) {
        for (tx in 0 until 20) {
          luma[(18 + ty) * gridW + (18 + tx)] = 0.1f + tmpl[ty * 20 + tx] * 0.85f
        }
      }
      val match =
        VisualTemplateMatcher.scanSyntheticGrayGrid(
          luma = luma,
          gridW = gridW,
          gridH = gridH,
          allowSkip = true,
          allowClose = false,
          minConfidence = 0.72f,
        )
      assertNotNull(match)
      assertEquals(VisualIconType.SKIP_CHEVRON, match?.type)
    }
  }

  @Test
  fun customBlockRulesAndLearnedTrapZonesBlockDisguisedButtons() {
    val rules =
      listOf(
        CustomBlockRule(
          id = "r_fake_id",
          pattern = "cta_close_fake",
          category = BlockPatternCategory.FAKE_CLOSE,
          matchField = BlockMatchField.RESOURCE_ID,
          enabled = true,
          hitCount = 2,
          isLearnedFromTrap = true,
        ),
        CustomBlockRule(
          id = "r_dl_regex",
          pattern = "無料.*GET|今すぐプレイ",
          category = BlockPatternCategory.DOWNLOAD_REDIRECT,
          matchField = BlockMatchField.REGEX_PATTERN,
          enabled = true,
        ),
        CustomBlockRule(
          id = "r_disabled",
          pattern = "スキップ",
          category = BlockPatternCategory.AD_ELEMENT,
          matchField = BlockMatchField.BUTTON_TEXT,
          enabled = false,
        ),
      )

    // Codec round-trip preserves pipes, percentages, regexes, and trap flags
    val encodedRules = CustomBlockRuleCodec.encodeRules(rules)
    val decodedRules = CustomBlockRuleCodec.decodeRules(encodedRules)
    assertEquals(rules.size, decodedRules.size)
    assertEquals("無料.*GET|今すぐプレイ", decodedRules[1].pattern)
    assertEquals(BlockMatchField.REGEX_PATTERN, decodedRules[1].matchField)
    assertTrue(decodedRules[0].isLearnedFromTrap)
    assertFalse(decodedRules[2].enabled)

    val zones =
      listOf(
        LearnedTrapZone(
          id = "t1",
          packageName = "jp.co.incrementp.milemobile",
          label = "偽×オーバーレイ",
          normX = 0.91f,
          normY = 0.06f,
          enabled = true,
          hitCount = 3,
        )
      )
    val decodedZones = CustomBlockRuleCodec.decodeTrapZones(CustomBlockRuleCodec.encodeTrapZones(zones))
    assertEquals(1, decodedZones.size)
    assertEquals(0.91f, decodedZones[0].normX, 0.001f)

    assertTrue(
      AdButtonDetector.isPersistentTrapMatch(
        packageName = "jp.co.incrementp.milemobile",
        centerX = 980,
        centerY = 140,
        screenWidth = screenW,
        screenHeight = screenH,
        zones = decodedZones,
      )
    )

    val settings = AppSettings(customBlockRules = rules, learnedTrapZones = zones)

    // 1. Disguised corner close with learned fake View ID is blocked and records matchedBlockRuleIds
    val fakeCloseByResId =
      mapOf(
        1 to
          node(
            id = 1,
            className = "android.widget.ImageButton",
            viewId = "com.ad.net:id/cta_close_fake",
            text = "×",
            bounds = NodeRect(950, 90, 1035, 175),
            isClickable = true,
          )
      )
    val evalFakeClose =
      AdButtonDetector.evaluate(
        nodes = fakeCloseByResId,
        screenWidth = screenW,
        screenHeight = screenH,
        density = density,
        settings = settings,
      )
    assertNull(evalFakeClose.bestCandidate)
    assertTrue(evalFakeClose.matchedBlockRuleIds.contains("r_fake_id"))
    assertEquals(1, evalFakeClose.blockedFakeCloses.size)

    // 2. Skip-like button matching regex download-redirect rule is blocked
    val fakeSkipRegex =
      mapOf(
        1 to
          node(
            id = 1,
            className = "android.widget.Button",
            text = "スキップして今すぐプレイ",
            bounds = NodeRect(720, 90, 1040, 175),
            isClickable = true,
          )
      )
    val evalRegex =
      AdButtonDetector.evaluate(
        nodes = fakeSkipRegex,
        screenWidth = screenW,
        screenHeight = screenH,
        density = density,
        settings = settings,
      )
    assertNull(evalRegex.bestCandidate)
    assertTrue(evalRegex.matchedBlockRuleIds.contains("r_dl_regex"))

    // 3. Disabled rule does NOT block legitimate "広告をスキップ"
    val realSkip =
      mapOf(
        1 to
          node(
            id = 1,
            className = "android.widget.Button",
            text = "広告をスキップ",
            bounds = NodeRect(760, 1950, 1040, 2060),
            isClickable = true,
          )
      )
    val evalRealSkip =
      AdButtonDetector.evaluate(
        nodes = realSkip,
        screenWidth = screenW,
        screenHeight = screenH,
        density = density,
        settings = settings,
      )
    assertNotNull(evalRealSkip.bestCandidate)
    assertEquals(CandidateKind.SKIP_BUTTON, evalRealSkip.bestCandidate?.kind)

    // 4. Simulator helper reports blocked vs allowed accurately
    val previewBlocked =
      AdButtonDetector.previewBlockEvaluation(
        buttonText = "×",
        viewId = "com.ad:id/cta_close_fake",
        inCenterZone = false,
        settings = settings,
      )
    assertTrue(previewBlocked.isBlocked)
    assertEquals("r_fake_id", previewBlocked.matchedRule?.id)

    val previewAllowed =
      AdButtonDetector.previewBlockEvaluation(
        buttonText = "広告をスキップ",
        viewId = "com.ad:id/skip_btn",
        inCenterZone = false,
        settings = settings,
      )
    assertFalse(previewAllowed.isBlocked)
    assertEquals(CandidateKind.SKIP_BUTTON, previewAllowed.matchedCandidateKind)
  }

  @Test
  fun trimaMileageCollectionTapsTankAndStepRewardsWhileIgnoringShopAndAdButtons() {
    val trimaHomeTank =
      mapOf(
        1 to
          node(
            id = 1,
            className = "android.widget.TextView",
            text = "歩数",
            bounds = NodeRect(260, 2220, 440, 2320),
            isClickable = true,
          ),
        2 to
          node(
            id = 2,
            className = "android.widget.Button",
            text = "タンクを回収する",
            bounds = NodeRect(120, 1240, 960, 1380),
            isClickable = true,
          ),
        3 to
          node(
            id = 3,
            className = "android.widget.Button",
            text = "マイルを交換",
            bounds = NodeRect(120, 1450, 960, 1580),
            isClickable = true,
          ),
      )

    val evalTank =
      AdButtonDetector.evaluate(
        nodes = trimaHomeTank,
        screenWidth = screenW,
        screenHeight = screenH,
        density = density,
        settings = AppSettings(),
        activePackage = "jp.co.incrementp.milemobile",
      )
    assertNotNull(evalTank.bestCandidate)
    assertEquals(CandidateKind.TRIMA_ACTION, evalTank.bestCandidate?.kind)
    assertEquals("collect_mileage", evalTank.bestCandidate?.actionTag)
    assertEquals(2, evalTank.bestCandidate?.clickableNodeId)

    // When collect mileage is turned off, "タンクを回収する" is NOT tapped
    val evalDisabled =
      AdButtonDetector.evaluate(
        nodes = trimaHomeTank,
        screenWidth = screenW,
        screenHeight = screenH,
        density = density,
        settings = AppSettings(trimaAutoCollectMileage = false),
        activePackage = "jp.co.incrementp.milemobile",
      )
    assertNull(evalDisabled.bestCandidate)

    // During an active ad screen, "受け取る" must NEVER be tapped as Trima mileage
    val adFakeReward =
      mapOf(
        1 to
          node(
            id = 1,
            className = "android.widget.VideoView",
            bounds = NodeRect(0, 0, 1080, 1800),
          ),
        2 to
          node(
            id = 2,
            className = "android.widget.Button",
            text = "報酬を受け取る",
            bounds = NodeRect(140, 1880, 940, 2020),
            isClickable = true,
          ),
      )
    val evalAd =
      AdButtonDetector.evaluate(
        nodes = adFakeReward,
        screenWidth = screenW,
        screenHeight = screenH,
        density = density,
        settings = AppSettings(),
        activePackage = "jp.co.incrementp.milemobile",
      )
    assertNull(evalAd.bestCandidate)
  }

  @Test
  fun trimaSixtyCapsuleVariantsAndFullwidthLabelsAreDetectedWhileClaimedIsIgnored() {
    val validLabels =
      listOf(
        "60でカプセルを獲得",
        "60+でカプセルを獲得",
        "60＋でカプセルを獲得",
        "６０＋でカプセルを獲得",
        "動画を見て 60+ でカプセルを獲得",
        "60マイルでカプセルを獲得",
        "カプセルを獲得",
      )
    for (label in validLabels) {
      val nodes =
        mapOf(
          1 to
            node(
              id = 1,
              className = "android.widget.TextView",
              text = label,
              bounds = NodeRect(120, 1280, 960, 1410),
              isClickable = false,
            )
        )
      val eval =
        AdButtonDetector.evaluate(
          nodes = nodes,
          screenWidth = screenW,
          screenHeight = screenH,
          density = density,
          settings = AppSettings(),
          activePackage = "jp.co.incrementp.milemobile",
        )
      assertNotNull("Expected candidate for label: $label", eval.bestCandidate)
      assertEquals("Expected TRIMA_ACTION for label: $label", CandidateKind.TRIMA_ACTION, eval.bestCandidate?.kind)
      assertEquals("Expected watch_capsule for label: $label", "watch_capsule", eval.bestCandidate?.actionTag)
    }

    // Split nodes ("60" + "でカプセルを獲得") inside clickable wrapper
    val splitNodes =
      mapOf(
        1 to
          node(
            id = 1,
            className = "android.widget.LinearLayout",
            bounds = NodeRect(100, 1260, 980, 1420),
            isClickable = true,
            childIds = listOf(2, 3),
          ),
        2 to
          node(
            id = 2,
            className = "android.widget.TextView",
            text = "60",
            bounds = NodeRect(180, 1300, 260, 1380),
            parentId = 1,
          ),
        3 to
          node(
            id = 3,
            className = "android.widget.TextView",
            text = "でカプセルを獲得",
            bounds = NodeRect(270, 1300, 860, 1380),
            parentId = 1,
          ),
      )
    val evalSplit =
      AdButtonDetector.evaluate(
        nodes = splitNodes,
        screenWidth = screenW,
        screenHeight = screenH,
        density = density,
        settings = AppSettings(),
        activePackage = "jp.co.incrementp.milemobile",
      )
    assertNotNull(evalSplit.bestCandidate)
    assertEquals("watch_capsule", evalSplit.bestCandidate?.actionTag)

    // Already claimed / history labels must NOT be tapped
    val claimedNodes =
      mapOf(
        1 to
          node(
            id = 1,
            className = "android.widget.TextView",
            text = "60でカプセルを獲得済み",
            bounds = NodeRect(120, 1280, 960, 1410),
            isClickable = true,
          )
      )
    val evalClaimed =
      AdButtonDetector.evaluate(
        nodes = claimedNodes,
        screenWidth = screenW,
        screenHeight = screenH,
        density = density,
        settings = AppSettings(),
        activePackage = "jp.co.incrementp.milemobile",
      )
    assertNull(evalClaimed.bestCandidate)
  }

  @Test
  fun inAppBrowserGuardIgnoresTrimaScreensAndBodyLinks() {
    val trimaWithStoreLink =
      mapOf(
        1 to
          node(
            id = 1,
            className = "android.widget.TextView",
            text = "60でカプセルを獲得",
            bounds = NodeRect(120, 1280, 960, 1410),
          ),
        2 to
          node(
            id = 2,
            className = "android.widget.TextView",
            text = "play.google.com/store/apps/details?id=example",
            bounds = NodeRect(120, 1500, 960, 1580),
          ),
      )
    assertFalse(
      AdButtonDetector.isInAppExternalLandingPage(
        nodes = trimaWithStoreLink,
        currentPackage = "jp.co.incrementp.milemobile",
        screenHeight = screenH,
        settings = AppSettings(redirectGuardMode = RedirectGuardMode.ALWAYS_GUARD_HOST_APP),
        lastAdOrTapElapsedMs = 1_000L,
      )
    )

    val gameBodyLink =
      mapOf(
        1 to
          node(
            id = 1,
            className = "android.widget.TextView",
            text = "Chrome で開く",
            bounds = NodeRect(120, 1800, 960, 1880),
          )
      )
    assertFalse(
      AdButtonDetector.isInAppExternalLandingPage(
        nodes = gameBodyLink,
        currentPackage = "com.example.game",
        screenHeight = screenH,
        settings = AppSettings(redirectGuardMode = RedirectGuardMode.ALWAYS_GUARD_HOST_APP),
        lastAdOrTapElapsedMs = 1_000L,
      )
    )
  }

  @Test
  fun trapMemoryRequiresRepeatedHitsBeforeConfirmingPersistentTrap() {
    val memory = TrapMemory(defaultTtlMs = 60_000L)
    val t0 = 10_000L
    val firstConfirmed =
      memory.recordSuspiciousHit("jp.co.incrementp.milemobile", 980, 140, "×", nowMs = t0)
    assertFalse(firstConfirmed)
    // Immediate loop protection IS active right away
    assertTrue(memory.isTrapped("jp.co.incrementp.milemobile", 985, 138, nowMs = t0 + 1_000L))

    // Second hit at same area confirms persistent trap
    val secondConfirmed =
      memory.recordSuspiciousHit("jp.co.incrementp.milemobile", 990, 145, "×", nowMs = t0 + 120_000L)
    assertTrue(secondConfirmed)
  }

  @Test
  fun questionMarkHelpButtonIsIgnoredWhileCardSizedQuestionTileWorks() {
    // Small top-right "?" help button on Trima card game screen must NOT be tapped
    val helpOnlyScreen =
      mapOf(
        1 to
          node(
            id = 1,
            className = "android.widget.TextView",
            text = "10倍カードを選ぼう！",
            bounds = NodeRect(140, 320, 940, 420),
          ),
        2 to
          node(
            id = 2,
            className = "android.widget.Button",
            text = "?",
            bounds = NodeRect(950, 90, 1040, 180),
            isClickable = true,
          ),
        3 to
          node(
            id = 3,
            className = "android.widget.Button",
            text = "？",
            bounds = NodeRect(40, 90, 130, 180),
            isClickable = true,
          ),
      )
    val evalHelp =
      AdButtonDetector.evaluate(
        nodes = helpOnlyScreen,
        screenWidth = screenW,
        screenHeight = screenH,
        density = density,
        settings = AppSettings(),
        activePackage = "jp.co.incrementp.milemobile",
      )
    assertNull(evalHelp.bestCandidate)

    // Unlabeled top-right question/help icon on Trima reward modal must NOT be tapped
    val modalWithQuestionIcon =
      mapOf(
        1 to
          node(
            id = 1,
            className = "android.widget.TextView",
            text = "計 20 獲得！",
            bounds = NodeRect(260, 420, 820, 500),
          ),
        2 to
          node(
            id = 2,
            className = "android.widget.ImageButton",
            viewId = "jp.co.incrementp.milemobile:id/btn_question",
            bounds = NodeRect(950, 90, 1040, 180),
            isClickable = true,
          ),
      )
    val evalModalQuestion =
      AdButtonDetector.evaluate(
        nodes = modalWithQuestionIcon,
        screenWidth = screenW,
        screenHeight = screenH,
        density = density,
        settings = AppSettings(),
        activePackage = "jp.co.incrementp.milemobile",
      )
    assertNull(evalModalQuestion.bestCandidate)

    // Even a card-sized bare "?" button must NOT be tapped as a card (never tap question marks)
    val cardGridWithQuestion =
      helpOnlyScreen +
        (4 to
          node(
            id = 4,
            className = "android.widget.Button",
            text = "?",
            bounds = NodeRect(120, 900, 360, 1250),
            isClickable = true,
          ))
    val evalQuestionCard =
      AdButtonDetector.evaluate(
        nodes = cardGridWithQuestion,
        screenWidth = screenW,
        screenHeight = screenH,
        density = density,
        settings = AppSettings(),
        activePackage = "jp.co.incrementp.milemobile",
      )
    assertNull("Bare '?' should never be tapped", evalQuestionCard.bestCandidate)

    // Explicit card buttons labeled "カード" still work
    val cardGridWithExplicit =
      helpOnlyScreen +
        (5 to
          node(
            id = 5,
            className = "android.widget.Button",
            text = "カード",
            bounds = NodeRect(120, 900, 360, 1250),
            isClickable = true,
          ))
    val evalCard =
      AdButtonDetector.evaluate(
        nodes = cardGridWithExplicit,
        screenWidth = screenW,
        screenHeight = screenH,
        density = density,
        settings = AppSettings(),
        activePackage = "jp.co.incrementp.milemobile",
      )
    assertNotNull(evalCard.bestCandidate)
    assertEquals(CandidateKind.TRIMA_ACTION, evalCard.bestCandidate?.kind)
    assertEquals("card_game", evalCard.bestCandidate?.actionTag)
    assertEquals(5, evalCard.bestCandidate?.clickableNodeId)
  }

  @Test
  fun trimaWatchVideoSixtyAndGachaGachaVariantsWorkWhileResultHeadersAndExplanationsAreIgnored() {
    val positiveLabels =
      listOf(
        "60 を獲得",
        "60獲得",
        "60+を獲得",
        "動画を見て60",
        "動画を見て",
        "動画で60獲得",
        "ガチャガチャ",
        "ガチャガチャを回す",
        "ガチャをまわす",
        "ガチャをひく",
        "ガチャ(1)",
        "カプセルガチャ",
        "カプセルを開ける",
      )
    for (label in positiveLabels) {
      val nodes =
        mapOf(
          1 to
            node(
              id = 1,
              className = "android.widget.TextView",
              text = label,
              bounds = NodeRect(220, 1180, 860, 1320),
              isClickable = false,
            ),
        )
      val eval =
        AdButtonDetector.evaluate(
          nodes = nodes,
          screenWidth = screenW,
          screenHeight = screenH,
          density = density,
          settings = AppSettings(),
          activePackage = "jp.co.incrementp.milemobile",
        )
      assertNotNull("Expected match for '$label'", eval.bestCandidate)
      assertEquals("Expected TRIMA_ACTION for '$label'", CandidateKind.TRIMA_ACTION, eval.bestCandidate?.kind)
      assertEquals("Expected watch_capsule for '$label'", "watch_capsule", eval.bestCandidate?.actionTag)
    }

    val ignoredLabels =
      listOf(
        "計 20 獲得！",
        "計 60 獲得！",
        "合計 60 獲得",
        "60獲得！",
        "動画を見て獲得できます。",
        "動画を見ない",
        "ガチャガチャのルール",
        "60獲得済み",
      )
    for (label in ignoredLabels) {
      val nodes =
        mapOf(
          1 to
            node(
              id = 1,
              className = "android.widget.TextView",
              text = label,
              bounds = NodeRect(220, 900, 860, 1020),
              isClickable = true,
            ),
        )
      val eval =
        AdButtonDetector.evaluate(
          nodes = nodes,
          screenWidth = screenW,
          screenHeight = screenH,
          density = density,
          settings = AppSettings(),
          activePackage = "jp.co.incrementp.milemobile",
        )
      assertNull("Expected '$label' to be ignored but got ${eval.bestCandidate}", eval.bestCandidate)
    }

    // Ad/CM watch phrases and compact non-clickable split-text wrapper ("60+" + "獲得")
    val adWatchLabels = listOf("広告を見て60を獲得", "広告の60を獲得", "広告を見て", "CMを見て60+", "+60獲得")
    for (label in adWatchLabels) {
      val nodes =
        mapOf(
          1 to
            node(
              id = 1,
              className = "android.widget.TextView",
              text = label,
              bounds = NodeRect(220, 1180, 860, 1320),
              isClickable = false,
            ),
        )
      val eval =
        AdButtonDetector.evaluate(
          nodes = nodes,
          screenWidth = screenW,
          screenHeight = screenH,
          density = density,
          settings = AppSettings(),
          activePackage = "jp.co.incrementp.milemobile",
        )
      assertNotNull("Expected match for '$label'", eval.bestCandidate)
      assertEquals("watch_capsule", eval.bestCandidate?.actionTag)
    }

    // Split non-clickable container holding "60+" and "獲得" as sibling TextViews
    val splitNonClickableNodes =
      mapOf(
        1 to
          node(
            id = 1,
            className = "android.widget.LinearLayout",
            text = "",
            bounds = NodeRect(220, 1180, 860, 1340),
            isClickable = false,
            childIds = listOf(2, 3),
          ),
        2 to
          node(
            id = 2,
            className = "android.widget.TextView",
            text = "60+",
            bounds = NodeRect(300, 1210, 480, 1310),
            isClickable = false,
            parentId = 1,
          ),
        3 to
          node(
            id = 3,
            className = "android.widget.TextView",
            text = "獲得",
            bounds = NodeRect(500, 1210, 740, 1310),
            isClickable = false,
            parentId = 1,
          ),
      )
    val evalSplit =
      AdButtonDetector.evaluate(
        nodes = splitNonClickableNodes,
        screenWidth = screenW,
        screenHeight = screenH,
        density = density,
        settings = AppSettings(),
        activePackage = "jp.co.incrementp.milemobile",
      )
    assertNotNull(evalSplit.bestCandidate)
    assertEquals(CandidateKind.TRIMA_ACTION, evalSplit.bestCandidate?.kind)
    assertEquals("watch_capsule", evalSplit.bestCandidate?.actionTag)

    // Ensure "広告を見て" is NOT tapped during an active video ad surface
    val activeVideoNodes =
      mapOf(
        1 to
          node(
            id = 1,
            className = "android.widget.VideoView",
            text = "",
            bounds = NodeRect(0, 0, screenW, screenH),
            isClickable = false,
          ),
        2 to
          node(
            id = 2,
            className = "android.widget.Button",
            text = "広告を見て60を獲得",
            bounds = NodeRect(220, 1180, 860, 1320),
            isClickable = true,
          ),
      )
    val evalVideo =
      AdButtonDetector.evaluate(
        nodes = activeVideoNodes,
        screenWidth = screenW,
        screenHeight = screenH,
        density = density,
        settings = AppSettings(),
        activePackage = "jp.co.incrementp.milemobile",
      )
    assertNull("Should not tap 広告を見て while full-screen video ad is playing", evalVideo.bestCandidate)
  }

  @Test
  fun trimaBlankViewGroupBetweenOrAndRemainingCountMatchesExactDeviceLayout() {
    val w = 720
    val h = 1640
    val realDeviceNodes =
      mapOf(
        10 to
          node(
            id = 10,
            className = "android.view.ViewGroup",
            text = "",
            bounds = NodeRect(60, 779, 660, 883),
            isClickable = true,
          ),
        1 to
          node(
            id = 1,
            className = "android.widget.TextView",
            text = "または",
            bounds = NodeRect(324, 900, 396, 935),
            isClickable = false,
          ),
        2 to
          node(
            id = 2,
            className = "android.view.ViewGroup",
            text = "",
            bounds = NodeRect(60, 952, 660, 1056),
            isClickable = true,
          ),
        3 to
          node(
            id = 3,
            className = "android.widget.TextView",
            text = "あと1回獲得できます",
            bounds = NodeRect(245, 1100, 475, 1132),
            isClickable = false,
          ),
        4 to
          node(
            id = 4,
            className = "android.view.ViewGroup",
            viewId = "challenge-miles-carousel-banner",
            text = "",
            bounds = NodeRect(40, 1214, 680, 1434),
            isClickable = true,
          ),
        5 to
          node(
            id = 5,
            className = "android.widget.FrameLayout",
            text = "楽天市場",
            bounds = NodeRect(0, 1322, 720, 1434),
            isClickable = true,
          ),
      )

    val eval =
      AdButtonDetector.evaluate(
        nodes = realDeviceNodes,
        screenWidth = w,
        screenHeight = h,
        density = 2.0f,
        settings = AppSettings(),
        activePackage = "jp.co.incrementp.milemobile",
      )
    assertNotNull(eval.bestCandidate)
    assertEquals(CandidateKind.TRIMA_ACTION, eval.bestCandidate?.kind)
    assertEquals("watch_capsule", eval.bestCandidate?.actionTag)
    // Must tap the TOP button above または (60+), NOT the bottom 15-mile button (node 2)
    assertEquals(10, eval.bestCandidate?.clickableNodeId)

    // If only the bottom 15-mile button is present under "または", must NOT fall back to tapping it
    val evalNoTop =
      AdButtonDetector.evaluate(
        nodes = realDeviceNodes - 10,
        screenWidth = w,
        screenHeight = h,
        density = 2.0f,
        settings = AppSettings(),
        activePackage = "jp.co.incrementp.milemobile",
      )
    assertNull(evalNoTop.bestCandidate)

    // Incomplete screen ("たくさん歩いてマイルを獲得しよう！") must NOT tap anything
    val incompleteNodes =
      realDeviceNodes - 3 +
        (6 to
          node(
            id = 6,
            className = "android.widget.TextView",
            text = "たくさん歩いてマイルを獲得しよう！",
            bounds = NodeRect(156, 1100, 564, 1132),
            isClickable = false,
          ))
    val evalIncomplete =
      AdButtonDetector.evaluate(
        nodes = incompleteNodes,
        screenWidth = w,
        screenHeight = h,
        density = 2.0f,
        settings = AppSettings(),
        activePackage = "jp.co.incrementp.milemobile",
      )
    assertNull(evalIncomplete.bestCandidate)

    // "あと0回獲得できます" must NOT tap anything
    val zeroLeftNodes =
      realDeviceNodes - 3 +
        (7 to
          node(
            id = 7,
            className = "android.widget.TextView",
            text = "あと0回獲得できます",
            bounds = NodeRect(245, 1100, 475, 1132),
            isClickable = false,
          ))
    val evalZero =
      AdButtonDetector.evaluate(
        nodes = zeroLeftNodes,
        screenWidth = w,
        screenHeight = h,
        density = 2.0f,
        settings = AppSettings(),
        activePackage = "jp.co.incrementp.milemobile",
      )
    assertNull(evalZero.bestCandidate)
  }

  @Test
  fun metaAudienceNetworkSkipButtonVariantsAndCompactContainerMatch() {
    val w = 720
    val h = 1640
    val baseAdNodes =
      mapOf(
        1 to node(id = 1, className = "android.widget.TextView", text = "Ad 2 of 2", bounds = NodeRect(70, 1510, 200, 1545)),
        2 to node(id = 2, className = "android.widget.TextView", text = "Ads served by Meta", bounds = NodeRect(75, 1560, 260, 1595)),
        3 to node(id = 3, className = "android.widget.Button", text = "詳細を表示", bounds = NodeRect(70, 1340, 650, 1440), isClickable = true),
        4 to node(id = 4, className = "android.widget.TextView", text = "3 / 3", bounds = NodeRect(610, 190, 670, 215)),
      )

    val labels = listOf("Skip ⏭\uFE0E", "Skip ▶\uFE0E|", "Skip ▸ |", "Skip button", "Skip this ad", "Skip\u00A0ad ▶|")
    for (label in labels) {
      val nodes =
        baseAdNodes +
          (10 to node(id = 10, className = "android.widget.TextView", text = label, bounds = NodeRect(555, 115, 688, 185), isClickable = true))
      val eval =
        AdButtonDetector.evaluate(
          nodes = nodes,
          screenWidth = w,
          screenHeight = h,
          density = 2.0f,
          settings = AppSettings(),
          activePackage = "jp.co.incrementp.milemobile",
        )
      assertNotNull("Expected match for '$label'", eval.bestCandidate)
      assertEquals("Expected SKIP_BUTTON for '$label'", CandidateKind.SKIP_BUTTON, eval.bestCandidate?.kind)
      assertEquals(10, eval.bestCandidate?.clickableNodeId)
    }

    // Compact top-right skip_container without text should match, while full-width container must NOT
    val compactContainer =
      baseAdNodes +
        (11 to
          node(
            id = 11,
            className = "android.widget.FrameLayout",
            viewId = "jp.co.incrementp.milemobile:id/skip_container",
            bounds = NodeRect(555, 115, 688, 185),
            isClickable = true,
          ))
    val evalCompact =
      AdButtonDetector.evaluate(
        nodes = compactContainer,
        screenWidth = w,
        screenHeight = h,
        density = 2.0f,
        settings = AppSettings(),
        activePackage = "jp.co.incrementp.milemobile",
      )
    assertNotNull(evalCompact.bestCandidate)
    assertEquals(CandidateKind.SKIP_BUTTON, evalCompact.bestCandidate?.kind)
    assertEquals(11, evalCompact.bestCandidate?.clickableNodeId)

    val giantContainer =
      baseAdNodes +
        (12 to
          node(
            id = 12,
            className = "android.widget.FrameLayout",
            viewId = "jp.co.incrementp.milemobile:id/skip_container",
            bounds = NodeRect(0, 0, 720, 400),
            isClickable = true,
          ))
    val evalGiant =
      AdButtonDetector.evaluate(
        nodes = giantContainer,
        screenWidth = w,
        screenHeight = h,
        density = 2.0f,
        settings = AppSettings(),
        activePackage = "jp.co.incrementp.milemobile",
      )
    assertNull(evalGiant.bestCandidate)

    // "Don't skip" must remain rejected
    val dontSkip =
      baseAdNodes +
        (13 to node(id = 13, className = "android.widget.Button", text = "Don't skip", bounds = NodeRect(520, 115, 688, 185), isClickable = true))
    assertNull(
      AdButtonDetector.evaluate(
        nodes = dontSkip,
        screenWidth = w,
        screenHeight = h,
        density = 2.0f,
        settings = AppSettings(),
        activePackage = "jp.co.incrementp.milemobile",
      ).bestCandidate
    )
  }

  @Test
  fun trimaPostCardResultModalWithBareRewardNumberStillTapsCloseButton() {
    val w = 720
    val h = 1640

    // Modal after drawing a trump card shows bare reward digits ("20", "100") plus "獲得！" / "友達にシェア"
    val modalWithTopRightClose =
      mapOf(
        1 to node(id = 1, className = "android.widget.TextView", text = "100", bounds = NodeRect(260, 620, 460, 720)),
        2 to node(id = 2, className = "android.widget.TextView", text = "獲得！", bounds = NodeRect(280, 500, 440, 560)),
        3 to node(id = 3, className = "android.widget.Button", text = "友達にシェア", bounds = NodeRect(140, 960, 580, 1060), isClickable = true),
        4 to node(id = 4, className = "android.widget.ImageButton", text = "×", bounds = NodeRect(580, 620, 650, 690), isClickable = true),
      )
    val evalTopRight =
      AdButtonDetector.evaluate(
        nodes = modalWithTopRightClose,
        screenWidth = w,
        screenHeight = h,
        density = 2.0f,
        settings = AppSettings(),
        activePackage = "jp.co.incrementp.milemobile",
      )
    assertFalse(evalTopRight.countdownDetected)
    assertNotNull(evalTopRight.bestCandidate)
    assertEquals(CandidateKind.VERIFIED_CLOSE_BUTTON, evalTopRight.bestCandidate?.kind)
    assertEquals(4, evalTopRight.bestCandidate?.clickableNodeId)

    // Bottom-center circular × sitting just below the modal card (y ≈ 68%) must also be tapped
    val modalWithBottomCenterClose =
      modalWithTopRightClose - 4 +
        (5 to node(id = 5, className = "android.widget.ImageButton", desc = "×", bounds = NodeRect(320, 1090, 400, 1170), isClickable = true))
    val evalBottomCenter =
      AdButtonDetector.evaluate(
        nodes = modalWithBottomCenterClose,
        screenWidth = w,
        screenHeight = h,
        density = 2.0f,
        settings = AppSettings(),
        activePackage = "jp.co.incrementp.milemobile",
      )
    assertFalse(evalBottomCenter.countdownDetected)
    assertNotNull(evalBottomCenter.bestCandidate)
    assertEquals(CandidateKind.VERIFIED_CLOSE_BUTTON, evalBottomCenter.bestCandidate?.kind)
    assertEquals(5, evalBottomCenter.bestCandidate?.clickableNodeId)

    // Video ad with bare countdown digit "5" must STILL trigger countdownDetected and suppress ×
    val videoAdBareCountdown =
      mapOf(
        1 to node(id = 1, className = "android.widget.VideoView", bounds = NodeRect(0, 0, w, h)),
        2 to node(id = 2, className = "android.widget.TextView", text = "5", bounds = NodeRect(640, 80, 690, 130)),
        3 to node(id = 3, className = "android.widget.ImageButton", text = "×", bounds = NodeRect(40, 80, 110, 150), isClickable = true),
      )
    val evalVideo =
      AdButtonDetector.evaluate(
        nodes = videoAdBareCountdown,
        screenWidth = w,
        screenHeight = h,
        density = 2.0f,
        settings = AppSettings(),
        activePackage = "jp.co.incrementp.milemobile",
      )
    assertTrue(evalVideo.countdownDetected)
    assertNull(evalVideo.bestCandidate)
  }

  @Test
  fun trimaRealDeviceShareModalBlankCloseViewGroupIsTapped() {
    val w = 720
    val h = 1640
    val realDeviceModal =
      mapOf(
        1 to node(id = 1, className = "android.view.ViewGroup", bounds = NodeRect(590, 329, 664, 409), isClickable = true, childIds = listOf(2)),
        2 to node(id = 2, className = "android.widget.TextView", bounds = NodeRect(603, 338, 651, 388), isClickable = false, parentId = 1),
        3 to node(id = 3, className = "android.widget.FrameLayout", bounds = NodeRect(60, 599, 660, 1098), isClickable = true, childIds = listOf(4, 5)),
        4 to node(id = 4, className = "android.widget.TextView", text = "日産セレナ", bounds = NodeRect(69, 992, 650, 1048), parentId = 3),
        5 to node(id = 5, className = "android.widget.TextView", text = "日産自動車", bounds = NodeRect(69, 1059, 650, 1079), parentId = 3),
        6 to node(id = 6, className = "android.view.ViewGroup", desc = "友達にシェアする", bounds = NodeRect(68, 1131, 652, 1235), isClickable = true, childIds = listOf(7)),
        7 to node(id = 7, className = "android.widget.TextView", text = "友達にシェアする", bounds = NodeRect(232, 1155, 488, 1203), parentId = 6),
      )

    val eval =
      AdButtonDetector.evaluate(
        nodes = realDeviceModal,
        screenWidth = w,
        screenHeight = h,
        density = 2.0f,
        settings = AppSettings(),
        activePackage = "jp.co.incrementp.milemobile",
      )
    assertNotNull(eval.bestCandidate)
    assertEquals(CandidateKind.VERIFIED_CLOSE_BUTTON, eval.bestCandidate?.kind)
    assertEquals(1, eval.bestCandidate?.clickableNodeId)

    // Even when home-tab labels ("マイページ") remain visible beneath the share-result modal overlay, × must still be tapped
    val overlayOverHome =
      realDeviceModal +
        (8 to node(id = 8, className = "android.widget.TextView", text = "マイページ", bounds = NodeRect(580, 1500, 700, 1600), isClickable = true))
    val evalOverlay =
      AdButtonDetector.evaluate(
        nodes = overlayOverHome,
        screenWidth = w,
        screenHeight = h,
        density = 2.0f,
        settings = AppSettings(),
        activePackage = "jp.co.incrementp.milemobile",
      )
    assertNotNull(evalOverlay.bestCandidate)
    assertEquals(CandidateKind.VERIFIED_CLOSE_BUTTON, evalOverlay.bestCandidate?.kind)
    assertEquals(1, evalOverlay.bestCandidate?.clickableNodeId)

    // Without the share-result modal, the same unlabeled corner ViewGroup on Trima home screen must NOT be tapped
    val homeWithoutModal =
      mapOf(
        1 to realDeviceModal[1]!!,
        2 to realDeviceModal[2]!!,
        8 to node(id = 8, className = "android.widget.TextView", text = "マイページ", bounds = NodeRect(580, 1500, 700, 1600), isClickable = true),
      )
    assertNull(
      AdButtonDetector.evaluate(
        nodes = homeWithoutModal,
        screenWidth = w,
        screenHeight = h,
        density = 2.0f,
        settings = AppSettings(),
        activePackage = "jp.co.incrementp.milemobile",
      ).bestCandidate
    )
  }

  @Test
  fun largerAdCloseButtonsAndLargerTrimaModalCloseAreTapped() {
    val w = 720
    val h = 1640

    // Slightly larger regular ad corner × (140x140dp at density=2.0 -> 280x280px)
    val largeAdClose =
      mapOf(
        1 to
          node(
            id = 1,
            className = "android.widget.ImageButton",
            text = "×",
            bounds = NodeRect(430, 80, 710, 360),
            isClickable = true,
          )
      )
    val evalLarge =
      AdButtonDetector.evaluate(
        nodes = largeAdClose,
        screenWidth = w,
        screenHeight = h,
        density = 2.0f,
        settings = AppSettings(),
        inAdContextHint = true,
      )
    assertNotNull(evalLarge.bestCandidate)
    assertEquals(CandidateKind.VERIFIED_CLOSE_BUTTON, evalLarge.bestCandidate?.kind)
    assertEquals(1, evalLarge.bestCandidate?.clickableNodeId)

    // Compact close_container resource ID without text label
    val compactCloseContainer =
      mapOf(
        1 to
          node(
            id = 1,
            className = "android.widget.FrameLayout",
            viewId = "com.example.ad:id/close_container",
            bounds = NodeRect(540, 90, 700, 230),
            isClickable = true,
          )
      )
    val evalContainer =
      AdButtonDetector.evaluate(
        nodes = compactCloseContainer,
        screenWidth = w,
        screenHeight = h,
        density = 2.0f,
        settings = AppSettings(),
        inAdContextHint = true,
      )
    assertNotNull(evalContainer.bestCandidate)
    assertEquals(CandidateKind.VERIFIED_CLOSE_BUTTON, evalContainer.bestCandidate?.kind)
    assertEquals(1, evalContainer.bestCandidate?.clickableNodeId)

    // Larger blank × button (90x90dp -> 180x180px) on Trima share-result modal (bottom-center position)
    val largerModalClose =
      mapOf(
        1 to node(id = 1, className = "android.widget.TextView", text = "友達にシェアする", bounds = NodeRect(140, 1020, 580, 1120)),
        2 to node(id = 2, className = "android.view.ViewGroup", bounds = NodeRect(270, 1220, 450, 1400), isClickable = true),
      )
    val evalModalLarge =
      AdButtonDetector.evaluate(
        nodes = largerModalClose,
        screenWidth = w,
        screenHeight = h,
        density = 2.0f,
        settings = AppSettings(),
        activePackage = "jp.co.incrementp.milemobile",
      )
    assertNotNull(evalModalLarge.bestCandidate)
    assertEquals(CandidateKind.VERIFIED_CLOSE_BUTTON, evalModalLarge.bestCandidate?.kind)
    assertEquals(2, evalModalLarge.bestCandidate?.clickableNodeId)
  }

  @Test
  fun metaAdOneOfTwoIconOnlyCircleSkipIsTappedWhileCtaAndMuteAreIgnored() {
    val w = 720
    val h = 1640
    val nodes =
      mapOf(
        1 to node(id = 1, className = "android.widget.TextView", text = "Ad 1 of 2", bounds = NodeRect(70, 1510, 200, 1545)),
        2 to node(id = 2, className = "android.widget.TextView", text = "Ads served by Meta", bounds = NodeRect(70, 1565, 255, 1600)),
        3 to node(id = 3, className = "android.widget.Button", text = "詳しくはこちら", bounds = NodeRect(72, 1345, 648, 1450), isClickable = true),
        4 to node(id = 4, className = "android.widget.ImageView", desc = "Mute", bounds = NodeRect(36, 178, 100, 242), isClickable = true),
        5 to node(id = 5, className = "android.widget.ImageView", bounds = NodeRect(622, 178, 686, 242), isClickable = true),
      )

    val eval =
      AdButtonDetector.evaluate(
        nodes = nodes,
        screenWidth = w,
        screenHeight = h,
        density = 2.0f,
        settings = AppSettings(),
        activePackage = "jp.co.incrementp.milemobile",
      )
    assertTrue(eval.adContextDetected)
    assertNotNull(eval.bestCandidate)
    assertEquals(CandidateKind.SKIP_BUTTON, eval.bestCandidate?.kind)
    assertEquals(5, eval.bestCandidate?.clickableNodeId)
  }

  private fun node(
    id: Int,
    className: String = "android.widget.Button",
    viewId: String = "",
    text: String = "",
    desc: String = "",
    bounds: NodeRect,
    isClickable: Boolean = false,
    parentId: Int? = null,
    childIds: List<Int> = emptyList(),
  ) =
    UiNodeSnapshot(
      id = id,
      className = className,
      viewIdResourceName = viewId,
      text = text,
      contentDescription = desc,
      bounds = bounds,
      isClickable = isClickable,
      isEnabled = true,
      isVisibleToUser = true,
      isEditable = false,
      parentId = parentId,
      childIds = childIds,
    )
}
