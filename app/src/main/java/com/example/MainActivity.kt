package com.example

import android.Manifest
import android.app.Activity
import android.content.Context
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.service.PermissionHelper
import com.example.ui.AppsAndGuideScreen
import com.example.ui.DashboardScreen
import com.example.ui.MainViewModel
import com.example.ui.RulesScreen
import com.example.ui.theme.SkipTapTheme

private enum class MainTab(
  val label: String,
  val selectedIcon: ImageVector,
  val unselectedIcon: ImageVector,
) {
  DASHBOARD("ダッシュボード", Icons.Rounded.Dashboard, Icons.Outlined.Dashboard),
  RULES("検知・保護", Icons.Rounded.Tune, Icons.Outlined.Tune),
  APPS("対象・ガイド", Icons.Rounded.Apps, Icons.Outlined.Apps),
}

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    setContent {
      SkipTapTheme {
        SkipTapApp()
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SkipTapApp(viewModel: MainViewModel = viewModel()) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()

  var currentTab by rememberSaveable { mutableStateOf(MainTab.DASHBOARD) }
  var showAccessibilityDisclosure by rememberSaveable { mutableStateOf(false) }

  // Refresh live permission state every time user returns from System Settings
  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) {
        viewModel.refreshPermissions()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  // Handle back button on secondary tabs cleanly
  BackHandler(enabled = currentTab != MainTab.DASHBOARD) {
    currentTab = MainTab.DASHBOARD
  }

  val notificationLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
      viewModel.refreshPermissions()
    }

  val mediaProjectionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
      if (result.resultCode == Activity.RESULT_OK && result.data != null) {
        viewModel.startScreenCapture(context, result.resultCode, result.data!!)
      }
    }

  val requestScreenCapture = {
    val mgr = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
    mediaProjectionLauncher.launch(mgr.createScreenCaptureIntent())
  }

  if (showAccessibilityDisclosure) {
    AlertDialog(
      onDismissRequest = { showAccessibilityDisclosure = false },
      title = { Text("ユーザー補助サービスの使用について") },
      text = {
        Text(
          "SkipTapは、画面上の「スキップ」「>>」ボタンや正規の閉じるボタンを検出し自動タップするため、および広告外サイトへの誤遷移時に前の画面へ戻すためにユーザー補助APIを使用します。\n\nパスワードや入力文字、キーボード上の「x」キーの取得・保存・外部送信は一切行いません。"
        )
      },
      confirmButton = {
        TextButton(
          onClick = {
            showAccessibilityDisclosure = false
            PermissionHelper.openAccessibilitySettings(context)
          },
          modifier = Modifier.testTag("confirm_accessibility_disclosure"),
        ) {
          Text("設定画面へ進む")
        }
      },
      dismissButton = {
        TextButton(onClick = { showAccessibilityDisclosure = false }) {
          Text("キャンセル")
        }
      },
    )
  }

  BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val useNavigationRail = maxWidth >= 600.dp

    Scaffold(
      contentWindowInsets = WindowInsets.safeDrawing,
      containerColor = MaterialTheme.colorScheme.background,
      topBar = {
        TopAppBar(
          title = {
            Text(
              text = "SkipTap",
              style = MaterialTheme.typography.titleLarge,
            )
          },
          colors =
            TopAppBarDefaults.topAppBarColors(
              containerColor = MaterialTheme.colorScheme.background,
              titleContentColor = MaterialTheme.colorScheme.onBackground,
            ),
        )
      },
      bottomBar = {
        if (!useNavigationRail) {
          NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
            MainTab.entries.forEach { tab ->
              val selected = currentTab == tab
              NavigationBarItem(
                selected = selected,
                onClick = { currentTab = tab },
                icon = {
                  Icon(
                    imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                    contentDescription = tab.label,
                  )
                },
                label = { Text(tab.label) },
                modifier = Modifier.testTag("nav_${tab.name.lowercase()}"),
              )
            }
          }
        }
      },
    ) { innerPadding ->
      Row(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
        if (useNavigationRail) {
          NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
            MainTab.entries.forEach { tab ->
              val selected = currentTab == tab
              NavigationRailItem(
                selected = selected,
                onClick = { currentTab = tab },
                icon = {
                  Icon(
                    imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                    contentDescription = tab.label,
                  )
                },
                label = { Text(tab.label) },
                modifier = Modifier.testTag("rail_${tab.name.lowercase()}"),
              )
            }
          }
        }

        when (currentTab) {
          MainTab.DASHBOARD -> {
            DashboardScreen(
              uiState = uiState,
              onToggleDetection = viewModel::setDetectionEnabled,
              onToggleFloatingController = { enabled ->
                if (enabled && !PermissionHelper.canDrawOverlays(context)) {
                  PermissionHelper.openOverlaySettings(context)
                } else {
                  viewModel.setFloatingControllerEnabled(context, enabled)
                }
              },
              onSelectProfile = viewModel::applyPerformanceProfile,
              onOpenAccessibilitySettings = {
                if (PermissionHelper.isAccessibilityServiceEnabled(context)) {
                  PermissionHelper.openAccessibilitySettings(context)
                } else {
                  showAccessibilityDisclosure = true
                }
              },
              onOpenOverlaySettings = { PermissionHelper.openOverlaySettings(context) },
              onRequestScreenCapture = requestScreenCapture,
              onStopScreenCapture = { viewModel.stopScreenCapture(context) },
              onRequestNotificationPermission = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                  notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
              },
              onClearLogs = viewModel::clearLogs,
              onResetStats = viewModel::resetStats,
              modifier = Modifier.weight(1f),
            )
          }

          MainTab.RULES -> {
            RulesScreen(
              uiState = uiState,
              onScanIntervalChange = viewModel::setScanIntervalMs,
              onTapDelayChange = viewModel::setTapDelayMs,
              onPrioritizeSkipChange = viewModel::setPrioritizeSkipButtons,
              onAdaptiveBurstChange = viewModel::setAdaptiveBurstScan,
              onLearnTrapChange = viewModel::setLearnTrapCoordinates,
              onAutoTouchRevealChange = viewModel::setAutoTouchToRevealClose,
              onTrimaAutoPlayChange = viewModel::setTrimaAutoPlayEnabled,
              onTrimaWatchCapsuleChange = viewModel::setTrimaAutoWatchCapsule,
              onTrimaRetryChange = viewModel::setTrimaAutoRetry,
              onTrimaCardGameChange = viewModel::setTrimaAutoCardGame,
              onCloseButtonModeChange = viewModel::setCloseButtonMode,
              onRedirectGuardModeChange = viewModel::setRedirectGuardMode,
              onVisualFallbackChange = { enabled ->
                if (enabled && !uiState.permissions.screenCaptureActive) {
                  requestScreenCapture()
                } else {
                  viewModel.setVisualFallbackEnabled(context, enabled)
                }
              },
              onVisualThresholdChange = viewModel::setVisualMatchThreshold,
              onAddSkipKeyword = viewModel::addCustomSkipKeyword,
              onRemoveSkipKeyword = viewModel::removeCustomSkipKeyword,
              onAddBlockedKeyword = viewModel::addCustomBlockedKeyword,
              onRemoveBlockedKeyword = viewModel::removeCustomBlockedKeyword,
              modifier = Modifier.weight(1f),
            )
          }

          MainTab.APPS -> {
            AppsAndGuideScreen(
              uiState = uiState,
              onFilterModeChange = viewModel::setFilterMode,
              onTogglePackage = viewModel::togglePackageSelection,
              modifier = Modifier.weight(1f),
            )
          }
        }
      }
    }
  }
}
