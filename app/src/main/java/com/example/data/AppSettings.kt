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
  val isAdMutedByService: Boolean = false,
  val sessionElapsedMinutes: Int = 0,
  val sessionActionCount: Int = 0,
  val batteryPercent: Int = 100,
  val isCharging: Boolean = false,
  val autoPauseReason: String = "",
  val isPausedForLowBattery: Boolean = false,
  val lastHeartbeatMs: Long = 0L,
)

data class InstalledAppInfo(
  val packageName: String,
  val appName: String,
  val isSystemApp: Boolean = false,
)

enum class BlockPatternCategory(val displayName: String) {
  FAKE_CLOSE("偽の閉じる・×"),
  DOWNLOAD_REDIRECT("ダウンロード誘導"),
  AD_ELEMENT("誤タップ広告要素"),
}

enum class BlockMatchField(val displayName: String) {
  ANY_TEXT_OR_ID("すべて一致"),
  BUTTON_TEXT("ボタン文字"),
  RESOURCE_ID("View ID"),
  REGEX_PATTERN("正規表現"),
}

data class CustomBlockRule(
  val id: String,
  val pattern: String,
  val category: BlockPatternCategory,
  val matchField: BlockMatchField = BlockMatchField.ANY_TEXT_OR_ID,
  val enabled: Boolean = true,
  val hitCount: Int = 0,
  val createdAtMs: Long = System.currentTimeMillis(),
  val isLearnedFromTrap: Boolean = false,
)

data class LearnedTrapZone(
  val id: String,
  val packageName: String,
  val label: String,
  val normX: Float,
  val normY: Float,
  val enabled: Boolean = true,
  val hitCount: Int = 1,
  val createdAtMs: Long = System.currentTimeMillis(),
)

data class ImportBackupSummary(
  val rulesCount: Int,
  val trapZonesCount: Int,
  val skipKeywordsCount: Int,
  val blockedKeywordsCount: Int,
)

object CustomBlockRuleCodec {
  private fun escape(value: String): String {
    return buildString(value.length) {
      for (ch in value) {
        when (ch) {
          '%' -> append("%25")
          '|' -> append("%7C")
          '\n' -> append("%0A")
          '\r' -> append("%0D")
          else -> append(ch)
        }
      }
    }
  }

  private fun unescape(value: String): String {
    val sb = StringBuilder(value.length)
    var i = 0
    while (i < value.length) {
      if (value[i] == '%' && i + 2 < value.length) {
        val code = value.substring(i, i + 3)
        when (code) {
          "%25" -> {
            sb.append('%')
            i += 3
            continue
          }
          "%7C" -> {
            sb.append('|')
            i += 3
            continue
          }
          "%0A" -> {
            sb.append('\n')
            i += 3
            continue
          }
          "%0D" -> {
            sb.append('\r')
            i += 3
            continue
          }
        }
      }
      sb.append(value[i])
      i++
    }
    return sb.toString()
  }

  fun encodeRules(rules: List<CustomBlockRule>): String {
    return rules.joinToString("\n") { r ->
      listOf(
        escape(r.id),
        escape(r.pattern),
        r.category.name,
        r.matchField.name,
        r.enabled.toString(),
        r.hitCount.toString(),
        r.createdAtMs.toString(),
        r.isLearnedFromTrap.toString(),
      ).joinToString("|")
    }
  }

  fun decodeRules(raw: String?): List<CustomBlockRule> {
    if (raw.isNullOrBlank()) return emptyList()
    return raw.lineSequence().mapNotNull { line ->
      if (line.isBlank()) return@mapNotNull null
      val parts = line.split('|')
      if (parts.size < 8) return@mapNotNull null
      val category = BlockPatternCategory.entries.firstOrNull { it.name == parts[2] } ?: return@mapNotNull null
      val field = BlockMatchField.entries.firstOrNull { it.name == parts[3] } ?: BlockMatchField.ANY_TEXT_OR_ID
      val pattern = unescape(parts[1]).trim()
      if (pattern.isEmpty()) return@mapNotNull null
      CustomBlockRule(
        id = unescape(parts[0]),
        pattern = pattern,
        category = category,
        matchField = field,
        enabled = parts[4].toBooleanStrictOrNull() ?: true,
        hitCount = parts[5].toIntOrNull()?.coerceAtLeast(0) ?: 0,
        createdAtMs = parts[6].toLongOrNull() ?: 0L,
        isLearnedFromTrap = parts[7].toBooleanStrictOrNull() ?: false,
      )
    }.toList()
  }

