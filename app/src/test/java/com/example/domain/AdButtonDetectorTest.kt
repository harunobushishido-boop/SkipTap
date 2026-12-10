package com.example.domain

import com.example.data.AppSettings
import com.example.data.CloseButtonMode
import com.example.data.FilterMode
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

    // On Trima's own reward result modal ("計 20 獲得！"), the top-right unlabeled × icon IS tapped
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
    val evalModal =
      AdButtonDetector.evaluate(
        nodes = resultModalNodes,
        screenWidth = screenW,
        screenHeight = screenH,
        density = density,
        settings = AppSettings(),
        activePackage = "jp.co.incrementp.trima",
      )
    assertNotNull(evalModal.bestCandidate)
    assertEquals(CandidateKind.VERIFIED_CLOSE_BUTTON, evalModal.bestCandidate?.kind)
    assertEquals(2, evalModal.bestCandidate?.clickableNodeId)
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
