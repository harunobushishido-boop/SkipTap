package com.example.domain

import com.example.data.AppSettings
import com.example.data.BlockMatchField
import com.example.data.BlockPatternCategory
import com.example.data.CloseButtonMode
import com.example.data.CustomBlockRule
import com.example.data.FilterMode
import com.example.data.LearnedTrapZone
import com.example.data.PerformanceProfile
import com.example.data.RedirectGuardMode
import com.example.data.SettingsBackupCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SessionGuardAndBackupTest {

  @Test
  fun settingsBackupCodecRoundTripsAllFieldsAndRejectsInvalidJson() {
    val original =
      AppSettings(
        isDetectionEnabled = true,
        isFloatingControllerEnabled = false,
        scanIntervalMs = 450L,
        tapDelayMs = 500L,
        prioritizeSkipButtons = true,
        adaptiveBurstScan = false,
        learnTrapCoordinates = true,
        autoTouchToRevealClose = true,
        autoMuteDuringAds = true,
        autoFreezeRecovery = true,
        freezeTimeoutSec = 35,
        maxSessionMinutes = 45,
        maxConsecutiveActions = 80,
        stopBelowBatteryPercent = 20,
        trimaAutoPlayEnabled = true,
        trimaAutoWatchCapsule = true,
        trimaAutoRetry = false,
        trimaAutoCardGame = true,
        trimaAutoCollectMileage = false,
        closeButtonMode = CloseButtonMode.SKIP_ONLY_NO_CLOSE,
        redirectGuardMode = RedirectGuardMode.AFTER_AD_OR_TAP,
        visualFallbackEnabled = true,
        visualMatchThreshold = 0.82f,
        filterMode = FilterMode.WHITELIST,
        selectedPackages = setOf("jp.co.incrementp.milemobile", "com.example.game"),
        customSkipKeywords = setOf("スキップ", "Skip Ad"),
        customBlockedKeywords = setOf("無料DL"),
        customBlockRules =
          listOf(
            CustomBlockRule(
              id = "r1",
              pattern = "cta_close",
              category = BlockPatternCategory.FAKE_CLOSE,
              matchField = BlockMatchField.RESOURCE_ID,
              enabled = true,
              hitCount = 5,
              createdAtMs = 1700000000000L,
              isLearnedFromTrap = true,
            )
          ),
        learnedTrapZones =
          listOf(
            LearnedTrapZone(
              id = "z1",
              packageName = "jp.co.incrementp.milemobile",
              label = "中央偽×",
              normX = 0.51f,
              normY = 0.49f,
              enabled = true,
              hitCount = 3,
              createdAtMs = 1700000000000L,
            )
          ),
        performanceProfile = PerformanceProfile.CUSTOM,
      )

    val json = SettingsBackupCodec.exportToJson(original, exportedAtMs = 1700000123456L)
    val importedResult = SettingsBackupCodec.importFromJson(json)
    assertTrue(importedResult.isSuccess)
    val restored = importedResult.getOrThrow()

    assertEquals(original.isFloatingControllerEnabled, restored.isFloatingControllerEnabled)
    assertEquals(original.scanIntervalMs, restored.scanIntervalMs)
    assertEquals(original.autoMuteDuringAds, restored.autoMuteDuringAds)
    assertEquals(original.autoFreezeRecovery, restored.autoFreezeRecovery)
    assertEquals(original.freezeTimeoutSec, restored.freezeTimeoutSec)
    assertEquals(original.maxSessionMinutes, restored.maxSessionMinutes)
    assertEquals(original.maxConsecutiveActions, restored.maxConsecutiveActions)
    assertEquals(original.stopBelowBatteryPercent, restored.stopBelowBatteryPercent)
    assertEquals(original.trimaAutoRetry, restored.trimaAutoRetry)
    assertEquals(original.trimaAutoCollectMileage, restored.trimaAutoCollectMileage)
    assertEquals(original.closeButtonMode, restored.closeButtonMode)
    assertEquals(original.redirectGuardMode, restored.redirectGuardMode)
    assertEquals(original.filterMode, restored.filterMode)
    assertEquals(original.selectedPackages, restored.selectedPackages)
    assertEquals(original.customSkipKeywords, restored.customSkipKeywords)
    assertEquals(original.customBlockedKeywords, restored.customBlockedKeywords)
    assertEquals(1, restored.customBlockRules.size)
    assertEquals("cta_close", restored.customBlockRules[0].pattern)
    assertEquals(1, restored.learnedTrapZones.size)
    assertEquals("中央偽×", restored.learnedTrapZones[0].label)

    assertTrue(SettingsBackupCodec.importFromJson("").isFailure)
    assertTrue(SettingsBackupCodec.importFromJson("{\"hello\":1}").isFailure)
  }

  @Test
  fun freezeRecoveryTriggersAfterLoadingTimeoutAndRespectsCountdownAndCooldown() {
    val tracker = FreezeRecoveryTracker()
    val settings = AppSettings(autoFreezeRecovery = true, freezeTimeoutSec = 20)
    val pkg = "jp.co.incrementp.milemobile"
    val sig = "jp.co.incrementp.milemobile|load=true|n=2|TextView:広告を読み込み中です@100,900"

    // Initial observation at t = 100s
    val first =
      tracker.evaluate(
        nowMs = 100_000L,
        settings = settings,
        packageName = pkg,
        screenSignature = sig,
        isLoadingWaitScreen = true,
        inAdContext = false,
        anyCountdown = false,
        matchedSomething = false,
        lastTapOrActionMs = 50_000L,
      )
    assertFalse(first.shouldRecover)

    // After 15s (< 20s timeout): still waiting
    val mid =
      tracker.evaluate(
        nowMs = 115_000L,
        settings = settings,
        packageName = pkg,
        screenSignature = sig,
        isLoadingWaitScreen = true,
        inAdContext = false,
        anyCountdown = false,
        matchedSomething = false,
        lastTapOrActionMs = 50_000L,
      )
    assertFalse(mid.shouldRecover)

    // After 21s (>= 20s timeout): triggers recovery
    val recover =
      tracker.evaluate(
        nowMs = 121_000L,
        settings = settings,
        packageName = pkg,
        screenSignature = sig,
        isLoadingWaitScreen = true,
        inAdContext = false,
        anyCountdown = false,
        matchedSomething = false,
        lastTapOrActionMs = 50_000L,
      )
    assertTrue(recover.shouldRecover)

    // Immediate next scan within 15s cooldown does NOT spam Back
    val cooldown =
      tracker.evaluate(
        nowMs = 123_000L,
        settings = settings,
        packageName = pkg,
        screenSignature = sig,
        isLoadingWaitScreen = true,
        inAdContext = false,
        anyCountdown = false,
        matchedSomething = false,
        lastTapOrActionMs = 50_000L,
      )
    assertFalse(cooldown.shouldRecover)
  }

  @Test
  fun sessionSafetyEvaluatorEnforcesBatteryTimeAndActionLimits() {
    val settings =
      AppSettings(
        isDetectionEnabled = true,
        maxSessionMinutes = 30,
        maxConsecutiveActions = 50,
        stopBelowBatteryPercent = 15,
      )

    // Safe normal state
    assertFalse(
      SessionSafetyEvaluator.evaluate(
        settings = settings,
        sessionStartedAtMs = 0L,
        nowMs = 10 * 60_000L,
        sessionActionCount = 12,
        batteryPercent = 40,
        isCharging = false,
      ).shouldPause
    )

    // Low battery while CHARGING is allowed
    assertFalse(
      SessionSafetyEvaluator.evaluate(
        settings = settings,
        sessionStartedAtMs = 0L,
        nowMs = 10 * 60_000L,
        sessionActionCount = 12,
        batteryPercent = 10,
        isCharging = true,
      ).shouldPause
    )

    // Low battery while NOT charging pauses
    assertTrue(
      SessionSafetyEvaluator.evaluate(
        settings = settings,
        sessionStartedAtMs = 1_000L,
        nowMs = 10 * 60_000L,
        sessionActionCount = 12,
        batteryPercent = 15,
        isCharging = false,
      ).shouldPause
    )

    // Max session minutes pauses
    assertTrue(
      SessionSafetyEvaluator.evaluate(
        settings = settings,
        sessionStartedAtMs = 1_000L,
        nowMs = 1_000L + 30 * 60_000L,
        sessionActionCount = 12,
        batteryPercent = 80,
        isCharging = false,
      ).shouldPause
    )

    // Max consecutive actions pauses
    assertTrue(
      SessionSafetyEvaluator.evaluate(
        settings = settings,
        sessionStartedAtMs = 1_000L,
        nowMs = 5 * 60_000L,
        sessionActionCount = 50,
        batteryPercent = 80,
        isCharging = false,
      ).shouldPause
    )
  }

  @Test
  fun defaultAppSettingsDoesNotAutoPauseAtLowBattery() {
    val defaults = AppSettings()
    assertEquals(0, defaults.stopBelowBatteryPercent)
    assertFalse(
      SessionSafetyEvaluator.evaluate(
        settings = defaults,
        sessionStartedAtMs = 1_000L,
        nowMs = 24 * 60 * 60_000L,
        sessionActionCount = 500,
        batteryPercent = 12,
        isCharging = false,
      ).shouldPause
    )
  }
}
