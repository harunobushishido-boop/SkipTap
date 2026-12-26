package com.example.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ActivityLogEntry
import com.example.data.AppSettings
import com.example.data.BlockMatchField
import com.example.data.BlockPatternCategory
import com.example.data.CloseButtonMode
import com.example.data.DetectionStats
import com.example.data.FilterMode
import com.example.data.InstalledAppInfo
import com.example.data.RedirectGuardMode
import com.example.data.ServiceRuntimeState
import com.example.BuildConfig
import com.example.data.SettingsRepository
import com.example.domain.GitHubReleaseInfo
import com.example.domain.GitHubUpdater
import com.example.service.OverlayControllerService
import com.example.service.PermissionHelper
import com.example.service.ScreenCaptureService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class PermissionStatus(
  val accessibilityEnabled: Boolean = false,
  val overlayEnabled: Boolean = false,
  val notificationGranted: Boolean = true,
  val screenCaptureActive: Boolean = false,
  val batteryOptimizationIgnored: Boolean = false,
)

data class GitHubUpdateUiState(
  val isCheckingRelease: Boolean = false,
  val isSyncingRules: Boolean = false,
  val latestRelease: GitHubReleaseInfo? = null,
  val statusMessage: String? = null,
  val lastCheckedAtMs: Long = 0L,
) {
  val updateAvailable: Boolean get() = latestRelease?.isNewerThanCurrent == true
}

