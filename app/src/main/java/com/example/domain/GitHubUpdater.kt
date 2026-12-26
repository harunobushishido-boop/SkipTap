package com.example.domain

import com.example.data.BlockMatchField
import com.example.data.BlockPatternCategory
import com.example.data.CustomBlockRule
import com.example.data.SettingsBackupCodec
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONObject

data class GitHubReleaseInfo(
  val tagName: String,
  val versionName: String,
  val title: String,
  val notes: String,
  val releasePageUrl: String,
  val apkDownloadUrl: String?,
  val publishedAt: String,
  val isNewerThanCurrent: Boolean,
)

data class RemoteRulesPayload(
  val skipKeywords: Set<String>,
  val blockedKeywords: Set<String>,
  val customBlockRules: List<CustomBlockRule>,
)

data class RemoteRulesSyncSummary(
  val addedSkipKeywords: Int,
  val addedBlockedKeywords: Int,
  val addedRules: Int,
)

object GitHubUpdater {
  const val DEFAULT_REPO = "harunobushishido-boop/SkipTap"
  const val REPO_URL = "https://github.com/$DEFAULT_REPO"
  const val RELEASES_URL = "$REPO_URL/releases"
  const val LATEST_RELEASE_API = "https://api.github.com/repos/$DEFAULT_REPO/releases/latest"
  const val RAW_RULES_URL = "https://raw.githubusercontent.com/$DEFAULT_REPO/main/rules.json"

  private const val CONNECT_TIMEOUT_MS = 8_000
  private const val READ_TIMEOUT_MS = 8_000

  fun normalizeVersion(raw: String): String {
    return raw
      .trim()
      .removePrefix("v")
      .removePrefix("V")
      .substringBefore('-')
      .substringBefore('+')
      .trim()
  }

  /**
   * Returns positive if [remote] > [current], 0 if equal, negative if older.
   */
  fun compareVersions(remote: String, current: String): Int {
    val remoteParts =
      normalizeVersion(remote)
        .split('.')
        .map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
    val currentParts =
      normalizeVersion(current)
        .split('.')
        .map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
    val maxLen = maxOf(remoteParts.size, currentParts.size)
    for (i in 0 until maxLen) {
      val r = remoteParts.getOrElse(i) { 0 }
      val c = currentParts.getOrElse(i) { 0 }
      if (r != c) return r.compareTo(c)
    }
    return 0
  }

  fun parseLatestReleaseJson(rawJson: String, currentVersion: String): Result<GitHubReleaseInfo> {
    return runCatching {
      val root = JSONObject(rawJson.trim())
      val tag = root.optString("tag_name", "").trim()
      require(tag.isNotEmpty()) { "リリース情報の tag_name が空です" }

      val versionName = normalizeVersion(tag).ifEmpty { tag }
      val title = root.optString("name", "").trim().ifEmpty { tag }
      val notes = root.optString("body", "").trim().take(600)
      val htmlUrl = root.optString("html_url", RELEASES_URL).trim().ifEmpty { RELEASES_URL }
      val publishedAt = root.optString("published_at", "").trim().take(10)

      var apkUrl: String? = null
      val assets = root.optJSONArray("assets")
      if (assets != null) {
        for (i in 0 until assets.length()) {
          val asset = assets.optJSONObject(i) ?: continue
          val name = asset.optString("name", "").lowercase()
          val url = asset.optString("browser_download_url", "").trim()
          if (name.endsWith(".apk") && url.startsWith("https://")) {
            apkUrl = url
            if (name.contains("debug")) break
          }
        }
      }

      val isNewer = compareVersions(versionName, currentVersion) > 0
      GitHubReleaseInfo(
        tagName = tag,
        versionName = versionName,
        title = title,
        notes = notes,
        releasePageUrl = htmlUrl,
        apkDownloadUrl = apkUrl,
        publishedAt = publishedAt,
        isNewerThanCurrent = isNewer,
      )
    }
  }

