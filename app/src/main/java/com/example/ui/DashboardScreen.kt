package com.example.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.ScreenshotMonitor
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.ActivityLogEntry
import com.example.data.LogEventType
import com.example.data.PerformanceProfile
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DashboardScreen(
  uiState: MainUiState,
  onToggleDetection: (Boolean) -> Unit,
  onToggleFloatingController: (Boolean) -> Unit,
  onSelectProfile: (PerformanceProfile) -> Unit,
  onOpenAccessibilitySettings: () -> Unit,
  onOpenOverlaySettings: () -> Unit,
  onOpenBatteryOptimizationSettings: () -> Unit,
  onOpenAppDetailsSettings: () -> Unit,
  onRequestScreenCapture: () -> Unit,
  onStopScreenCapture: () -> Unit,
  onRequestNotificationPermission: () -> Unit,
  onClearLogs: () -> Unit,
  onResetStats: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val isReady = uiState.permissions.accessibilityEnabled
  val isServiceConnected = uiState.runtime.isAccessibilityConnected
  val isZombieService = isReady && !isServiceConnected
  val isActive = isReady && isServiceConnected && uiState.settings.isDetectionEnabled && !uiState.runtime.isPausedForLowBattery

  Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyColumn(
      modifier = Modifier.widthIn(max = 640.dp).fillMaxSize(),
      contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      item {
        HeroStatusCard(
          isAccessibilityReady = isReady,
          isServiceConnected = isServiceConnected,
          isDetectionEnabled = uiState.settings.isDetectionEnabled,
          isFloatingEnabled = uiState.settings.isFloatingControllerEnabled,
          statusMessage = uiState.runtime.lastStatusMessage,
          activeTrapsCount = uiState.runtime.activeTrapsCount,
          trimaActionCount = uiState.stats.trimaActionCount,
          lastHostPackage = uiState.runtime.lastHostPackage,
          isAdMutedByService = uiState.runtime.isAdMutedByService,
          sessionElapsedMinutes = uiState.runtime.sessionElapsedMinutes,
          sessionActionCount = uiState.runtime.sessionActionCount,
          autoPauseReason = uiState.runtime.autoPauseReason,
          isPausedForLowBattery = uiState.runtime.isPausedForLowBattery,
          lastHeartbeatMs = uiState.runtime.lastHeartbeatMs,
          onToggleDetection = onToggleDetection,
          onToggleFloatingController = onToggleFloatingController,
          onOpenAccessibilitySettings = onOpenAccessibilitySettings,
        )
      }

      item {
        PerformancePresetRow(
          currentProfile = uiState.settings.performanceProfile,
          onSelectProfile = onSelectProfile,
        )
      }

      item {
        TelemetryStatsRow(
          skipCount = uiState.stats.skipTapCount,
          fakeBlockedCount = uiState.stats.fakeCloseBlockedCount + uiState.stats.trapsLearnedCount,
          redirectReturnCount = uiState.stats.redirectReturnedCount,
          verifiedCloseCount = uiState.stats.verifiedCloseCount,
          onResetStats = onResetStats,
        )
      }

      item {
        PermissionsSectionCard(
          permissions = uiState.permissions,
          isZombieService = isZombieService,
          onOpenAccessibilitySettings = onOpenAccessibilitySettings,
          onOpenOverlaySettings = onOpenOverlaySettings,
          onOpenBatteryOptimizationSettings = onOpenBatteryOptimizationSettings,
          onOpenAppDetailsSettings = onOpenAppDetailsSettings,
          onRequestScreenCapture = onRequestScreenCapture,
          onStopScreenCapture = onStopScreenCapture,
          onRequestNotificationPermission = onRequestNotificationPermission,
        )
      }

      item {
        Row(
          modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column {
            Text(
              text = "ライブ検知ログ",
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
              text =
                if (isActive) "スキップ優先・偽×ブロック・誤遷移戻り保護が稼働中"
                else "サービスを有効にすると動作履歴がここに表示されます",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          if (uiState.logs.isNotEmpty()) {
            IconButton(
              onClick = onClearLogs,
              modifier = Modifier.minimumInteractiveComponentSize().testTag("clear_logs_button"),
            ) {
              Icon(
                imageVector = Icons.Outlined.DeleteOutline,
                contentDescription = "ログをクリア",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      }

      if (uiState.logs.isEmpty()) {
        item {
          Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
          ) {
            Row(
              modifier = Modifier.padding(20.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.Shield,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(32.dp),
              )
              Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                  text = "検知イベントはまだありません",
                  style = MaterialTheme.typography.titleMedium,
                  color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                  text = "ユーザー補助権限を許可すると、他アプリの広告画面でスキップ押下・偽×拒否・外部ページ戻りが自動記録されます。",
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        }
      } else {
        items(uiState.logs, key = { it.id }) { entry -> ActivityLogRow(entry = entry) }
      }

      item { Spacer(modifier = Modifier.height(12.dp)) }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HeroStatusCard(
  isAccessibilityReady: Boolean,
  isServiceConnected: Boolean,
  isDetectionEnabled: Boolean,
  isFloatingEnabled: Boolean,
  statusMessage: String,
  activeTrapsCount: Int,
  trimaActionCount: Int,
  lastHostPackage: String,
  isAdMutedByService: Boolean,
  sessionElapsedMinutes: Int,
  sessionActionCount: Int,
  autoPauseReason: String,
  isPausedForLowBattery: Boolean,
  lastHeartbeatMs: Long,
  onToggleDetection: (Boolean) -> Unit,
  onToggleFloatingController: (Boolean) -> Unit,
  onOpenAccessibilitySettings: () -> Unit,
) {
  val isZombieService = isAccessibilityReady && !isServiceConnected
  val isLive = isAccessibilityReady && isServiceConnected && isDetectionEnabled && !isPausedForLowBattery
  val glowColor by
    animateColorAsState(
      targetValue =
        when {
          !isAccessibilityReady || isZombieService -> MaterialTheme.colorScheme.error
          isLive -> MaterialTheme.colorScheme.primary
          else -> MaterialTheme.colorScheme.secondary
        },
      label = "heroGlow",
    )

  Card(
    modifier = Modifier.fillMaxWidth().testTag("hero_status_card"),
    shape = RoundedCornerShape(24.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, glowColor.copy(alpha = 0.45f)),
  ) {
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .drawBehind {
            drawCircle(
              brush =
                Brush.radialGradient(
                  colors = listOf(glowColor.copy(alpha = 0.20f), Color.Transparent),
                  center = Offset(size.width * 0.85f, size.height * 0.15f),
                  radius = size.width * 0.65f,
                )
            )
          }
          .padding(20.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp),
          modifier = Modifier.weight(1f),
        ) {
          Surface(
            shape = CircleShape,
            color = glowColor.copy(alpha = 0.16f),
            modifier = Modifier.size(48.dp),
          ) {
            Box(contentAlignment = Alignment.Center) {
              Icon(
                imageVector =
                  when {
                    !isAccessibilityReady || isZombieService -> Icons.Rounded.WarningAmber
                    isLive -> Icons.Rounded.PlayCircle
                    else -> Icons.Rounded.PauseCircle
                  },
                contentDescription = "監視ステータス",
                tint = glowColor,
                modifier = Modifier.size(28.dp),
              )
            }
          }
          Column {
            Text(
              text =
                when {
                  !isAccessibilityReady -> "権限セットアップ待ち"
                  isZombieService -> "サービス切断（要再接続）"
                  isPausedForLowBattery -> "電池残量低下で一時待機中"
                  isLive -> "自動スキップ保護 稼働中"
                  else -> "監視を一時停止中"
                },
              style = MaterialTheme.typography.titleLarge,
              color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
              text = statusMessage,
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }

        Switch(
          checked = isDetectionEnabled,
          onCheckedChange = onToggleDetection,
          modifier = Modifier.minimumInteractiveComponentSize().testTag("master_detection_switch"),
        )
      }

      Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.weight(1f),
          ) {
            Icon(
              imageVector = Icons.Rounded.Layers,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(20.dp),
            )
            Column {
              Text(
                text = "フローティングコントローラー",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
              )
              Text(
                text = "他アプリ上に常駐しワンタップでON/OFF",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
          Switch(
            checked = isFloatingEnabled,
            onCheckedChange = onToggleFloatingController,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("floating_controller_switch"),
          )
        }
      }

      if (isZombieService) {
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f)),
          modifier = Modifier.fillMaxWidth().testTag("zombie_service_banner"),
        ) {
          Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text(
              text = "サービスがシステムにより停止されています（ユーザー補助を一度OFF→ONで再接続してください）。バッテリー設定を「制限なし」にすると再発を防げます。",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onErrorContainer,
            )
            Button(
              onClick = onOpenAccessibilitySettings,
              colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
              modifier = Modifier.align(Alignment.End).minimumInteractiveComponentSize().testTag("zombie_reconnect_button"),
            ) {
              Text("ユーザー補助を開く")
            }
          }
        }
      }

      if (isPausedForLowBattery) {
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.5f)),
          modifier = Modifier.fillMaxWidth().testTag("low_battery_pause_banner"),
        ) {
          Text(
            text = autoPauseReason.ifBlank { "電池残量低下のため一時待機中です。充電または残量回復で自動的に再開します。" },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
          )
        }
      } else if (!isDetectionEnabled) {
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.5f)),
          modifier = Modifier.fillMaxWidth().testTag("auto_pause_reason_banner"),
        ) {
          Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text(
              text = autoPauseReason.ifBlank { "現在、自動スキップ・自動操作の監視が停止しています。" },
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Button(
              onClick = { onToggleDetection(true) },
              modifier = Modifier.align(Alignment.End).minimumInteractiveComponentSize().testTag("resume_monitoring_button"),
            ) {
              Text("監視を再開する")
            }
          }
        }
      }

      if (
        (isServiceConnected && lastHeartbeatMs > 0L) ||
          lastHostPackage.isNotBlank() ||
          activeTrapsCount > 0 ||
          trimaActionCount > 0 ||
          isAdMutedByService ||
          sessionActionCount > 0 ||
          sessionElapsedMinutes > 0
      ) {
        FlowRow(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          if (isServiceConnected && lastHeartbeatMs > 0L) {
            Surface(
              shape = RoundedCornerShape(10.dp),
              color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
            ) {
              Text(
                text = "サービス応答正常",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
              )
            }
          }
          if (lastHostPackage.isNotBlank()) {
            Surface(
              shape = RoundedCornerShape(10.dp),
              color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
            ) {
              Text(
                text = "保護対象: $lastHostPackage",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
              )
            }
          }
          if (isAdMutedByService) {
            Surface(
              shape = RoundedCornerShape(10.dp),
              color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
            ) {
              Text(
                text = "広告消音中",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
              )
            }
          }
          if (sessionActionCount > 0 || sessionElapsedMinutes > 0) {
            Surface(
              shape = RoundedCornerShape(10.dp),
              color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
            ) {
              Text(
                text = "今回稼働: ${sessionElapsedMinutes}分 / ${sessionActionCount}回",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
              )
            }
          }
          if (activeTrapsCount > 0) {
            Surface(
              shape = RoundedCornerShape(10.dp),
              color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f),
            ) {
              Text(
                text = "学習ブロック中: ${activeTrapsCount}箇所",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
              )
            }
          }
          if (trimaActionCount > 0) {
            Surface(
              shape = RoundedCornerShape(10.dp),
              color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f),
            ) {
              Text(
                text = "トリマ自動: ${trimaActionCount}回",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun PerformancePresetRow(
  currentProfile: PerformanceProfile,
  onSelectProfile: (PerformanceProfile) -> Unit,
) {
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(
      text = "動作プロファイル",
      style = MaterialTheme.typography.titleMedium,
      color = MaterialTheme.colorScheme.onBackground,
    )
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      val items =
        listOf(
          PerformanceProfile.BALANCED to "バランス",
          PerformanceProfile.TURBO_SKIP to "最速スキップ",
          PerformanceProfile.MAX_SAFETY to "最大防御",
        )
      items.forEach { (profile, label) ->
        val selected = currentProfile == profile
        Surface(
          onClick = { onSelectProfile(profile) },
          shape = RoundedCornerShape(14.dp),
          color =
            if (selected) MaterialTheme.colorScheme.primaryContainer
            else MaterialTheme.colorScheme.surface,
          border =
            BorderStroke(
              1.dp,
              if (selected) MaterialTheme.colorScheme.primary
              else MaterialTheme.colorScheme.outline.copy(alpha = 0.55f),
            ),
          modifier =
            Modifier.weight(1f)
              .minimumInteractiveComponentSize()
              .testTag("preset_${profile.name.lowercase()}"),
        ) {
          Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp),
          ) {
            Text(
              text = label,
              style = MaterialTheme.typography.labelMedium,
              color =
                if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                else MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun TelemetryStatsRow(
  skipCount: Int,
  fakeBlockedCount: Int,
  redirectReturnCount: Int,
  verifiedCloseCount: Int,
  onResetStats: () -> Unit,
) {
  Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = "保護サマリー",
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onBackground,
      )
      TextButton(
        onClick = onResetStats,
        modifier = Modifier.testTag("reset_stats_button"),
      ) {
        Text("カウント初期化")
      }
    }

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      StatTile(
        title = "スキップ実行",
        value = skipCount.toString(),
        accent = MaterialTheme.colorScheme.primary,
        icon = Icons.Rounded.FastForward,
        modifier = Modifier.weight(1f),
      )
      StatTile(
        title = "偽×ブロック",
        value = fakeBlockedCount.toString(),
        accent = MaterialTheme.colorScheme.error,
        icon = Icons.Rounded.Security,
        modifier = Modifier.weight(1f),
      )
    }

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      StatTile(
        title = "自動戻り",
        value = redirectReturnCount.toString(),
        accent = MaterialTheme.colorScheme.tertiary,
        icon = Icons.AutoMirrored.Rounded.Undo,
        modifier = Modifier.weight(1f),
      )
      StatTile(
        title = "正規×閉じる",
        value = verifiedCloseCount.toString(),
        accent = MaterialTheme.colorScheme.secondary,
        icon = Icons.Rounded.Close,
        modifier = Modifier.weight(1f),
      )
    }
  }
}

@Composable
private fun StatTile(
  title: String,
  value: String,
  accent: Color,
  icon: ImageVector,
  modifier: Modifier = Modifier,
) {
  Surface(
    modifier = modifier,
    shape = RoundedCornerShape(16.dp),
    color = MaterialTheme.colorScheme.surface,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
  ) {
    Row(
      modifier = Modifier.padding(14.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Surface(
        shape = RoundedCornerShape(10.dp),
        color = accent.copy(alpha = 0.14f),
        modifier = Modifier.size(38.dp),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(
            imageVector = icon,
            contentDescription = title,
            tint = accent,
            modifier = Modifier.size(20.dp),
          )
        }
      }
      Column {
        Text(
          text = value,
          style = MaterialTheme.typography.titleLarge,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
          text = title,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

@Composable
private fun PermissionsSectionCard(
  permissions: PermissionStatus,
  isZombieService: Boolean,
  onOpenAccessibilitySettings: () -> Unit,
  onOpenOverlaySettings: () -> Unit,
  onOpenBatteryOptimizationSettings: () -> Unit,
  onOpenAppDetailsSettings: () -> Unit,
  onRequestScreenCapture: () -> Unit,
  onStopScreenCapture: () -> Unit,
  onRequestNotificationPermission: () -> Unit,
) {
  Card(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(20.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
  ) {
    Column(
      modifier = Modifier.padding(18.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Text(
        text = "権限ステータスと設定ガイド",
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
      )

      PermissionItemRow(
        icon = Icons.Rounded.AccessibilityNew,
        title = "ユーザー補助サービス (必須)",
        description =
          if (isZombieService) "設定はONですが本体が切断されています。一度OFF→ONにして再接続してください。"
          else "スキップボタン検出・自動タップ・誤遷移時の自動戻り実行に必要です。",
        isGranted = permissions.accessibilityEnabled && !isZombieService,
        actionLabel =
          when {
            isZombieService -> "再接続する"
            permissions.accessibilityEnabled -> "設定を確認"
            else -> "許可する"
          },
        testTag = "permission_accessibility_button",
        onClick = onOpenAccessibilitySettings,
      )

      PermissionItemRow(
        icon = Icons.Rounded.BatteryChargingFull,
        title = "バッテリー最適化の除外 (重要・推奨)",
        description = "1日経つと動作しなくなる原因の多くは省電力による強制停止です。SkipTapを「最適化しない／制限なし」にし、「使っていないアプリの一時停止」もOFFにしてください。",
        isGranted = permissions.batteryOptimizationIgnored,
        actionLabel = if (permissions.batteryOptimizationIgnored) "設定を確認" else "制限なしにする",
        testTag = "permission_battery_optimization_button",
        onClick = onOpenBatteryOptimizationSettings,
      )

      OutlinedButton(
        onClick = onOpenAppDetailsSettings,
        modifier =
          Modifier.fillMaxWidth()
            .minimumInteractiveComponentSize()
            .testTag("permission_app_details_button"),
      ) {
        Text("アプリ情報を開く（一時停止OFF・制限なし設定）")
      }

      PermissionItemRow(
        icon = Icons.Rounded.Layers,
        title = "オーバーレイ表示権限 (推奨)",
        description = "他のアプリ利用中に「監視中 / 一時停止」のフローティングボタンを表示します。",
        isGranted = permissions.overlayEnabled,
        actionLabel = if (permissions.overlayEnabled) "許可済み" else "許可する",
        testTag = "permission_overlay_button",
        onClick = onOpenOverlaySettings,
      )

      PermissionItemRow(
        icon = Icons.Rounded.ScreenshotMonitor,
        title = "画面キャプチャ (画像認識オプション)",
        description = "ゲーム広告などテキスト情報が取れない「>> / ×」アイコンを画像認識で補完します。",
        isGranted = permissions.screenCaptureActive,
        actionLabel = if (permissions.screenCaptureActive) "停止する" else "開始する",
        testTag = "permission_capture_button",
        onClick = {
          if (permissions.screenCaptureActive) onStopScreenCapture() else onRequestScreenCapture()
        },
      )

      if (!permissions.notificationGranted) {
        PermissionItemRow(
          icon = Icons.Rounded.NotificationsActive,
          title = "通知権限 (Android 13+)",
          description = "オーバーレイと画面認識のフォアグラウンドサービス維持に必要です。",
          isGranted = false,
          actionLabel = "許可する",
          testTag = "permission_notification_button",
          onClick = onRequestNotificationPermission,
        )
      }
    }
  }
}

@Composable
private fun PermissionItemRow(
  icon: ImageVector,
  title: String,
  description: String,
  isGranted: Boolean,
  actionLabel: String,
  testTag: String,
  onClick: () -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
          modifier = Modifier.weight(1f),
        ) {
          Icon(
            imageVector = icon,
            contentDescription = title,
            tint =
              if (isGranted) MaterialTheme.colorScheme.primary
              else MaterialTheme.colorScheme.secondary,
            modifier = Modifier.size(22.dp),
          )
          Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
          )
        }

        Surface(
          shape = RoundedCornerShape(20.dp),
          color =
            if (isGranted) MaterialTheme.colorScheme.primaryContainer
            else MaterialTheme.colorScheme.secondaryContainer,
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            if (isGranted) {
              Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(14.dp),
              )
            }
            Text(
              text = if (isGranted) "有効" else "未設定",
              style = MaterialTheme.typography.labelSmall,
              color =
                if (isGranted) MaterialTheme.colorScheme.onPrimaryContainer
                else MaterialTheme.colorScheme.onSecondaryContainer,
            )
          }
        }
      }

      Text(
        text = description,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      if (isGranted) {
        OutlinedButton(
          onClick = onClick,
          modifier = Modifier.align(Alignment.End).minimumInteractiveComponentSize().testTag(testTag),
        ) {
          Text(actionLabel)
        }
      } else {
        Button(
          onClick = onClick,
          colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
          modifier = Modifier.align(Alignment.End).minimumInteractiveComponentSize().testTag(testTag),
        ) {
          Text(actionLabel)
        }
      }
    }
  }
}

@Composable
private fun ActivityLogRow(entry: ActivityLogEntry) {
  val badgeColor =
    when (entry.type) {
      LogEventType.SKIPPED_BUTTON, LogEventType.VISUAL_GESTURE_TAP -> MaterialTheme.colorScheme.primary
      LogEventType.CLOSED_VERIFIED -> MaterialTheme.colorScheme.secondary
      LogEventType.BLOCKED_FAKE_CLOSE, LogEventType.TRAP_LEARNED -> MaterialTheme.colorScheme.error
      LogEventType.RETURNED_FROM_REDIRECT, LogEventType.TRIMA_ACTION -> MaterialTheme.colorScheme.tertiary
      LogEventType.INFO -> MaterialTheme.colorScheme.onSurfaceVariant
    }

  val badgeText =
    when (entry.type) {
      LogEventType.SKIPPED_BUTTON -> "SKIP"
      LogEventType.VISUAL_GESTURE_TAP -> "VISION"
      LogEventType.CLOSED_VERIFIED -> "CLOSE"
      LogEventType.BLOCKED_FAKE_CLOSE -> "BLOCKED"
      LogEventType.TRAP_LEARNED -> "TRAP"
      LogEventType.RETURNED_FROM_REDIRECT -> "BACK"
      LogEventType.TRIMA_ACTION -> "TRIMA"
      LogEventType.INFO -> "INFO"
    }

  val formattedTime =
    SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(entry.timestampMs))

  Surface(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(14.dp),
    color = MaterialTheme.colorScheme.surface,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
  ) {
    Row(
      modifier = Modifier.padding(12.dp),
      verticalAlignment = Alignment.Top,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Surface(
        shape = RoundedCornerShape(8.dp),
        color = badgeColor.copy(alpha = 0.16f),
      ) {
        Text(
          text = badgeText,
          style = MaterialTheme.typography.labelSmall,
          color = badgeColor,
          modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
      }

      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          text = entry.detail,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            text = formattedTime,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          if (entry.packageName.isNotBlank()) {
            Text(
              text = entry.packageName,
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }
    }
  }
}