data class MainUiState(
  val settings: AppSettings = AppSettings(),
  val stats: DetectionStats = DetectionStats(),
  val runtime: ServiceRuntimeState = ServiceRuntimeState(),
  val logs: List<ActivityLogEntry> = emptyList(),
  val permissions: PermissionStatus = PermissionStatus(),
  val installedApps: List<InstalledAppInfo> = emptyList(),
  val appsLoading: Boolean = false,
  val backupStatusMessage: String? = null,
  val githubUpdate: GitHubUpdateUiState = GitHubUpdateUiState(),
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

  private val repository = SettingsRepository.getInstance(application)
  private val _permissions = MutableStateFlow(PermissionStatus())
  private val _installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
  private val _appsLoading = MutableStateFlow(false)
  private val _backupStatusMessage = MutableStateFlow<String?>(null)
  private val _githubUpdate = MutableStateFlow(GitHubUpdateUiState())

  val uiState: StateFlow<MainUiState> =
    combine(
      repository.settings,
      repository.stats,
      repository.runtimeState,
      repository.logs,
      _permissions,
      _installedApps,
      _appsLoading,
      _backupStatusMessage,
      _githubUpdate,
    ) { values ->
      @Suppress("UNCHECKED_CAST")
      MainUiState(
        settings = values[0] as AppSettings,
        stats = values[1] as DetectionStats,
        runtime = values[2] as ServiceRuntimeState,
        logs = values[3] as List<ActivityLogEntry>,
        permissions = values[4] as PermissionStatus,
        installedApps = values[5] as List<InstalledAppInfo>,
        appsLoading = values[6] as Boolean,
        backupStatusMessage = values[7] as String?,
        githubUpdate = values[8] as GitHubUpdateUiState,
      )
    }.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5_000),
      initialValue = MainUiState(),
    )

  init {
    refreshPermissions()
    loadInstalledApps()
    checkForGitHubUpdate(silent = true)
  }

  fun refreshPermissions() {
    val ctx = getApplication<Application>()
    val overlayAllowed = PermissionHelper.canDrawOverlays(ctx)
    val accessibilityOn = PermissionHelper.isAccessibilityServiceEnabled(ctx)
    val notifOn = PermissionHelper.hasNotificationPermission(ctx)
    val captureOn = ScreenCaptureService.isCapturing()
    val batteryIgnored = PermissionHelper.isIgnoringBatteryOptimizations(ctx)

    _permissions.value =
      PermissionStatus(
        accessibilityEnabled = accessibilityOn,
        overlayEnabled = overlayAllowed,
        notificationGranted = notifOn,
        screenCaptureActive = captureOn,
        batteryOptimizationIgnored = batteryIgnored,
      )

    if (overlayAllowed && repository.settings.value.isFloatingControllerEnabled) {
      OverlayControllerService.start(ctx)
    }
  }

  fun loadInstalledApps() {
    if (_appsLoading.value) return
    _appsLoading.value = true
    viewModelScope.launch(Dispatchers.IO) {
      val ctx = getApplication<Application>()
      val pm = ctx.packageManager
      val mainIntent =
        Intent(Intent.ACTION_MAIN, null).apply { addCategory(Intent.CATEGORY_LAUNCHER) }
      val resolveInfos = pm.queryIntentActivities(mainIntent, PackageManager.MATCH_ALL)
      val ownPkg = ctx.packageName
      val apps =
        resolveInfos
          .mapNotNull { info ->
            val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
            if (pkg == ownPkg) return@mapNotNull null
            val label = info.loadLabel(pm)?.toString()?.trim().orEmpty().ifEmpty { pkg }
            val isSys =
              ((info.activityInfo.applicationInfo?.flags ?: 0) and ApplicationInfo.FLAG_SYSTEM) != 0
            InstalledAppInfo(packageName = pkg, appName = label, isSystemApp = isSys)
          }
          .distinctBy { it.packageName }
          .sortedWith(compareBy<InstalledAppInfo> { it.isSystemApp }.thenBy { it.appName.lowercase() })

      _installedApps.value = apps
      _appsLoading.value = false
    }
  }

  fun setDetectionEnabled(enabled: Boolean) {
    repository.setDetectionEnabled(enabled)
  }

  fun setFloatingControllerEnabled(context: Context, enabled: Boolean) {
    repository.setFloatingControllerEnabled(enabled)
    if (enabled && PermissionHelper.canDrawOverlays(context)) {
      OverlayControllerService.start(context)
    } else if (!enabled) {
      OverlayControllerService.stop(context)
    }
  }

  fun setScanIntervalMs(ms: Long) = repository.setScanIntervalMs(ms)

  fun setTapDelayMs(ms: Long) = repository.setTapDelayMs(ms)

  fun setPrioritizeSkipButtons(prioritize: Boolean) = repository.setPrioritizeSkipButtons(prioritize)

  fun setAdaptiveBurstScan(enabled: Boolean) = repository.setAdaptiveBurstScan(enabled)

  fun setLearnTrapCoordinates(enabled: Boolean) = repository.setLearnTrapCoordinates(enabled)

  fun setAutoTouchToRevealClose(enabled: Boolean) = repository.setAutoTouchToRevealClose(enabled)

  fun setAutoMuteDuringAds(enabled: Boolean) = repository.setAutoMuteDuringAds(enabled)

  fun setAutoFreezeRecovery(enabled: Boolean) = repository.setAutoFreezeRecovery(enabled)

  fun setFreezeTimeoutSec(seconds: Int) = repository.setFreezeTimeoutSec(seconds)

  fun setMaxSessionMinutes(minutes: Int) = repository.setMaxSessionMinutes(minutes)

  fun setMaxConsecutiveActions(actions: Int) = repository.setMaxConsecutiveActions(actions)

  fun setStopBelowBatteryPercent(percent: Int) = repository.setStopBelowBatteryPercent(percent)

  fun setTrimaAutoPlayEnabled(enabled: Boolean) = repository.setTrimaAutoPlayEnabled(enabled)

  fun setTrimaAutoWatchCapsule(enabled: Boolean) = repository.setTrimaAutoWatchCapsule(enabled)

  fun setTrimaAutoRetry(enabled: Boolean) = repository.setTrimaAutoRetry(enabled)

  fun setTrimaAutoCardGame(enabled: Boolean) = repository.setTrimaAutoCardGame(enabled)

  fun setTrimaAutoCollectMileage(enabled: Boolean) = repository.setTrimaAutoCollectMileage(enabled)

  fun clearBackupStatusMessage() {
    _backupStatusMessage.value = null
  }

  fun exportBackupToUri(uri: Uri) {
    viewModelScope.launch(Dispatchers.IO) {
      val json = repository.exportSettingsJson()
      val result =
        runCatching {
          val ctx = getApplication<Application>()
          val stream =
            ctx.contentResolver.openOutputStream(uri)
              ?: error("保存先ファイルを開けませんでした")
          stream.bufferedWriter(Charsets.UTF_8).use { writer ->
            writer.write(json)
          }
        }
      _backupStatusMessage.value =
        result.fold(
          onSuccess = {
            val s = uiState.value.settings
            "バックアップを保存しました（ルール${s.customBlockRules.size}件・座標${s.learnedTrapZones.size}件）"
          },
          onFailure = { err ->
            "バックアップ保存に失敗しました: ${err.message ?: "不明なエラー"}"
          },
        )
    }
  }

  fun importBackupFromUri(uri: Uri) {
    viewModelScope.launch(Dispatchers.IO) {
      val rawResult =
        runCatching {
          val ctx = getApplication<Application>()
          val stream =
            ctx.contentResolver.openInputStream(uri)
              ?: error("バックアップファイルを開けませんでした")
          stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        }
      val rawJson =
        rawResult.getOrElse { err ->
          _backupStatusMessage.value = "読み込み失敗: ${err.message ?: "ファイルを開けません"}"
          return@launch
        }
      val importResult = repository.importSettingsJson(rawJson)
      _backupStatusMessage.value =
        importResult.fold(
          onSuccess = { summary ->
            "復元完了: ルール${summary.rulesCount}件 / 座標${summary.trapZonesCount}件を読み込みました"
          },
          onFailure = { err ->
            "復元失敗: ${err.message ?: "JSON形式が正しくありません"}"
          },
        )
    }
  }

  fun checkForGitHubUpdate(silent: Boolean = false) {
    if (_githubUpdate.value.isCheckingRelease) return
    _githubUpdate.value =
      _githubUpdate.value.copy(
        isCheckingRelease = true,
        statusMessage = if (silent) _githubUpdate.value.statusMessage else "GitHub Releases を確認中...",
      )
    viewModelScope.launch(Dispatchers.IO) {
      val result = GitHubUpdater.fetchLatestRelease(BuildConfig.VERSION_NAME)
      val now = System.currentTimeMillis()
      result.fold(
        onSuccess = { info ->
          val msg =
            if (info.isNewerThanCurrent) {
              "新しいバージョン ${info.tagName} が公開されています"
            } else {
              "最新バージョンです（現在 v${BuildConfig.VERSION_NAME} / 最新 ${info.tagName}）"
            }
          _githubUpdate.value =
            _githubUpdate.value.copy(
              isCheckingRelease = false,
              latestRelease = info,
              statusMessage = msg,
              lastCheckedAtMs = now,
            )
          if (silent && info.isNewerThanCurrent) {
            _backupStatusMessage.value = msg
          }
        },
        onFailure = { err ->
          _githubUpdate.value =
            _githubUpdate.value.copy(
              isCheckingRelease = false,
              statusMessage = if (silent) null else (err.message ?: "更新確認に失敗しました"),
              lastCheckedAtMs = now,
            )
        },
      )
    }
  }

  fun syncGitHubRules() {
    if (_githubUpdate.value.isSyncingRules) return
    _githubUpdate.value =
      _githubUpdate.value.copy(
        isSyncingRules = true,
        statusMessage = "GitHub から rules.json を取得中...",
      )
    viewModelScope.launch(Dispatchers.IO) {
      val fetched = GitHubUpdater.fetchRemoteRules(BuildConfig.VERSION_NAME)
      val payload =
        fetched.getOrElse { err ->
          val msg = err.message ?: "ルールの取得に失敗しました"
          _githubUpdate.value = _githubUpdate.value.copy(isSyncingRules = false, statusMessage = msg)
          _backupStatusMessage.value = msg
          return@launch
        }
      val summary = repository.mergeRemoteRules(payload)
      val msg =
        if (summary.addedSkipKeywords == 0 && summary.addedBlockedKeywords == 0 && summary.addedRules == 0) {
          "ルールは既に最新です（新規追加なし）"
        } else {
          "ルール同期完了: スキップ+${summary.addedSkipKeywords} / 除外+${summary.addedBlockedKeywords} / ルール+${summary.addedRules}"
        }
      _githubUpdate.value = _githubUpdate.value.copy(isSyncingRules = false, statusMessage = msg)
      _backupStatusMessage.value = msg
    }
  }

  fun applyPerformanceProfile(profile: com.example.data.PerformanceProfile) =
    repository.applyPerformanceProfile(profile)

  fun setCloseButtonMode(mode: CloseButtonMode) = repository.setCloseButtonMode(mode)

  fun setRedirectGuardMode(mode: RedirectGuardMode) = repository.setRedirectGuardMode(mode)

  fun setVisualFallbackEnabled(context: Context, enabled: Boolean) {
    repository.setVisualFallbackEnabled(enabled)
    if (!enabled) {
      ScreenCaptureService.stop(context)
      refreshPermissions()
    }
  }

  fun setVisualMatchThreshold(threshold: Float) = repository.setVisualMatchThreshold(threshold)

  fun setFilterMode(mode: FilterMode) = repository.setFilterMode(mode)

  fun togglePackageSelection(packageName: String) = repository.togglePackageSelection(packageName)

  fun addCustomSkipKeyword(keyword: String) = repository.addCustomSkipKeyword(keyword)

  fun removeCustomSkipKeyword(keyword: String) = repository.removeCustomSkipKeyword(keyword)

  fun addCustomBlockedKeyword(keyword: String) = repository.addCustomBlockedKeyword(keyword)

  fun removeCustomBlockedKeyword(keyword: String) = repository.removeCustomBlockedKeyword(keyword)

  fun addCustomBlockRule(
    pattern: String,
    category: BlockPatternCategory,
    matchField: BlockMatchField,
    isLearnedFromTrap: Boolean = false,
  ) = repository.addCustomBlockRule(pattern, category, matchField, isLearnedFromTrap)

  fun toggleCustomBlockRule(ruleId: String) = repository.toggleCustomBlockRule(ruleId)

  fun removeCustomBlockRule(ruleId: String) = repository.removeCustomBlockRule(ruleId)

  fun recordLearnedTrapZone(
    packageName: String,
    normX: Float,
    normY: Float,
    label: String,
  ) = repository.recordLearnedTrapZone(packageName, normX, normY, label)

  fun toggleLearnedTrapZone(zoneId: String) = repository.toggleLearnedTrapZone(zoneId)

  fun removeLearnedTrapZone(zoneId: String) = repository.removeLearnedTrapZone(zoneId)

  fun clearLearnedTrapZones() = repository.clearLearnedTrapZones()

  fun clearLogs() = repository.clearLogs()

  fun resetStats() = repository.resetStats()

  fun startScreenCapture(context: Context, resultCode: Int, data: Intent) {
    ScreenCaptureService.start(context, resultCode, data)
    repository.setVisualFallbackEnabled(true)
    refreshPermissions()
  }

  fun stopScreenCapture(context: Context) {
    ScreenCaptureService.stop(context)
    repository.setVisualFallbackEnabled(false)
    refreshPermissions()
  }
}
