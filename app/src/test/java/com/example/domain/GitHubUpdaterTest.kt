package com.example.domain

import com.example.data.BlockMatchField
import com.example.data.BlockPatternCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GitHubUpdaterTest {

  @Test
  fun compareVersionsHandlesPrefixesAndMultiDigitSegments() {
    assertTrue(GitHubUpdater.compareVersions("v1.14", "1.13") > 0)
    assertTrue(GitHubUpdater.compareVersions("v1.20", "1.9") > 0)
    assertTrue(GitHubUpdater.compareVersions("2.0.0", "1.99.9") > 0)
    assertEquals(0, GitHubUpdater.compareVersions("v1.14.0", "1.14"))
    assertTrue(GitHubUpdater.compareVersions("1.13", "1.14") < 0)
  }

  @Test
  fun parseLatestReleasePrefersDebugApkAsset() {
    val json =
      """
      {
        "tag_name": "v1.15",
        "name": "SkipTap v1.15",
        "body": "Trima update",
        "html_url": "https://github.com/harunobushishido-boop/SkipTap/releases/tag/v1.15",
        "published_at": "2026-12-26T12:00:00Z",
        "assets": [
          {"name": "skiptap-release.apk", "browser_download_url": "https://github.com/harunobushishido-boop/SkipTap/releases/download/v1.15/skiptap-release.apk"},
          {"name": "skiptap-debug.apk", "browser_download_url": "https://github.com/harunobushishido-boop/SkipTap/releases/download/v1.15/skiptap-debug.apk"}
        ]
      }
      """.trimIndent()
    val info = GitHubUpdater.parseLatestReleaseJson(json, "1.14").getOrThrow()
    assertTrue(info.isNewerThanCurrent)
    assertEquals("1.15", info.versionName)
    assertEquals("2026-12-26", info.publishedAt)
    assertEquals(
      "https://github.com/harunobushishido-boop/SkipTap/releases/download/v1.15/skiptap-debug.apk",
      info.apkDownloadUrl,
    )

    val older = GitHubUpdater.parseLatestReleaseJson(json, "1.15").getOrThrow()
    assertFalse(older.isNewerThanCurrent)
  }

  @Test
  fun parseRemoteRulesSupportsLightweightJson() {
    val json =
      """
      {
        "skipKeywords": ["Skip button", "スキップする"],
        "blockedKeywords": ["インストール"],
        "customBlockRules": [
          {"pattern": "ad_install_btn", "category": "DOWNLOAD_REDIRECT", "matchField": "RESOURCE_ID", "enabled": true}
        ]
      }
      """.trimIndent()
    val payload = GitHubUpdater.parseRemoteRulesJson(json).getOrThrow()
    assertTrue(payload.skipKeywords.contains("Skip button"))
    assertTrue(payload.blockedKeywords.contains("インストール"))
    assertEquals(1, payload.customBlockRules.size)
    assertEquals(BlockPatternCategory.DOWNLOAD_REDIRECT, payload.customBlockRules[0].category)
    assertEquals(BlockMatchField.RESOURCE_ID, payload.customBlockRules[0].matchField)
  }
}
