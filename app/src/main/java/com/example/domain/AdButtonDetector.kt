package com.example.domain

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import com.example.data.AppSettings
import com.example.data.BlockMatchField
import com.example.data.BlockPatternCategory
import com.example.data.CloseButtonMode
import com.example.data.CustomBlockRule
import com.example.data.FilterMode
import com.example.data.LearnedTrapZone
import com.example.data.RedirectGuardMode
import kotlin.math.abs

data class NodeRect(val left: Int, val top: Int, val right: Int, val bottom: Int) {
  val width: Int get() = (right - left).coerceAtLeast(0)
  val height: Int get() = (bottom - top).coerceAtLeast(0)
  val centerX: Int get() = (left + right) / 2
  val centerY: Int get() = (top + bottom) / 2
  val area: Long get() = width.toLong() * height.toLong()

  fun intersects(other: NodeRect): Boolean {
    return left < other.right && right > other.left && top < other.bottom && bottom > other.top
  }
}

data class UiNodeSnapshot(
  val id: Int,
  val className: String,
  val viewIdResourceName: String,
  val text: String,
  val contentDescription: String,
  val bounds: NodeRect,
  val isClickable: Boolean,
  val isEnabled: Boolean,
  val isVisibleToUser: Boolean,
  val isEditable: Boolean,
  val parentId: Int?,
  val childIds: List<Int>,
)

enum class CandidateKind {
  SKIP_BUTTON,
  VERIFIED_CLOSE_BUTTON,
  TRIMA_ACTION,
}

data class TapCandidate(
  val nodeId: Int,
  val clickableNodeId: Int?,
  val kind: CandidateKind,
  val label: String,
  val bounds: NodeRect,
  val score: Int,
  val useGestureTap: Boolean = false,
  val actionTag: String = "",
)

data class BlockedFakeCandidate(
  val label: String,
  val reason: String,
  val bounds: NodeRect,
)

data class DetectionEvaluation(
  val bestCandidate: TapCandidate?,
  val blockedFakeCloses: List<BlockedFakeCandidate>,
  val adContextDetected: Boolean,
  val countdownDetected: Boolean = false,
  val matchedBlockRuleIds: Set<String> = emptySet(),
)

data class PatternPreviewResult(
  val isBlocked: Boolean,
  val matchedCandidateKind: CandidateKind?,
  val summary: String,
  val matchedRule: CustomBlockRule? = null,
)

data class RevealTouchAction(
  val x: Float,
  val y: Float,
  val useMicroSwipe: Boolean,
)

object AdButtonDetector {

  private val builtInSkipKeywords =
    setOf(
      "skip",
      "skip ad",
      "skip ads",
      "skip video",
      "skip this ad",
      "skip button",
      "skip to next",
      "skip to end",
      "skipad",
      "skip_ad",
      "スキップ",
      "スキップする",
      "今すぐスキップ",
      "広告をスキップ",
      "動画をスキップ",
      ">>",
      ">|",
      "⏭",
      "⏩",
    )

  private val arrowSkipSymbols =
    setOf(
      "→",
      "➔",
      "➜",
      "➞",
      "➡",
      "➤",
      "➢",
      "➣",
      "⇨",
      "⇒",
      "⟶",
      "⇢",
      ">",
      "›",
      "»",
      "＞",
      "≫",
      "〉",
      "》",
      "▶",
      "▸",
      "►",
      "▷",
      "▹",
    )

  private val skipWithArrowRegex =
    Regex(
      """^(?:[>›»＞≫→➔➜➞➡➤▶▸►❯❱⟩⇥⏭⏩|]+\s*)?skip(?:\s+(?:ad|ads|video|this\s+ad|button))?(?:\s*[>›»＞≫→➔➜➞➡➤▶▸►❯❱⟩⇥⏭⏩|]+)*$"""
    )

  private val cornerArrowDescKeywords =
    listOf(
      "next",
      "forward",
      "arrow",
      "chevron",
      "skip_arrow",
      "right_arrow",
      "advance",
      "右矢印",
      "矢印",
      "次へ",
    )

  private val cornerArrowResIdHints =
    listOf(
      "skip_arrow",
      "arrow_skip",
      "btn_next",
      "next_btn",
      "iv_next",
      "next_icon",
      "next_ad",
      "ad_next",
      "interstitial_next",
      "fb_next",
      "meta_next",
      "btn_forward",
      "forward_btn",
      "right_arrow",
      "arrow_right",
      "chevron_right",
      "ic_next",
      "ic_forward",
    )

  private val cornerArrowExcludeWords =
    listOf(
      "back",
      "prev",
      "previous",
      "left",
      "戻る",
      "前へ",
      "mute",
      "unmute",
      "sound",
      "volume",
      "info",
      "adchoices",
      "ad_choices",
    )

  private val skipResourceIdHints =
    listOf(
      "ytp_skip_ad_button",
      "exo_skip",
      "ia_tv_skip_button",
      "tt_video_ad_skip",
      "tt_top_skip",
      "tt_splash_skip",
      "al_skip",
      "mbridge_video_common_skip",
      "pangle_skip",
      "unity_ads_skip",
      "fb_skip",
      "fan_skip",
      "meta_skip",
      "skip_ad_btn",
      "btn_skip_ad",
      "skip_button",
      "skip_control",
      "skip_view",
      "btn_skip",
      "skip_icon",
      "ic_skip",
      "icon_skip",
      "iv_skip",
      "img_skip",
      "tv_skip",
      "ad_skip",
      "video_skip",
      "skip_ad",
      "skip_text",
      "skip_container",
    )

  private val closeSymbols =
    setOf(
      "×",
      "✕",
      "✖",
      "✗",
      "✘",
      "╳",
      "⨉",
      "⨯",
      "❌",
      "❎",
      "ⓧ",
      "Ⓧ",
      "⊗",
      "⊘",
      "[×]",
      "[x]",
      "(×)",
      "(x)",
    )

  private val closePhrases =
    setOf(
      "close",
      "close ad",
      "close ads",
      "close button",
      "close dialog",
      "close interstitial",
      "close video",
      "close_ad",
      "close-ad",
      "close_icon",
      "close-icon",
      "close_btn",
      "close-btn",
      "ad close",
      "close x",
      "close (x)",
      "閉じる",
      "広告を閉じる",
      "この広告を閉じる",
      "広告を終了",
      "動画を終了",
      "閉じるボタン",
      "画面を閉じる",
      "×閉じる",
      "× 閉じる",
      "閉じる×",
      "閉じる ×",
      "とじる",
      "dismiss",
      "no thanks",
    )

  private val closeResourceIdHints =
    listOf(
      "close_btn",
      "btn_close",
      "ad_close",
      "close_button",
      "closebutton",
      "closebtn",
      "close_container",
      "close_layout",
      "close_view",
      "close_img",
      "close_circle",
      "circle_close",
      "iv_close",
      "img_close",
      "close_icon",
      "icon_close",
      "interstitial_close",
      "dismiss_btn",
      "btn_dismiss",
      "dismiss_button",
      "ia_close_button",
      "mbridge_iv_close",
      "mbridge_windvane_close",
      "al_close_button",
      "tt_titlebar_close",
      "unity_ads_close",
      "vungle_close",
    )

  private val closeResourceIdExcludedWords =
    listOf(
      "disclose",
      "enclose",
      "close_app",
      "closeapp",
      "close_account",
      "closeaccount",
      "closed_caption",
      "close_captions",
      "closet",
    )

  private val unlabeledCornerExcludeKeywords =
    listOf(
      "mute",
      "unmute",
      "sound",
      "volume",
      "audio",
      "speaker",
      "voice",
      "adchoices",
      "ad_choices",
      "privacy",
      "policy",
      "info",
      "about",
      "help",
      "faq",
      "setting",
      "menu",
      "more",
      "share",
      "favorite",
      "like",
      "bookmark",
      "profile",
      "account",
      "search",
      "shop",
      "store",
      "cart",
      "install",
      "download",
      "play",
      "pause",
      "replay",
      "refresh",
      "back",
      "previous",
      "広告",
      "ad_badge",
      "adbadge",
      "ad_tag",
      "adtag",
      "choice",
      "sponsor",
      "label",
      "badge",
      "ⓘ",
      "?",
      "？",
      "question",
      "tooltip",
      "guide",
      "rule",
      "ルール",
      "ヘルプ",
      "説明",
      "遊び方",
    )

  private val keyboardPackageHints =
    listOf(
      "inputmethod",
      "gboard",
      "keyboard",
      "simeji",
      "honeyboard",
      "swiftkey",
      "atok",
      "flick",
      "wnn",
      "openwnn",
      "mozc",
    )

  private val keyboardNodeHints =
    listOf(
      "keyboard",
      "key_pos",
      "inputview",
      "input_view",
      "candidates",
      "suggestion",
      "softkey",
      "ime_",
      "emoji_picker",
    )

  private val countdownPatterns =
    listOf(
      Regex("""[1-9]\d*\s*秒後"""),
      Regex("""あと\s*[1-9]\d*(?:\s*(?:秒|s\b|sec)|\s*$)""", RegexOption.IGNORE_CASE),
      Regex("""残り\s*[1-9]\d*(?:\s*(?:秒|s\b|sec)|\s*$)""", RegexOption.IGNORE_CASE),
      Regex("""skip\s+in\s+[1-9]\d*""", RegexOption.IGNORE_CASE),
      Regex("""reward\s+in\s+[1-9]\d*""", RegexOption.IGNORE_CASE),
      Regex("""^[1-9]\d*\s*[s秒]$""", RegexOption.IGNORE_CASE),
    )

  private val bareNumberCountdownRegex = Regex("""^[1-9]\d*$""")

  // Unambiguous CTA / store-redirect words (avoid generic layout names like "open", "store", "sponsored")
  private val ctaDangerKeywords =
    listOf(
      "install",
      "download",
      "get it",
      "play now",
      "buy now",
      "learn more",
      "google play",
      "app store",
      "インストール",
      "ダウンロード",
      "今すぐ入手",
      "アプリを入手",
      "無料ダウンロード",
      "詳しくはこちら",
      "詳細はこちら",
      "もっと見る",
      "公式サイト",
      "購入する",
      "詳細",
    )

  private val adContextIndicators =
    listOf(
      "adchoices",
      "ad_choices",
      "広告",
      "sponsored",
      "ads served by meta",
      "served by meta",
      "audience network",
      "ad 1 of",
      "ad 2 of",
      "ad 3 of",
      "skip ad",
      "広告をスキップ",
      "広告を閉じる",
      "interstitial",
      "rewarded",
      "ad_container",
      "unityads",
      "applovin",
      "vungle",
      "ironsource",
      "pangle",
      "mbridge",
      "admob",
    )

  private val metaAdCounterRegex = Regex("""\bad\s*[1-9]\d*\s*of\s*[1-9]\d*\b""", RegexOption.IGNORE_CASE)

  private val browserAndStorePackages =
    setOf(
      "com.android.vending",
      "com.sec.android.app.samsungapps",
      "com.huawei.appmarket",
      "com.amazon.venezia",
      "com.android.chrome",
      "com.chrome.beta",
      "com.chrome.dev",
      "com.sec.android.app.sbrowser",
      "org.mozilla.firefox",
      "org.mozilla.fenix",
      "com.microsoft.emmx",
      "com.brave.browser",
      "com.opera.browser",
      "com.opera.mini.native",
      "com.duckduckgo.mobile.android",
      "com.vivaldi.browser",
      "com.kiwibrowser.browser",
      "jp.co.yahoo.android.ybrowser",
      "com.android.browser",
      "com.android.intentresolver",
    )

  private val launcherKeywords =
    listOf("launcher", "trebuchet", "nexuslauncher", "quickstep", "home", "miui.home")

  private val inAppBrowserToolbarIds =
    listOf(
      "url_bar",
      "location_bar",
      "omnibox",
      "customtabs",
      "custom_tabs",
      "in_app_browser",
      "toolbar_url",
      "address_bar",
      "browser_url",
      "webview_url",
    )

  private val inAppBrowserToolbarTexts =
    listOf(
      "chrome で開く",
      "chromeで開く",
      "ブラウザで開く",
      "play.google.com/store",
    )

  private val urlTextRegex = Regex("""^https?://[a-z0-9.-]+\.[a-z]{2,}.*""", RegexOption.IGNORE_CASE)

  fun isKeyboardPackage(packageName: String): Boolean {
    return keyboardPackageHints.any { packageName.contains(it, ignoreCase = true) }
  }

  private val knownTrimaPackages =
    setOf(
      "jp.co.incrementp.milemobile",
      "com.geo_technologies.walking",
      "jp.co.incrementp.walking",
      "com.geotechnologies.walking",
      "jp.co.incrementp.trima",
    )

  fun isTrimaPackage(packageName: String): Boolean {
    if (packageName.isBlank()) return false
    val lower = packageName.lowercase()
    if (knownTrimaPackages.contains(lower)) return true
    if (lower.contains("trima") || lower.contains("milemobile")) return true
    return lower.contains("walking") &&
      (lower.contains("geo_technologies") ||
        lower.contains("geotechnologies") ||
        lower.contains("incrementp"))
  }

