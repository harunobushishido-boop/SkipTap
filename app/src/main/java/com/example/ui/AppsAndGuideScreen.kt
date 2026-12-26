package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Policy
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.data.FilterMode
import com.example.data.InstalledAppInfo
import com.example.domain.GitHubUpdater

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AppsAndGuideScreen(
  uiState: MainUiState,
  onFilterModeChange: (FilterMode) -> Unit,
  onTogglePackage: (String) -> Unit,
  onCheckGitHubUpdate: () -> Unit,
  onSyncGitHubRules: () -> Unit,
  onOpenUrl: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  var searchQuery by remember { mutableStateOf("") }
  val filterMode = uiState.settings.filterMode
  val selectedPackages = uiState.settings.selectedPackages

  val filteredApps =
    remember(uiState.installedApps, searchQuery) {
      val q = searchQuery.trim().lowercase()
      if (q.isEmpty()) uiState.installedApps
      else
        uiState.installedApps.filter {
          it.appName.lowercase().contains(q) || it.packageName.lowercase().contains(q)
        }
    }

  Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyColumn(
      modifier = Modifier.widthIn(max = 640.dp).fillMaxSize(),
      contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      item {
        GitHubUpdateCard(
          updateState = uiState.githubUpdate,
          onCheckUpdate = onCheckGitHubUpdate,
          onSyncRules = onSyncGitHubRules,
          onOpenUrl = onOpenUrl,
        )
      }

      item {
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
                imageVector = Icons.Rounded.Apps,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
              )
              Column {
                Text("対象アプリフィルタ", style = MaterialTheme.typography.titleMedium)
                Text(
                  text =
                    when (filterMode) {
                      FilterMode.TRIMA_ONLY -> "トリマ (Trima) でのみ自動操作を実行（他アプリ・SkipTap本体には反応しません）"
                      FilterMode.ALL_APPS -> "全アプリを対象に自動検出（キーボード・SkipTap本体・システムUIは常時除外）"
                      FilterMode.WHITELIST -> "選択したアプリのみ自動スキップを実行 (${selectedPackages.size}件選択中)"
                      FilterMode.BLACKLIST -> "選択したアプリでは自動スキップを停止 (${selectedPackages.size}件除外中)"
                    },
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
              val modes =
                listOf(
                  FilterMode.TRIMA_ONLY to "トリマ専用",
                  FilterMode.ALL_APPS to "全アプリ",
                  FilterMode.WHITELIST to "指定のみ",
                  FilterMode.BLACKLIST to "除外指定",
                )
              modes.forEachIndexed { index, (mode, label) ->
                SegmentedButton(
                  selected = filterMode == mode,
                  onClick = { onFilterModeChange(mode) },
                  shape = SegmentedButtonDefaults.itemShape(index = index, count = modes.size),
                  modifier = Modifier.testTag("filter_mode_${mode.name.lowercase()}"),
                ) {
                  Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
              }
            }

            if (filterMode == FilterMode.WHITELIST || filterMode == FilterMode.BLACKLIST) {
              OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                label = { Text("アプリ名・パッケージ名で検索") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("app_search_input"),
              )
            }
          }
        }
      }

      if (filterMode == FilterMode.WHITELIST || filterMode == FilterMode.BLACKLIST) {
        if (uiState.appsLoading) {
          item {
            Box(
              modifier = Modifier.fillMaxWidth().padding(24.dp),
              contentAlignment = Alignment.Center,
            ) {
              CircularProgressIndicator()
            }
          }
        } else {
          items(filteredApps, key = { it.packageName }) { app ->
            AppSelectionRow(
              app = app,
              isSelected = selectedPackages.contains(app.packageName),
              onToggle = { onTogglePackage(app.packageName) },
            )
          }
        }
      }

      item {
        GuideCard(
          icon = Icons.Rounded.Science,
          title = "実機テスト手順",
          bullets =
            listOf(
              "1. ダッシュボードで「ユーザー補助サービス」を有効にし、続けて「オーバーレイ権限」を許可します。",
              "2. 画面端にフローティングボタン（監視中）が出たら、タップで一時停止/再開が切り替わることを確認します。",
              "3. 動画アプリやゲームを起動し、「スキップ」「>>」ボタンのみ自動タップされ、画面中央の偽×やキーボードの「x」には反応しないことを確認します。",
              "4. 意図せずChromeやPlayストアへ遷移した場合、自動で前の画面へ戻ることをライブ検知ログで確認します。",
            ),
        )
      }

      item {
        GuideCard(
          icon = Icons.Rounded.Policy,
          title = "Google Play ポリシー上の注意点",
          bullets =
            listOf(
              "AccessibilityService APIは障がい者支援用途に限定されるため、Playストア公開時は「機能説明の明確な開示（Prominent Disclosure）」およびPlay ConsoleでのAPI使用目的宣言審査が必須です。",
              "他アプリの広告収益を恒常的に回避・改変する機能はGoogle Play「デバイスおよびネットワークの不正使用」ポリシーに抵触する可能性があるため、一般公開には審査上のリスクがあります（個人利用・開発検証用途での運用を推奨）。",
              "アプリ一覧取得はQUERY_ALL_PACKAGESを避け、<queries>（LAUNCHERインテント）のみを使用しているため最小権限原則に準拠しています。",
              "Android 14+向けに specialUse / mediaProjection の foregroundServiceType を明示宣言しています。",
            ),
        )
      }

      item { Spacer(modifier = Modifier.height(12.dp)) }
    }
  }
}

