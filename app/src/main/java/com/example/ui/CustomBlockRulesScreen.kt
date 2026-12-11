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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.ActivityLogEntry
import com.example.data.BlockMatchField
import com.example.data.BlockPatternCategory
import com.example.data.CustomBlockRule
import com.example.data.LearnedTrapZone
import com.example.data.LogEventType

private data class BlockPresetTemplate(
  val label: String,
  val pattern: String,
  val matchField: BlockMatchField = BlockMatchField.ANY_TEXT_OR_ID,
)

private fun presetsForCategory(category: BlockPatternCategory): List<BlockPresetTemplate> {
  return when (category) {
    BlockPatternCategory.FAKE_CLOSE ->
      listOf(
        BlockPresetTemplate("今すぐ閉じる", "今すぐ閉じる", BlockMatchField.BUTTON_TEXT),
        BlockPresetTemplate("× 閉じる(広告)", "広告を閉じる", BlockMatchField.BUTTON_TEXT),
        BlockPresetTemplate("close_cta", "close_cta", BlockMatchField.RESOURCE_ID),
        BlockPresetTemplate("fake_close", "fake_close", BlockMatchField.RESOURCE_ID),
        BlockPresetTemplate("ad_close_fake", "ad_close_fake", BlockMatchField.RESOURCE_ID),
        BlockPresetTemplate("閉じる風ボタン", "閉じずに", BlockMatchField.BUTTON_TEXT),
      )
    BlockPatternCategory.DOWNLOAD_REDIRECT ->
      listOf(
        BlockPresetTemplate("ダウンロード", "ダウンロード", BlockMatchField.BUTTON_TEXT),
        BlockPresetTemplate("アプリを入手", "アプリを入手", BlockMatchField.BUTTON_TEXT),
        BlockPresetTemplate("今すぐプレイ", "今すぐプレイ", BlockMatchField.BUTTON_TEXT),
        BlockPresetTemplate("無料GET", "無料GET", BlockMatchField.BUTTON_TEXT),
        BlockPresetTemplate("Playストア", "play.google", BlockMatchField.ANY_TEXT_OR_ID),
        BlockPresetTemplate("cta_download", "cta_download", BlockMatchField.RESOURCE_ID),
        BlockPresetTemplate("btn_install", "btn_install", BlockMatchField.RESOURCE_ID),
      )
    BlockPatternCategory.AD_ELEMENT ->
      listOf(
        BlockPresetTemplate("ad_click_overlay", "ad_click_overlay", BlockMatchField.RESOURCE_ID),
        BlockPresetTemplate("playable_cta", "playable_cta", BlockMatchField.RESOURCE_ID),
        BlockPresetTemplate("次へ進む", "次へ進む", BlockMatchField.BUTTON_TEXT),
        BlockPresetTemplate("詳しくはこちら", "詳しくはこちら", BlockMatchField.BUTTON_TEXT),
        BlockPresetTemplate("open_store", "open_store", BlockMatchField.RESOURCE_ID),
      )
  }
}