  fun shouldMonitorPackage(packageName: String, ownPackageName: String, settings: AppSettings): Boolean {
    if (packageName.isBlank() || packageName == ownPackageName) return false
    if (packageName == "com.android.systemui" || packageName == "android") return false
    if (isKeyboardPackage(packageName)) return false
    return when (settings.filterMode) {
      FilterMode.TRIMA_ONLY -> isTrimaPackage(packageName)
      FilterMode.ALL_APPS -> true
      FilterMode.WHITELIST -> settings.selectedPackages.contains(packageName)
      FilterMode.BLACKLIST -> !settings.selectedPackages.contains(packageName)
    }
  }

  fun isBrowserOrStorePackage(packageName: String): Boolean {
    return browserAndStorePackages.contains(packageName) ||
      packageName.contains("browser", ignoreCase = true)
  }

  fun isLauncherPackage(packageName: String): Boolean {
    return launcherKeywords.any { packageName.contains(it, ignoreCase = true) }
  }

  fun shouldAutoReturnOnPackageChange(
    previousHostPackage: String,
    newForegroundPackage: String,
    ownPackageName: String,
    settings: AppSettings,
    lastAdOrTapElapsedMs: Long,
  ): Boolean {
    if (settings.redirectGuardMode == RedirectGuardMode.OFF) return false
    if (newForegroundPackage.isBlank() || newForegroundPackage == ownPackageName) return false
    if (previousHostPackage.isBlank() || previousHostPackage == newForegroundPackage) return false
    if (isLauncherPackage(previousHostPackage)) return false
    if (isBrowserOrStorePackage(previousHostPackage)) return false
    if (!isBrowserOrStorePackage(newForegroundPackage)) return false
    if (!shouldMonitorPackage(previousHostPackage, ownPackageName, settings)) return false

    return when (settings.redirectGuardMode) {
      RedirectGuardMode.ALWAYS_GUARD_HOST_APP -> true
      RedirectGuardMode.AFTER_AD_OR_TAP -> lastAdOrTapElapsedMs in 0L..15_000L
      RedirectGuardMode.OFF -> false
    }
  }

  private fun normalizeJapaneseText(input: String): String {
    if (input.isBlank()) return ""
    val sb = StringBuilder(input.length)
    for (ch in input) {
      when {
        ch.isWhitespace() || ch == '\u3000' -> continue
        ch in '\uFF01'..'\uFF5E' -> sb.append((ch.code - 0xFEE0).toChar().lowercaseChar())
        ch == '\u2212' || ch == '\u2013' || ch == '\u2014' -> sb.append('-')
        else -> sb.append(ch.lowercaseChar())
      }
    }
    return sb.toString()
  }

  private val trimaCapsuleAmountRegex =
    Regex("""(?<!\d)\d{2,3}\+?(?:マイル|pt|ポイント|個)?(?:で|を)?(?:カプセル|ガチャ|獲得|ゲット|受取|受け取)""")

  private val trimaWatchVideoWithTargetRegex =
    Regex("""(?:動画|広告|cm)(?:を)?(?:見|み|視聴)(?:て|る|で)?.*(?:カプセル|獲得|ゲット|マイル|ガチャ|タンク|\d+\+?)""")

  private val trimaWatchByVideoRegex =
    Regex("""(?:動画|広告|cm)(?:で|の)(?:カプセル|ガチャ|獲得|ゲット|マイル|\d+\+?)""")

  private val trimaRewardResultHeaderRegex =
    Regex("""^(?:(?:計|合計)\d+.*獲得[!！]?|\d+(?:マイル|pt|ポイント|個)?獲得[!！])$""")

  private val trimaBareGachaRegex =
    Regex("""^ガチャ(?:ガチャ)?(?:\(\d+\)|×\d+|\d+回|[!！])?$""")

  private fun isTrimaWatchCapsuleMatch(
    norm: String,
    trustedTrimaContext: Boolean,
    allowAdWordTrigger: Boolean = false,
  ): Boolean {
    if (norm.isBlank()) return false
    if (trimaRewardResultHeaderRegex.matches(norm) || norm.startsWith("計") || norm.startsWith("合計")) {
      return false
    }
    if (norm.contains("見ない") || norm.contains("見ていない") || norm.contains("視聴しない")) {
      return false
    }
    val watchVideo =
      norm.contains("動画を見て") ||
        norm.contains("動画を見る") ||
        norm.contains("動画をみて") ||
        norm.contains("動画をみる") ||
        norm.contains("動画視聴") ||
        norm.contains("動画を再生")
    val watchAdOrCm =
      allowAdWordTrigger &&
        (norm.contains("広告を見て") ||
          norm.contains("広告を見る") ||
          norm.contains("広告をみて") ||
          norm.contains("広告をみる") ||
          norm.contains("広告視聴") ||
          norm.contains("cmを見て") ||
          norm.contains("cmを見る") ||
          norm.contains("cmをみて") ||
          norm.contains("cmをみる") ||
          norm.contains("cm視聴"))
    if (watchVideo || watchAdOrCm) {
      if (
        trimaWatchVideoWithTargetRegex.containsMatchIn(norm) ||
          (trustedTrimaContext && norm.length <= 32)
      ) {
        return true
      }
    }
    if (trimaWatchByVideoRegex.containsMatchIn(norm)) {
      val usesAdOrCmOnly = !norm.contains("動画")
      if (!usesAdOrCmOnly || allowAdWordTrigger) {
        return true
      }
    }
    if (
      norm.contains("60+カプセル獲得") ||
        Regex("""\d+\+?(?:マイル|pt|ポイント|個)?で?カプセル(?:を)?(?:獲得|ゲット|受取|受け取)""").containsMatchIn(norm)
    ) {
      return true
    }
    if (trustedTrimaContext) {
      if (trimaCapsuleAmountRegex.containsMatchIn(norm) && norm.length <= 28) {
        return true
      }
      if (
        (norm.contains("60+") || norm.contains("+60") || norm.contains("60")) &&
          (norm.contains("獲得") ||
            norm.contains("ゲット") ||
            norm.contains("カプセル") ||
            norm.contains("マイル") ||
            norm.contains("ガチャ")) &&
          norm.length <= 26
      ) {
        return true
      }
      if (
        norm.length <= 24 &&
          (norm.contains("カプセルを獲得") ||
            norm.contains("カプセルをゲット") ||
            norm.contains("カプセル獲得") ||
            norm.contains("カプセルを受け取") ||
            norm.contains("カプセル受取") ||
            norm.contains("カプセルを開") ||
            norm.contains("動画でカプセル"))
      ) {
        return true
      }
    }
    return false
  }

  private fun isTrimaStartGachaMatch(
    norm: String,
    trustedTrimaContext: Boolean,
    cyRatio: Float,
    className: String,
    hasClickableTarget: Boolean,
  ): Boolean {
    if (norm.isBlank() || norm.length > 26) return false
    if (
      norm.contains("ガチャを引") ||
        norm.contains("ガチャをひ") ||
        norm.contains("ガチャ引く") ||
        norm.contains("ガチャひく") ||
        norm.contains("ガチャを回") ||
        norm.contains("ガチャをまわ") ||
        norm.contains("ガチャ回す") ||
        norm.contains("ガチャまわす") ||
        norm.contains("ガチャに挑戦") ||
        norm.contains("ガチャに挑") ||
        norm.contains("ガチャを始め") ||
        norm.contains("ガチャをはじめ") ||
        norm.contains("ガチャスタート") ||
        norm.contains("ガチャ開始") ||
        norm.contains("動画でガチャ") ||
        norm.contains("動画を見てガチャ") ||
        norm.contains("無料でガチャ") ||
        norm.contains("無料ガチャ") ||
        norm.contains("今すぐガチャ") ||
        norm.contains("もう一回ガチャ") ||
        norm.contains("もう1回ガチャ") ||
        norm.contains("ガチャる") ||
        norm.contains("ガチャする") ||
        norm.contains("ガチャをやる") ||
        norm.contains("ガチャガチャ") ||
        norm.contains("カプセルガチャ") ||
        norm.contains("カプセルを回") ||
        norm.contains("カプセルをまわ") ||
        norm.contains("カプセルを引") ||
        norm.contains("カプセルをひ")
    ) {
      return true
    }
    if (
      trustedTrimaContext &&
        trimaBareGachaRegex.matches(norm) &&
        cyRatio in 0.14f..0.88f &&
        (hasClickableTarget || className.contains("Button", ignoreCase = true) || norm.contains("ガチャガチャ") || norm.length <= 8)
    ) {
      return true
    }
    return false
  }

  private fun hasTrimaHomeScreenIndicators(nodes: Map<Int, UiNodeSnapshot>): Boolean {
    return nodes.values.any { n ->
      if (!n.isVisibleToUser) return@any false
      val norm = normalizeJapaneseText("${n.text} ${n.contentDescription}")
      norm.contains("マイページ") ||
        norm.contains("歩数") ||
        norm.contains("動画を見て") ||
        norm.contains("60+獲得") ||
        norm.contains("60獲得") ||
        norm.contains("60を獲得") ||
        norm.contains("カプセルを獲得") ||
        norm.contains("ガチャwチャンス") ||
        norm.contains("ガチャガチャ") ||
        norm.contains("再チャレンジ") ||
        norm.contains("獲得！") ||
        norm.contains("トランプ")
    }
  }

  fun isInAppExternalLandingPage(
    nodes: Map<Int, UiNodeSnapshot>,
    currentPackage: String,
    screenHeight: Int,
    settings: AppSettings,
    lastAdOrTapElapsedMs: Long,
  ): Boolean {
    if (settings.redirectGuardMode == RedirectGuardMode.OFF) return false
    if (isBrowserOrStorePackage(currentPackage) || isLauncherPackage(currentPackage)) return false
    val withinWindow =
      settings.redirectGuardMode == RedirectGuardMode.ALWAYS_GUARD_HOST_APP ||
        lastAdOrTapElapsedMs in 0L..15_000L
    if (!withinWindow) return false

    // Never misclassify Trima's own home, capsule, reward, or card screens as an external browser page
    if (isTrimaPackage(currentPackage) && hasTrimaHomeScreenIndicators(nodes)) {
      return false
    }

    val toolbarBottomLimit = (screenHeight * 0.18f).toInt().coerceAtLeast(180)
    val maxToolbarTextHeight = (screenHeight * 0.12f).toInt().coerceAtLeast(120)
    return nodes.values.any { node ->
      if (!node.isVisibleToUser || node.bounds.width <= 4 || node.bounds.height <= 4) return@any false
      val resIdLower = node.viewIdResourceName.lowercase()
      if (inAppBrowserToolbarIds.any { hint -> resIdLower.contains(hint) }) return@any true

      if (node.bounds.top <= toolbarBottomLimit && !node.isEditable && node.bounds.height <= maxToolbarTextHeight) {
        val textLower = "${node.text} ${node.contentDescription}".lowercase()
        if (inAppBrowserToolbarTexts.any { hint -> textLower.contains(hint) }) return@any true
        val trimmedText = node.text.trim()
        if (urlTextRegex.matches(trimmedText)) return@any true
      }
      false
    }
  }

  private const val MAX_SNAPSHOT_NODES = 900
  private const val MAX_SNAPSHOT_DEPTH = 36

  private fun safeRecycle(node: AccessibilityNodeInfo?) {
    if (node == null) return
    try {
      @Suppress("DEPRECATION")
      node.recycle()
    } catch (_: Throwable) {
    }
  }

  fun captureSnapshot(root: AccessibilityNodeInfo?): Map<Int, UiNodeSnapshot> {
    if (root == null) return emptyMap()
    val result = LinkedHashMap<Int, UiNodeSnapshot>()
    var nextId = 1

    fun traverse(node: AccessibilityNodeInfo, parentId: Int?, depth: Int): Int? {
      if (depth > MAX_SNAPSHOT_DEPTH || result.size >= MAX_SNAPSHOT_NODES) return null
      val myId = nextId++
      val rect = Rect()
      try {
        node.getBoundsInScreen(rect)
      } catch (_: Throwable) {
        return null
      }

      val className = try { node.className?.toString().orEmpty() } catch (_: Throwable) { "" }
      val viewId = try { node.viewIdResourceName.orEmpty() } catch (_: Throwable) { "" }
      val text = try { node.text?.toString().orEmpty() } catch (_: Throwable) { "" }
      val desc = try { node.contentDescription?.toString().orEmpty() } catch (_: Throwable) { "" }
      val clickable = try { node.isClickable } catch (_: Throwable) { false }
      val enabled = try { node.isEnabled } catch (_: Throwable) { false }
      val visible = try { node.isVisibleToUser } catch (_: Throwable) { false }
      val editable = try { node.isEditable } catch (_: Throwable) { false }
      val childCount = try { node.childCount.coerceIn(0, 64) } catch (_: Throwable) { 0 }

      val childIds = mutableListOf<Int>()
      for (i in 0 until childCount) {
        if (result.size >= MAX_SNAPSHOT_NODES) break
        val child = try { node.getChild(i) } catch (_: Throwable) { null } ?: continue
        try {
          val childId = traverse(child, myId, depth + 1)
          if (childId != null) childIds.add(childId)
        } finally {
          safeRecycle(child)
        }
      }
      result[myId] =
        UiNodeSnapshot(
          id = myId,
          className = className,
          viewIdResourceName = viewId,
          text = text,
          contentDescription = desc,
          bounds = NodeRect(rect.left, rect.top, rect.right, rect.bottom),
          isClickable = clickable,
          isEnabled = enabled,
          isVisibleToUser = visible,
          isEditable = editable,
          parentId = parentId,
          childIds = childIds,
        )
      return myId
    }

    try {
      traverse(root, null, 0)
    } catch (_: Throwable) {
    }
    return result
  }

