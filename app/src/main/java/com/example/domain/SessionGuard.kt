package com.example.domain

import com.example.data.AppSettings

data class FreezeRecoveryDecision(
  val shouldRecover: Boolean,
  val reason: String = "",
  val unchangedSeconds: Int = 0,
)

class FreezeRecoveryTracker {
  private var lastSignature: String = ""
  private var unchangedSinceMs: Long = 0L
  private var lastRecoveryMs: Long = 0L

  fun reset() {
    lastSignature = ""
    unchangedSinceMs = 0L
  }

  fun buildScreenSignature(
    packageName: String,
    nodes: Map<Int, UiNodeSnapshot>,
    isLoadingScreen: Boolean,
  ): String {
    if (packageName.isBlank() || nodes.isEmpty()) return ""
    val sample =
      nodes.values
        .asSequence()
        .filter { it.isVisibleToUser }
        .take(14)
        .joinToString(";") { n ->
          val label = n.text.trim().ifEmpty { n.contentDescription.trim() }.take(18)
          "${n.className.substringAfterLast('.')}:${label}@${n.bounds.left},${n.bounds.top}"
        }
    return "$packageName|load=$isLoadingScreen|n=${nodes.size}|$sample"
  }

  fun evaluate(
    nowMs: Long,
    settings: AppSettings,
    packageName: String,
    screenSignature: String,
    isLoadingWaitScreen: Boolean,
    inAdContext: Boolean,
    anyCountdown: Boolean,
    matchedSomething: Boolean,
    lastTapOrActionMs: Long,
  ): FreezeRecoveryDecision {
    if (!settings.autoFreezeRecovery || screenSignature.isBlank()) {
      reset()
      return FreezeRecoveryDecision(false)
    }

    if (matchedSomething || anyCountdown) {
      lastSignature = screenSignature
      unchangedSinceMs = nowMs
      return FreezeRecoveryDecision(false)
    }

    if (screenSignature != lastSignature) {
      lastSignature = screenSignature
      unchangedSinceMs = nowMs
      return FreezeRecoveryDecision(false)
    }

    if (unchangedSinceMs == 0L) {
      unchangedSinceMs = nowMs
      return FreezeRecoveryDecision(false)
    }

    if (nowMs - lastRecoveryMs < 15_000L) {
      return FreezeRecoveryDecision(false)
    }

    val unchangedMs = nowMs - unchangedSinceMs
    val recentTapCooldown = (nowMs - lastTapOrActionMs) < 12_000L
    if (recentTapCooldown) {
      return FreezeRecoveryDecision(false)
    }

    val timeoutMs = settings.freezeTimeoutSec.coerceIn(15, 60) * 1000L
    val adStuckTimeoutMs = (settings.freezeTimeoutSec.coerceIn(15, 60) + 10) * 1000L

    if (isLoadingWaitScreen && unchangedMs >= timeoutMs) {
      val secs = (unchangedMs / 1000L).toInt()
      lastRecoveryMs = nowMs
      unchangedSinceMs = nowMs
      return FreezeRecoveryDecision(
        shouldRecover = true,
        reason = "「広告を読み込み中」画面が${secs}秒以上停止したため自動で戻るを実行しました",
        unchangedSeconds = secs,
      )
    }

    if (inAdContext && unchangedMs >= adStuckTimeoutMs) {
      val secs = (unchangedMs / 1000L).toInt()
      lastRecoveryMs = nowMs
      unchangedSinceMs = nowMs
      return FreezeRecoveryDecision(
        shouldRecover = true,
        reason = "広告画面が${secs}秒以上無反応で停止したため自動で戻るを実行しました",
        unchangedSeconds = secs,
      )
    }

    return FreezeRecoveryDecision(false)
  }
}

data class SafetyCheckResult(
  val shouldPause: Boolean,
  val reason: String = "",
)

object SessionSafetyEvaluator {
  fun evaluate(
    settings: AppSettings,
    sessionStartedAtMs: Long,
    nowMs: Long,
    sessionActionCount: Int,
    batteryPercent: Int,
    isCharging: Boolean,
  ): SafetyCheckResult {
    if (!settings.isDetectionEnabled) {
      return SafetyCheckResult(false)
    }

    if (
      settings.stopBelowBatteryPercent > 0 &&
        !isCharging &&
        batteryPercent in 1..settings.stopBelowBatteryPercent
    ) {
      return SafetyCheckResult(
        shouldPause = true,
        reason = "バッテリー残量が${batteryPercent}%（設定値${settings.stopBelowBatteryPercent}%以下）になったため自動停止しました",
      )
    }

    if (settings.maxSessionMinutes > 0 && sessionStartedAtMs > 0L) {
      val elapsedMinutes = ((nowMs - sessionStartedAtMs).coerceAtLeast(0L) / 60_000L).toInt()
      if (elapsedMinutes >= settings.maxSessionMinutes) {
        return SafetyCheckResult(
          shouldPause = true,
          reason = "連続稼働タイマー上限（${settings.maxSessionMinutes}分）に達したため自動停止しました",
        )
      }
    }

    if (settings.maxConsecutiveActions > 0 && sessionActionCount >= settings.maxConsecutiveActions) {
      return SafetyCheckResult(
        shouldPause = true,
        reason = "連続自動操作の上限（${settings.maxConsecutiveActions}回）に達したため自動停止しました",
      )
    }

    return SafetyCheckResult(false)
  }
}
