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
  fun fakeCloseInsideOversizedInstallBannerIsBlocked() {
    val nodes =
      mapOf(
        1 to
          node(
            id = 1,
            viewId = "com.ad.sdk:id/install_banner_cta",
            text = "今すぐインストール",
            bounds = NodeRect(0, 0, 1080, 720),
            isClickable = true,
            childIds = listOf(2),
          ),
        2 to
          node(
            id = 2,
            text = "×",
            bounds = NodeRect(960, 80, 1044, 164),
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
  fun overlappingInstallBadgeBlocksCornerClose() {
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
            text = "ダウンロード",
            bounds = NodeRect(950, 75, 1060, 170),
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
      )

    assertNull(eval.bestCandidate)
    assertEquals(1, eval.blockedFakeCloses.size)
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