  fun encodeTrapZones(zones: List<LearnedTrapZone>): String {
    return zones.joinToString("\n") { z ->
      listOf(
        escape(z.id),
        escape(z.packageName),
        escape(z.label),
        z.normX.toString(),
        z.normY.toString(),
        z.enabled.toString(),
        z.hitCount.toString(),
        z.createdAtMs.toString(),
      ).joinToString("|")
    }
  }

  fun decodeTrapZones(raw: String?): List<LearnedTrapZone> {
    if (raw.isNullOrBlank()) return emptyList()
    return raw.lineSequence().mapNotNull { line ->
      if (line.isBlank()) return@mapNotNull null
      val parts = line.split('|')
      if (parts.size < 8) return@mapNotNull null
      val normX = parts[3].toFloatOrNull()?.coerceIn(0f, 1f) ?: return@mapNotNull null
      val normY = parts[4].toFloatOrNull()?.coerceIn(0f, 1f) ?: return@mapNotNull null
      LearnedTrapZone(
        id = unescape(parts[0]),
        packageName = unescape(parts[1]),
        label = unescape(parts[2]),
        normX = normX,
        normY = normY,
        enabled = parts[5].toBooleanStrictOrNull() ?: true,
        hitCount = parts[6].toIntOrNull()?.coerceAtLeast(1) ?: 1,
        createdAtMs = parts[7].toLongOrNull() ?: 0L,
      )
    }.toList()
  }
}

object SettingsBackupCodec {
  private const val SCHEMA_VERSION = 1

  fun exportToJson(
    settings: AppSettings,
    exportedAtMs: Long = System.currentTimeMillis(),
  ): String {
    val root = org.json.JSONObject()
    root.put("app", "SkipTap")
    root.put("schemaVersion", SCHEMA_VERSION)
    root.put("exportedAtMs", exportedAtMs)

    val s = org.json.JSONObject()
    s.put("isDetectionEnabled", settings.isDetectionEnabled)
    s.put("isFloatingControllerEnabled", settings.isFloatingControllerEnabled)
    s.put("scanIntervalMs", settings.scanIntervalMs)
    s.put("tapDelayMs", settings.tapDelayMs)
    s.put("prioritizeSkipButtons", settings.prioritizeSkipButtons)
    s.put("adaptiveBurstScan", settings.adaptiveBurstScan)
    s.put("learnTrapCoordinates", settings.learnTrapCoordinates)
    s.put("autoTouchToRevealClose", settings.autoTouchToRevealClose)
    s.put("autoMuteDuringAds", settings.autoMuteDuringAds)
    s.put("autoFreezeRecovery", settings.autoFreezeRecovery)
    s.put("freezeTimeoutSec", settings.freezeTimeoutSec)
    s.put("maxSessionMinutes", settings.maxSessionMinutes)
    s.put("maxConsecutiveActions", settings.maxConsecutiveActions)
    s.put("stopBelowBatteryPercent", settings.stopBelowBatteryPercent)
    s.put("trimaAutoPlayEnabled", settings.trimaAutoPlayEnabled)
    s.put("trimaAutoWatchCapsule", settings.trimaAutoWatchCapsule)
    s.put("trimaAutoRetry", settings.trimaAutoRetry)
    s.put("trimaAutoCardGame", settings.trimaAutoCardGame)
    s.put("trimaAutoCollectMileage", settings.trimaAutoCollectMileage)
    s.put("closeButtonMode", settings.closeButtonMode.name)
    s.put("redirectGuardMode", settings.redirectGuardMode.name)
    s.put("visualFallbackEnabled", settings.visualFallbackEnabled)
    s.put("visualMatchThreshold", settings.visualMatchThreshold.toDouble())
    s.put("filterMode", settings.filterMode.name)
    s.put("performanceProfile", settings.performanceProfile.name)
    s.put("selectedPackages", org.json.JSONArray(settings.selectedPackages.toList()))
    s.put("customSkipKeywords", org.json.JSONArray(settings.customSkipKeywords.toList()))
    s.put("customBlockedKeywords", org.json.JSONArray(settings.customBlockedKeywords.toList()))

    val rulesArr = org.json.JSONArray()
    settings.customBlockRules.forEach { rule ->
      rulesArr.put(
        org.json.JSONObject().apply {
          put("id", rule.id)
          put("pattern", rule.pattern)
          put("category", rule.category.name)
          put("matchField", rule.matchField.name)
          put("enabled", rule.enabled)
          put("hitCount", rule.hitCount)
          put("createdAtMs", rule.createdAtMs)
          put("isLearnedFromTrap", rule.isLearnedFromTrap)
        }
      )
    }
    s.put("customBlockRules", rulesArr)

    val zonesArr = org.json.JSONArray()
    settings.learnedTrapZones.forEach { zone ->
      zonesArr.put(
        org.json.JSONObject().apply {
          put("id", zone.id)
          put("packageName", zone.packageName)
          put("label", zone.label)
          put("normX", zone.normX.toDouble())
          put("normY", zone.normY.toDouble())
          put("enabled", zone.enabled)
          put("hitCount", zone.hitCount)
          put("createdAtMs", zone.createdAtMs)
        }
      )
    }
    s.put("learnedTrapZones", zonesArr)

    root.put("settings", s)
    return root.toString(2)
  }