  fun findClickableNode(root: AccessibilityNodeInfo?, targetSnapshotId: Int): AccessibilityNodeInfo? {
    if (root == null) return null
    var nextId = 1
    var found: AccessibilityNodeInfo? = null

    fun traverse(node: AccessibilityNodeInfo, depth: Int): Boolean {
      if (depth > MAX_SNAPSHOT_DEPTH || nextId > MAX_SNAPSHOT_NODES + 1) return false
      val myId = nextId++
      if (myId == targetSnapshotId) {
        found =
          try {
            @Suppress("DEPRECATION")
            AccessibilityNodeInfo.obtain(node)
          } catch (_: Throwable) {
            null
          }
        return true
      }
      val childCount = try { node.childCount.coerceIn(0, 64) } catch (_: Throwable) { 0 }
      for (i in 0 until childCount) {
        val child = try { node.getChild(i) } catch (_: Throwable) { null } ?: continue
        try {
          if (traverse(child, depth + 1)) return true
        } finally {
          safeRecycle(child)
        }
      }
      return false
    }

    try {
      traverse(root, 0)
    } catch (_: Throwable) {
    }
    return found
  }

  fun isAdLoadingWaitScreen(nodes: Map<Int, UiNodeSnapshot>): Boolean {
    var hasLoadingText = false
    var hasErrorOrFinish = false
    for (node in nodes.values) {
      if (!node.isVisibleToUser) continue
      val norm = "${node.text} ${node.contentDescription}".replace(Regex("\\s+"), "").lowercase()
      if (norm.contains("広告を読み込み中") || norm.contains("広告を再生開始中")) {
        hasLoadingText = true
      }
      if (
        norm.contains("完了しませんでした") ||
          norm.contains("終了してください") ||
          norm.contains("再生に失敗") ||
          norm.contains("エラー")
      ) {
        hasErrorOrFinish = true
      }
    }
    return hasLoadingText && !hasErrorOrFinish
  }

  fun isTrimaPlainCardFallbackEligible(nodes: Map<Int, UiNodeSnapshot>): Boolean {
    if (nodes.isEmpty()) return false
    val multiplierLabelRegex = Regex("""^[×x]\d+$""", RegexOption.IGNORE_CASE)
    var hasNonCardScreenChrome = false
    var hasAnyButtonText = false
    var hasMultiplierPreview = false
    var hasCardPrompt = false
    var hasWebViewOrVideo = false
    for (node in nodes.values) {
      if (!node.isVisibleToUser) continue
      val cls = node.className.lowercase()
      if (
        cls.contains("webview") ||
          cls.contains("videoview") ||
          cls.contains("playerview") ||
          cls.contains("surfaceview") ||
          cls.contains("textureview")
      ) {
        hasWebViewOrVideo = true
      }
      val norm = "${node.text} ${node.contentDescription}".replace(Regex("\\s+"), "").lowercase()
      val combinedLower = "${node.text} ${node.contentDescription} ${node.viewIdResourceName}".lowercase()
      if (multiplierLabelRegex.matches(norm)) {
        hasMultiplierPreview = true
      }
      if (
        norm.contains("トランプ") ||
          norm.contains("カードを選") ||
          norm.contains("カードを1枚") ||
          norm.contains("好きなカード") ||
          norm.contains("どれか1枚")
      ) {
        hasCardPrompt = true
      }
      if (
        adContextIndicators.any { combinedLower.contains(it) } ||
          ctaDangerKeywords.any { combinedLower.contains(it) } ||
          norm.contains("動画を見て") ||
          norm.contains("マイページ") ||
          norm.contains("歩数") ||
          norm.contains("広告を読み込み中") ||
          norm.contains("獲得！") ||
          norm.contains("ガチャwチャンス") ||
          norm.contains("再チャレンジ") ||
          norm.contains("閉じる") ||
          norm.contains("とじる") ||
          norm.contains("友達にシェア") ||
          norm.contains("広告")
      ) {
        hasNonCardScreenChrome = true
      }
      if (node.isClickable && norm.length >= 2) {
        hasAnyButtonText = true
      }
    }
    if (hasNonCardScreenChrome || hasAnyButtonText || hasMultiplierPreview) return false
    if (!hasCardPrompt && (hasWebViewOrVideo || nodes.size > 14)) return false
    return true
  }

