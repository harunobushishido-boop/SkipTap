package com.example.data

enum class FilterMode {
  TRIMA_ONLY,
  ALL_APPS,
  WHITELIST,
  BLACKLIST,
}

enum class CloseButtonMode {
  /** Strictly verify corner position, size, and non-CTA context before tapping × */
  STRICT_VERIFIED_CLOSE,

  /** Only press Skip / >> buttons and never press × buttons */
  SKIP_ONLY_NO_CLOSE,
}

enum class RedirectGuardMode {
  /** Return automatically when leaving a monitored app to a browser/store after an ad or tap */
  AFTER_AD_OR_TAP,

  /** Always block unintended jumps from a monitored host app into external browsers or app stores */
  ALWAYS_GUARD_HOST_APP,

  /** Disabled */
  OFF,
}

enum class PerformanceProfile {
  BALANCED,
  TURBO_SKIP,
  MAX_SAFETY,
  CUSTOM,
}

enum class LogEventType {
  SKIPPED_BUTTON,
  CLOSED_VERIFIED,
  BLOCKED_FAKE_CLOSE,
  RETURNED_FROM_REDIRECT,
  VISUAL_GESTURE_TAP,
  TRAP_LEARNED,
  TRIMA_ACTION,
  INFO,
}

data class ActivityLogEntry(
  val id: Long,
  val timestampMs: Long,
  val type: LogEventType,
  val packageName: String,
  val detail: String,
)

data class DetectionStats(
  val skipTapCount: Int = 0,
  val verifiedCloseCount: Int = 0,
  val fakeCloseBlockedCount: Int = 0,
  val redirectReturnedCount: Int = 0,
  val trapsLearnedCount: Int = 0,
  val trimaActionCount: Int = 0,
)

data class ServiceRuntimeState(
  val isAccessibilityConnected: Boolean = false,
  val isOverlayActive: Boolean = false,
  val isScreenCaptureActive: Boolean = false,
  val isCountdownBurstActive: Boolean = false,
  val activeTrapsCount: Int = 0,
  val currentForegroundPackage: String = "",
  val lastHostPackage: String = "",
  val lastStatusMessage: String = "待機中",
)

data class InstalledAppInfo(
  val packageName: String,
  val appName: String,
  val isSystemApp: Boolean = false,
)

data class AppSettings(
  val isDetectionEnabled: Boolean = true,
  val isFloatingControllerEnabled: Boolean = true,
  val scanIntervalMs: Long = 800L,
  val tapDelayMs: Long = 350L,
  val prioritizeSkipButtons: Boolean = true,
  val adaptiveBurstScan: Boolean = true,
  val learnTrapCoordinates: Boolean = true,
  val autoTouchToRevealClose: Boolean = false,
  val trimaAutoPlayEnabled: Boolean = true,
  val trimaAutoWatchCapsule: Boolean = true,
  val trimaAutoRetry: Boolean = true,
  val trimaAutoCardGame: Boolean = true,
  val closeButtonMode: CloseButtonMode = CloseButtonMode.STRICT_VERIFIED_CLOSE,
  val redirectGuardMode: RedirectGuardMode = RedirectGuardMode.ALWAYS_GUARD_HOST_APP,
  val visualFallbackEnabled: Boolean = false,
  val visualMatchThreshold: Float = 0.76f,
  val filterMode: FilterMode = FilterMode.TRIMA_ONLY,
  val selectedPackages: Set<String> = emptySet(),
  val customSkipKeywords: Set<String> =
    setOf("スキップ", "広告をスキップ", "動画をスキップ", "Skip", "Skip Ad", ">>"),
  val customBlockedKeywords: Set<String> = emptySet(),
  val performanceProfile: PerformanceProfile = PerformanceProfile.BALANCED,
)