  fun importFromJson(rawJson: String): Result<AppSettings> {
    return runCatching {
      val trimmed = rawJson.trim()
      require(trimmed.isNotEmpty()) { "バックアップファイルが空です" }
      val root = org.json.JSONObject(trimmed)
      val appName = root.optString("app", "")
      require(appName == "SkipTap" || root.has("settings")) {
        "SkipTap のバックアップファイル形式ではありません"
      }
      val s = root.optJSONObject("settings") ?: root
      val defaults = AppSettings()

      fun readStringSet(key: String, fallback: Set<String>): Set<String> {
        val arr = s.optJSONArray(key) ?: return fallback
        val result = linkedSetOf<String>()
        for (i in 0 until arr.length()) {
          val v = arr.optString(i, "").trim()
          if (v.isNotEmpty()) result.add(v)
        }
        return result
      }

      val parsedRules = buildList {
        val arr = s.optJSONArray("customBlockRules")
        if (arr != null) {
          for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val pattern = obj.optString("pattern", "").trim()
            if (pattern.isEmpty()) continue
            val category =
              BlockPatternCategory.entries.firstOrNull {
                it.name == obj.optString("category")
              } ?: BlockPatternCategory.FAKE_CLOSE
            val matchField =
              BlockMatchField.entries.firstOrNull {
                it.name == obj.optString("matchField")
              } ?: BlockMatchField.ANY_TEXT_OR_ID
            add(
              CustomBlockRule(
                id = obj.optString("id").ifBlank { "rule_${System.nanoTime()}_$i" },
                pattern = pattern,
                category = category,
                matchField = matchField,
                enabled = obj.optBoolean("enabled", true),
                hitCount = obj.optInt("hitCount", 0).coerceAtLeast(0),
                createdAtMs = obj.optLong("createdAtMs", System.currentTimeMillis()),
                isLearnedFromTrap = obj.optBoolean("isLearnedFromTrap", false),
              )
            )
          }
        }
      }.take(100)

      val parsedZones = buildList {
        val arr = s.optJSONArray("learnedTrapZones")
        if (arr != null) {
          for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val pkg = obj.optString("packageName", "").trim()
            if (pkg.isEmpty()) continue
            val normX = obj.optDouble("normX", 0.5).toFloat().coerceIn(0.02f, 0.98f)
            val normY = obj.optDouble("normY", 0.5).toFloat().coerceIn(0.02f, 0.98f)
            add(
              LearnedTrapZone(
                id = obj.optString("id").ifBlank { "trap_${System.nanoTime()}_$i" },
                packageName = pkg,
                label = obj.optString("label", "トラップ領域").ifBlank { "トラップ領域" },
                normX = normX,
                normY = normY,
                enabled = obj.optBoolean("enabled", true),
                hitCount = obj.optInt("hitCount", 1).coerceAtLeast(1),
                createdAtMs = obj.optLong("createdAtMs", System.currentTimeMillis()),
              )
            )
          }
        }
      }.take(40)

