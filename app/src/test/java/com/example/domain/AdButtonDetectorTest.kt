package com.example.domain

import com.example.data.AppSettings
import com.example.data.CloseButtonMode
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
    val settings = AppSettings(redirectGuardMode = RedirectGuardMode.ALWAYS_GUARD_HOST_APP)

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
