package com.example.domain

import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.random.Random

data class HumanTapPoint(
  val x: Float,
  val y: Float,
)

data class HumanTapStroke(
  val startX: Float,
  val startY: Float,
  val endX: Float,
  val endY: Float,
  val durationMs: Long,
)

object HumanTapPlanner {

  /**
   * Computes a human-like tap coordinate inside [bounds] with triangular jitter around the center,
   * keeping small icons tight while varying wide buttons/cards and avoiding identical repeat pixels.
   */
  fun computeTapPoint(
    bounds: NodeRect,
    screenWidth: Int,
    screenHeight: Int,
    kind: CandidateKind,
    lastTapX: Int = -1,
    lastTapY: Int = -1,
    randomUnit: () -> Float = { Random.nextFloat() },
  ): HumanTapPoint {
    if (bounds.width <= 0 || bounds.height <= 0 || screenWidth <= 0 || screenHeight <= 0) {
      return HumanTapPoint(bounds.centerX.toFloat(), bounds.centerY.toFloat())
    }

    val isSmallIcon = bounds.width <= 120 || bounds.height <= 90
    val maxRx =
      when {
        isSmallIcon -> (bounds.width * 0.16f).coerceAtMost(12f)
        kind == CandidateKind.TRIMA_ACTION -> (bounds.width * 0.28f).coerceAtMost(220f)
        else -> (bounds.width * 0.20f).coerceAtMost(90f)
      }
    val maxRy =
      when {
        isSmallIcon -> (bounds.height * 0.16f).coerceAtMost(10f)
        kind == CandidateKind.TRIMA_ACTION -> (bounds.height * 0.24f).coerceAtMost(36f)
        else -> (bounds.height * 0.20f).coerceAtMost(24f)
      }

    val safeMinX = (bounds.left + 4).coerceAtMost(bounds.centerX)
    val safeMaxX = (bounds.right - 4).coerceAtLeast(bounds.centerX)
    val safeMinY = (bounds.top + 4).coerceAtMost(bounds.centerY)
    val safeMaxY = (bounds.bottom - 4).coerceAtLeast(bounds.centerY)

    var chosenX = bounds.centerX.toFloat()
    var chosenY = bounds.centerY.toFloat()

    // Try up to 4 samples to avoid hitting the exact same pixel as the previous tap on wide targets
    val minSeparationPx = if (!isSmallIcon && bounds.width >= 80 && bounds.height >= 48) 7f else 0f
    for (attempt in 0 until 4) {
      val triX = (randomUnit().coerceIn(0f, 1f) + randomUnit().coerceIn(0f, 1f)) - 1f
      val triY = (randomUnit().coerceIn(0f, 1f) + randomUnit().coerceIn(0f, 1f)) - 1f
      var candidateX = (bounds.centerX + triX * maxRx).coerceIn(safeMinX.toFloat(), safeMaxX.toFloat())
      var candidateY = (bounds.centerY + triY * maxRy).coerceIn(safeMinY.toFloat(), safeMaxY.toFloat())

      if (
        attempt == 3 &&
          minSeparationPx > 0f &&
          lastTapX > 0 &&
          lastTapY > 0 &&
          abs(candidateX - lastTapX) < minSeparationPx &&
          abs(candidateY - lastTapY) < minSeparationPx
      ) {
        val nudgeDirX = if (candidateX >= bounds.centerX) -1f else 1f
        val nudgeDirY = if (candidateY >= bounds.centerY) -1f else 1f
        candidateX = (candidateX + nudgeDirX * (maxRx * 0.45f).coerceAtLeast(10f))
          .coerceIn(safeMinX.toFloat(), safeMaxX.toFloat())
        candidateY = (candidateY + nudgeDirY * (maxRy * 0.45f).coerceAtLeast(6f))
          .coerceIn(safeMinY.toFloat(), safeMaxY.toFloat())
      }

      chosenX = candidateX
      chosenY = candidateY
      if (
        minSeparationPx <= 0f ||
          lastTapX <= 0 ||
          lastTapY <= 0 ||
          abs(chosenX - lastTapX) >= minSeparationPx ||
          abs(chosenY - lastTapY) >= minSeparationPx
      ) {
        break
      }
    }

    val clampedX = chosenX.roundToInt().coerceIn(4, (screenWidth - 4).coerceAtLeast(4)).toFloat()
    val clampedY = chosenY.roundToInt().coerceIn(4, (screenHeight - 4).coerceAtLeast(4)).toFloat()
    return HumanTapPoint(clampedX, clampedY)
  }

  fun computeTapDelayMs(
    baseDelayMs: Long,
    kind: CandidateKind,
    randomUnit: () -> Float = { Random.nextFloat() },
  ): Long {
    val u = randomUnit().coerceIn(0f, 1f)
    val jitter =
      when (kind) {
        CandidateKind.TRIMA_ACTION -> (140f + u * 320f).toLong()
        CandidateKind.SKIP_BUTTON,
        CandidateKind.VERIFIED_CLOSE_BUTTON -> (45f + u * 145f).toLong()
      }
    return (baseDelayMs.coerceAtLeast(0L) + jitter).coerceAtMost(3_200L)
  }

  fun computeStroke(
    x: Float,
    y: Float,
    randomUnit: () -> Float = { Random.nextFloat() },
  ): HumanTapStroke {
    val dx = (randomUnit().coerceIn(0f, 1f) * 2f - 1f) * 2.5f
    val dy = (randomUnit().coerceIn(0f, 1f) * 2f - 1f) * 2.5f
    val duration = (58L + (randomUnit().coerceIn(0f, 1f) * 78f).toLong()).coerceIn(52L, 145L)
    return HumanTapStroke(
      startX = x,
      startY = y,
      endX = (x + dx).coerceAtLeast(2f),
      endY = (y + dy).coerceAtLeast(2f),
      durationMs = duration,
    )
  }

  fun computeScanIntervalMs(
    baseIntervalMs: Long,
    inBurst: Boolean,
    randomUnit: () -> Float = { Random.nextFloat() },
  ): Long {
    val base =
      if (inBurst) 320L.coerceAtMost(baseIntervalMs)
      else baseIntervalMs.coerceIn(250L, 3000L)
    val jitterRange = if (inBurst) 90f else 180f
    val offset = ((randomUnit().coerceIn(0f, 1f) - 0.45f) * jitterRange).toLong()
    return (base + offset).coerceIn(220L, 3300L)
  }
}