      AppSettings(
        isDetectionEnabled = s.optBoolean("isDetectionEnabled", defaults.isDetectionEnabled),
        isFloatingControllerEnabled =
          s.optBoolean("isFloatingControllerEnabled", defaults.isFloatingControllerEnabled),
        scanIntervalMs = s.optLong("scanIntervalMs", defaults.scanIntervalMs).coerceIn(250L, 3000L),
        tapDelayMs = s.optLong("tapDelayMs", defaults.tapDelayMs).coerceIn(0L, 2500L),
        prioritizeSkipButtons =
          s.optBoolean("prioritizeSkipButtons", defaults.prioritizeSkipButtons),
        adaptiveBurstScan = s.optBoolean("adaptiveBurstScan", defaults.adaptiveBurstScan),
        learnTrapCoordinates =
          s.optBoolean("learnTrapCoordinates", defaults.learnTrapCoordinates),
        autoTouchToRevealClose =
          s.optBoolean("autoTouchToRevealClose", defaults.autoTouchToRevealClose),
        autoMuteDuringAds = s.optBoolean("autoMuteDuringAds", defaults.autoMuteDuringAds),
        autoFreezeRecovery = s.optBoolean("autoFreezeRecovery", defaults.autoFreezeRecovery),
        freezeTimeoutSec = s.optInt("freezeTimeoutSec", defaults.freezeTimeoutSec).coerceIn(15, 60),
        maxSessionMinutes = s.optInt("maxSessionMinutes", defaults.maxSessionMinutes).coerceIn(0, 240),
        maxConsecutiveActions =
          s.optInt("maxConsecutiveActions", defaults.maxConsecutiveActions).coerceIn(0, 500),
        stopBelowBatteryPercent =
          s.optInt("stopBelowBatteryPercent", defaults.stopBelowBatteryPercent).coerceIn(0, 50),
        trimaAutoPlayEnabled = s.optBoolean("trimaAutoPlayEnabled", defaults.trimaAutoPlayEnabled),
        trimaAutoWatchCapsule =
          s.optBoolean("trimaAutoWatchCapsule", defaults.trimaAutoWatchCapsule),
        trimaAutoRetry = s.optBoolean("trimaAutoRetry", defaults.trimaAutoRetry),
        trimaAutoCardGame = s.optBoolean("trimaAutoCardGame", defaults.trimaAutoCardGame),
        trimaAutoCollectMileage =
          s.optBoolean("trimaAutoCollectMileage", defaults.trimaAutoCollectMileage),
        closeButtonMode =
          CloseButtonMode.entries.firstOrNull { it.name == s.optString("closeButtonMode") }
            ?: defaults.closeButtonMode,
        redirectGuardMode =
          RedirectGuardMode.entries.firstOrNull { it.name == s.optString("redirectGuardMode") }
            ?: defaults.redirectGuardMode,
        visualFallbackEnabled =
          s.optBoolean("visualFallbackEnabled", defaults.visualFallbackEnabled),
        visualMatchThreshold =
          s.optDouble("visualMatchThreshold", defaults.visualMatchThreshold.toDouble())
            .toFloat()
            .coerceIn(0.60f, 0.95f),
        filterMode =
          FilterMode.entries.firstOrNull { it.name == s.optString("filterMode") }
            ?: defaults.filterMode,
        selectedPackages = readStringSet("selectedPackages", defaults.selectedPackages),
        customSkipKeywords = readStringSet("customSkipKeywords", defaults.customSkipKeywords),
        customBlockedKeywords = readStringSet("customBlockedKeywords", defaults.customBlockedKeywords),
        customBlockRules = parsedRules,
        learnedTrapZones = parsedZones,
        performanceProfile =
          PerformanceProfile.entries.firstOrNull { it.name == s.optString("performanceProfile") }
            ?: defaults.performanceProfile,
      )
    }
  }
}

data class AppSettings(
  val isDetectionEnabled: Boolean = true,
  val isFloatingControllerEnabled: Boolean = true,
  val scanIntervalMs: Long = 800L,
  val tapDelayMs: Long = 350L,
  val prioritizeSkipButtons: Boolean = true,
  val adaptiveBurstScan: Boolean = true,
  val learnTrapCoordinates: Boolean = true,
  val autoTouchToRevealClose: Boolean = false,
  val autoMuteDuringAds: Boolean = false,
  val autoFreezeRecovery: Boolean = true,
  val freezeTimeoutSec: Int = 25,
  val maxSessionMinutes: Int = 0,
  val maxConsecutiveActions: Int = 0,
  val stopBelowBatteryPercent: Int = 0,
  val trimaAutoPlayEnabled: Boolean = true,
  val trimaAutoWatchCapsule: Boolean = true,
  val trimaAutoRetry: Boolean = true,
  val trimaAutoCardGame: Boolean = true,
  val trimaAutoCollectMileage: Boolean = true,
  val closeButtonMode: CloseButtonMode = CloseButtonMode.STRICT_VERIFIED_CLOSE,
  val redirectGuardMode: RedirectGuardMode = RedirectGuardMode.ALWAYS_GUARD_HOST_APP,
  val visualFallbackEnabled: Boolean = false,
  val visualMatchThreshold: Float = 0.76f,
  val filterMode: FilterMode = FilterMode.TRIMA_ONLY,
  val selectedPackages: Set<String> = emptySet(),
  val customSkipKeywords: Set<String> =
    setOf("スキップ", "広告をスキップ", "動画をスキップ", "Skip", "Skip Ad", ">>"),
  val customBlockedKeywords: Set<String> = emptySet(),
  val customBlockRules: List<CustomBlockRule> = emptyList(),
  val learnedTrapZones: List<LearnedTrapZone> = emptyList(),
  val performanceProfile: PerformanceProfile = PerformanceProfile.BALANCED,
)
