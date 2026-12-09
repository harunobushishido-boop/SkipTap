package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "skiptap_prefs")

class SettingsRepository private constructor(private val context: Context) {

  private object Keys {
    val DETECTION_ENABLED = booleanPreferencesKey("detection_enabled")
    val FLOATING_CONTROLLER_ENABLED = booleanPreferencesKey("floating_controller_enabled")
    val SCAN_INTERVAL_MS = longPreferencesKey("scan_interval_ms")
    val TAP_DELAY_MS = longPreferencesKey("tap_delay_ms")
    val PRIORITIZE_SKIP = booleanPreferencesKey("prioritize_skip")
    val ADAPTIVE_BURST_SCAN = booleanPreferencesKey("adaptive_burst_scan")
    val LEARN_TRAP_COORDINATES = booleanPreferencesKey("learn_trap_coordinates")
    val AUTO_TOUCH_REVEAL = booleanPreferencesKey("auto_touch_reveal")
    val TRIMA_AUTO_PLAY = booleanPreferencesKey("trima_auto_play")
    val TRIMA_AUTO_WATCH_CAPSULE = booleanPreferencesKey("trima_auto_watch_capsule")
    val TRIMA_AUTO_RETRY = booleanPreferencesKey("trima_auto_retry")
    val TRIMA_AUTO_CARD_GAME = booleanPreferencesKey("trima_auto_card_game")
    val CLOSE_BUTTON_MODE = stringPreferencesKey("close_button_mode")
    val REDIRECT_GUARD_MODE = stringPreferencesKey("redirect_guard_mode")
    val VISUAL_FALLBACK_ENABLED = booleanPreferencesKey("visual_fallback_enabled")
    val VISUAL_MATCH_THRESHOLD = floatPreferencesKey("visual_match_threshold")
    val FILTER_MODE = stringPreferencesKey("filter_mode")
    val PERFORMANCE_PROFILE = stringPreferencesKey("performance_profile")
    val SELECTED_PACKAGES = stringSetPreferencesKey("selected_packages")
    val CUSTOM_SKIP_KEYWORDS = stringSetPreferencesKey("custom_skip_keywords")
    val CUSTOM_BLOCKED_KEYWORDS = stringSetPreferencesKey("custom_blocked_keywords")
    val STAT_SKIP_COUNT = intPreferencesKey("stat_skip_count")
    val STAT_CLOSE_COUNT = intPreferencesKey("stat_close_count")
    val STAT_FAKE_BLOCKED_COUNT = intPreferencesKey("stat_fake_blocked_count")
    val STAT_REDIRECT_RETURNED_COUNT = intPreferencesKey("stat_redirect_returned_count")
    val STAT_TRAPS_LEARNED_COUNT = intPreferencesKey("stat_traps_learned_count")
    val STAT_TRIMA_ACTION_COUNT = intPreferencesKey("stat_trima_action_count")
    val MIGRATION_TRIMA_ONLY_V1 = booleanPreferencesKey("migration_trima_only_v1")
  }

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  private val _settings = MutableStateFlow(AppSettings())
  val settings: StateFlow<AppSettings> = _settings.asStateFlow()

  private val _stats = MutableStateFlow(DetectionStats())
  val stats: StateFlow<DetectionStats> = _stats.asStateFlow()

  private val _logs = MutableStateFlow<List<ActivityLogEntry>>(emptyList())
  val logs: StateFlow<List<ActivityLogEntry>> = _logs.asStateFlow()

  private val _runtimeState = MutableStateFlow(ServiceRuntimeState())
  val runtimeState: StateFlow<ServiceRuntimeState> = _runtimeState.asStateFlow()