  fun parseRemoteRulesJson(rawJson: String): Result<RemoteRulesPayload> {
    return runCatching {
      val trimmed = rawJson.trim()
      require(trimmed.isNotEmpty()) { "rules.json が空です" }
      val root = JSONObject(trimmed)

      // Accept full SkipTap backup JSON as well as lightweight rules.json
      if (root.has("settings")) {
        val imported = SettingsBackupCodec.importFromJson(trimmed).getOrThrow()
        return@runCatching RemoteRulesPayload(
          skipKeywords = imported.customSkipKeywords,
          blockedKeywords = imported.customBlockedKeywords,
          customBlockRules = imported.customBlockRules,
        )
      }

      fun readStringSet(vararg keys: String): Set<String> {
        val out = linkedSetOf<String>()
        for (key in keys) {
          val arr = root.optJSONArray(key) ?: continue
          for (i in 0 until arr.length()) {
            val item = arr.optString(i, "").trim()
            if (item.isNotEmpty()) out.add(item)
          }
        }
        return out
      }

      val rules = buildList {
        val arr = root.optJSONArray("customBlockRules")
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
                id = obj.optString("id").ifBlank { "gh_rule_${pattern.hashCode()}_$i" },
                pattern = pattern,
                category = category,
                matchField = matchField,
                enabled = obj.optBoolean("enabled", true),
                hitCount = 0,
                createdAtMs = System.currentTimeMillis(),
                isLearnedFromTrap = false,
              )
            )
          }
        }
      }.take(100)

      RemoteRulesPayload(
        skipKeywords = readStringSet("skipKeywords", "customSkipKeywords"),
        blockedKeywords = readStringSet("blockedKeywords", "customBlockedKeywords"),
        customBlockRules = rules,
      )
    }
  }

  fun fetchLatestRelease(currentVersion: String): Result<GitHubReleaseInfo> {
    return httpGet(
      urlString = LATEST_RELEASE_API,
      acceptHeader = "application/vnd.github+json",
      userAgent = "SkipTap/$currentVersion",
      notFoundMessage = "GitHub Releases にまだ公開バージョンがありません",
    ).fold(
      onSuccess = { body -> parseLatestReleaseJson(body, currentVersion) },
      onFailure = { Result.failure(it) },
    )
  }

  fun fetchRemoteRules(currentVersion: String): Result<RemoteRulesPayload> {
    return httpGet(
      urlString = RAW_RULES_URL,
      acceptHeader = "application/json, text/plain",
      userAgent = "SkipTap/$currentVersion",
      notFoundMessage = "リポジトリに rules.json がまだ配置されていません",
    ).fold(
      onSuccess = { body -> parseRemoteRulesJson(body) },
      onFailure = { Result.failure(it) },
    )
  }

  private fun httpGet(
    urlString: String,
    acceptHeader: String,
    userAgent: String,
    notFoundMessage: String,
  ): Result<String> {
    var conn: HttpURLConnection? = null
    return try {
      val url = URL(urlString)
      conn =
        (url.openConnection() as HttpURLConnection).apply {
          requestMethod = "GET"
          connectTimeout = CONNECT_TIMEOUT_MS
          readTimeout = READ_TIMEOUT_MS
          instanceFollowRedirects = true
          setRequestProperty("Accept", acceptHeader)
          setRequestProperty("User-Agent", userAgent)
        }
      val code = conn.responseCode
      when (code) {
        in 200..299 -> {
          val text = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
          Result.success(text)
        }
        HttpURLConnection.HTTP_NOT_FOUND -> Result.failure(IOException(notFoundMessage))
        HttpURLConnection.HTTP_FORBIDDEN ->
          Result.failure(IOException("GitHub API の回数制限中です。しばらく待ってから再試行してください"))
        else -> Result.failure(IOException("GitHub 取得エラー (HTTP $code)"))
      }
    } catch (e: IOException) {
      Result.failure(IOException(e.message ?: "ネットワークに接続できませんでした", e))
    } catch (t: Throwable) {
      Result.failure(IOException("通信中にエラーが発生しました: ${t.message ?: "不明なエラー"}", t))
    } finally {
      try {
        conn?.disconnect()
      } catch (_: Throwable) {
      }
    }
  }
}