  fun evaluate(
    nodes: Map<Int, UiNodeSnapshot>,
    screenWidth: Int,
    screenHeight: Int,
    density: Float,
    settings: AppSettings,
    imeVisible: Boolean = false,
    imeTopY: Int? = null,
    activePackage: String = "",
    inAdContextHint: Boolean = false,
    recentTrimaRetryHint: Boolean = false,
    isCoordinateTrapped: (centerX: Int, centerY: Int) -> Boolean = { _, _ -> false },
    randomCardPicker: (count: Int) -> Int = { count -> kotlin.random.Random.nextInt(count) },
  ): DetectionEvaluation {
    if (nodes.isEmpty() || screenWidth <= 0 || screenHeight <= 0) {
      return DetectionEvaluation(null, emptyList(), adContextDetected = false, countdownDetected = false)
    }

    // Do not tap × or touch-to-reveal while Trima's ad-loading dialog ("広告を読み込み中です...") is waiting
    if (isAdLoadingWaitScreen(nodes)) {
      return DetectionEvaluation(null, emptyList(), adContextDetected = false, countdownDetected = false)
    }

    val candidates = mutableListOf<TapCandidate>()
    val blockedFakes = mutableListOf<BlockedFakeCandidate>()
    val matchedRuleIds = mutableSetOf<String>()
    var adContextDetected = inAdContextHint
    var countdownDetected = false
    val screenArea = screenWidth.toLong() * screenHeight.toLong()
    val effectiveImeTopY =
      when {
        imeTopY != null && imeTopY > 0 -> imeTopY
        imeVisible -> (screenHeight * 0.48f).toInt()
        else -> Int.MAX_VALUE
      }

    val normalizedCustomSkips =
      settings.customSkipKeywords.map { it.trim().lowercase() }.filter { it.isNotEmpty() }
    val normalizedBlocked =
      settings.customBlockedKeywords.map { it.trim().lowercase() }.filter { it.isNotEmpty() }

    val hasTrimaHomeChrome =
      isTrimaPackage(activePackage) && hasTrimaHomeScreenIndicators(nodes)
    val hasVideoOrWebViewSurface =
      nodes.values.any { n ->
        if (!n.isVisibleToUser) return@any false
        val cls = n.className.lowercase()
        (cls.contains("videoview") ||
          cls.contains("surfaceview") ||
          cls.contains("textureview") ||
          cls.contains("playerview") ||
          cls.contains("webview")) &&
          n.bounds.area > (screenArea * 0.35f).toLong()
      }
    val metaAdContext =
      nodes.values.any { n ->
        if (!n.isVisibleToUser) return@any false
        val combined = "${n.text} ${n.contentDescription}".lowercase()
        combined.contains("ads served by meta") ||
          combined.contains("served by meta") ||
          combined.contains("audience network") ||
          metaAdCounterRegex.containsMatchIn(combined)
      }
    if (metaAdContext) {
      adContextDetected = true
    }

    if (hasVideoOrWebViewSurface) {
      adContextDetected = true
    } else if (
      nodes.values.any { n ->
        if (!n.isVisibleToUser) return@any false
        val combined = "${n.text} ${n.contentDescription} ${n.viewIdResourceName}".lowercase()
        adContextIndicators.any { combined.contains(it) }
      }
    ) {
      adContextDetected = true
    }

    val trimaResultModalContext =
      !hasVideoOrWebViewSurface &&
        nodes.values.any { n ->
          if (!n.isVisibleToUser) return@any false
          val norm = normalizeJapaneseText("${n.text} ${n.contentDescription}")
          norm.contains("獲得！") ||
            norm.contains("獲得!") ||
            norm.contains("獲得しました") ||
            norm.contains("友達にシェア") ||
            norm.contains("結果をシェア") ||
            norm.contains("xでシェア") ||
            norm.contains("倍になった")
        }

    // Allow blank × detection on Trima's share-result modal even when home-tab labels remain visible beneath the overlay.
    val trimaShareResultModalContext =
      isTrimaPackage(activePackage) &&
        !hasVideoOrWebViewSurface &&
        nodes.values.any { n ->
          if (!n.isVisibleToUser) return@any false
          val norm = normalizeJapaneseText("${n.text} ${n.contentDescription}")
          norm.contains("友達にシェア") ||
            norm.contains("結果をシェア") ||
            norm.contains("xでシェア")
        }

    // Bare digits (e.g. "20", "60", "100" earned miles or tank badges on Trima screens)
    // must NOT be mistaken for an ad countdown timer unless a video/WebView ad is active or we are outside Trima.
    val allowBareNumberCountdown =
      hasVideoOrWebViewSurface || (!isTrimaPackage(activePackage) && !trimaResultModalContext)

    for (node in nodes.values) {
      if (!node.isVisibleToUser || !node.isEnabled || node.isEditable) continue
      if (node.bounds.width <= 4 || node.bounds.height <= 4) continue
      if (node.bounds.centerX !in 0..screenWidth || node.bounds.centerY !in 0..screenHeight) continue
      if (isKeyboardNode(node, nodes)) continue
      if (imeVisible && node.bounds.bottom >= effectiveImeTopY) continue

      val rawText = node.text.trim()
      val rawDesc = node.contentDescription.trim()
      val rawResId = node.viewIdResourceName.trim()
      val lowerText = rawText.lowercase()
      val lowerDesc = rawDesc.lowercase()
      val lowerResId = rawResId.lowercase()
      val combinedLower = "$lowerText $lowerDesc $lowerResId"

      if (adContextIndicators.any { combinedLower.contains(it) }) {
        adContextDetected = true
      }

      // Fullscreen video / WebView ad canvas also signals an active ad/player context
      val isVideoOrAdSurface =
        (node.className.contains("VideoView", ignoreCase = true) ||
          node.className.contains("SurfaceView", ignoreCase = true) ||
          node.className.contains("TextureView", ignoreCase = true) ||
          node.className.contains("PlayerView", ignoreCase = true)) &&
          node.bounds.area > (screenArea * 0.45f).toLong()
      if (isVideoOrAdSurface) {
        adContextDetected = true
      }

      if (normalizedBlocked.any { combinedLower.contains(it) }) continue
      if (
        isCountdownText(lowerText, allowBareNumberCountdown) ||
          isCountdownText(lowerDesc, allowBareNumberCountdown)
      ) {
        adContextDetected = true
        countdownDetected = true
        continue
      }

      // 1. Check Skip Buttons FIRST (high reliability, high priority)
      val inTopRightSkipCorner =
        node.bounds.centerX >= (screenWidth * 0.66f).toInt() &&
          node.bounds.centerY <= (screenHeight * 0.26f).toInt() &&
          node.bounds.width <= (screenWidth * 0.28f).toInt() &&
          node.bounds.height <= (screenHeight * 0.14f).toInt()
      val allowCornerArrowOnScreen =
        !hasTrimaHomeChrome || hasVideoOrWebViewSurface || isInsideWebView(node, nodes)
      val isArrowSkipInCorner =
        inTopRightSkipCorner &&
          allowCornerArrowOnScreen &&
          matchesCornerArrowLabel(lowerText, lowerDesc, lowerResId)
      val isResIdSkipMatch = skipResourceIdHints.any { lowerResId.contains(it) }
      val isTextSkipMatch =
        matchesSkipKeyword(lowerText, normalizedCustomSkips) ||
          matchesSkipKeyword(lowerDesc, normalizedCustomSkips)
      val isSkipMatch = isTextSkipMatch || isResIdSkipMatch || isArrowSkipInCorner

      if (isSkipMatch) {
        val clickableTarget = resolveSmallClickableAncestor(node, nodes, screenWidth, screenHeight)
        val tapBounds = clickableTarget?.bounds ?: node.bounds
        val nodeSubtree = collectSubtreeText(node, nodes).lowercase()
        val parentSubtree = clickableTarget?.let { collectSubtreeText(it, nodes).lowercase() }.orEmpty()

        if (
          isCountdownText(nodeSubtree, allowBareNumberCountdown) ||
            isCountdownText(parentSubtree, allowBareNumberCountdown) ||
            nodeSubtree.contains("秒後") ||
            nodeSubtree.contains("残り") ||
            parentSubtree.contains("秒後") ||
            parentSubtree.contains("残り")
        ) {
          adContextDetected = true
          countdownDetected = true
          continue
        }

        if (
          hasDirectDangerCta(node) ||
            ctaDangerKeywords.any { nodeSubtree.contains(it) || parentSubtree.contains(it) }
        ) {
          blockedFakes.add(
            BlockedFakeCandidate(
              label = rawText.ifEmpty { rawDesc }.ifEmpty { rawResId },
              reason = "CTA/誘導キーワードを含むためスキップ除外",
              bounds = node.bounds,
            )
          )
          continue
        }

        val customRuleSkipMatch =
          matchCustomBlockRuleOnNode(node, clickableTarget, nodes, settings.customBlockRules)
        if (customRuleSkipMatch != null) {
          matchedRuleIds.add(customRuleSkipMatch.id)
          blockedFakes.add(
            BlockedFakeCandidate(
              label = rawText.ifEmpty { rawDesc }.ifEmpty { rawResId.ifEmpty { "Skip" } },
              reason = "学習ルール(${customRuleSkipMatch.category.displayName}): 「${customRuleSkipMatch.pattern}」",
              bounds = tapBounds,
            )
          )
          continue
        }

        // Blank-label resource-ID matches must be compact and near an edge (never giant wrappers)
        if (!isTextSkipMatch && !isArrowSkipInCorner && isResIdSkipMatch) {
          val wRatio = tapBounds.width.toFloat() / screenWidth
          val hRatio = tapBounds.height.toFloat() / screenHeight
          val isCompactCornerWrapper = wRatio <= 0.35f && hRatio <= 0.12f
          val isWrapperId =
            lowerResId.contains("overlay") ||
              lowerResId.contains("root") ||
              ((lowerResId.contains("container") ||
                lowerResId.contains("layout") ||
                lowerResId.contains("wrapper")) &&
                !isCompactCornerWrapper)
          if (isWrapperId || !isNearEdge(tapBounds, screenWidth, screenHeight)) {
            continue
          }
        }

        val useGesture = clickableTarget == null || isInsideWebView(node, nodes)

        if (
          settings.learnTrapCoordinates &&
            isCoordinateTrapped(tapBounds.centerX, tapBounds.centerY)
        ) {
          blockedFakes.add(
            BlockedFakeCandidate(
              label = rawText.ifEmpty { rawDesc }.ifEmpty { "Skip" },
              reason = "トラップ学習済み座標のためスキップ除外",
              bounds = tapBounds,
            )
          )
          continue
        }

        if (tapBounds.area > (screenArea * 0.16f).toLong()) {
          blockedFakes.add(
            BlockedFakeCandidate(
              label = rawText.ifEmpty { rawDesc },
              reason = "クリック領域が画面の16%を超えるためスキップ除外",
              bounds = tapBounds,
            )
          )
          continue
        }

        val baseScore = if (settings.prioritizeSkipButtons) 1000 else 600
        val textBonus =
          if (lowerText.contains("skip") || lowerText.contains("スキップ") || lowerText == ">>") 140
          else 70
        val resIdBonus = if (isResIdSkipMatch) 50 else 0
        val edgeBonus = if (isNearEdge(tapBounds, screenWidth, screenHeight)) 50 else 0
        candidates.add(
          TapCandidate(
            nodeId = node.id,
            clickableNodeId = clickableTarget?.id,
            kind = CandidateKind.SKIP_BUTTON,
            label = rawText.ifEmpty { rawDesc }.ifEmpty { "Skip" },
            bounds = tapBounds,
            score = baseScore + textBonus + resIdBonus + edgeBonus,
            useGestureTap = useGesture,
          )
        )
        adContextDetected = true
        continue
      }

      // 2. Check Close (×) Buttons with smart anti-fake-× verification
      val nodeWRatio = node.bounds.width.toFloat() / screenWidth
      val nodeHRatio = node.bounds.height.toFloat() / screenHeight
      val isCompactCloseWrapper = nodeWRatio <= 0.35f && nodeHRatio <= 0.14f
      val isWrapperCloseId =
        (lowerResId.contains("container") ||
          lowerResId.contains("layout") ||
          lowerResId.contains("wrapper")) &&
          !isCompactCloseWrapper
      val resIdCloseMatch = !isWrapperCloseId && matchesCloseResourceId(lowerResId)
      val textOrDescCloseMatch =
        matchesCloseTextOrDesc(lowerText, node.bounds, screenHeight, imeVisible) ||
          matchesCloseTextOrDesc(lowerDesc, node.bounds, screenHeight, imeVisible)

      if (textOrDescCloseMatch || resIdCloseMatch) {
        adContextDetected = true
        val label = rawText.ifEmpty { rawDesc }.ifEmpty { "×" }

        if (settings.closeButtonMode == CloseButtonMode.SKIP_ONLY_NO_CLOSE) {
          blockedFakes.add(
            BlockedFakeCandidate(
              label = label,
              reason = "「スキップのみ」モードにより×ボタンをスキップ",
              bounds = node.bounds,
            )
          )
          continue
        }

        if (
          settings.learnTrapCoordinates &&
            isCoordinateTrapped(node.bounds.centerX, node.bounds.centerY)
        ) {
          blockedFakes.add(
            BlockedFakeCandidate(
              label = label,
              reason = "偽×警戒: 過去に広告外へ遷移した学習済みトラップ座標",
              bounds = node.bounds,
            )
          )
          continue
        }

        val isTextCloseButton = isPhraseCloseButton(lowerText) || isPhraseCloseButton(lowerDesc)
        val fakeReason =
          detectFakeCloseReason(
            node = node,
            nodes = nodes,
            isTextCloseButton = isTextCloseButton,
            screenWidth = screenWidth,
            screenHeight = screenHeight,
            density = density,
            allowModalCloseZone = trimaResultModalContext,
          )

        if (fakeReason != null) {
          blockedFakes.add(
            BlockedFakeCandidate(label = label, reason = fakeReason, bounds = node.bounds)
          )
          continue
        }

        val smallClickable = resolveSmallClickableAncestor(node, nodes, screenWidth, screenHeight)
        val customRuleCloseMatch =
          matchCustomBlockRuleOnNode(node, smallClickable, nodes, settings.customBlockRules)
        if (customRuleCloseMatch != null) {
          matchedRuleIds.add(customRuleCloseMatch.id)
          blockedFakes.add(
            BlockedFakeCandidate(
              label = label,
              reason = "学習ルール(${customRuleCloseMatch.category.displayName}): 「${customRuleCloseMatch.pattern}」",
              bounds = node.bounds,
            )
          )
          continue
        }

        if (smallClickable != null && hasDirectDangerCta(smallClickable)) {
          blockedFakes.add(
            BlockedFakeCandidate(
              label = label,
              reason = "偽×警戒: 親ボタンにインストール/購入誘導文言を含む",
              bounds = smallClickable.bounds,
            )
          )
          continue
        }

        val effectiveBounds =
          if (node.bounds.width >= 10 && node.bounds.height >= 10) node.bounds
          else smallClickable?.bounds ?: node.bounds

        // If inside WebView or no small clickable ancestor (e.g., clickable WebView/banner root),
        // tap the verified small corner × coordinate directly via dispatchGesture instead of rejecting!
        val insideWebView = isInsideWebView(node, nodes)
        val useGesture = smallClickable == null || insideWebView
        val tapBounds = if (useGesture || effectiveBounds.width >= 10) effectiveBounds else smallClickable?.bounds ?: effectiveBounds

        val cornerBonus = computeCornerScore(tapBounds, screenWidth, screenHeight)
        val resIdBonus = if (resIdCloseMatch) 80 else 0
        val clickableBonus = if (smallClickable != null) 40 else 0
        candidates.add(
          TapCandidate(
            nodeId = node.id,
            clickableNodeId = smallClickable?.id,
            kind = CandidateKind.VERIFIED_CLOSE_BUTTON,
            label = label,
            bounds = tapBounds,
            score = 400 + cornerBonus + resIdBonus + clickableBonus,
            useGestureTap = useGesture,
          )
        )
      }
    }

    // Only allow unlabeled top-right corner close on Trima's own reward result popup ("計 20 獲得！"),
    // NEVER during video ads where corner overlays (mute / ⓘ / ad click layers) trigger redirects!
    if (
      candidates.isEmpty() &&
        !countdownDetected &&
        trimaResultModalContext &&
        !imeVisible &&
        settings.closeButtonMode == CloseButtonMode.STRICT_VERIFIED_CLOSE
    ) {
      findUnlabeledCornerCloseCandidate(
        nodes = nodes,
        screenWidth = screenWidth,
        screenHeight = screenHeight,
        density = density,
        settings = settings,
        isCoordinateTrapped = isCoordinateTrapped,
        allowBlankOnTrimaShareModal = trimaShareResultModalContext,
      )?.let { candidates.add(it) }
    }

    // Meta Audience Network "Ad 1 of 2" often renders an icon-only circular ▶| skip button in the top-right corner.
    if (
      candidates.isEmpty() &&
        !countdownDetected &&
        metaAdContext &&
        !imeVisible
    ) {
      findMetaCornerSkipCandidate(
        nodes = nodes,
        screenWidth = screenWidth,
        screenHeight = screenHeight,
        density = density,
        settings = settings,
        isCoordinateTrapped = isCoordinateTrapped,
      )?.let { candidates.add(it) }
    }

    // Never tap any Close (×) button while an ad countdown timer is still active on screen
    if (countdownDetected) {
      candidates.removeAll { it.kind == CandidateKind.VERIFIED_CLOSE_BUTTON }
    }

    if (settings.trimaAutoPlayEnabled && !imeVisible) {
      val trimaCandidate =
        evaluateTrimaActions(
          nodes = nodes,
          screenWidth = screenWidth,
          screenHeight = screenHeight,
          settings = settings,
          activePackage = activePackage,
          recentTrimaRetryHint = recentTrimaRetryHint,
          adContextActive = adContextDetected || countdownDetected,
          hasSkipOrCloseCandidate = candidates.isNotEmpty(),
          isCoordinateTrapped = isCoordinateTrapped,
          randomCardPicker = randomCardPicker,
        )
      if (trimaCandidate != null) {
        if (trimaCandidate.actionTag == "retry" || trimaCandidate.actionTag == "watch_capsule") {
          // On Trima's own dialogs/home screen ("ガチャWチャンスに挑戦" or "動画を見て 60+ 獲得"),
          // never let a bottom banner's × or dialog's 閉じる block the primary Trima action!
          candidates.removeAll { it.kind == CandidateKind.VERIFIED_CLOSE_BUTTON }
        } else if (trimaCandidate.actionTag == "collect_mileage") {
          candidates.removeAll {
            it.kind == CandidateKind.VERIFIED_CLOSE_BUTTON &&
              it.bounds.centerY > (screenHeight * 0.70f).toInt()
          }
        }
        val allowOverBottomBannerSkip =
          trimaCandidate.actionTag == "watch_capsule" &&
            trimaCandidate.score >= 460 &&
            candidates.all {
              it.kind != CandidateKind.SKIP_BUTTON || it.bounds.centerY > (screenHeight * 0.70f).toInt()
            }
        if (candidates.none { it.kind == CandidateKind.SKIP_BUTTON } || allowOverBottomBannerSkip) {
          if (allowOverBottomBannerSkip) {
            candidates.removeAll { it.kind == CandidateKind.SKIP_BUTTON }
          }
          candidates.add(trimaCandidate)
        }
      }
    }

    val best = candidates.maxByOrNull { it.score }
    return DetectionEvaluation(
      bestCandidate = best,
      blockedFakeCloses = blockedFakes,
      adContextDetected = adContextDetected,
      countdownDetected = countdownDetected,
      matchedBlockRuleIds = matchedRuleIds,
    )
  }

