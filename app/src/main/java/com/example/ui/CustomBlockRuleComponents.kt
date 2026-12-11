package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Dangerous
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DownloadForOffline
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.AppSettings
import com.example.data.BlockMatchField
import com.example.data.BlockPatternCategory
import com.example.data.CustomBlockRule
import com.example.data.LearnedTrapZone
import com.example.domain.AdButtonDetector

@Composable
internal fun BlockCategoryIcon(category: BlockPatternCategory): ImageVector {
  return when (category) {
    BlockPatternCategory.FAKE_CLOSE -> Icons.Rounded.Dangerous
    BlockPatternCategory.DOWNLOAD_REDIRECT -> Icons.Rounded.DownloadForOffline
    BlockPatternCategory.AD_ELEMENT -> Icons.Rounded.Shield
  }
}

@Composable
internal fun blockCategoryAccent(category: BlockPatternCategory): Color {
  return when (category) {
    BlockPatternCategory.FAKE_CLOSE -> MaterialTheme.colorScheme.error
    BlockPatternCategory.DOWNLOAD_REDIRECT -> MaterialTheme.colorScheme.secondary
    BlockPatternCategory.AD_ELEMENT -> MaterialTheme.colorScheme.tertiary
  }
}

@Composable
internal fun CustomBlockRuleItemCard(
  rule: CustomBlockRule,
  onToggle: () -> Unit,
  onDelete: () -> Unit,
) {
  val accent = blockCategoryAccent(rule.category)
  Card(
    modifier = Modifier.fillMaxWidth().testTag("block_rule_card_${rule.id}"),
    shape = RoundedCornerShape(16.dp),
    colors =
      CardDefaults.cardColors(
        containerColor =
          if (rule.enabled) MaterialTheme.colorScheme.surface
          else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
      ),
    border =
      BorderStroke(
        width = 1.dp,
        color =
          if (rule.enabled) accent.copy(alpha = 0.45f)
          else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
      ),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Icon(
        imageVector = BlockCategoryIcon(rule.category),
        contentDescription = rule.category.displayName,
        tint = if (rule.enabled) accent else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(22.dp),
      )

      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
          text = rule.pattern,
          style =
            if (rule.matchField == BlockMatchField.RESOURCE_ID || rule.matchField == BlockMatchField.REGEX_PATTERN)
              MaterialTheme.typography.labelMedium
            else MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
        Row(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          SmallBadgeChip(text = rule.category.displayName, tint = accent)
          SmallBadgeChip(
            text = rule.matchField.displayName,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          if (rule.hitCount > 0) {
            SmallBadgeChip(
              text = "阻止 ${rule.hitCount}回",
              tint = MaterialTheme.colorScheme.primary,
            )
          }
          if (rule.isLearnedFromTrap) {
            SmallBadgeChip(
              text = "自動学習",
              tint = MaterialTheme.colorScheme.tertiary,
            )
          }
        }
      }

      Switch(
        checked = rule.enabled,
        onCheckedChange = { onToggle() },
        modifier = Modifier.minimumInteractiveComponentSize().testTag("toggle_rule_${rule.id}"),
      )
      IconButton(
        onClick = onDelete,
        modifier = Modifier.minimumInteractiveComponentSize().testTag("delete_rule_${rule.id}"),
      ) {
        Icon(
          imageVector = Icons.Rounded.DeleteOutline,
          contentDescription = "${rule.pattern} を削除",
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}

@Composable
internal fun SmallBadgeChip(text: String, tint: Color) {
  Surface(
    shape = RoundedCornerShape(8.dp),
    color = tint.copy(alpha = 0.14f),
    border = BorderStroke(1.dp, tint.copy(alpha = 0.35f)),
  ) {
    Text(
      text = text,
      style = MaterialTheme.typography.labelSmall,
      color = tint,
      modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
    )
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TrapZoneTrainerCard(
  zones: List<LearnedTrapZone>,
  defaultPackage: String,
  onAddTrapZone: (packageName: String, normX: Float, normY: Float, label: String) -> Unit,
  onToggleZone: (String) -> Unit,
  onRemoveZone: (String) -> Unit,
  onClearZones: () -> Unit,
  onPromoteZoneToRule: (LearnedTrapZone) -> Unit,
) {
  var manualLabel by remember { mutableStateOf("") }
  var selectedPresetIndex by remember { mutableStateOf(0) }
  val zonePresets =
    listOf(
      Triple("画面中央", 0.50f, 0.50f),
      Triple("右上内側", 0.85f, 0.16f),
      Triple("下部CTA帯", 0.50f, 0.86f),
      Triple("左上内側", 0.15f, 0.16f),
    )

  Card(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(20.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
  ) {
    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
          modifier = Modifier.weight(1f),
        ) {
          Icon(
            imageVector = Icons.Rounded.Radar,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.size(22.dp),
          )
          Column {
            Text("トラップ座標レーダー＆位置学習", style = MaterialTheme.typography.titleMedium)
            Text(
              "誤遷移が起きた画面位置を永続記憶して再タップをブロックします",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
        if (zones.isNotEmpty()) {
          TextButton(
            onClick = onClearZones,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("clear_trap_zones_button"),
          ) {
            Text("全削除")
          }
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.Top,
      ) {
        TrapRadarCanvas(
          zones = zones,
          previewPoint = zonePresets[selectedPresetIndex].let { it.second to it.third },
          modifier = Modifier.width(86.dp).aspectRatio(9f / 16f),
        )

        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("よくある偽ボタン位置を手動学習", style = MaterialTheme.typography.bodyMedium)
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            zonePresets.forEachIndexed { idx, (title, _, _) ->
              FilterChip(
                selected = selectedPresetIndex == idx,
                onClick = { selectedPresetIndex = idx },
                label = { Text(title, style = MaterialTheme.typography.labelSmall) },
                modifier = Modifier.testTag("trap_preset_$idx"),
              )
            }
          }
          OutlinedTextField(
            value = manualLabel,
            onValueChange = { manualLabel = it },
            label = { Text("メモ / ボタン名 (任意)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("manual_trap_label_input"),
          )
          Button(
            onClick = {
              val preset = zonePresets[selectedPresetIndex]
              val label = manualLabel.trim().ifEmpty { "${preset.first}の偽ボタン" }
              onAddTrapZone(defaultPackage, preset.second, preset.third, label)
              manualLabel = ""
            },
            modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().testTag("add_manual_trap_button"),
          ) {
            Text("この位置をブロック学習")
          }
        }
      }

      if (zones.isEmpty()) {
        Text(
          text = "まだ学習済みのトラップ座標はありません。誤遷移時に自動追加されるほか、上の位置ボタンからも登録できます。",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      } else {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          zones.forEach { zone ->
            Surface(
              shape = RoundedCornerShape(12.dp),
              color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                  Text(
                    text = zone.label,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                  Text(
                    text = "${zone.packageName} ・ (${(zone.normX * 100).toInt()}%, ${(zone.normY * 100).toInt()}%) ・ ${zone.hitCount}回検知",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
                OutlinedButton(
                  onClick = { onPromoteZoneToRule(zone) },
                  modifier = Modifier.minimumInteractiveComponentSize().testTag("promote_trap_${zone.id}"),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.AutoFixHigh,
                    contentDescription = "文言をルール化",
                    modifier = Modifier.size(16.dp),
                  )
                  Spacer(modifier = Modifier.width(4.dp))
                  Text("ルール化")
                }
                Switch(
                  checked = zone.enabled,
                  onCheckedChange = { onToggleZone(zone.id) },
                  modifier = Modifier.minimumInteractiveComponentSize(),
                )
                IconButton(
                  onClick = { onRemoveZone(zone.id) },
                  modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                  Icon(Icons.Rounded.DeleteOutline, contentDescription = "トラップを削除")
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun TrapRadarCanvas(
  zones: List<LearnedTrapZone>,
  previewPoint: Pair<Float, Float>,
  modifier: Modifier = Modifier,
) {
  val outlineColor = MaterialTheme.colorScheme.outline
  val surfaceColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
  val trapColor = MaterialTheme.colorScheme.error
  val previewColor = MaterialTheme.colorScheme.secondary

  Canvas(modifier = modifier) {
    drawRoundRect(
      color = surfaceColor,
      cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx()),
    )
    drawRoundRect(
      color = outlineColor,
      cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx()),
      style = Stroke(width = 1.5.dp.toPx()),
    )
    val thirdW = size.width / 3f
    val quarterH = size.height / 4f
    for (i in 1..2) {
      drawLine(
        color = outlineColor.copy(alpha = 0.25f),
        start = Offset(thirdW * i, 4.dp.toPx()),
        end = Offset(thirdW * i, size.height - 4.dp.toPx()),
        strokeWidth = 1.dp.toPx(),
      )
    }
    for (j in 1..3) {
      drawLine(
        color = outlineColor.copy(alpha = 0.25f),
        start = Offset(4.dp.toPx(), quarterH * j),
        end = Offset(size.width - 4.dp.toPx(), quarterH * j),
        strokeWidth = 1.dp.toPx(),
      )
    }

    zones.filter { it.enabled }.forEach { zone ->
      val cx = (zone.normX * size.width).coerceIn(6f, size.width - 6f)
      val cy = (zone.normY * size.height).coerceIn(6f, size.height - 6f)
      drawCircle(color = trapColor.copy(alpha = 0.28f), radius = 10.dp.toPx(), center = Offset(cx, cy))
      drawCircle(color = trapColor, radius = 4.dp.toPx(), center = Offset(cx, cy))
    }

    val px = (previewPoint.first * size.width).coerceIn(6f, size.width - 6f)
    val py = (previewPoint.second * size.height).coerceIn(6f, size.height - 6f)
    drawCircle(
      color = previewColor,
      radius = 7.dp.toPx(),
      center = Offset(px, py),
      style = Stroke(width = 1.8.dp.toPx()),
    )
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PatternTesterCard(settings: AppSettings) {
  var testText by remember { mutableStateOf("無料ダウンロード ×") }
  var testViewId by remember { mutableStateOf("com.ad.sdk:id/cta_btn") }
  var inCenter by remember { mutableStateOf(false) }

  val preview =
    remember(testText, testViewId, inCenter, settings.customBlockRules, settings.customBlockedKeywords) {
      AdButtonDetector.previewBlockEvaluation(
        buttonText = testText,
        viewId = testViewId,
        inCenterZone = inCenter,
        settings = settings,
      )
    }

  Card(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(20.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
  ) {
    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Icon(
          imageVector = Icons.Rounded.Science,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(22.dp),
        )
        Column {
          Text("判定テスト（ルールシミュレーター）", style = MaterialTheme.typography.titleMedium)
          Text(
            "登録したルールで本当にブロックされるか即座に確認できます",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        FilterChip(
          selected = false,
          onClick = {
            testText = "無料ダウンロード ×"
            testViewId = "com.ad.sdk:id/cta_close"
            inCenter = false
          },
          label = { Text("偽×+DL例") },
        )
        FilterChip(
          selected = false,
          onClick = {
            testText = "広告をスキップ"
            testViewId = "com.ad.sdk:id/skip_btn"
            inCenter = false
          },
          label = { Text("正規スキップ例") },
        )
        FilterChip(
          selected = false,
          onClick = {
            testText = "×"
            testViewId = "com.ad.sdk:id/btn_close"
            inCenter = true
          },
          label = { Text("中央偽×例") },
        )
      }

      OutlinedTextField(
        value = testText,
        onValueChange = { testText = it },
        label = { Text("ボタンの表示文字") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().testTag("tester_button_text_input"),
      )

      OutlinedTextField(
        value = testViewId,
        onValueChange = { testViewId = it },
        label = { Text("View ID (任意)") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().testTag("tester_view_id_input"),
      )

      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
          selected = !inCenter,
          onClick = { inCenter = false },
          label = { Text("右上コーナー") },
        )
        FilterChip(
          selected = inCenter,
          onClick = { inCenter = true },
          label = { Text("画面中央付近") },
        )
      }

      val resultColor =
        if (preview.isBlocked) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
      Surface(
        shape = RoundedCornerShape(14.dp),
        color = resultColor.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, resultColor.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth().testTag("tester_result_banner"),
      ) {
        Row(
          modifier = Modifier.padding(14.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Icon(
            imageVector = if (preview.isBlocked) Icons.Rounded.Dangerous else Icons.Rounded.CheckCircle,
            contentDescription = null,
            tint = resultColor,
          )
          Text(
            text = preview.summary,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
          )
        }
      }
    }
  }
}

@Composable
internal fun BackupAndRestoreCard(
  rulesCount: Int,
  trapZonesCount: Int,
  keywordsCount: Int,
  onExportBackup: () -> Unit,
  onImportBackup: () -> Unit,
) {
  Card(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(20.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
  ) {
    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Icon(
          imageVector = Icons.Rounded.Backup,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(22.dp),
        )
        Column {
          Text("設定・学習ルールのバックアップ＆復元", style = MaterialTheme.typography.titleMedium)
          Text(
            text = "アプリ再インストール時もJSONファイルでルール・座標・各種設定を引き継げます",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text(
          text = "保存対象: カスタムルール ${rulesCount}件 / 学習座標 ${trapZonesCount}箇所 / キーワード ${keywordsCount}件 / 保護・タイマー設定",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(12.dp),
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Button(
          onClick = onExportBackup,
          modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("export_backup_button"),
        ) {
          Icon(Icons.Rounded.Backup, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("保存 (JSON)")
        }
        OutlinedButton(
          onClick = onImportBackup,
          modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("import_backup_button"),
        ) {
          Icon(Icons.Rounded.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("ファイルから復元")
        }
      }
    }
  }
}