@Composable
private fun AppSelectionRow(
  app: InstalledAppInfo,
  isSelected: Boolean,
  onToggle: () -> Unit,
) {
  Surface(
    onClick = onToggle,
    shape = RoundedCornerShape(14.dp),
    color = MaterialTheme.colorScheme.surface,
    border =
      BorderStroke(
        1.dp,
        if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
        else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
      ),
    modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize(),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Checkbox(checked = isSelected, onCheckedChange = null)
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = app.appName,
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = app.packageName,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

@Composable
private fun GuideCard(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  title: String,
  bullets: List<String>,
) {
  Card(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(20.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
  ) {
    Column(
      modifier = Modifier.padding(18.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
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
        Text(
          text = title,
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface,
        )
      }
      bullets.forEach { line ->
        Text(
          text = line,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GitHubUpdateCard(
  updateState: GitHubUpdateUiState,
  onCheckUpdate: () -> Unit,
  onSyncRules: () -> Unit,
  onOpenUrl: (String) -> Unit,
) {
  val latest = updateState.latestRelease
  Card(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(20.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border =
      BorderStroke(
        1.dp,
        if (updateState.updateAvailable) MaterialTheme.colorScheme.primary.copy(alpha = 0.8f)
        else MaterialTheme.colorScheme.outline.copy(alpha = 0.55f),
      ),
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
          imageVector = Icons.Rounded.CloudDownload,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
        )
        Column(modifier = Modifier.weight(1f)) {
          Text("GitHub 更新・ルール同期", style = MaterialTheme.typography.titleMedium)
          Text(
            text = "${GitHubUpdater.DEFAULT_REPO}（現在 v${BuildConfig.VERSION_NAME}）",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }

      if (latest != null && latest.isNewerThanCurrent) {
        Surface(
          shape = RoundedCornerShape(14.dp),
          color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text(
              text = "最新リリース ${latest.tagName}（${latest.title}）が利用可能です",
              style = MaterialTheme.typography.labelLarge,
              color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            if (latest.notes.isNotBlank()) {
              Text(
                text = latest.notes,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.88f),
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
              )
            }
            Button(
              onClick = { onOpenUrl(latest.apkDownloadUrl ?: latest.releasePageUrl) },
              modifier = Modifier.testTag("open_github_download_button"),
            ) {
              Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text(if (latest.apkDownloadUrl != null) "APKダウンロードを開く" else "リリースページを開く")
            }
          }
        }
      }

      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Button(
          onClick = onCheckUpdate,
          enabled = !updateState.isCheckingRelease,
          modifier = Modifier.testTag("check_github_update_button"),
        ) {
          if (updateState.isCheckingRelease) {
            CircularProgressIndicator(
              modifier = Modifier.size(16.dp),
              strokeWidth = 2.dp,
              color = MaterialTheme.colorScheme.onPrimary,
            )
          } else {
            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
          }
          Spacer(modifier = Modifier.width(6.dp))
          Text("更新を確認")
        }

        OutlinedButton(
          onClick = onSyncRules,
          enabled = !updateState.isSyncingRules,
          modifier = Modifier.testTag("sync_github_rules_button"),
        ) {
          if (updateState.isSyncingRules) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
          } else {
            Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
          }
          Spacer(modifier = Modifier.width(6.dp))
          Text("ルール取得")
        }

        OutlinedButton(
          onClick = { onOpenUrl(GitHubUpdater.RELEASES_URL) },
          modifier = Modifier.testTag("open_github_releases_button"),
        ) {
          Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("Releases")
        }
      }

      if (!updateState.statusMessage.isNullOrBlank()) {
        Text(
          text = updateState.statusMessage,
          style = MaterialTheme.typography.bodySmall,
          color =
            if (updateState.updateAvailable) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      Text(
        text = "※ APKの直接インストールは行わず、ブラウザでダウンロードページを開きます。スキップ/除外語句やルールはリポジトリの main/rules.json から再インストールなしで反映できます。",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