  private fun evaluateTrimaActions(
    nodes: Map<Int, UiNodeSnapshot>,
    screenWidth: Int,
    screenHeight: Int,
    settings: AppSettings,
    activePackage: String,
    recentTrimaRetryHint: Boolean,
    adContextActive: Boolean,
    hasSkipOrCloseCandidate: Boolean,
    isCoordinateTrapped: (centerX: Int, centerY: Int) -> Boolean,
    randomCardPicker: (count: Int) -> Int,
  ): TapCandidate? {
    val screenArea = screenWidth.toLong() * screenHeight.toLong()
    val inTrimaApp = isTrimaPackage(activePackage)
    val multiplierLabelRegex = Regex("""^[×x]\d+$""", RegexOption.IGNORE_CASE)

    var hasTrimaMainNavOrHome = false
    var hasCloseButtonText = false
    var hasMultiplierPreviewText = false
    var hasRetryButtonText = false
    var cardGameContextText = false
    var hasAdIndicatorOrCta = false
    var hasVideoSurface = false
    var hasLargeWebView = false

    for (n in nodes.values) {
      if (!n.isVisibleToUser) continue
      val norm = normalizeJapaneseText("${n.text} ${n.contentDescription}")
      val combinedLower = "${n.text} ${n.contentDescription} ${n.viewIdResourceName}".lowercase()
      val cls = n.className.lowercase()
      if (
        (cls.contains("videoview") ||
          cls.contains("playerview") ||
          cls.contains("surfaceview") ||
          cls.contains("textureview")) &&
          n.bounds.area > (screenArea * 0.20f).toLong()
      ) {
        hasVideoSurface = true
      }
      if (cls.contains("webview") && n.bounds.area > (screenArea * 0.35f).toLong()) {
        hasLargeWebView = true
      }
      val matchedBlock = matchCustomBlockRuleOnNode(n, null, nodes, settings.customBlockRules)
      if (
        adContextIndicators.any { combinedLower.contains(it) } ||
          ctaDangerKeywords.any { combinedLower.contains(it) } ||
          (matchedBlock != null && matchedBlock.category != BlockPatternCategory.FAKE_CLOSE)
      ) {
        hasAdIndicatorOrCta = true
      }
      if (
        norm.contains("トランプ") ||
          (norm.contains("10倍") &&
            (norm.contains("カード") || norm.contains("選") || norm.contains("どれか") || norm.contains("チャンス") || norm.contains("チャレンジ"))) ||
          norm.contains("カードを選") ||
          norm.contains("カードを1枚") ||
          norm.contains("好きなカード") ||
          norm.contains("どれか1枚")
      ) {
        cardGameContextText = true
      }
      if (
        norm.contains("動画を見て") ||
          norm.contains("動画を見る") ||
          norm.contains("マイページ") ||
          norm.contains("歩数") ||
          norm.contains("タンク") ||
          norm.contains("マイル") ||
          norm.contains("カプセル") ||
          norm.contains("ガチャガチャ") ||
          norm.contains("60+") ||
          norm.contains("60獲得") ||
          norm.contains("60を獲得") ||
          norm.contains("ログインボーナス") ||
          (norm.contains("あと") && norm.contains("回獲得"))
      ) {
        hasTrimaMainNavOrHome = true
      }
      if (norm == "閉じる" || norm == "とじる") {
        hasCloseButtonText = true
      }
      if (multiplierLabelRegex.matches(norm)) {
        hasMultiplierPreviewText = true
      }
      if (
        !norm.contains("しない") &&
          (norm.contains("再チャレンジ") || norm.contains("ガチャwチャンス") || norm.contains("wチャンスに挑戦"))
      ) {
        hasRetryButtonText = true
      }
    }

    val hasAdOrCtaScreen =
      adContextActive ||
        hasAdIndicatorOrCta ||
        hasVideoSurface ||
        (!cardGameContextText && hasLargeWebView)

    // 1. Check 10x Card Random Game FIRST ONLY when no ad/CTA/video screen is active
    if (
      settings.trimaAutoCardGame &&
        !hasAdOrCtaScreen &&
        !hasCloseButtonText &&
        !hasRetryButtonText &&
        !hasMultiplierPreviewText
    ) {
      val cleanGridContext =
        recentTrimaRetryHint &&
          !hasTrimaMainNavOrHome &&
          !hasSkipOrCloseCandidate

      if (cardGameContextText || cleanGridContext) {
        val explicitCardButtons = mutableListOf<TapCandidate>()
        val visualCardTiles = mutableListOf<UiNodeSnapshot>()

        for (node in nodes.values) {
          if (!node.isVisibleToUser || !node.isEnabled || node.isEditable) continue
          if (node.bounds.width <= 4 || node.bounds.height <= 4) continue
          if (node.bounds.centerX !in 0..screenWidth || node.bounds.centerY !in 0..screenHeight) continue
          if (isKeyboardNode(node, nodes)) continue

          val combinedText = collectSubtreeText(node, nodes)
          val norm = combinedText.replace(Regex("\\s+"), "").lowercase()
          val lowerCombined = combinedText.lowercase()
          if (
            ctaDangerKeywords.any { lowerCombined.contains(it) } ||
              adContextIndicators.any { lowerCombined.contains(it) } ||
              matchCustomBlockRuleOnNode(node, null, nodes, settings.customBlockRules) != null
          ) {
            continue
          }

          // Explicit labeled card button or start button (exclude non-clickable instruction headers)
          val clickable =
            if (node.isClickable) node
            else resolveSmallClickableAncestor(node, nodes, screenWidth, screenHeight)
          val isInstructionHeader =
            norm.contains("選ぼう") ||
              norm.contains("選んで") ||
              norm.contains("してください") ||
              norm.contains("タップして") ||
              norm.contains("引いて") ||
              norm.contains("！") ||
              norm.contains("。")
          val nodeCombinedLower =
            "${node.text} ${node.contentDescription} ${node.viewIdResourceName} ${clickable?.viewIdResourceName.orEmpty()} ${clickable?.contentDescription.orEmpty()}".lowercase()
          val isQuestionOrHelpLabel = norm == "?" || norm == "？"
          val isHelpOrInfoNode =
            isQuestionOrHelpLabel ||
              nodeCombinedLower.contains("help") ||
              nodeCombinedLower.contains("faq") ||
              nodeCombinedLower.contains("info") ||
              nodeCombinedLower.contains("question") ||
              nodeCombinedLower.contains("tooltip") ||
              nodeCombinedLower.contains("guide") ||
              nodeCombinedLower.contains("rule") ||
              nodeCombinedLower.contains("ヘルプ") ||
              nodeCombinedLower.contains("ルール") ||
              nodeCombinedLower.contains("説明") ||
              nodeCombinedLower.contains("遊び方") ||
              nodeCombinedLower.contains("詳細")
          val targetBounds = clickable?.bounds ?: node.bounds

          if (
            cardGameContextText &&
              norm.isNotEmpty() &&
              norm.length <= 20 &&
              !isInstructionHeader &&
              !isHelpOrInfoNode &&
              (clickable != null || isInsideWebView(node, nodes)) &&
              !norm.contains("閉じる") &&
              !norm.contains("スキップ") &&
              !norm.contains("キャンセル") &&
              !norm.contains("やめる") &&
              !norm.contains("ルール") &&
              !norm.contains("詳細") &&
              (norm == "カード" ||
                norm == "トランプ" ||
                norm.contains("カードを引") ||
                norm.contains("トランプを引") ||
                norm.contains("カードを選") ||
                norm.contains("トランプを選") ||
                (norm.contains("10倍") && (norm.contains("カード") || norm.contains("トランプ") || norm.contains("選") || norm.contains("引"))))
          ) {
            val bounds = targetBounds
            if (bounds.area <= (screenArea * 0.40f).toLong() &&
              (!settings.learnTrapCoordinates || !isCoordinateTrapped(bounds.centerX, bounds.centerY))
            ) {
              explicitCardButtons.add(
                TapCandidate(
                  nodeId = node.id,
                  clickableNodeId = clickable?.id,
                  kind = CandidateKind.TRIMA_ACTION,
                  label = combinedText.ifEmpty { "10倍トランプ" },
                  bounds = bounds,
                  score = 385,
                  useGestureTap = clickable == null,
                  actionTag = "card_game",
                )
              )
            }
          }

          // Visual card tiles in the middle playfield (supports clickable or WebView/ImageView 4x3 cards)
          val allowNonClickableImageTile =
            (cardGameContextText || recentTrimaRetryHint) &&
              (node.className.contains("Image", ignoreCase = true) || isInsideWebView(node, nodes))
          if (node.isClickable || allowNonClickableImageTile) {
            val wRatio = node.bounds.width.toFloat() / screenWidth
            val hRatio = node.bounds.height.toFloat() / screenHeight
            val cyRatio = node.bounds.centerY.toFloat() / screenHeight
            val isCardSized =
              wRatio in 0.11f..0.46f &&
                hRatio in 0.065f..0.42f &&
                cyRatio in 0.18f..0.84f
            val notControlButton =
              !norm.contains("閉じる") &&
                !norm.contains("スキップ") &&
                !norm.contains("再チャレンジ") &&
                !norm.contains("ガチャwチャンス") &&
                !norm.contains("動画を見て") &&
                !norm.contains("戻る") &&
                !norm.contains("設定") &&
                !norm.contains("ヘルプ") &&
                !norm.contains("ルール") &&
                !isHelpOrInfoNode &&
                !multiplierLabelRegex.matches(norm) &&
                norm.length <= 12
            if (
              isCardSized &&
                notControlButton &&
                (!settings.learnTrapCoordinates || !isCoordinateTrapped(node.bounds.centerX, node.bounds.centerY))
            ) {
              visualCardTiles.add(node)
            }
          }
        }

        if (explicitCardButtons.isNotEmpty()) {
          val distinct = explicitCardButtons.distinctBy { "${it.bounds.centerX},${it.bounds.centerY}" }
          val chosenIndex = randomCardPicker(distinct.size).coerceIn(0, distinct.lastIndex)
          return distinct[chosenIndex]
        }

        // Deduplicate nested wrappers inside the same card bounds and filter out outliers
        val distinctTiles =
          visualCardTiles
            .filter { tile ->
              visualCardTiles.none { other ->
                other.id != tile.id &&
                  other.parentId == tile.id &&
                  other.bounds.area >= tile.bounds.area * 0.7f
              }
            }
            .distinctBy { "${it.bounds.centerX / 20},${it.bounds.centerY / 20}" }

        val minTileCount = if (cardGameContextText) 2 else 4
        val uniformTileSizes =
          if (cardGameContextText || distinctTiles.isEmpty()) {
            true
          } else {
            val minW = distinctTiles.minOf { it.bounds.width }.coerceAtLeast(1)
            val maxW = distinctTiles.maxOf { it.bounds.width }
            val minH = distinctTiles.minOf { it.bounds.height }.coerceAtLeast(1)
            val maxH = distinctTiles.maxOf { it.bounds.height }
            maxW <= (minW * 1.45f).toInt() && maxH <= (minH * 1.45f).toInt()
          }

        if (distinctTiles.size in minTileCount..16 && uniformTileSizes) {
          val chosenIndex = randomCardPicker(distinctTiles.size).coerceIn(0, distinctTiles.lastIndex)
          val chosen = distinctTiles[chosenIndex]
          return TapCandidate(
            nodeId = chosen.id,
            clickableNodeId = if (chosen.isClickable) chosen.id else null,
            kind = CandidateKind.TRIMA_ACTION,
            label = "10倍トランプ #${chosenIndex + 1}",
            bounds = chosen.bounds,
            score = 380,
            useGestureTap = !chosen.isClickable,
            actionTag = "card_game",
          )
        }
      }
    }

    // 2. Check "ガチャWチャンスに挑戦" / "再チャレンジ", "ガチャを引く", and "動画を見て60+獲得" buttons
    val actionCandidates = mutableListOf<TapCandidate>()
    for (node in nodes.values) {
      if (!node.isVisibleToUser || !node.isEnabled || node.isEditable) continue
      if (node.bounds.width <= 4 || node.bounds.height <= 4) continue
      if (node.bounds.centerX !in 0..screenWidth || node.bounds.centerY !in 0..screenHeight) continue
      if (isKeyboardNode(node, nodes)) continue

      // Evaluate clickable containers, compact non-clickable button wrappers (split sibling labels), or leaf text
      val isCompactSplitWrapper =
        !node.isClickable &&
          inTrimaApp &&
          !hasVideoSurface &&
          node.childIds.size in 2..6 &&
          node.bounds.area <= (screenArea * 0.14f).toLong() &&
          node.bounds.height <= (screenHeight * 0.16f).toInt()
      val aggregatedText =
        if ((node.isClickable && node.bounds.area <= (screenArea * 0.35f).toLong()) || isCompactSplitWrapper) {
          collectSubtreeText(node, nodes)
        } else {
          "${node.text} ${node.contentDescription}".trim()
        }
      if (aggregatedText.isBlank() || aggregatedText.length > 160) continue

      val lowerAggregated = aggregatedText.lowercase()
      val norm = normalizeJapaneseText(aggregatedText)
      val clickableTarget =
        if (node.isClickable) node
        else resolveTrimaClickableAncestor(node, nodes, screenWidth, screenHeight)
      val preliminaryTarget = clickableTarget ?: node
      val cyRatio = preliminaryTarget.bounds.centerY.toFloat() / screenHeight
      val isNotBottomTab = cyRatio < 0.88f
      val trustedTrimaContext = inTrimaApp || (hasTrimaMainNavOrHome && !hasAdOrCtaScreen)

      val isWatchCapsuleMatch =
        isTrimaWatchCapsuleMatch(
          norm = norm,
          trustedTrimaContext = trustedTrimaContext,
          allowAdWordTrigger = inTrimaApp && !hasVideoSurface,
        )
      val isStartGachaMatch =
        isNotBottomTab &&
          isTrimaStartGachaMatch(
            norm = norm,
            trustedTrimaContext = trustedTrimaContext,
            cyRatio = cyRatio,
            className = node.className,
            hasClickableTarget = clickableTarget != null,
          )
      val isWatchOrGachaPhrase =
        isWatchCapsuleMatch ||
          isStartGachaMatch ||
          norm.contains("ガチャwチャンス") ||
          norm.contains("wチャンスに挑戦") ||
          norm.contains("再チャレンジ")
      if (
        norm.contains("。") ||
          norm.contains("しない") ||
          norm.contains("見ない") ||
          norm.contains("見ていない") ||
          norm.contains("できません") ||
          norm.contains("キャンセル") ||
          norm.contains("やめる") ||
          norm.contains("あとで") ||
          norm.contains("獲得しました") ||
          norm.contains("獲得履歴") ||
          norm.contains("獲得済み") ||
          norm.contains("獲得済") ||
          norm.contains("上限に達") ||
          norm.contains("上限です") ||
          norm.contains("本日の上限") ||
          norm.contains("準備中") ||
          norm.contains("ヘルプ") ||
          norm.contains("ルール") ||
          norm.contains("遊び方") ||
          norm.contains("説明") ||
          norm.contains("履歴") ||
          norm.contains("利用規約") ||
          (norm.contains("挑戦できます") && (clickableTarget == null || !isWatchOrGachaPhrase)) ||
          hasDirectDangerCta(node) ||
          ctaDangerKeywords.any { lowerAggregated.contains(it) }
      ) {
        continue
      }

      val isExplanatorySentence =
        norm.contains("。") ||
          norm.contains("できます") ||
          ((norm.contains("!") || norm.contains("！")) && (!isWatchOrGachaPhrase || norm.length > 32)) ||
          (if (isWatchOrGachaPhrase) norm.length > 38 else norm.length > 26)
      val allowDirectGestureNode =
        clickableTarget == null &&
          trustedTrimaContext &&
          !hasVideoSurface &&
          !isExplanatorySentence &&
          node.bounds.area <= (screenArea * 0.25f).toLong() &&
          node.bounds.centerY < (screenHeight * 0.88f).toInt()
      if (clickableTarget == null && !allowDirectGestureNode) continue
      val effectiveTarget = clickableTarget ?: node
      if (effectiveTarget.bounds.area > (screenArea * 0.35f).toLong()) continue

      val clickableBonus = if (clickableTarget != null) 50 else 0

      val isRetryOrWChance =
        norm.contains("再チャレンジ") ||
          norm.contains("ガチャwチャンス") ||
          norm.contains("wチャンスに挑戦")

      if (settings.trimaAutoRetry && isRetryOrWChance) {
        actionCandidates.add(
          TapCandidate(
            nodeId = node.id,
            clickableNodeId = clickableTarget?.id,
            kind = CandidateKind.TRIMA_ACTION,
            label = aggregatedText,
            bounds = effectiveTarget.bounds,
            score = 480 + clickableBonus,
            useGestureTap = true,
            actionTag = "retry",
          )
        )
        continue
      }

      if (settings.trimaAutoWatchCapsule && isNotBottomTab && !hasVideoSurface && (isWatchCapsuleMatch || isStartGachaMatch)) {
        val baseScore = if (hasTrimaMainNavOrHome || isWatchCapsuleMatch || isStartGachaMatch) 460 else 360
        val capsuleBonus = if (norm.contains("60+") || norm.contains("60") || norm.contains("カプセル") || norm.contains("ガチャ") || norm.contains("動画")) 20 else 0
        actionCandidates.add(
          TapCandidate(
            nodeId = node.id,
            clickableNodeId = clickableTarget?.id,
            kind = CandidateKind.TRIMA_ACTION,
            label = aggregatedText,
            bounds = effectiveTarget.bounds,
            score = baseScore + capsuleBonus + clickableBonus,
            useGestureTap = true,
            actionTag = "watch_capsule",
          )
        )
        continue
      }

      val isCollectMileagePhrase =
        norm == "回収" ||
          norm == "回収する" ||
          norm == "受け取る" ||
          norm == "受取" ||
          norm == "すべて回収" ||
          norm == "まとめて回収" ||
          norm == "すべて受け取る" ||
          norm == "まとめて受け取る" ||
          norm == "チェックイン" ||
          norm.contains("タンクを回収") ||
          norm.contains("タンク回収") ||
          norm.contains("マイルを回収") ||
          norm.contains("マイル回収") ||
          norm.contains("マイルを受け取") ||
          norm.contains("マイルを獲得") ||
          norm.contains("歩数ボーナス") ||
          norm.contains("スタンプを押") ||
          norm.contains("ボーナスを受け取") ||
          (norm.contains("タンク") && (norm.contains("満タン") || norm.contains("回収")))
      val isNotShopOrExchange =
        !norm.contains("交換") &&
          !norm.contains("ショップ") &&
          !norm.contains("購入") &&
          !norm.contains("閉じる") &&
          !norm.contains("とじる") &&
          !norm.contains("戻る") &&
          !norm.contains("設定") &&
          !norm.contains("ガチャ") &&
          !norm.contains("動画") &&
          !norm.contains("招待") &&
          !norm.contains("シェア") &&
          !norm.contains("アンケート")

      if (
        settings.trimaAutoCollectMileage &&
          inTrimaApp &&
          hasTrimaMainNavOrHome &&
          !hasAdOrCtaScreen &&
          isNotBottomTab &&
          cyRatio >= 0.14f &&
          isCollectMileagePhrase &&
          isNotShopOrExchange &&
          norm.length <= 22 &&
          (!settings.learnTrapCoordinates ||
            !isCoordinateTrapped(effectiveTarget.bounds.centerX, effectiveTarget.bounds.centerY)) &&
          matchCustomBlockRuleOnNode(node, clickableTarget, nodes, settings.customBlockRules) == null
      ) {
        actionCandidates.add(
          TapCandidate(
            nodeId = node.id,
            clickableNodeId = clickableTarget?.id,
            kind = CandidateKind.TRIMA_ACTION,
            label = aggregatedText,
            bounds = effectiveTarget.bounds,
            score = 420 + clickableBonus,
            useGestureTap = true,
            actionTag = "collect_mileage",
          )
        )
      }
    }

    if (actionCandidates.isEmpty() && settings.trimaAutoWatchCapsule && inTrimaApp && !hasVideoSurface) {
      findTrimaAnchoredRewardButton(
        nodes = nodes,
        screenWidth = screenWidth,
        screenHeight = screenHeight,
        settings = settings,
      )?.let { return it }
    }

    return actionCandidates.maxByOrNull { it.score }
  }

