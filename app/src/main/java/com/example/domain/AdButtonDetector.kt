package com.example.domain

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import com.example.data.AppSettings
import com.example.data.CloseButtonMode
import com.example.data.FilterMode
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
}

data class TapCandidate(
  val nodeId: Int,
  val clickableNodeId: Int,
  val kind: CandidateKind,
  val label: String,
  val bounds: NodeRect,
  val score: Int,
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
)

object AdButtonDetector {

  private val builtInSkipKeywords =
    setOf(
      "skip",
      "skip ad",
      "skip ads",
      "skip video",
      "スキップ",
      "スキップする",
      "今すぐスキップ",
      "広告をスキップ",
      "動画をスキップ",
      "次へ",
      ">>",
      ">|",
      "⏭",
      "⏩",
    )

  private val skipResourceIdHints =
    listOf(
      "ytp_skip_ad_button",
      "exo_skip",
      "ia_tv_skip_button",
      "tt_video_ad_skip",
      "tt_top_skip",
      "al_skip",
      "skip_ad_btn",
      "btn_skip_ad",
      "skip_button",
      "btn_skip",
      "ad_skip",
      "video_skip",
      "skip_ad",
      "skip_text",
    )

  private val exactCloseTokens =
    setOf(
      "×",
      "✕",
      "✖",
      "✗",
      "✘",
      "close",
      "close ad",
      "close button",
      "閉じる",
      "広告を閉じる",
      "とじる",
      "dismiss",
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

  private val closeResourceIdHints =
    listOf(
      "close_btn",
      "btn_close",
      "ad_close",
      "interstitial_close",
      "dismiss_btn",
      "ia_close_button",
      "mbridge_iv_close",
      "al_close_button",
    )

  private val countdownPatterns =
    listOf(
      Regex("""\d+\s*秒後"""),
      Regex("""あと\s*\d+"""),
      Regex("""残り\s*\d+"""),
      Regex("""skip\s+in\s+\d+""", RegexOption.IGNORE_CASE),
      Regex("""reward\s+in\s+\d+""", RegexOption.IGNORE_CASE),
      Regex("""^\d+\s*[s秒]?$""", RegexOption.IGNORE_CASE),
    )

  private val ctaDangerKeywords =
    listOf(
      "install",
      "download",
      "get it",
      "open",
      "play now",
      "buy",
      "shop",
      "learn more",
      "visit",
      "website",
      "cta",
      "offer",
      "promo",
      "store",
      "google play",
      "app store",
      "ad_body",
      "ad_image",
      "ad_media",
      "ad_headline",
      "native_ad",
      "sponsored",
      "インストール",
      "ダウンロード",
      "入手",
      "今すぐ",
      "詳細",
      "公式サイト",
      "開く",
      "購入",
      "アプリを入手",
      "無料ダウンロード",
      "詳しくはこちら",
    )

  private val adContextIndicators =
    listOf(
      "adchoices",
      "ad_choices",
      "広告",
      "sponsored",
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

  private val inAppExternalBrowserHints =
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
      "play.google.com/store",
      "chrome で開く",
      "ブラウザで開く",
    )

  private val urlTextRegex = Regex("""^https?://[a-z0-9.-]+\.[a-z]{2,}.*""", RegexOption.IGNORE_CASE)

  fun isKeyboardPackage(packageName: String): Boolean {
    return keyboardPackageHints.any { packageName.contains(it, ignoreCase = true) }
  }

  fun shouldMonitorPackage(packageName: String, ownPackageName: String, settings: AppSettings): Boolean {
    if (packageName.isBlank() || packageName == ownPackageName) return false
    if (packageName == "com.android.systemui" || packageName == "android") return false
    if (isKeyboardPackage(packageName)) return false
    return when (settings.filterMode) {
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

    val toolbarBottomLimit = (screenHeight * 0.18f).toInt().coerceAtLeast(180)
    return nodes.values.any { node ->
      if (!node.isVisibleToUser) return@any false
      val combined = "${node.viewIdResourceName} ${node.text} ${node.contentDescription}".lowercase()
      if (inAppExternalBrowserHints.any { hint -> combined.contains(hint) }) return@any true
      // Detect visible URL bar text at the top of an in-app browser sheet
      val trimmedText = node.text.trim()
      node.bounds.top <= toolbarBottomLimit &&
        !node.isEditable &&
        urlTextRegex.matches(trimmedText)
    }
  }

  fun captureSnapshot(root: AccessibilityNodeInfo?): Map<Int, UiNodeSnapshot> {
    if (root == null) return emptyMap()
    val result = LinkedHashMap<Int, UiNodeSnapshot>()
    var nextId = 1

    fun traverse(node: AccessibilityNodeInfo, parentId: Int?): Int {
      val myId = nextId++
      val rect = Rect()
      node.getBoundsInScreen(rect)
      val childIds = mutableListOf<Int>()
      for (i in 0 until node.childCount) {
        val child = node.getChild(i) ?: continue
        try {
          childIds.add(traverse(child, myId))
        } finally {
          @Suppress("DEPRECATION")
          child.recycle()
        }
      }
      result[myId] =
        UiNodeSnapshot(
          id = myId,
          className = node.className?.toString().orEmpty(),
          viewIdResourceName = node.viewIdResourceName.orEmpty(),
          text = node.text?.toString().orEmpty(),
          contentDescription = node.contentDescription?.toString().orEmpty(),
          bounds = NodeRect(rect.left, rect.top, rect.right, rect.bottom),
          isClickable = node.isClickable,
          isEnabled = node.isEnabled,
          isVisibleToUser = node.isVisibleToUser,
          isEditable = node.isEditable,
          parentId = parentId,
          childIds = childIds,
        )
      return myId
    }

    traverse(root, null)
    return result
  }

  fun findClickableNode(root: AccessibilityNodeInfo?, targetSnapshotId: Int): AccessibilityNodeInfo? {
    if (root == null) return null
    var nextId = 1
    var found: AccessibilityNodeInfo? = null

    fun traverse(node: AccessibilityNodeInfo): Boolean {
      val myId = nextId++
      if (myId == targetSnapshotId) {
        found = AccessibilityNodeInfo.obtain(node)
        return true
      }
      for (i in 0 until node.childCount) {
        val child = node.getChild(i) ?: continue
        try {
          if (traverse(child)) return true
        } finally {
          @Suppress("DEPRECATION")
          child.recycle()
        }
      }
      return false
    }

    traverse(root)
    return found
  }

  fun evaluate(
    nodes: Map<Int, UiNodeSnapshot>,
    screenWidth: Int,
    screenHeight: Int,
    density: Float,
    settings: AppSettings,
    imeVisible: Boolean = false,
    imeTopY: Int? = null,
    isCoordinateTrapped: (centerX: Int, centerY: Int) -> Boolean = { _, _ -> false },
  ): DetectionEvaluation {
    if (nodes.isEmpty() || screenWidth <= 0 || screenHeight <= 0) {
      return DetectionEvaluation(null, emptyList(), adContextDetected = false, countdownDetected = false)
    }

    val candidates = mutableListOf<TapCandidate>()
    val blockedFakes = mutableListOf<BlockedFakeCandidate>()
    var adContextDetected = false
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

      if (normalizedBlocked.any { combinedLower.contains(it) }) continue
      if (isCountdownText(lowerText) || isCountdownText(lowerDesc)) {
        adContextDetected = true
        countdownDetected = true
        continue
      }

      // 1. Check Skip Buttons FIRST (high reliability, high priority)
      val isSkipMatch =
        matchesSkipKeyword(lowerText, normalizedCustomSkips) ||
          matchesSkipKeyword(lowerDesc, normalizedCustomSkips) ||
          skipResourceIdHints.any { lowerResId.contains(it) }

      if (isSkipMatch) {
        if (hasDangerCtaInSubtreeOrAncestors(node, nodes)) {
          blockedFakes.add(
            BlockedFakeCandidate(
              label = rawText.ifEmpty { rawDesc }.ifEmpty { rawResId },
              reason = "CTA/誘導キーワードを含むためスキップ除外",
              bounds = node.bounds,
            )
          )
          continue
        }

        val clickableTarget = resolveClickableAncestor(node, nodes)
        if (clickableTarget != null) {
          if (
            settings.learnTrapCoordinates &&
              isCoordinateTrapped(clickableTarget.bounds.centerX, clickableTarget.bounds.centerY)
          ) {
            blockedFakes.add(
              BlockedFakeCandidate(
                label = rawText.ifEmpty { rawDesc }.ifEmpty { "Skip" },
                reason = "トラップ学習済み座標のためスキップ除外",
                bounds = clickableTarget.bounds,
              )
            )
            continue
          }

          val targetArea = clickableTarget.bounds.area
          if (targetArea > (screenArea * 0.45f).toLong()) {
            blockedFakes.add(
              BlockedFakeCandidate(
                label = rawText.ifEmpty { rawDesc },
                reason = "クリック領域が画面の45%を超えるため除外",
                bounds = clickableTarget.bounds,
              )
            )
            continue
          }

          val baseScore = if (settings.prioritizeSkipButtons) 1000 else 600
          val textBonus =
            if (lowerText.contains("skip") || lowerText.contains("スキップ") || lowerText == ">>") 140
            else 70
          val resIdBonus = if (skipResourceIdHints.any { lowerResId.contains(it) }) 50 else 0
          val edgeBonus = if (isNearEdge(clickableTarget.bounds, screenWidth, screenHeight)) 50 else 0
          candidates.add(
            TapCandidate(
              nodeId = node.id,
              clickableNodeId = clickableTarget.id,
              kind = CandidateKind.SKIP_BUTTON,
              label = rawText.ifEmpty { rawDesc }.ifEmpty { "Skip" },
              bounds = clickableTarget.bounds,
              score = baseScore + textBonus + resIdBonus + edgeBonus,
            )
          )
          adContextDetected = true
        }
        continue
      }

      // 2. Check Close (×) Buttons with strict anti-fake-× verification
      val isCloseTokenMatch =
        isExactCloseToken(lowerText) ||
          isExactCloseToken(lowerDesc) ||
          closeResourceIdHints.any { lowerResId.contains(it) }

      if (isCloseTokenMatch) {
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

        val fakeReason =
          detectFakeCloseReason(
            node = node,
            nodes = nodes,
            screenWidth = screenWidth,
            screenHeight = screenHeight,
            density = density,
          )

        if (fakeReason != null) {
          blockedFakes.add(BlockedFakeCandidate(label = label, reason = fakeReason, bounds = node.bounds))
          continue
        }

        val clickableTarget = resolveClickableAncestor(node, nodes)
        if (clickableTarget == null) {
          blockedFakes.add(
            BlockedFakeCandidate(label = label, reason = "クリック可能な親要素なし", bounds = node.bounds)
          )
          continue
        }

        val targetFakeReason =
          detectOversizedOrDangerTargetReason(
            target = clickableTarget,
            nodes = nodes,
            screenWidth = screenWidth,
            screenHeight = screenHeight,
          )
        if (targetFakeReason != null) {
          blockedFakes.add(
            BlockedFakeCandidate(label = label, reason = targetFakeReason, bounds = clickableTarget.bounds)
          )
          continue
        }

        val cornerBonus = computeCornerScore(clickableTarget.bounds, screenWidth, screenHeight)
        val resIdBonus = if (closeResourceIdHints.any { lowerResId.contains(it) }) 80 else 0
        candidates.add(
          TapCandidate(
            nodeId = node.id,
            clickableNodeId = clickableTarget.id,
            kind = CandidateKind.VERIFIED_CLOSE_BUTTON,
            label = label,
            bounds = clickableTarget.bounds,
            score = 400 + cornerBonus + resIdBonus,
          )
        )
      }
    }

    val best = candidates.maxByOrNull { it.score }
    return DetectionEvaluation(
      bestCandidate = best,
      blockedFakeCloses = blockedFakes,
      adContextDetected = adContextDetected,
      countdownDetected = countdownDetected,
    )
  }

  private fun matchesSkipKeyword(value: String, customSkips: List<String>): Boolean {
    if (value.isBlank()) return false
    val cleaned = value.trim()
    if (cleaned.length > 24) return false
    if (builtInSkipKeywords.any { kw -> cleaned == kw || cleaned.contains(kw) }) return true
    return customSkips.any { kw -> cleaned == kw || cleaned.contains(kw) }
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

  private fun isExactCloseToken(value: String): Boolean {
    if (value.isBlank()) return false
    val cleaned = value.trim().lowercase()
    if (cleaned.length > 14) return false
    return exactCloseTokens.contains(cleaned)
  }

  private fun isCountdownText(value: String): Boolean {
    if (value.isBlank()) return false
    return countdownPatterns.any { it.containsMatchIn(value) }
  }

  private fun resolveClickableAncestor(
    node: UiNodeSnapshot,
    nodes: Map<Int, UiNodeSnapshot>,
  ): UiNodeSnapshot? {
    var current: UiNodeSnapshot? = node
    var depth = 0
    while (current != null && depth <= 4) {
      if (current.isClickable && current.isEnabled && current.bounds.width > 0 && current.bounds.height > 0) {
        return current
      }
      current = current.parentId?.let { nodes[it] }
      depth++
    }
    return null
  }

  private fun hasDangerCtaInSubtreeOrAncestors(
    node: UiNodeSnapshot,
    nodes: Map<Int, UiNodeSnapshot>,
  ): Boolean {
    var current: UiNodeSnapshot? = node
    var depth = 0
    while (current != null && depth <= 2) {
      val text = "${current.text} ${current.contentDescription} ${current.viewIdResourceName}".lowercase()
      if (ctaDangerKeywords.any { text.contains(it) }) {
        return true
      }
      current = current.parentId?.let { nodes[it] }
      depth++
    }
    val parent = node.parentId?.let { nodes[it] }
    if (parent != null && parent.childIds.size <= 4) {
      for (sibId in parent.childIds) {
        if (sibId == node.id) continue
        val sib = nodes[sibId] ?: continue
        val sibText = "${sib.text} ${sib.contentDescription}".lowercase()
        if (ctaDangerKeywords.any { sibText.contains(it) }) {
          return true
        }
      }
    }
    return false
  }

  private fun hasOverlappingDangerNode(
    targetBounds: NodeRect,
    nodeId: Int,
    nodes: Map<Int, UiNodeSnapshot>,
  ): Boolean {
    for (other in nodes.values) {
      if (other.id == nodeId || !other.isVisibleToUser) continue
      if (!other.bounds.intersects(targetBounds)) continue
      // Only consider relatively small overlapping badges/labels (not full-screen background containers)
      if (other.bounds.area > targetBounds.area * 8) continue
      val text = "${other.text} ${other.contentDescription} ${other.viewIdResourceName}".lowercase()
      if (ctaDangerKeywords.any { text.contains(it) }) {
        return true
      }
    }
    return false
  }

  private fun detectFakeCloseReason(
    node: UiNodeSnapshot,
    nodes: Map<Int, UiNodeSnapshot>,
    screenWidth: Int,
    screenHeight: Int,
    density: Float,
  ): String? {
    if (hasDangerCtaInSubtreeOrAncestors(node, nodes)) {
      return "偽×警戒: CTA・インストール誘導要素の内部または近傍"
    }

    if (hasOverlappingDangerNode(node.bounds, node.id, nodes)) {
      return "偽×警戒: CTA誘導ノードと重なっているためブロック"
    }

    val safeDensity = density.coerceAtLeast(1f)
    val widthDp = node.bounds.width / safeDensity
    val heightDp = node.bounds.height / safeDensity

    if (widthDp < 10f || heightDp < 10f) {
      return "偽×警戒: 極小サイズ (${widthDp.toInt()}dp)"
    }
    if (widthDp > 72f || heightDp > 72f) {
      return "偽×警戒: 過大サイズ (${widthDp.toInt()}x${heightDp.toInt()}dp)"
    }

    if (!isInCornerZone(node.bounds, screenWidth, screenHeight)) {
      return "偽×警戒: 画面四隅以外の位置 (${(node.bounds.centerX * 100 / screenWidth)}%, ${(node.bounds.centerY * 100 / screenHeight)}%)"
    }

    if (node.className.contains("WebView", ignoreCase = true) || isInsideWebView(node, nodes)) {
      if (!node.isClickable && node.contentDescription.isBlank() && node.viewIdResourceName.isBlank()) {
        val normX = node.bounds.centerX.toFloat() / screenWidth
        val normY = node.bounds.centerY.toFloat() / screenHeight
        val isStrictTopCorner = normY <= 0.14f && (normX <= 0.16f || normX >= 0.84f)
        if (!isStrictTopCorner) {
          return "偽×警戒: WebView内の非正規コーナー要素"
        }
      }
    }

    return null
  }

  private fun detectOversizedOrDangerTargetReason(
    target: UiNodeSnapshot,
    nodes: Map<Int, UiNodeSnapshot>,
    screenWidth: Int,
    screenHeight: Int,
  ): String? {
    val screenArea = screenWidth.toLong() * screenHeight.toLong()
    val widthRatio = target.bounds.width.toFloat() / screenWidth
    val heightRatio = target.bounds.height.toFloat() / screenHeight
    val areaRatio = target.bounds.area.toFloat() / screenArea.coerceAtLeast(1L)

    if (widthRatio > 0.24f || heightRatio > 0.15f || areaRatio > 0.045f) {
      return "偽×警戒: 親クリック領域が過大 (${(widthRatio * 100).toInt()}%x${(heightRatio * 100).toInt()}%)"
    }

    for (childId in target.childIds) {
      val child = nodes[childId] ?: continue
      val childText = "${child.text} ${child.contentDescription} ${child.viewIdResourceName}".lowercase()
      if (ctaDangerKeywords.any { childText.contains(it) }) {
        return "偽×警戒: 親コンテナに誘導テキストを含む"
      }
    }

    return null
  }

  private fun isInsideWebView(node: UiNodeSnapshot, nodes: Map<Int, UiNodeSnapshot>): Boolean {
    var current: UiNodeSnapshot? = node.parentId?.let { nodes[it] }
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
    val horizontalEdge = normX <= 0.24f || normX >= 0.76f
    val verticalEdge = normY <= 0.18f || normY >= 0.82f
    return horizontalEdge && verticalEdge
  }

  private fun isNearEdge(bounds: NodeRect, screenWidth: Int, screenHeight: Int): Boolean {
    val normX = bounds.centerX.toFloat() / screenWidth
    val normY = bounds.centerY.toFloat() / screenHeight
    return normY <= 0.22f || normY >= 0.72f || normX <= 0.20f || normX >= 0.80f
  }

  private fun computeCornerScore(bounds: NodeRect, screenWidth: Int, screenHeight: Int): Int {
    val normX = bounds.centerX.toFloat() / screenWidth
    val normY = bounds.centerY.toFloat() / screenHeight
    val distFromHorizontalEdge = minOf(normX, 1f - normX)
    val topBonus = if (normY <= 0.16f) 80 else 20
    val edgeTightness = ((0.25f - distFromHorizontalEdge).coerceAtLeast(0f) * 200f).toInt()
    val aspectPenalty =
      if (bounds.height > 0 && abs(bounds.width.toFloat() / bounds.height - 1f) > 0.6f) -40 else 20
    return topBonus + edgeTightness + aspectPenalty
  }
}