  private val _manualBackRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 2)
  val manualBackRequests: SharedFlow<Unit> = _manualBackRequests.asSharedFlow()

  fun requestManualBack() {
    _manualBackRequests.tryEmit(Unit)
  }

  init {
    scope.launch {
      context.dataStore.edit { prefs ->
        if (prefs[Keys.MIGRATION_TRIMA_ONLY_V1] != true) {
          prefs[Keys.FILTER_MODE] = FilterMode.TRIMA_ONLY.name
          prefs[Keys.AUTO_TOUCH_REVEAL] = false
          prefs[Keys.MIGRATION_TRIMA_ONLY_V1] = true
        }
      }
    }

    scope.launch {
      context.dataStore.data
        .map { prefs ->
          val closeMode =
            prefs[Keys.CLOSE_BUTTON_MODE]?.let { name ->
              CloseButtonMode.entries.firstOrNull { it.name == name }
            } ?: CloseButtonMode.STRICT_VERIFIED_CLOSE
          val redirectMode =
            prefs[Keys.REDIRECT_GUARD_MODE]?.let { name ->
              RedirectGuardMode.entries.firstOrNull { it.name == name }
            } ?: RedirectGuardMode.ALWAYS_GUARD_HOST_APP
          val filterMode =
            prefs[Keys.FILTER_MODE]?.let { name ->
              FilterMode.entries.firstOrNull { it.name == name }
            } ?: FilterMode.TRIMA_ONLY
          val profile =
            prefs[Keys.PERFORMANCE_PROFILE]?.let { name ->
              PerformanceProfile.entries.firstOrNull { it.name == name }
            } ?: PerformanceProfile.BALANCED

          AppSettings(
            isDetectionEnabled = prefs[Keys.DETECTION_ENABLED] ?: true,
            isFloatingControllerEnabled = prefs[Keys.FLOATING_CONTROLLER_ENABLED] ?: true,
            scanIntervalMs = (prefs[Keys.SCAN_INTERVAL_MS] ?: 800L).coerceIn(250L, 3000L),
            tapDelayMs = (prefs[Keys.TAP_DELAY_MS] ?: 350L).coerceIn(0L, 2500L),
            prioritizeSkipButtons = prefs[Keys.PRIORITIZE_SKIP] ?: true,
            adaptiveBurstScan = prefs[Keys.ADAPTIVE_BURST_SCAN] ?: true,
            learnTrapCoordinates = prefs[Keys.LEARN_TRAP_COORDINATES] ?: true,
            autoTouchToRevealClose = prefs[Keys.AUTO_TOUCH_REVEAL] ?: false,
            trimaAutoPlayEnabled = prefs[Keys.TRIMA_AUTO_PLAY] ?: true,
            trimaAutoWatchCapsule = prefs[Keys.TRIMA_AUTO_WATCH_CAPSULE] ?: true,
            trimaAutoRetry = prefs[Keys.TRIMA_AUTO_RETRY] ?: true,
            trimaAutoCardGame = prefs[Keys.TRIMA_AUTO_CARD_GAME] ?: true,
            closeButtonMode = closeMode,
            redirectGuardMode = redirectMode,
            visualFallbackEnabled = prefs[Keys.VISUAL_FALLBACK_ENABLED] ?: false,
            visualMatchThreshold = (prefs[Keys.VISUAL_MATCH_THRESHOLD] ?: 0.76f).coerceIn(0.60f, 0.95f),
            filterMode = filterMode,
            selectedPackages = prefs[Keys.SELECTED_PACKAGES] ?: emptySet(),
            customSkipKeywords =
              prefs[Keys.CUSTOM_SKIP_KEYWORDS]
                ?: setOf("スキップ", "広告をスキップ", "動画をスキップ", "Skip", "Skip Ad", ">>"),
            customBlockedKeywords = prefs[Keys.CUSTOM_BLOCKED_KEYWORDS] ?: emptySet(),
            performanceProfile = profile,
          )
        }
        .collectLatest { loaded -> _settings.value = loaded }
    }

    scope.launch {
      context.dataStore.data
        .map { prefs ->
          DetectionStats(
            skipTapCount = prefs[Keys.STAT_SKIP_COUNT] ?: 0,
            verifiedCloseCount = prefs[Keys.STAT_CLOSE_COUNT] ?: 0,
            fakeCloseBlockedCount = prefs[Keys.STAT_FAKE_BLOCKED_COUNT] ?: 0,
            redirectReturnedCount = prefs[Keys.STAT_REDIRECT_RETURNED_COUNT] ?: 0,
            trapsLearnedCount = prefs[Keys.STAT_TRAPS_LEARNED_COUNT] ?: 0,
            trimaActionCount = prefs[Keys.STAT_TRIMA_ACTION_COUNT] ?: 0,
          )
        }
        .collectLatest { loaded -> _stats.value = loaded }
    }
  }

  fun applyPerformanceProfile(profile: PerformanceProfile) {
    scope.launch {
      context.dataStore.edit { prefs ->
        prefs[Keys.PERFORMANCE_PROFILE] = profile.name
        when (profile) {
          PerformanceProfile.BALANCED -> {
            prefs[Keys.SCAN_INTERVAL_MS] = 800L
            prefs[Keys.TAP_DELAY_MS] = 350L
            prefs[Keys.PRIORITIZE_SKIP] = true
            prefs[Keys.ADAPTIVE_BURST_SCAN] = true
            prefs[Keys.LEARN_TRAP_COORDINATES] = true
            prefs[Keys.CLOSE_BUTTON_MODE] = CloseButtonMode.STRICT_VERIFIED_CLOSE.name
            prefs[Keys.REDIRECT_GUARD_MODE] = RedirectGuardMode.ALWAYS_GUARD_HOST_APP.name
          }
          PerformanceProfile.TURBO_SKIP -> {
            prefs[Keys.SCAN_INTERVAL_MS] = 350L
            prefs[Keys.TAP_DELAY_MS] = 100L
            prefs[Keys.PRIORITIZE_SKIP] = true
            prefs[Keys.ADAPTIVE_BURST_SCAN] = true
            prefs[Keys.LEARN_TRAP_COORDINATES] = true
            prefs[Keys.CLOSE_BUTTON_MODE] = CloseButtonMode.STRICT_VERIFIED_CLOSE.name
            prefs[Keys.REDIRECT_GUARD_MODE] = RedirectGuardMode.ALWAYS_GUARD_HOST_APP.name
          }
          PerformanceProfile.MAX_SAFETY -> {
            prefs[Keys.SCAN_INTERVAL_MS] = 900L
            prefs[Keys.TAP_DELAY_MS] = 600L
            prefs[Keys.PRIORITIZE_SKIP] = true
            prefs[Keys.ADAPTIVE_BURST_SCAN] = true
            prefs[Keys.LEARN_TRAP_COORDINATES] = true
            prefs[Keys.CLOSE_BUTTON_MODE] = CloseButtonMode.SKIP_ONLY_NO_CLOSE.name
            prefs[Keys.REDIRECT_GUARD_MODE] = RedirectGuardMode.ALWAYS_GUARD_HOST_APP.name
          }
          PerformanceProfile.CUSTOM -> Unit
        }
      }
    }
  }

  fun setDetectionEnabled(enabled: Boolean) {
    scope.launch { context.dataStore.edit { it[Keys.DETECTION_ENABLED] = enabled } }
  }

  fun toggleDetectionEnabled() {
    setDetectionEnabled(!_settings.value.isDetectionEnabled)
  }

  fun setFloatingControllerEnabled(enabled: Boolean) {
    scope.launch { context.dataStore.edit { it[Keys.FLOATING_CONTROLLER_ENABLED] = enabled } }
  }

  fun setScanIntervalMs(intervalMs: Long) {
    val clamped = intervalMs.coerceIn(250L, 3000L)
    scope.launch {
      context.dataStore.edit {
        it[Keys.SCAN_INTERVAL_MS] = clamped
        it[Keys.PERFORMANCE_PROFILE] = PerformanceProfile.CUSTOM.name
      }
    }
  }

  fun setTapDelayMs(delayMs: Long) {
    val clamped = delayMs.coerceIn(0L, 2500L)
    scope.launch {
      context.dataStore.edit {
        it[Keys.TAP_DELAY_MS] = clamped
        it[Keys.PERFORMANCE_PROFILE] = PerformanceProfile.CUSTOM.name
      }
    }
  }

  fun setPrioritizeSkipButtons(prioritize: Boolean) {
    scope.launch {
      context.dataStore.edit {
        it[Keys.PRIORITIZE_SKIP] = prioritize
        it[Keys.PERFORMANCE_PROFILE] = PerformanceProfile.CUSTOM.name
      }
    }
  }

  fun setAdaptiveBurstScan(enabled: Boolean) {
    scope.launch {
      context.dataStore.edit {
        it[Keys.ADAPTIVE_BURST_SCAN] = enabled
        it[Keys.PERFORMANCE_PROFILE] = PerformanceProfile.CUSTOM.name
      }
    }
  }

  fun setLearnTrapCoordinates(enabled: Boolean) {
    scope.launch {
      context.dataStore.edit {
        it[Keys.LEARN_TRAP_COORDINATES] = enabled
        it[Keys.PERFORMANCE_PROFILE] = PerformanceProfile.CUSTOM.name
      }
    }
  }

  fun setAutoTouchToRevealClose(enabled: Boolean) {
    scope.launch {
      context.dataStore.edit {
        it[Keys.AUTO_TOUCH_REVEAL] = enabled
      }
    }
  }

  fun setTrimaAutoPlayEnabled(enabled: Boolean) {
    scope.launch { context.dataStore.edit { it[Keys.TRIMA_AUTO_PLAY] = enabled } }
  }

  fun setTrimaAutoWatchCapsule(enabled: Boolean) {
    scope.launch { context.dataStore.edit { it[Keys.TRIMA_AUTO_WATCH_CAPSULE] = enabled } }
  }

  fun setTrimaAutoRetry(enabled: Boolean) {
    scope.launch { context.dataStore.edit { it[Keys.TRIMA_AUTO_RETRY] = enabled } }
  }

  fun setTrimaAutoCardGame(enabled: Boolean) {
    scope.launch { context.dataStore.edit { it[Keys.TRIMA_AUTO_CARD_GAME] = enabled } }
  }

  fun setCloseButtonMode(mode: CloseButtonMode) {
    scope.launch {
      context.dataStore.edit {
        it[Keys.CLOSE_BUTTON_MODE] = mode.name
        it[Keys.PERFORMANCE_PROFILE] = PerformanceProfile.CUSTOM.name
      }
    }
  }

  fun setRedirectGuardMode(mode: RedirectGuardMode) {
    scope.launch {
      context.dataStore.edit {
        it[Keys.REDIRECT_GUARD_MODE] = mode.name
        it[Keys.PERFORMANCE_PROFILE] = PerformanceProfile.CUSTOM.name
      }
    }
  }

  fun setVisualFallbackEnabled(enabled: Boolean) {
    scope.launch { context.dataStore.edit { it[Keys.VISUAL_FALLBACK_ENABLED] = enabled } }
  }

  fun setVisualMatchThreshold(threshold: Float) {
    val clamped = threshold.coerceIn(0.60f, 0.95f)
    scope.launch { context.dataStore.edit { it[Keys.VISUAL_MATCH_THRESHOLD] = clamped } }
  }

  fun setFilterMode(mode: FilterMode) {
    scope.launch { context.dataStore.edit { it[Keys.FILTER_MODE] = mode.name } }
  }

  fun togglePackageSelection(packageName: String) {
    scope.launch {
      context.dataStore.edit { prefs ->
        val current = prefs[Keys.SELECTED_PACKAGES]?.toMutableSet() ?: mutableSetOf()
        if (!current.add(packageName)) {
          current.remove(packageName)
        }
        prefs[Keys.SELECTED_PACKAGES] = current
      }
    }
  }

  fun addCustomSkipKeyword(keyword: String) {
    val trimmed = keyword.trim()
    if (trimmed.isEmpty()) return
    scope.launch {
      context.dataStore.edit { prefs ->
        val current = prefs[Keys.CUSTOM_SKIP_KEYWORDS]?.toMutableSet() ?: mutableSetOf()
        current.add(trimmed)
        prefs[Keys.CUSTOM_SKIP_KEYWORDS] = current
      }
    }
  }

  fun removeCustomSkipKeyword(keyword: String) {
    scope.launch {
      context.dataStore.edit { prefs ->
        val current = prefs[Keys.CUSTOM_SKIP_KEYWORDS]?.toMutableSet() ?: mutableSetOf()
        current.remove(keyword)
        prefs[Keys.CUSTOM_SKIP_KEYWORDS] = current
      }
    }
  }

  fun addCustomBlockedKeyword(keyword: String) {
    val trimmed = keyword.trim()
    if (trimmed.isEmpty()) return
    scope.launch {
      context.dataStore.edit { prefs ->
        val current = prefs[Keys.CUSTOM_BLOCKED_KEYWORDS]?.toMutableSet() ?: mutableSetOf()
        current.add(trimmed)
        prefs[Keys.CUSTOM_BLOCKED_KEYWORDS] = current
      }
    }
  }

  fun removeCustomBlockedKeyword(keyword: String) {
    scope.launch {
      context.dataStore.edit { prefs ->
        val current = prefs[Keys.CUSTOM_BLOCKED_KEYWORDS]?.toMutableSet() ?: mutableSetOf()
        current.remove(keyword)
        prefs[Keys.CUSTOM_BLOCKED_KEYWORDS] = current
      }
    }
  }

  fun recordEvent(type: LogEventType, packageName: String, detail: String) {
    val entry =
      ActivityLogEntry(
        id = System.nanoTime(),
        timestampMs = System.currentTimeMillis(),
        type = type,
        packageName = packageName,
        detail = detail,
      )
    _logs.update { current -> (listOf(entry) + current).take(80) }

    scope.launch {
      context.dataStore.edit { prefs ->
        when (type) {
          LogEventType.SKIPPED_BUTTON, LogEventType.VISUAL_GESTURE_TAP -> {
            prefs[Keys.STAT_SKIP_COUNT] = (prefs[Keys.STAT_SKIP_COUNT] ?: 0) + 1
          }
          LogEventType.CLOSED_VERIFIED -> {
            prefs[Keys.STAT_CLOSE_COUNT] = (prefs[Keys.STAT_CLOSE_COUNT] ?: 0) + 1
          }
          LogEventType.BLOCKED_FAKE_CLOSE -> {
            prefs[Keys.STAT_FAKE_BLOCKED_COUNT] = (prefs[Keys.STAT_FAKE_BLOCKED_COUNT] ?: 0) + 1
          }
          LogEventType.RETURNED_FROM_REDIRECT -> {
            prefs[Keys.STAT_REDIRECT_RETURNED_COUNT] =
              (prefs[Keys.STAT_REDIRECT_RETURNED_COUNT] ?: 0) + 1
          }
          LogEventType.TRAP_LEARNED -> {
            prefs[Keys.STAT_TRAPS_LEARNED_COUNT] =
              (prefs[Keys.STAT_TRAPS_LEARNED_COUNT] ?: 0) + 1
          }
          LogEventType.TRIMA_ACTION -> {
            prefs[Keys.STAT_TRIMA_ACTION_COUNT] =
              (prefs[Keys.STAT_TRIMA_ACTION_COUNT] ?: 0) + 1
          }
          LogEventType.INFO -> Unit
        }
      }
    }
  }

  fun clearLogs() {
    _logs.value = emptyList()
  }

  fun resetStats() {
    scope.launch {
      context.dataStore.edit { prefs ->
        prefs[Keys.STAT_SKIP_COUNT] = 0
        prefs[Keys.STAT_CLOSE_COUNT] = 0
        prefs[Keys.STAT_FAKE_BLOCKED_COUNT] = 0
        prefs[Keys.STAT_REDIRECT_RETURNED_COUNT] = 0
        prefs[Keys.STAT_TRAPS_LEARNED_COUNT] = 0
        prefs[Keys.STAT_TRIMA_ACTION_COUNT] = 0
      }
    }
  }

  fun updateRuntimeState(transform: (ServiceRuntimeState) -> ServiceRuntimeState) {
    _runtimeState.update(transform)
  }

  companion object {
    @Volatile private var instance: SettingsRepository? = null

    fun getInstance(context: Context): SettingsRepository {
      return instance
        ?: synchronized(this) {
          instance ?: SettingsRepository(context.applicationContext).also { instance = it }
        }
    }
  }
}