  private val trimaRemainingCountRegex = Regex("""あと([1-9]\d*)回(?:獲得|ゲット|受取|受け取|挑戦)""")

  private fun findTrimaAnchoredRewardButton(
    nodes: Map<Int, UiNodeSnapshot>,
    screenWidth: Int,
    screenHeight: Int,
    settings: AppSettings,
  ): TapCandidate? {
    var remainingNode: UiNodeSnapshot? = null
    var remainingCount = 0
    val orNodes = mutableListOf<UiNodeSnapshot>()

    for (n in nodes.values) {
      if (!n.isVisibleToUser || n.bounds.width <= 4 || n.bounds.height <= 4) continue
      val norm = normalizeJapaneseText("${n.text} ${n.contentDescription}")
      if (norm.isEmpty()) continue
      val cxRatio = n.bounds.centerX.toFloat() / screenWidth
      if (cxRatio !in 0.25f..0.75f) continue

      val match = trimaRemainingCountRegex.find(norm)
      if (match != null && norm.length <= 24) {
        val cyRatio = n.bounds.centerY.toFloat() / screenHeight
        if (cyRatio in 0.45f..0.86f) {
          remainingNode = n
          remainingCount = match.groupValues[1].toIntOrNull() ?: 1
        }
      } else if (norm == "または") {
        orNodes.add(n)
      }
    }

    val anchor = remainingNode ?: return null
    val orAbove =
      orNodes
        .filter { it.bounds.bottom <= anchor.bounds.top && anchor.bounds.top - it.bounds.bottom <= (screenHeight * 0.25f).toInt() }
        .maxByOrNull { it.bounds.bottom }

    val excludedIdKeywords =
      listOf("banner", "carousel", "challenge", "ad_", "adview", "help", "faq", "info", "question", "close", "cancel", "share", "setting", "shop")

    fun isEligibleRewardButton(n: UiNodeSnapshot, allowTaller: Boolean): Boolean {
      if (!n.isVisibleToUser || !n.isEnabled || !n.isClickable || n.isEditable) return false
      val wRatio = n.bounds.width.toFloat() / screenWidth
      val hRatio = n.bounds.height.toFloat() / screenHeight
      val cxRatio = n.bounds.centerX.toFloat() / screenWidth
      val maxHRatio = if (allowTaller) 0.18f else 0.14f
      if (wRatio < 0.55f || hRatio !in 0.035f..maxHRatio || cxRatio !in 0.35f..0.65f) return false

      val lowerId = n.viewIdResourceName.lowercase()
      if (excludedIdKeywords.any { lowerId.contains(it) }) return false
      val subtreeLower = collectSubtreeText(n, nodes).lowercase()
      if (
        subtreeLower.contains("?") ||
          subtreeLower.contains("？") ||
          subtreeLower.contains("ヘルプ") ||
          subtreeLower.contains("ルール") ||
          subtreeLower.contains("閉じる") ||
          subtreeLower.contains("しない") ||
          ctaDangerKeywords.any { subtreeLower.contains(it) }
      ) {
        return false
      }
      if (matchCustomBlockRuleOnNode(n, n, nodes, settings.customBlockRules) != null) return false
      return true
    }

    // When "または" is shown above "あとN回獲得できます", the button BELOW "または" is the small 15-mile option,
    // while the button directly ABOVE "または" is the 60+ video reward option.
    if (orAbove != null) {
      val maxGapAboveOr = (screenHeight * 0.10f).toInt()
      var bestTop: UiNodeSnapshot? = null
      var bestTopGap = Int.MAX_VALUE
      for (n in nodes.values) {
        if (!isEligibleRewardButton(n, allowTaller = true)) continue
        if (n.bounds.centerY < (screenHeight * 0.35f).toInt()) continue
        if (n.bounds.bottom > orAbove.bounds.top + 12) continue
        val gapAboveOr = orAbove.bounds.top - n.bounds.bottom
        if (gapAboveOr > maxGapAboveOr) continue
        val normalizedGap = gapAboveOr.coerceAtLeast(0)
        if (normalizedGap < bestTopGap) {
          bestTopGap = normalizedGap
          bestTop = n
        }
      }
      val topTarget = bestTop ?: return null
      return TapCandidate(
        nodeId = topTarget.id,
        clickableNodeId = topTarget.id,
        kind = CandidateKind.TRIMA_ACTION,
        label = "動画で60+獲得ボタン (あと${remainingCount}回)",
        bounds = topTarget.bounds,
        score = 510,
        useGestureTap = true,
        actionTag = "watch_capsule",
      )
    }

    // Single-button layout without "または": pick the wide button directly above "あとN回獲得できます".
    val maxGapPx = (screenHeight * 0.12f).toInt()
    var best: UiNodeSnapshot? = null
    var bestGap = Int.MAX_VALUE
    for (n in nodes.values) {
      if (!isEligibleRewardButton(n, allowTaller = false)) continue
      if (n.bounds.bottom > anchor.bounds.top + 12) continue
      val gapAboveAnchor = anchor.bounds.top - n.bounds.bottom
      if (gapAboveAnchor > maxGapPx) continue

      val normalizedGap = gapAboveAnchor.coerceAtLeast(0)
      if (normalizedGap < bestGap) {
        bestGap = normalizedGap
        best = n
      }
    }

    val target = best ?: return null
    return TapCandidate(
      nodeId = target.id,
      clickableNodeId = target.id,
      kind = CandidateKind.TRIMA_ACTION,
      label = "動画/マイル獲得ボタン (あと${remainingCount}回)",
      bounds = target.bounds,
      score = 510,
      useGestureTap = true,
      actionTag = "watch_capsule",
    )
  }

  private fun collectSubtreeText(
    root: UiNodeSnapshot,
    nodes: Map<Int, UiNodeSnapshot>,
  ): String {
    val parts = mutableListOf<String>()
    val queue = ArrayDeque<Pair<Int, Int>>()
    queue.add(root.id to 0)
    var visited = 0
    while (queue.isNotEmpty() && visited < 48) {
      val (id, depth) = queue.removeFirst()
      val n = nodes[id] ?: continue
      visited++
      val t = n.text.trim()
      val d = n.contentDescription.trim()
      if (t.isNotEmpty()) parts.add(t)
      else if (d.isNotEmpty()) parts.add(d)
      if (depth < 8) {
        for (cid in n.childIds) queue.add(cid to depth + 1)
      }
    }
    return parts.distinct().joinToString(" ").trim()
  }

  private fun matchesCornerArrowLabel(
    lowerText: String,
    lowerDesc: String,
    lowerResId: String,
  ): Boolean {
    val cleanText = lowerText.trim(' ', '[', ']', '(', ')')
    val cleanDesc = lowerDesc.trim(' ', '[', ']', '(', ')')
    if (arrowSkipSymbols.contains(cleanText) || arrowSkipSymbols.contains(cleanDesc)) {
      return true
    }
    val combined = "$lowerText $lowerDesc $lowerResId"
    if (
      cornerArrowExcludeWords.any { combined.contains(it) } ||
        ctaDangerKeywords.any { combined.contains(it) }
    ) {
      return false
    }
    if (
      cleanText.isEmpty() &&
        cleanDesc.isNotEmpty() &&
        cleanDesc.length <= 24 &&
        cornerArrowDescKeywords.any { cleanDesc.contains(it) }
    ) {
      return true
    }
    val isWrapperId =
      lowerResId.contains("container") ||
        lowerResId.contains("layout") ||
        lowerResId.contains("wrapper") ||
        lowerResId.contains("overlay") ||
        lowerResId.contains("root")
    if (
      !isWrapperId &&
        cleanText.isEmpty() &&
        cornerArrowResIdHints.any { lowerResId.contains(it) }
    ) {
      return true
    }
    return false
  }

  private fun matchesSkipKeyword(value: String, customSkips: List<String>): Boolean {
    if (value.isBlank()) return false
    val cleaned =
      value
        .replace('\u00A0', ' ')
        .replace(Regex("""[\u200B-\u200D\uFE0E\uFE0F\uFEFF]"""), "")
        .replace(Regex("""\s+"""), " ")
        .trim()
        .lowercase()
    if (cleaned.isEmpty() || cleaned.length > 28) return false
    if (
      cleaned.contains("don't skip") ||
        cleaned.contains("do not skip") ||
        cleaned.contains("cannot skip") ||
        cleaned.contains("スキップできません") ||
        cleaned.contains("スキップ不可")
    ) {
      return false
    }

    val allKeywords = (builtInSkipKeywords + customSkips).map { it.trim().lowercase() }.filter { it.isNotEmpty() }
    return allKeywords.any { kw ->
      when {
        kw == "skip" -> skipWithArrowRegex.matches(cleaned)
        kw == ">>" || kw == ">|" || kw == "⏭" || kw == "⏩" || kw.length <= 2 ->
          cleaned == kw || cleaned == "skip $kw" || cleaned == "$kw skip"
        else ->
          cleaned == kw || cleaned.contains(kw)
      }
    }
  }

