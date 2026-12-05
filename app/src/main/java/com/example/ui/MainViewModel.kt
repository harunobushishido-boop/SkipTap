package com.example.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ActivityLogEntry
import com.example.data.AppSettings
import com.example.data.CloseButtonMode
import com.example.data.DetectionStats
import com.example.data.FilterMode
import com.example.data.InstalledAppInfo
import com.example.data.RedirectGuardMode
import com.example.data.ServiceRuntimeState
import com.example.data.SettingsRepository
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
)

data class MainUiState(
  val settings: AppSettings = AppSettings(),
  val stats: DetectionStats = DetectionStats(),
  val runtime: ServiceRuntimeState = ServiceRuntimeState(),
  val logs: List<ActivityLogEntry> = emptyList(),
  val permissions: PermissionStatus = PermissionStatus(),
  val installedApps: List<InstalledAppInfo> = emptyList(),
  val appsLoading: Boolean = false,
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

  private val repository = SettingsRepository.getInstance(application)
  private val _permissions = MutableStateFlow(PermissionStatus())
  private val _installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
  private val _appsLoading = MutableStateFlow(false)

  val uiState: StateFlow<MainUiState> =
    combine(
      repository.settings,
      repository.stats,
      repository.runtimeState,
      repository.logs,
      _permissions,
      _installedApps,
      _appsLoading,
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
      )
    }.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5_000),
      initialValue = MainUiState(),
    )

  init {
    refreshPermissions()
    loadInstalledApps()
  }

  fun refreshPermissions() {
    val ctx = getApplication<Application>()
    val overlayAllowed = PermissionHelper.canDrawOverlays(ctx)
    val accessibilityOn = PermissionHelper.isAccessibilityServiceEnabled(ctx)
    val notifOn = PermissionHelper.hasNotificationPermission(ctx)
    val captureOn = ScreenCaptureService.isCapturing()

    _permissions.value =
      PermissionStatus(
        accessibilityEnabled = accessibilityOn,
        overlayEnabled = overlayAllowed,
        notificationGranted = notifOn,
        screenCaptureActive = captureOn,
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

  fun setTrimaAutoPlayEnabled(enabled: Boolean) = repository.setTrimaAutoPlayEnabled(enabled)

  fun setTrimaAutoWatchCapsule(enabled: Boolean) = repository.setTrimaAutoWatchCapsule(enabled)

  fun setTrimaAutoRetry(enabled: Boolean) = repository.setTrimaAutoRetry(enabled)

  fun setTrimaAutoCardGame(enabled: Boolean) = repository.setTrimaAutoCardGame(enabled)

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