private fun extractQuotedCandidateLabel(detail: String): String {
  val start = detail.indexOf('「')
  val end = detail.indexOf('」', startIndex = (start + 1).coerceAtLeast(0))
  if (start >= 0 && end > start + 1) {
    return detail.substring(start + 1, end).trim()
  }
  return ""
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CustomBlockRulesScreen(
  uiState: MainUiState,
  onAddRule: (pattern: String, category: BlockPatternCategory, matchField: BlockMatchField, isLearnedFromTrap: Boolean) -> Unit,
  onToggleRule: (String) -> Unit,
  onRemoveRule: (String) -> Unit,
  onAddTrapZone: (packageName: String, normX: Float, normY: Float, label: String) -> Unit,
  onToggleTrapZone: (String) -> Unit,
  onRemoveTrapZone: (String) -> Unit,
  onClearTrapZones: () -> Unit,
  onExportBackup: () -> Unit = {},
  onImportBackup: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val settings = uiState.settings
  var selectedCategory by remember { mutableStateOf(BlockPatternCategory.FAKE_CLOSE) }
  var selectedMatchField by remember { mutableStateOf(BlockMatchField.ANY_TEXT_OR_ID) }
  var patternInput by remember { mutableStateOf("") }
  var filterCategory by remember { mutableStateOf<BlockPatternCategory?>(null) }

  val regexError =
    remember(patternInput, selectedMatchField) {
      if (selectedMatchField == BlockMatchField.REGEX_PATTERN && patternInput.isNotBlank()) {
        runCatching { Regex(patternInput) }.exceptionOrNull()?.message
      } else {
        null
      }
    }

  val filteredRules =
    remember(settings.customBlockRules, filterCategory) {
      if (filterCategory == null) settings.customBlockRules
      else settings.customBlockRules.filter { it.category == filterCategory }
    }

  val trainableLogs =
    remember(uiState.logs) {
      uiState.logs.filter {
        it.type == LogEventType.RETURNED_FROM_REDIRECT ||
          it.type == LogEventType.BLOCKED_FAKE_CLOSE ||
          it.type == LogEventType.SKIPPED_BUTTON ||
          it.type == LogEventType.VISUAL_GESTURE_TAP
      }.take(6)
    }

  val activeRulesCount = settings.customBlockRules.count { it.enabled }
  val activeTrapsCount = settings.learnedTrapZones.count { it.enabled }
  val totalCustomBlocks = settings.customBlockRules.sumOf { it.hitCount }
  val defaultPkg =
    uiState.runtime.lastHostPackage.ifBlank { "jp.co.incrementp.milemobile" }

  Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyColumn(
      modifier = Modifier.widthIn(max = 640.dp).fillMaxSize(),
      contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      // 1. Hero Summary Card
      item {
        CustomBlockHeroCard(
          activeRulesCount = activeRulesCount,
          activeTrapsCount = activeTrapsCount,
          totalCustomBlocks = totalCustomBlocks,
        )
      }

      // 1.5 Backup & Restore Card
      item {
        BackupAndRestoreCard(
          rulesCount = settings.customBlockRules.size,
          trapZonesCount = settings.learnedTrapZones.size,
          keywordsCount = settings.customSkipKeywords.size + settings.customBlockedKeywords.size,
          onExportBackup = onExportBackup,
          onImportBackup = onImportBackup,
        )
      }

      // 2. Add & Quick-Teach Rule Card
      item {
        AddRuleAndPresetsCard(
          selectedCategory = selectedCategory,
          selectedMatchField = selectedMatchField,
          patternInput = patternInput,
          regexError = regexError,
          existingRules = settings.customBlockRules,
          onCategorySelected = { selectedCategory = it },
          onMatchFieldSelected = { selectedMatchField = it },
          onPatternChange = { patternInput = it },
          onSubmitRule = {
            if (patternInput.isNotBlank() && regexError == null) {
              onAddRule(patternInput, selectedCategory, selectedMatchField, false)
              patternInput = ""
            }
          },
          onAddPreset = { preset ->
            onAddRule(preset.pattern, selectedCategory, preset.matchField, false)
          },
        )
      }

      // 3. Learn from Recent Activity Logs
      item {
        TrainFromRecentLogsCard(
          recentLogs = trainableLogs,
          existingRules = settings.customBlockRules,
          onLearnFromLog = { label, category ->
            onAddRule(label, category, BlockMatchField.ANY_TEXT_OR_ID, true)
          },
        )
      }

      // 4. Trap Coordinate Radar & Persistent Zone Learning
      item {
        TrapZoneTrainerCard(
          zones = settings.learnedTrapZones,
          defaultPackage = defaultPkg,
          onAddTrapZone = onAddTrapZone,
          onToggleZone = onToggleTrapZone,
          onRemoveZone = onRemoveTrapZone,
          onClearZones = onClearTrapZones,
          onPromoteZoneToRule = { zone ->
            onAddRule(zone.label, BlockPatternCategory.FAKE_CLOSE, BlockMatchField.BUTTON_TEXT, true)
          },
        )
      }

      // 5. Registered Custom Block Rules Header + Category Filter
      item {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = "登録済みブロックルール (${filteredRules.size})",
              style = MaterialTheme.typography.titleMedium,
            )
          }

          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            FilterChip(
              selected = filterCategory == null,
              onClick = { filterCategory = null },
              label = { Text("すべて (${settings.customBlockRules.size})") },
              modifier = Modifier.testTag("filter_rules_all"),
            )
            BlockPatternCategory.entries.forEach { category ->
              val count = settings.customBlockRules.count { it.category == category }
              FilterChip(
                selected = filterCategory == category,
                onClick = { filterCategory = category },
                label = { Text("${category.displayName} ($count)") },
                modifier = Modifier.testTag("filter_rules_${category.name.lowercase()}"),
              )
            }
          }
        }
      }

      if (filteredRules.isEmpty()) {
        item {
          Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
          ) {
            Row(
              modifier = Modifier.padding(18.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.Shield,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Text(
                text = "登録済みのカスタムルールはまだありません。上のプリセットや入力欄から偽の閉じるボタン・ダウンロード誘導を追加してください。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      } else {
        items(filteredRules, key = { it.id }) { rule ->
          CustomBlockRuleItemCard(
            rule = rule,
            onToggle = { onToggleRule(rule.id) },
            onDelete = { onRemoveRule(rule.id) },
          )
        }
      }

      // 6. Live Pattern Simulator
      item {
        PatternTesterCard(settings = settings)
      }

      item { Spacer(modifier = Modifier.height(12.dp)) }
    }
  }
}

@Composable
private fun CustomBlockHeroCard(
  activeRulesCount: Int,
  activeTrapsCount: Int,
  totalCustomBlocks: Int,
) {
  val glowPrimary = MaterialTheme.colorScheme.error.copy(alpha = 0.16f)
  val glowSecondary = MaterialTheme.colorScheme.secondary.copy(alpha = 0.12f)

  Card(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(22.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f)),
  ) {
    Column(
      modifier =
        Modifier
          .fillMaxWidth()
          .drawBehind {
            drawRect(
              brush =
                Brush.linearGradient(
                  colors = listOf(glowPrimary, glowSecondary, Color.Transparent),
                  start = Offset.Zero,
                  end = Offset(size.width, size.height),
                )
            )
          }
          .padding(18.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Icon(
          imageVector = Icons.Rounded.Shield,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.error,
          modifier = Modifier.size(26.dp),
        )
        Column {
          Text(
            text = "カスタムブロック・学習ルール",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text = "偽の×ボタンやダウンロード誘導を即座に登録・自己学習します",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        HeroMetricTile(
          label = "有効ルール",
          value = "$activeRulesCount",
          tint = MaterialTheme.colorScheme.error,
          modifier = Modifier.weight(1f),
        )
        HeroMetricTile(
          label = "トラップ座標",
          value = "$activeTrapsCount",
          tint = MaterialTheme.colorScheme.secondary,
          modifier = Modifier.weight(1f),
        )
        HeroMetricTile(
          label = "阻止回数",
          value = "$totalCustomBlocks",
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.weight(1f),
        )
      }
    }
  }
}

@Composable
private fun HeroMetricTile(
  label: String,
  value: String,
  tint: Color,
  modifier: Modifier = Modifier,
) {
  Surface(
    modifier = modifier,
    shape = RoundedCornerShape(14.dp),
    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
    border = BorderStroke(1.dp, tint.copy(alpha = 0.35f)),
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
      verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      Text(text = value, style = MaterialTheme.typography.titleLarge, color = tint)
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddRuleAndPresetsCard(
  selectedCategory: BlockPatternCategory,
  selectedMatchField: BlockMatchField,
  patternInput: String,
  regexError: String?,
  existingRules: List<CustomBlockRule>,
  onCategorySelected: (BlockPatternCategory) -> Unit,
  onMatchFieldSelected: (BlockMatchField) -> Unit,
  onPatternChange: (String) -> Unit,
  onSubmitRule: () -> Unit,
  onAddPreset: (BlockPresetTemplate) -> Unit,
) {
  val presets = remember(selectedCategory) { presetsForCategory(selectedCategory) }
  Card(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(20.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
  ) {
    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
      Text("新しいブロックパターンを追加", style = MaterialTheme.typography.titleMedium)

      Text(
        text = "種別を選択",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        BlockPatternCategory.entries.forEach { category ->
          FilterChip(
            selected = selectedCategory == category,
            onClick = { onCategorySelected(category) },
            leadingIcon = {
              Icon(
                imageVector = BlockCategoryIcon(category),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
              )
            },
            label = { Text(category.displayName) },
            modifier = Modifier.testTag("select_category_${category.name.lowercase()}"),
          )
        }
      }

      Text(
        text = "一致条件",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        BlockMatchField.entries.forEach { field ->
          FilterChip(
            selected = selectedMatchField == field,
            onClick = { onMatchFieldSelected(field) },
            label = { Text(field.displayName) },
            modifier = Modifier.testTag("select_field_${field.name.lowercase()}"),
          )
        }
      }

      OutlinedTextField(
        value = patternInput,
        onValueChange = onPatternChange,
        label = {
          Text(
            when (selectedMatchField) {
              BlockMatchField.RESOURCE_ID -> "例: com.ad.sdk:id/cta_btn または cta_close"
              BlockMatchField.REGEX_PATTERN -> "例: (今すぐ|無料).*(ダウンロード|入手)"
              BlockMatchField.BUTTON_TEXT -> "例: 今すぐダウンロード / × 広告"
              BlockMatchField.ANY_TEXT_OR_ID -> "例: 無料入手 / btn_download"
            }
          )
        },
        isError = regexError != null,
        supportingText =
          if (regexError != null) {
            { Text("正規表現エラー: $regexError") }
          } else null,
        singleLine = true,
        modifier = Modifier.fillMaxWidth().testTag("custom_block_pattern_input"),
      )

      Button(
        onClick = onSubmitRule,
        enabled = patternInput.isNotBlank() && regexError == null,
        modifier =
          Modifier.fillMaxWidth()
            .minimumInteractiveComponentSize()
            .testTag("add_custom_block_rule_button"),
      ) {
        Icon(Icons.Rounded.Add, contentDescription = null)
        Spacer(modifier = Modifier.width(6.dp))
        Text("${selectedCategory.displayName}ルールとして追加")
      }

      Text(
        text = "ワンタップで定番パターンを学習",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        presets.forEach { preset ->
          val alreadyAdded =
            existingRules.any {
              it.pattern.equals(preset.pattern, ignoreCase = true) && it.category == selectedCategory
            }
          FilterChip(
            selected = alreadyAdded,
            onClick = { if (!alreadyAdded) onAddPreset(preset) },
            leadingIcon = {
              Icon(
                imageVector = if (alreadyAdded) Icons.Rounded.Check else Icons.Rounded.Add,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
              )
            },
            label = { Text(preset.label) },
            modifier = Modifier.testTag("preset_${preset.pattern}"),
          )
        }
      }
    }
  }
}

@Composable
private fun TrainFromRecentLogsCard(
  recentLogs: List<ActivityLogEntry>,
  existingRules: List<CustomBlockRule>,
  onLearnFromLog: (pattern: String, category: BlockPatternCategory) -> Unit,
) {
  Card(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(20.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
  ) {
    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Icon(
          imageVector = Icons.Rounded.History,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.tertiary,
          modifier = Modifier.size(22.dp),
        )
        Column {
          Text("直近の検知履歴からワンタップ学習", style = MaterialTheme.typography.titleMedium)
          Text(
            "誤ってストアへ飛ばされたボタン表示を履歴からそのままブロック学習できます",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      if (recentLogs.isEmpty()) {
        Text(
          text = "直近の自動操作やリダイレクト検知履歴があると、ここに「罠として学習」候補が表示されます。",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      } else {
        recentLogs.forEach { entry ->
          val candidatePattern = extractQuotedCandidateLabel(entry.detail)
          val alreadyLearned =
            candidatePattern.isNotEmpty() &&
              existingRules.any { it.pattern.equals(candidatePattern, ignoreCase = true) }
          val suggestedCategory =
            if (entry.type == LogEventType.RETURNED_FROM_REDIRECT) {
              BlockPatternCategory.DOWNLOAD_REDIRECT
            } else {
              BlockPatternCategory.FAKE_CLOSE
            }

          Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                  text = entry.detail,
                  style = MaterialTheme.typography.bodyMedium,
                  maxLines = 2,
                  overflow = TextOverflow.Ellipsis,
                )
                Text(
                  text = entry.packageName,
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              if (candidatePattern.isNotEmpty() && candidatePattern != "×") {
                OutlinedButton(
                  onClick = { onLearnFromLog(candidatePattern, suggestedCategory) },
                  enabled = !alreadyLearned,
                  modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.AutoFixHigh,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                  )
                  Spacer(modifier = Modifier.width(4.dp))
                  Text(if (alreadyLearned) "学習済み" else "ブロック学習")
                }
              }
            }
          }
        }
      }
    }
  }
}