  private fun matchesCloseResourceId(lowerResId: String): Boolean {
    if (lowerResId.isBlank()) return false
    if (closeResourceIdExcludedWords.any { lowerResId.contains(it) }) return false
    if (closeResourceIdHints.any { lowerResId.contains(it) }) return true
    val localId = lowerResId.substringAfterLast(":id/", lowerResId)
    return localId == "close" ||
      localId == "dismiss" ||
      localId.contains("close") ||
      localId.contains("dismiss")
  }

  private fun matchesCloseTextOrDesc(
    value: String,
    bounds: NodeRect,
    screenHeight: Int,
    imeVisible: Boolean,
  ): Boolean {
    if (value.isBlank()) return false
    val cleaned =
      value
        .replace('\u00A0', ' ')
        .replace(Regex("""[\u200B-\u200D\uFE0E\uFE0F\uFEFF]"""), "")
        .trim()
        .lowercase()
    if (cleaned.isEmpty() || cleaned.length > 26) return false
    if (cleaned.contains("閉じずに") || cleaned.contains("閉じない")) return false

    if (closeSymbols.contains(cleaned)) return true
    if (closePhrases.contains(cleaned)) return true
    if (
      cleaned.startsWith("close ") ||
        cleaned.endsWith(" close") ||
        cleaned.contains("close ad") ||
        cleaned.contains("close button") ||
        cleaned.contains("close video")
    ) {
      return true
    }
    if (cleaned.length <= 18 && (cleaned.contains("閉じる") || cleaned.contains("とじる"))) {
      return true
    }

    // Allow uppercase/lowercase "x" / "ｘ" ONLY when keyboard is NOT open and in top/modal area
    if ((cleaned == "x" || cleaned == "ｘ") && !imeVisible && screenHeight > 0) {
      val normY = bounds.centerY.toFloat() / screenHeight
      return normY <= 0.42f
    }
    return false
  }

  private fun isPhraseCloseButton(value: String): Boolean {
    val cleaned = value.trim().lowercase()
    return cleaned.length > 1 &&
      (closePhrases.contains(cleaned) ||
        cleaned.contains("閉じる") ||
        cleaned.contains("とじる") ||
        cleaned.contains("close"))
  }

  private fun isKeyboardNode(node: UiNodeSnapshot, nodes: Map<Int, UiNodeSnapshot>): Boolean {
    var current: UiNodeSnapshot? = node
    var depth = 0
    while (current != null && depth <= 4) {
      val combined = "${current.className} ${current.viewIdResourceName}".lowercase()
      if (keyboardNodeHints.any { combined.contains(it) }) return true
      current = current.parentId?.let { nodes[it] }
      depth++
    }
    return false
  }

  private fun isCountdownText(value: String, allowBareNumber: Boolean = true): Boolean {
    val trimmed = value.trim()
    if (trimmed.isEmpty()) return false
    if (countdownPatterns.any { it.containsMatchIn(trimmed) }) return true
    return allowBareNumber && bareNumberCountdownRegex.matches(trimmed)
  }

  /**
   * Walks up to 3 ancestors to find a compact clickable wrapper.
   * Deliberately ignores giant containers (like WebView or full-screen banners) so the caller can
   * fall back to precise coordinate gesture tapping on the × node itself.
   */
  private fun resolveSmallClickableAncestor(
    node: UiNodeSnapshot,
    nodes: Map<Int, UiNodeSnapshot>,
    screenWidth: Int,
    screenHeight: Int,
  ): UiNodeSnapshot? {
    val screenArea = screenWidth.toLong() * screenHeight.toLong()
    var current: UiNodeSnapshot? = node
    var depth = 0
    while (current != null && depth <= 3) {
      if (current.isClickable && current.isEnabled && current.bounds.width > 0 && current.bounds.height > 0) {
        val wRatio = current.bounds.width.toFloat() / screenWidth
        val hRatio = current.bounds.height.toFloat() / screenHeight
        val areaRatio = current.bounds.area.toFloat() / screenArea.coerceAtLeast(1L)
        val isCompactCornerButton = wRatio <= 0.42f && hRatio <= 0.18f && areaRatio <= 0.085f
        val isWidePillButton =
          wRatio <= 0.96f &&
            hRatio <= 0.15f &&
            areaRatio <= 0.13f &&
            !current.className.contains("WebView", ignoreCase = true)
        if (isCompactCornerButton || isWidePillButton) {
          return current
        }
        // Found a huge clickable ancestor (e.g. WebView / full-banner): stop climbing!
        return null
      }
      current = current.parentId?.let { nodes[it] }
      depth++
    }
    return null
  }

  private fun resolveTrimaClickableAncestor(
    node: UiNodeSnapshot,
    nodes: Map<Int, UiNodeSnapshot>,
    screenWidth: Int,
    screenHeight: Int,
  ): UiNodeSnapshot? {
    val screenArea = screenWidth.toLong() * screenHeight.toLong()
    var current: UiNodeSnapshot? = node
    var depth = 0
    while (current != null && depth <= 5) {
      if (current.isClickable && current.isEnabled && current.bounds.width > 0 && current.bounds.height > 0) {
        val wRatio = current.bounds.width.toFloat() / screenWidth
        val hRatio = current.bounds.height.toFloat() / screenHeight
        val areaRatio = current.bounds.area.toFloat() / screenArea.coerceAtLeast(1L)
        if (
          wRatio <= 0.98f &&
            hRatio <= 0.24f &&
            areaRatio <= 0.28f &&
            !current.className.contains("WebView", ignoreCase = true)
        ) {
          return current
        }
        return null
      }
      current = current.parentId?.let { nodes[it] }
      depth++
    }
    return null
  }

  private fun hasDirectDangerCta(node: UiNodeSnapshot): Boolean {
    val text = "${node.text} ${node.contentDescription}".lowercase()
    return ctaDangerKeywords.any { text.contains(it) }
  }

  private fun detectFakeCloseReason(
    node: UiNodeSnapshot,
    nodes: Map<Int, UiNodeSnapshot>,
    isTextCloseButton: Boolean,
    screenWidth: Int,
    screenHeight: Int,
    density: Float,
    allowModalCloseZone: Boolean = false,
  ): String? {
    if (hasDirectDangerCta(node)) {
      return "偽×警戒: インストール/購入誘導テキストを含む"
    }

    // Check if an immediate sibling inside a tiny clickable button is an install/CTA label
    val parent = node.parentId?.let { nodes[it] }
    if (parent != null && parent.isClickable && parent.childIds.size <= 3) {
      val parentWidthRatio = parent.bounds.width.toFloat() / screenWidth
      if (parentWidthRatio <= 0.35f) {
        for (sibId in parent.childIds) {
          if (sibId == node.id) continue
          val sib = nodes[sibId] ?: continue
          if (hasDirectDangerCta(sib)) {
            return "偽×警戒: 同一ボタン内に誘導文言を含む"
          }
        }
      }
    }

    val safeDensity = density.coerceAtLeast(1f)
    val smallClickable = resolveSmallClickableAncestor(node, nodes, screenWidth, screenHeight)
    val targetSubtree = collectSubtreeText(smallClickable ?: node, nodes).lowercase()
    if (ctaDangerKeywords.any { targetSubtree.contains(it) }) {
      return "偽×警戒: 配下/親ボタンに誘導文言を含む"
    }

    val checkBounds =
      if (node.bounds.width < (8f * safeDensity) && smallClickable != null) smallClickable.bounds
      else node.bounds

    val widthDp = checkBounds.width / safeDensity
    val heightDp = checkBounds.height / safeDensity

    if (widthDp < 8f || heightDp < 8f) {
      return "偽×警戒: 極小サイズ (${widthDp.toInt()}dp)"
    }

    val maxW = if (isTextCloseButton) 360f else 168f
    val maxH = if (isTextCloseButton) 128f else 168f
    if (widthDp > maxW || heightDp > maxH) {
      return "偽×警戒: 過大サイズ (${widthDp.toInt()}x${heightDp.toInt()}dp)"
    }

    val normX = checkBounds.centerX.toFloat() / screenWidth
    val normY = checkBounds.centerY.toFloat() / screenHeight
    val inTrimaModalCloseZone =
      allowModalCloseZone &&
        ((normX >= 0.68f && normY in 0.04f..0.46f) ||
          (normX in 0.25f..0.75f && normY in 0.62f..0.94f))
    val inSafeZone =
      inTrimaModalCloseZone ||
        if (isTextCloseButton) isInEdgeOrBottomPillZone(checkBounds, screenWidth, screenHeight)
        else isInCornerOrModalCloseZone(checkBounds, screenWidth, screenHeight)

    if (!inSafeZone) {
      return "偽×警戒: 画面中央付近の非コーナー位置 (${(checkBounds.centerX * 100 / screenWidth)}%, ${(checkBounds.centerY * 100 / screenHeight)}%)"
    }

    return null
  }

  private fun findUnlabeledCornerCloseCandidate(
    nodes: Map<Int, UiNodeSnapshot>,
    screenWidth: Int,
    screenHeight: Int,
    density: Float,
    settings: AppSettings,
    isCoordinateTrapped: (centerX: Int, centerY: Int) -> Boolean,
    allowBlankOnTrimaShareModal: Boolean = false,
  ): TapCandidate? {
    val safeDensity = density.coerceAtLeast(1f)
    var best: TapCandidate? = null

    for (node in nodes.values) {
      if (!node.isVisibleToUser || !node.isEnabled || node.isEditable) continue
      if (!node.isClickable) continue
      if (isKeyboardNode(node, nodes)) continue
      if (node.bounds.centerX !in 0..screenWidth || node.bounds.centerY !in 0..screenHeight) continue

      val wDp = node.bounds.width / safeDensity
      val hDp = node.bounds.height / safeDensity
      if (wDp !in 14f..112f || hDp !in 14f..112f) continue
      val aspect = wDp / hDp.coerceAtLeast(1f)
      if (aspect !in 0.50f..2.00f) continue

      val normX = node.bounds.centerX.toFloat() / screenWidth
      val normY = node.bounds.centerY.toFloat() / screenHeight
      val inTopCorner = normY in 0.015f..0.22f && (normX <= 0.22f || normX >= 0.78f)
      val inTrimaShareModalCloseSpot =
        allowBlankOnTrimaShareModal &&
          ((normX >= 0.65f && normY in 0.06f..0.46f) ||
            (normX in 0.34f..0.66f && normY in 0.68f..0.94f))
      if (!inTopCorner && !inTrimaShareModalCloseSpot) continue

      val subtreeText = collectSubtreeText(node, nodes).trim()
      val subtreeLower = subtreeText.lowercase()
      val resId = node.viewIdResourceName.lowercase()
      val combined = "$subtreeLower $resId ${node.contentDescription.lowercase()}"
      if (
        unlabeledCornerExcludeKeywords.any { combined.contains(it) } ||
          hasDirectDangerCta(node) ||
          matchCustomBlockRuleOnNode(node, null, nodes, settings.customBlockRules) != null
      ) {
        continue
      }
      val isExplicitGlyph =
        closeSymbols.contains(subtreeLower) ||
          arrowSkipSymbols.contains(subtreeLower)
      // On Trima's "友達にシェアする" reward-result modal, the × button is a blank icon-font ViewGroup
      // (top-right around y=22.5% or bottom-center below the card). Keep strict glyph checks elsewhere so "?" icons are never tapped.
      val isBlankShareModalClose =
        inTrimaShareModalCloseSpot &&
          subtreeLower.isEmpty() &&
          node.contentDescription.isBlank() &&
          node.childIds.size <= 4
      if (!isExplicitGlyph && !isBlankShareModalClose) continue

      if (settings.learnTrapCoordinates && isCoordinateTrapped(node.bounds.centerX, node.bounds.centerY)) {
        continue
      }

      val score = 330 + computeCornerScore(node.bounds, screenWidth, screenHeight)
      if (best == null || score > best.score) {
        best =
          TapCandidate(
            nodeId = node.id,
            clickableNodeId = node.id,
            kind = CandidateKind.VERIFIED_CLOSE_BUTTON,
            label = if (isBlankShareModalClose) "獲得結果×ボタン" else "コーナー×アイコン",
            bounds = node.bounds,
            score = score,
            useGestureTap = true,
          )
      }
    }
    return best
  }

