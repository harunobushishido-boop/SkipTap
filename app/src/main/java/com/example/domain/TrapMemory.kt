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

  private val lock = Any()
  private val traps = mutableListOf<LearnedTrap>()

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
    synchronized(lock) { traps.clear() }
  }

  private fun pruneLocked(nowMs: Long) {
    traps.removeAll { it.expiresAtMs <= nowMs }
  }
}
