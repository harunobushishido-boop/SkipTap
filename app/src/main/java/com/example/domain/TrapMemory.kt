package com.example.domain

import kotlin.math.abs

data class LearnedTrap(
  val packageName: String,
  val centerX: Int,
  val centerY: Int,
  val label: String,
  val expiresAtMs: Long,
)

/**
 * Thread-safe short-term memory of coordinates that previously triggered an unintended ad redirect.
 * Prevents tap -> redirect -> auto-back -> tap infinite loops on disguised buttons.
 */
class TrapMemory(private val defaultTtlMs: Long = 120_000L) {

  private data class SuspiciousHit(
    val packageName: String,
    val centerX: Int,
    val centerY: Int,
    var count: Int,
    var expiresAtMs: Long,
  )

  private val lock = Any()
  private val traps = mutableListOf<LearnedTrap>()
  private val suspiciousHits = mutableListOf<SuspiciousHit>()

  fun recordTrap(
    packageName: String,
    centerX: Int,
    centerY: Int,
    label: String,
    nowMs: Long = System.currentTimeMillis(),
  ) {
    synchronized(lock) {
      pruneLocked(nowMs)
      val alreadyExists =
        traps.any {
          it.packageName == packageName &&
            abs(it.centerX - centerX) <= 48 &&
            abs(it.centerY - centerY) <= 48
        }
      if (!alreadyExists) {
        traps.add(
          LearnedTrap(
            packageName = packageName,
            centerX = centerX,
            centerY = centerY,
            label = label,
            expiresAtMs = nowMs + defaultTtlMs,
          )
        )
      }
    }
  }

  /**
   * Immediately blocks the coordinate in short-term memory to break redirect loops,
   * and returns true ONLY when the same coordinate causes repeated redirects (>= confirmThreshold),
   * preventing one-off false positives from permanently blacklisting legitimate buttons.
   */
  fun recordSuspiciousHit(
    packageName: String,
    centerX: Int,
    centerY: Int,
    label: String,
    nowMs: Long = System.currentTimeMillis(),
    confirmThreshold: Int = 2,
    confirmWindowMs: Long = 600_000L,
  ): Boolean {
    synchronized(lock) {
      pruneLocked(nowMs)
      val existingTrap =
        traps.any {
          it.packageName == packageName &&
            abs(it.centerX - centerX) <= 48 &&
            abs(it.centerY - centerY) <= 48
        }
      if (!existingTrap) {
        traps.add(
          LearnedTrap(
            packageName = packageName,
            centerX = centerX,
            centerY = centerY,
            label = label,
            expiresAtMs = nowMs + defaultTtlMs,
          )
        )
      }

      val existingHit =
        suspiciousHits.firstOrNull {
          it.packageName == packageName &&
            abs(it.centerX - centerX) <= 56 &&
            abs(it.centerY - centerY) <= 56
        }
      return if (existingHit != null) {
        existingHit.count += 1
        existingHit.expiresAtMs = nowMs + confirmWindowMs
        existingHit.count >= confirmThreshold
      } else {
        suspiciousHits.add(
          SuspiciousHit(
            packageName = packageName,
            centerX = centerX,
            centerY = centerY,
            count = 1,
            expiresAtMs = nowMs + confirmWindowMs,
          )
        )
        confirmThreshold <= 1
      }
    }
  }

  fun isTrapped(
    packageName: String,
    centerX: Int,
    centerY: Int,
    radiusPx: Int = 64,
    nowMs: Long = System.currentTimeMillis(),
  ): Boolean {
    synchronized(lock) {
      pruneLocked(nowMs)
      return traps.any { trap ->
        trap.packageName == packageName &&
          abs(trap.centerX - centerX) <= radiusPx &&
          abs(trap.centerY - centerY) <= radiusPx
      }
    }
  }

  fun activeCount(nowMs: Long = System.currentTimeMillis()): Int {
    synchronized(lock) {
      pruneLocked(nowMs)
      return traps.size
    }
  }

  fun clear() {
    synchronized(lock) {
      traps.clear()
      suspiciousHits.clear()
    }
  }

  private fun pruneLocked(nowMs: Long) {
    traps.removeAll { it.expiresAtMs <= nowMs }
    suspiciousHits.removeAll { it.expiresAtMs <= nowMs }
  }
}