  /**
   * Matches Meta Audience Network's icon-only circular ▶| skip button shown in the top-right corner
   * on multi-ad screens (e.g. "Ad 1 of 2" / "Ads served by Meta"), while excluding mute/info/help icons.
   */
  private fun findMetaCornerSkipCandidate(
    nodes: Map<Int, UiNodeSnapshot>,
    screenWidth: Int,
    screenHeight: Int,
    density: Float,
    settings: AppSettings,
    isCoordinateTrapped: (centerX: Int, centerY: Int) -> Boolean,
  ): TapCandidate? {
    val safeDensity = density.coerceAtLeast(1f)
    var best: TapCandidate? = null

    for (node in nodes.values) {
      if (!node.isVisibleToUser || !node.isEnabled || node.isEditable) continue
      if (isKeyboardNode(node, nodes)) continue
      if (node.bounds.centerX !in 0..screenWidth || node.bounds.centerY !in 0..screenHeight) continue

      val wDp = node.bounds.width / safeDensity
      val hDp = node.bounds.height / safeDensity
      if (wDp !in 18f..96f || hDp !in 18f..96f) continue
      val aspect = wDp / hDp.coerceAtLeast(1f)
      if (aspect !in 0.60f..1.65f) continue

      val normX = node.bounds.centerX.toFloat() / screenWidth
      val normY = node.bounds.centerY.toFloat() / screenHeight
      if (normX < 0.76f || normY !in 0.04f..0.24f) continue

      val clsLower = node.className.lowercase()
      val isInteractiveOrIcon =
        node.isClickable ||
          clsLower.contains("image") ||
          clsLower.contains("button")
      if (!isInteractiveOrIcon) continue
      if (node.childIds.size > 3) continue

      val subtreeText = collectSubtreeText(node, nodes).trim()
      val subtreeLower = subtreeText.lowercase()
      val resId = node.viewIdResourceName.lowercase()
      val combined = "$subtreeLower $resId ${node.contentDescription.lowercase()}"
      if (
        unlabeledCornerExcludeKeywords.any { combined.contains(it) } ||
          hasDirectDangerCta(node) ||
          ctaDangerKeywords.any { subtreeLower.contains(it) } ||
          matchCustomBlockRuleOnNode(node, null, nodes, settings.customBlockRules) != null
      ) {
        continue
      }
      if (subtreeLower.length > 10 && !matchesSkipKeyword(subtreeLower, emptyList())) continue

      val clickableTarget = resolveSmallClickableAncestor(node, nodes, screenWidth, screenHeight)
      val tapBounds = clickableTarget?.bounds ?: node.bounds
      if (tapBounds.width / safeDensity > 108f || tapBounds.height / safeDensity > 108f) continue
      if (settings.learnTrapCoordinates && isCoordinateTrapped(tapBounds.centerX, tapBounds.centerY)) {
        continue
      }

      val clickableBonus = if (node.isClickable || clickableTarget != null) 60 else 0
      val score = 720 + clickableBonus + computeCornerScore(tapBounds, screenWidth, screenHeight)
      if (best == null || score > best.score) {
        best =
          TapCandidate(
            nodeId = node.id,
            clickableNodeId = clickableTarget?.id ?: if (node.isClickable) node.id else null,
            kind = CandidateKind.SKIP_BUTTON,
            label = subtreeText.ifEmpty { "Meta Skip ▶|" },
            bounds = tapBounds,
            score = score,
            useGestureTap = true,
          )
      }
    }
    return best
  }

  private fun isInsideWebView(node: UiNodeSnapshot, nodes: Map<Int, UiNodeSnapshot>): Boolean {
    var current: UiNodeSnapshot? = node
    var depth = 0
    while (current != null && depth <= 5) {
      if (current.className.contains("WebView", ignoreCase = true)) return true
      current = current.parentId?.let { nodes[it] }
      depth++
    }
    return false
  }

  private fun isInCornerZone(bounds: NodeRect, screenWidth: Int, screenHeight: Int): Boolean {
    val normX = bounds.centerX.toFloat() / screenWidth
    val normY = bounds.centerY.toFloat() / screenHeight
    val horizontalEdge = normX <= 0.32f || normX >= 0.68f
    val verticalEdge = normY <= 0.40f || normY >= 0.68f
    return horizontalEdge && verticalEdge
  }

  private fun isInCornerOrModalCloseZone(bounds: NodeRect, screenWidth: Int, screenHeight: Int): Boolean {
    val normY = bounds.centerY.toFloat() / screenHeight
    // Allow top/bottom corner buttons (including modal dialog top-right up to 40% Y)
    // and circular × buttons centered directly above/below a modal card (<=16% or >=70% Y).
    return isInCornerZone(bounds, screenWidth, screenHeight) || normY >= 0.70f || normY <= 0.16f
  }

  private fun isInEdgeOrBottomPillZone(bounds: NodeRect, screenWidth: Int, screenHeight: Int): Boolean {
    val normY = bounds.centerY.toFloat() / screenHeight
    return isInCornerZone(bounds, screenWidth, screenHeight) || normY >= 0.68f || normY <= 0.22f
  }

  private fun isNearEdge(bounds: NodeRect, screenWidth: Int, screenHeight: Int): Boolean {
    val normX = bounds.centerX.toFloat() / screenWidth
    val normY = bounds.centerY.toFloat() / screenHeight
    return normY <= 0.25f || normY >= 0.72f || normX <= 0.22f || normX >= 0.78f
  }

  /**
   * Finds a safe coordinate to touch when an ad hides its × / Skip controls until the screen is
   * touched. Avoids small CTA install buttons and prefers VideoView/PlayerView or micro-swipe on
   * clickable ad surfaces so link clicks are not triggered.
   */
  fun findSafeRevealTouchPoint(
    nodes: Map<Int, UiNodeSnapshot>,
    screenWidth: Int,
    screenHeight: Int,
  ): RevealTouchAction {
    val screenArea = screenWidth.toLong() * screenHeight.toLong()
    val smallClickableRects =
      nodes.values
        .filter {
          it.isVisibleToUser &&
            it.isClickable &&
            it.bounds.area in 100L..(screenArea * 0.35f).toLong()
        }
        .map { it.bounds }

    // 1. Prefer an explicit video player surface not covered by a small CTA button
    val videoNode =
      nodes.values.firstOrNull { node ->
        node.isVisibleToUser &&
          node.bounds.area >= (screenArea * 0.30f).toLong() &&
          (node.className.contains("VideoView", ignoreCase = true) ||
            node.className.contains("PlayerView", ignoreCase = true) ||
            node.className.contains("SurfaceView", ignoreCase = true) ||
            node.className.contains("TextureView", ignoreCase = true))
      }
    if (videoNode != null) {
      val vx = videoNode.bounds.centerX.toFloat().coerceIn(screenWidth * 0.2f, screenWidth * 0.8f)
      val vy =
        (videoNode.bounds.top + videoNode.bounds.height * 0.35f)
          .coerceIn(screenHeight * 0.15f, screenHeight * 0.55f)
      val hitsSmallButton = smallClickableRects.any { r -> vx.toInt() in r.left..r.right && vy.toInt() in r.top..r.bottom }
      if (!hitsSmallButton) {
        return RevealTouchAction(vx, vy, useMicroSwipe = false)
      }
    }

    // 2. Try neutral spots in the upper-middle area avoiding any CTA buttons
    val probePoints =
      listOf(
        0.50f to 0.18f,
        0.22f to 0.32f,
        0.78f to 0.32f,
        0.50f to 0.38f,
      )
    for ((nx, ny) in probePoints) {
      val px = (screenWidth * nx).toInt()
      val py = (screenHeight * ny).toInt()
      val hitsSmallButton = smallClickableRects.any { r -> px in r.left..r.right && py in r.top..r.bottom }
      if (!hitsSmallButton) {
        val insideFullClickable =
          nodes.values.any {
            it.isVisibleToUser &&
              it.isClickable &&
              it.bounds.area > (screenArea * 0.45f).toLong() &&
              px in it.bounds.left..it.bounds.right &&
              py in it.bounds.top..it.bounds.bottom
          }
        return RevealTouchAction(
          x = px.toFloat(),
          y = py.toFloat(),
          useMicroSwipe = insideFullClickable,
        )
      }
    }

    // 3. Fallback: gentle micro-swipe in upper-middle area to trigger touch listeners without click
    return RevealTouchAction(
      x = screenWidth * 0.5f,
      y = screenHeight * 0.22f,
      useMicroSwipe = true,
    )
  }

  private fun computeCornerScore(bounds: NodeRect, screenWidth: Int, screenHeight: Int): Int {
    val normX = bounds.centerX.toFloat() / screenWidth
    val normY = bounds.centerY.toFloat() / screenHeight
    val distFromHorizontalEdge = minOf(normX, 1f - normX)
    val topBonus = if (normY <= 0.22f) 80 else 20
    val edgeTightness = ((0.28f - distFromHorizontalEdge).coerceAtLeast(0f) * 200f).toInt()
    val aspectPenalty =
      if (bounds.height > 0 && abs(bounds.width.toFloat() / bounds.height - 1f) > 0.8f) -20 else 20
    return topBonus + edgeTightness + aspectPenalty
  }

  fun matchCustomBlockRuleOnNode(
    node: UiNodeSnapshot,
    clickableAncestor: UiNodeSnapshot?,
    nodes: Map<Int, UiNodeSnapshot>,
    rules: List<CustomBlockRule>,
  ): CustomBlockRule? {
    if (rules.isEmpty()) return null
    val textPool =
      buildString {
        append(node.text).append(' ')
        append(node.contentDescription).append(' ')
        append(collectSubtreeText(node, nodes)).append(' ')
        if (clickableAncestor != null) {
          append(clickableAncestor.text).append(' ')
          append(clickableAncestor.contentDescription).append(' ')
          append(collectSubtreeText(clickableAncestor, nodes))
        }
      }.trim()
    val idPool =
      buildString {
        append(node.viewIdResourceName).append(' ')
        if (clickableAncestor != null) {
          append(clickableAncestor.viewIdResourceName)
        }
      }.trim()
    val allPool = "$textPool $idPool".trim()

    for (rule in rules) {
      if (!rule.enabled || rule.pattern.isBlank()) continue
      val matched =
        when (rule.matchField) {
          BlockMatchField.ANY_TEXT_OR_ID -> allPool.contains(rule.pattern, ignoreCase = true)
          BlockMatchField.BUTTON_TEXT -> textPool.contains(rule.pattern, ignoreCase = true)
          BlockMatchField.RESOURCE_ID -> idPool.contains(rule.pattern, ignoreCase = true)
          BlockMatchField.REGEX_PATTERN ->
            runCatching { Regex(rule.pattern, RegexOption.IGNORE_CASE).containsMatchIn(allPool) }
              .getOrDefault(false)
        }
      if (matched) return rule
    }
    return null
  }

  fun isPersistentTrapMatch(
    packageName: String,
    centerX: Int,
    centerY: Int,
    screenWidth: Int,
    screenHeight: Int,
    zones: List<LearnedTrapZone>,
  ): Boolean {
    if (screenWidth <= 0 || screenHeight <= 0 || zones.isEmpty()) return false
    val normX = centerX.toFloat() / screenWidth
    val normY = centerY.toFloat() / screenHeight
    return zones.any { zone ->
      zone.enabled &&
        (zone.packageName.isBlank() || zone.packageName == "*" || zone.packageName == packageName) &&
        abs(zone.normX - normX) <= 0.048f &&
        abs(zone.normY - normY) <= 0.040f
    }
  }

  fun previewBlockEvaluation(
    buttonText: String,
    viewId: String,
    inCenterZone: Boolean,
    settings: AppSettings,
  ): PatternPreviewResult {
    val screenW = 1080
    val screenH = 2400
    val bounds =
      if (inCenterZone) NodeRect(440, 1140, 640, 1260)
      else NodeRect(930, 90, 1040, 180)
    val sampleNode =
      UiNodeSnapshot(
        id = 1,
        className = "android.widget.Button",
        viewIdResourceName = viewId.trim(),
        text = buttonText.trim(),
        contentDescription = "",
        bounds = bounds,
        isClickable = true,
        isEnabled = true,
        isVisibleToUser = true,
        isEditable = false,
        parentId = null,
        childIds = emptyList(),
      )
    val nodes = mapOf(1 to sampleNode)
    val directRule = matchCustomBlockRuleOnNode(sampleNode, null, nodes, settings.customBlockRules)
    if (directRule != null) {
      return PatternPreviewResult(
        isBlocked = true,
        matchedCandidateKind = null,
        summary = "ブロック対象 (${directRule.category.displayName}ルール「${directRule.pattern}」に一致)",
        matchedRule = directRule,
      )
    }

    val combined = "${sampleNode.text} ${sampleNode.viewIdResourceName}".lowercase()
    val blockedKeyword =
      settings.customBlockedKeywords.firstOrNull { kw ->
        kw.isNotBlank() && combined.contains(kw.trim().lowercase())
      }
    if (blockedKeyword != null) {
      return PatternPreviewResult(
        isBlocked = true,
        matchedCandidateKind = null,
        summary = "ブロック対象 (除外キーワード「$blockedKeyword」に一致)",
      )
    }

    val eval =
      evaluate(
        nodes = nodes,
        screenWidth = screenW,
        screenHeight = screenH,
        density = 3.0f,
        settings = settings,
        inAdContextHint = true,
      )
    val blockedReason = eval.blockedFakeCloses.firstOrNull()?.reason
    if (blockedReason != null) {
      return PatternPreviewResult(
        isBlocked = true,
        matchedCandidateKind = null,
        summary = "ブロック対象 ($blockedReason)",
      )
    }
    val best = eval.bestCandidate
    if (best != null) {
      val kindLabel =
        when (best.kind) {
          CandidateKind.SKIP_BUTTON -> "スキップボタンとしてタップ許可"
          CandidateKind.VERIFIED_CLOSE_BUTTON -> "正規の閉じるボタンとしてタップ許可"
          CandidateKind.TRIMA_ACTION -> "トリマ操作として許可"
        }
      return PatternPreviewResult(
        isBlocked = false,
        matchedCandidateKind = best.kind,
        summary = "$kindLabel (${best.label})",
      )
    }
    if (ctaDangerKeywords.any { combined.contains(it) }) {
      return PatternPreviewResult(
        isBlocked = true,
        matchedCandidateKind = null,
        summary = "ブロック対象 (標準のダウンロード/CTA誘導ガードに一致)",
      )
    }
    return PatternPreviewResult(
      isBlocked = true,
      matchedCandidateKind = null,
      summary = "タップ対象外 (スキップ・正規×として認識されず安全に無視)",
    )
  }
}
