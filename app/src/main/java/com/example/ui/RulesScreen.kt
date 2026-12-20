package com.example.ui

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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.KeyboardHide
import androidx.compose.material.icons.rounded.ScreenshotMonitor
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.CloseButtonMode
import com.example.data.RedirectGuardMode
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RulesScreen(
  uiState: MainUiState,
  onScanIntervalChange: (Long) -> Unit,
  onTapDelayChange: (Long) -> Unit,
  onPrioritizeSkipChange: (Boolean) -> Unit,
  onAdaptiveBurstChange: (Boolean) -> Unit,
  onLearnTrapChange: (Boolean) -> Unit,
  onAutoTouchRevealChange: (Boolean) -> Unit,
  onAutoMuteDuringAdsChange: (Boolean) -> Unit,
  onAutoFreezeRecoveryChange: (Boolean) -> Unit,
  onFreezeTimeoutSecChange: (Int) -> Unit,
  onMaxSessionMinutesChange: (Int) -> Unit,
  onMaxConsecutiveActionsChange: (Int) -> Unit,
  onStopBelowBatteryPercentChange: (Int) -> Unit,
  onTrimaAutoPlayChange: (Boolean) -> Unit,
  onTrimaWatchCapsuleChange: (Boolean) -> Unit,
  onTrimaRetryChange: (Boolean) -> Unit,
  onTrimaCardGameChange: (Boolean) -> Unit,
  onTrimaCollectMileageChange: (Boolean) -> Unit,
  onCloseButtonModeChange: (CloseButtonMode) -> Unit,
  onRedirectGuardModeChange: (RedirectGuardMode) -> Unit,
  onVisualFallbackChange: (Boolean) -> Unit,
  onVisualThresholdChange: (Float) -> Unit,
  onAddSkipKeyword: (String) -> Unit,
  onRemoveSkipKeyword: (String) -> Unit,
  onAddBlockedKeyword: (String) -> Unit,
  onRemoveBlockedKeyword: (String) -> Unit,
  onOpenCustomBlockRules: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val settings = uiState.settings
  var newSkipWord by remember { mutableStateOf("") }
  var newBlockedWord by remember { mutableStateOf("") }

  Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyColumn(
      modifier = Modifier.widthIn(max = 640.dp).fillMaxSize(),
      contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      // 1. Timing Sliders
      item {
        RuleSectionCard(
          icon = Icons.Rounded.Speed,
          title = "検出間隔・タップ遅延",
          subtitle = "誤作動やアニメーション途中のタップを防ぐタイミング調整",
        ) {
          Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Text("スキャン間隔", style = MaterialTheme.typography.bodyLarge)
                Text(
                  text = "${settings.scanIntervalMs} ms",
                  style = MaterialTheme.typography.labelMedium,
                  color = MaterialTheme.colorScheme.primary,
                )
              }
              Slider(
                value = settings.scanIntervalMs.toFloat(),
                onValueChange = { onScanIntervalChange(((it / 50f).roundToInt() * 50L).coerceAtLeast(250L)) },
                valueRange = 250f..3000f,
                modifier = Modifier.testTag("scan_interval_slider"),
              )
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text("カウントダウン高速スキャン", style = MaterialTheme.typography.titleMedium)
                Text(
                  "「あと○秒」検知時に320ms間隔へ自動加速し、解除直後に即スキップ",
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              Switch(
                checked = settings.adaptiveBurstScan,
                onCheckedChange = onAdaptiveBurstChange,
                modifier = Modifier.minimumInteractiveComponentSize().testTag("adaptive_burst_switch"),
              )
            }

            Column {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Text("表示からタップまでの遅延", style = MaterialTheme.typography.bodyLarge)
                Text(
                  text = "${settings.tapDelayMs} ms",
                  style = MaterialTheme.typography.labelMedium,
                  color = MaterialTheme.colorScheme.primary,
                )
              }
              Slider(
                value = settings.tapDelayMs.toFloat(),
                onValueChange = { onTapDelayChange((it / 100f).roundToInt() * 100L) },
                valueRange = 0f..2500f,
                modifier = Modifier.testTag("tap_delay_slider"),
              )
            }
          }
        }
      }

      // 2. Skip priority & Fake-X / Keyboard Guard
      item {
        RuleSectionCard(
          icon = Icons.Rounded.Shield,
          title = "偽「×」回避・スキップ優先",
          subtitle = "偽の×ボタンやキーボードの「x」を押さず、スキップを確実にタップします",
        ) {
          Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
              ) {
                Icon(
                  imageVector = Icons.Rounded.FastForward,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.primary,
                )
                Column {
                  Text("スキップボタンを最優先で押す", style = MaterialTheme.typography.titleMedium)
                  Text(
                    "「スキップ」「広告をスキップ」「>>」を×より優先判定",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
              Switch(
                checked = settings.prioritizeSkipButtons,
                onCheckedChange = onPrioritizeSkipChange,
                modifier = Modifier.minimumInteractiveComponentSize().testTag("prioritize_skip_switch"),
              )
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text("偽遷移トラップ自己学習", style = MaterialTheme.typography.titleMedium)
                Text(
                  "タップ直後に外部サイトへ飛ばされた座標を自動記憶し、同じ罠の再タップを防止",
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              Switch(
                checked = settings.learnTrapCoordinates,
                onCheckedChange = onLearnTrapChange,
                modifier = Modifier.minimumInteractiveComponentSize().testTag("learn_trap_switch"),
              )
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text("画面タッチで×ボタンを表示", style = MaterialTheme.typography.titleMedium)
                Text(
                  "操作するまで×やスキップが出ない動画・プレイアブル広告で安全な位置を自動タッチします",
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              Switch(
                checked = settings.autoTouchToRevealClose,
                onCheckedChange = onAutoTouchRevealChange,
                modifier = Modifier.minimumInteractiveComponentSize().testTag("auto_touch_reveal_switch"),
              )
            }

            Surface(
              shape = RoundedCornerShape(12.dp),
              color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Icon(
                  imageVector = Icons.Rounded.KeyboardHide,
                  contentDescription = "キーボード保護",
                  tint = MaterialTheme.colorScheme.primary,
                )
                Text(
                  text = "キーボード保護が常時有効: IME表示中のキーボード領域および「x」キーは一切タップしません。",
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurface,
                )
              }
            }

            Text(
              text = "「×」ボタンの取り扱い",
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.onSurface,
            )

            RadioChoiceRow(
              selected = settings.closeButtonMode == CloseButtonMode.STRICT_VERIFIED_CLOSE,
              title = "偽×ブロック＋正規×のみ許可（推奨）",
              subtitle = "四隅・適正サイズ・非CTA・非WebViewトラップの×だけを厳格検証してタップ",
              testTag = "close_mode_strict",
              onClick = { onCloseButtonModeChange(CloseButtonMode.STRICT_VERIFIED_CLOSE) },
            )

            RadioChoiceRow(
              selected = settings.closeButtonMode == CloseButtonMode.SKIP_ONLY_NO_CLOSE,
              title = "スキップのみ押す（×は一切押さない）",
              subtitle = "偽×のリスクをゼロにし、「スキップ / >>」ボタンだけをタップ",
              testTag = "close_mode_skip_only",
              onClick = { onCloseButtonModeChange(CloseButtonMode.SKIP_ONLY_NO_CLOSE) },
            )
          }
        }
      }

      // 3. Auto-Return on External Site / Ad Redirect
      item {
        RuleSectionCard(
          icon = Icons.AutoMirrored.Rounded.Undo,
          title = "広告サイト以外の遷移から自動戻り",
          subtitle = "意図せずブラウザやGoogle Playストア、外部サイトへ飛んだ場合に前の画面へ戻します",
        ) {
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            RadioChoiceRow(
              selected = settings.redirectGuardMode == RedirectGuardMode.ALWAYS_GUARD_HOST_APP,
              title = "常時ホストアプリ保護（推奨）",
              subtitle = "対象アプリ使用中にブラウザ・ストア・外部広告ページへ遷移したら即座に「戻る」を実行",
              testTag = "redirect_mode_always",
              onClick = { onRedirectGuardModeChange(RedirectGuardMode.ALWAYS_GUARD_HOST_APP) },
            )
            RadioChoiceRow(
              selected = settings.redirectGuardMode == RedirectGuardMode.AFTER_AD_OR_TAP,
              title = "広告検出・タップ後のみ自動戻り",
              subtitle = "広告画面またはスキップタップ後15秒以内の外部遷移のみ自動で前の画面へ戻る",
              testTag = "redirect_mode_after_ad",
              onClick = { onRedirectGuardModeChange(RedirectGuardMode.AFTER_AD_OR_TAP) },
            )
            RadioChoiceRow(
              selected = settings.redirectGuardMode == RedirectGuardMode.OFF,
              title = "自動戻りを無効化",
              subtitle = "外部サイトやストアへの遷移時に自動Backを行いません",
              testTag = "redirect_mode_off",
              onClick = { onRedirectGuardModeChange(RedirectGuardMode.OFF) },
            )
          }
        }
      }

      // 4. Visual Template Matching Fallback
      item {
        RuleSectionCard(
          icon = Icons.Rounded.ScreenshotMonitor,
          title = "画像認識フォールバック（>> / 四隅×）",
          subtitle = "UIノードが取得できないゲーム広告等で画面キャプチャから「>>」形状を検出して座標タップ",
        ) {
          Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text("画像認識フォールバックを有効化", style = MaterialTheme.typography.titleMedium)
                Text(
                  if (uiState.permissions.screenCaptureActive) "MediaProjection 稼働中"
                  else "有効にするにはダッシュボードから画面キャプチャ権限を許可してください",
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              Switch(
                checked = settings.visualFallbackEnabled,
                onCheckedChange = onVisualFallbackChange,
                modifier = Modifier.minimumInteractiveComponentSize().testTag("visual_fallback_switch"),
              )
            }

            if (settings.visualFallbackEnabled) {
              Column {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Text("テンプレート一致しきい値", style = MaterialTheme.typography.bodyLarge)
                  Text(
                    text = "${(settings.visualMatchThreshold * 100).roundToInt()}%",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                  )
                }
                Slider(
                  value = settings.visualMatchThreshold,
                  onValueChange = onVisualThresholdChange,
                  valueRange = 0.65f..0.95f,
                  modifier = Modifier.testTag("visual_threshold_slider"),
                )
              }
            }
          }
        }
      }

      // 4.2 Ad Mute & Freeze Auto-Recovery
      item {
        RuleSectionCard(
          icon = Icons.Rounded.VolumeOff,
          title = "広告自動ミュート・読み込み停止復帰",
          subtitle = "広告中の消音と、読み込みフリーズ時の自動リカバリーを設定します",
        ) {
          Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text("広告再生中の自動ミュート", style = MaterialTheme.typography.titleMedium)
                Text(
                  "動画広告を検知している間だけメディア音量を消音し、終了後に元の音量へ復帰します",
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              Switch(
                checked = settings.autoMuteDuringAds,
                onCheckedChange = onAutoMuteDuringAdsChange,
                modifier = Modifier.minimumInteractiveComponentSize().testTag("auto_mute_ads_switch"),
              )
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text("フリーズ・読み込み停止の自動復帰", style = MaterialTheme.typography.titleMedium)
                Text(
                  "「広告を読み込み中」や無反応画面が設定秒数以上続いたら自動で戻る操作を実行します",
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              Switch(
                checked = settings.autoFreezeRecovery,
                onCheckedChange = onAutoFreezeRecoveryChange,
                modifier = Modifier.minimumInteractiveComponentSize().testTag("auto_freeze_recovery_switch"),
              )
            }

            if (settings.autoFreezeRecovery) {
              Column {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Text("停止判定タイムアウト", style = MaterialTheme.typography.bodyLarge)
                  Text(
                    text = "${settings.freezeTimeoutSec} 秒",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                  )
                }
                Slider(
                  value = settings.freezeTimeoutSec.toFloat(),
                  onValueChange = {
                    onFreezeTimeoutSecChange((((it / 5f).roundToInt() * 5).coerceIn(15, 60)))
                  },
                  valueRange = 15f..60f,
                  modifier = Modifier.testTag("freeze_timeout_slider"),
                )
              }
            }
          }
        }
      }

      // 4.3 Continuous Session & Battery Safety Limiter
      item {
        RuleSectionCard(
          icon = Icons.Rounded.BatteryChargingFull,
          title = "連続稼働リミッター・バッテリー保護",
          subtitle = "長時間の連続実行による発熱・バッテリー消耗・BOT判定を防止します",
        ) {
          Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("連続稼働時間の上限", style = MaterialTheme.typography.titleMedium)
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              listOf(0 to "無制限", 15 to "15分", 30 to "30分", 60 to "60分", 120 to "120分").forEach { (mins, label) ->
                FilterChip(
                  selected = settings.maxSessionMinutes == mins,
                  onClick = { onMaxSessionMinutesChange(mins) },
                  label = { Text(label) },
                  modifier = Modifier.testTag("max_session_min_$mins"),
                )
              }
            }

            Text("連続操作回数の上限", style = MaterialTheme.typography.titleMedium)
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              listOf(0 to "無制限", 20 to "20回", 40 to "40回", 80 to "80回", 150 to "150回").forEach { (count, label) ->
                FilterChip(
                  selected = settings.maxConsecutiveActions == count,
                  onClick = { onMaxConsecutiveActionsChange(count) },
                  label = { Text(label) },
                  modifier = Modifier.testTag("max_actions_$count"),
                )
              }
            }

            Text("バッテリー低下時の一時待機（充電で自動再開）", style = MaterialTheme.typography.titleMedium)
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              listOf(0 to "無効", 10 to "10%以下", 15 to "15%以下", 20 to "20%以下", 30 to "30%以下").forEach { (pct, label) ->
                FilterChip(
                  selected = settings.stopBelowBatteryPercent == pct,
                  onClick = { onStopBelowBatteryPercentChange(pct) },
                  label = { Text(label) },
                  modifier = Modifier.testTag("stop_battery_$pct"),
                )
              }
            }
          }
        }
      }

      // 4.5. Trima (トリマ) Automation
      item {
        RuleSectionCard(
          icon = Icons.Rounded.AutoAwesome,
          title = "トリマ (Trima) 自動操作",
          subtitle = "カプセル獲得・再チャレンジ・10倍カードランダムゲームを自動実行します",
        ) {
          Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text("トリマ自動操作を有効化", style = MaterialTheme.typography.titleMedium)
                Text(
                  "広告スキップがない通常画面でのみトリマ操作を自動実行します",
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              Switch(
                checked = settings.trimaAutoPlayEnabled,
                onCheckedChange = onTrimaAutoPlayChange,
                modifier = Modifier.minimumInteractiveComponentSize().testTag("trima_auto_play_switch"),
              )
            }

            if (settings.trimaAutoPlayEnabled) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text("「動画を見て60+カプセル獲得」を自動タップ", style = MaterialTheme.typography.titleMedium)
                  Text(
                    "カプセル画面の獲得ボタンを自動で押して動画再生を開始",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
                Switch(
                  checked = settings.trimaAutoWatchCapsule,
                  onCheckedChange = onTrimaWatchCapsuleChange,
                  modifier = Modifier.minimumInteractiveComponentSize().testTag("trima_watch_capsule_switch"),
                )
              }

              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text("「再チャレンジ」を自動タップ", style = MaterialTheme.typography.titleMedium)
                  Text(
                    "カプセル出現時の再チャレンジボタンを自動タップ（「しない」等は除外）",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
                Switch(
                  checked = settings.trimaAutoRetry,
                  onCheckedChange = onTrimaRetryChange,
                  modifier = Modifier.minimumInteractiveComponentSize().testTag("trima_retry_switch"),
                )
              }

              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text("10倍トランプ / カードを自動引き", style = MaterialTheme.typography.titleMedium)
                  Text(
                    "ガチャWチャンス後のトランプ・カード選択ゲームで1枚をランダムに自動タップ",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
                Switch(
                  checked = settings.trimaAutoCardGame,
                  onCheckedChange = onTrimaCardGameChange,
                  modifier = Modifier.minimumInteractiveComponentSize().testTag("trima_card_game_switch"),
                )
              }

              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text("タンク・歩数マイルを自動回収", style = MaterialTheme.typography.titleMedium)
                  Text(
                    "トリマ内の「回収する」「受け取る」「チェックイン」等を安全判定で自動タップ",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
                Switch(
                  checked = settings.trimaAutoCollectMileage,
                  onCheckedChange = onTrimaCollectMileageChange,
                  modifier = Modifier.minimumInteractiveComponentSize().testTag("trima_collect_mileage_switch"),
                )
              }
            }
          }
        }
      }

      // 5. Custom Keywords
      item {
        RuleSectionCard(
          icon = Icons.Rounded.FastForward,
          title = "検出・除外キーワード設定",
          subtitle = "追加のスキップワードや、絶対に押したくない除外ワードを登録できます",
        ) {
          Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("スキップ対象ワード", style = MaterialTheme.typography.titleMedium)
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              settings.customSkipKeywords.forEach { kw ->
                InputChip(
                  selected = true,
                  onClick = { onRemoveSkipKeyword(kw) },
                  label = { Text(kw) },
                  trailingIcon = {
                    Icon(
                      imageVector = Icons.Rounded.Close,
                      contentDescription = "$kw を削除",
                      modifier = Modifier.size(16.dp),
                    )
                  },
                )
              }
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              OutlinedTextField(
                value = newSkipWord,
                onValueChange = { newSkipWord = it },
                label = { Text("スキップワードを追加") },
                singleLine = true,
                modifier = Modifier.weight(1f).testTag("add_skip_keyword_input"),
              )
              IconButton(
                onClick = {
                  onAddSkipKeyword(newSkipWord)
                  newSkipWord = ""
                },
                modifier = Modifier.minimumInteractiveComponentSize().testTag("add_skip_keyword_button"),
              ) {
                Icon(Icons.Rounded.Add, contentDescription = "スキップワードを追加")
              }
            }

            Spacer(modifier = Modifier.height(4.dp))
            Text("絶対に押さない除外ワード", style = MaterialTheme.typography.titleMedium)
            if (settings.customBlockedKeywords.isEmpty()) {
              Text(
                "例: 「購入」「インストール」「今すぐ」「ストア」などは初期状態で自動保護されています。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            } else {
              FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                settings.customBlockedKeywords.forEach { kw ->
                  FilterChip(
                    selected = true,
                    onClick = { onRemoveBlockedKeyword(kw) },
                    label = { Text(kw) },
                    trailingIcon = {
                      Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "$kw を削除",
                        modifier = Modifier.size(16.dp),
                      )
                    },
                  )
                }
              }
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              OutlinedTextField(
                value = newBlockedWord,
                onValueChange = { newBlockedWord = it },
                label = { Text("除外ワードを追加") },
                singleLine = true,
                modifier = Modifier.weight(1f).testTag("add_blocked_keyword_input"),
              )
              IconButton(
                onClick = {
                  onAddBlockedKeyword(newBlockedWord)
                  newBlockedWord = ""
                },
                modifier = Modifier.minimumInteractiveComponentSize().testTag("add_blocked_keyword_button"),
              ) {
                Icon(Icons.Rounded.Add, contentDescription = "除外ワードを追加")
              }
            }

            OutlinedButton(
              onClick = onOpenCustomBlockRules,
              modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().testTag("open_custom_block_rules_button"),
            ) {
              Text(
                "カスタムブロック・学習ルール画面を開く (${settings.customBlockRules.size + settings.learnedTrapZones.size}件)"
              )
            }
          }
        }
      }

      item { Spacer(modifier = Modifier.height(12.dp)) }
    }
  }
}

@Composable
private fun RuleSectionCard(
  icon: ImageVector,
  title: String,
  subtitle: String,
  content: @Composable () -> Unit,
) {
  Card(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(20.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
  ) {
    Column(
      modifier = Modifier.padding(18.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Icon(
          imageVector = icon,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(22.dp),
        )
        Column {
          Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
      content()
    }
  }
}

@Composable
private fun RadioChoiceRow(
  selected: Boolean,
  title: String,
  subtitle: String,
  testTag: String,
  onClick: () -> Unit,
) {
  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(12.dp),
    color =
      if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
      else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
    border =
      if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.7f))
      else null,
    modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().testTag(testTag),
  ) {
    Row(
      modifier = Modifier.padding(12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      RadioButton(selected = selected, onClick = null)
      Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          text = title,
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
          text = subtitle,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}
