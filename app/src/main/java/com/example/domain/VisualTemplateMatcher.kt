package com.example.domain

import android.graphics.Bitmap
import android.graphics.Color
import com.example.data.CloseButtonMode
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sqrt

enum class VisualIconType {
  SKIP_CHEVRON,
  CORNER_CLOSE_X,
}

data class VisualMatchResult(
  val type: VisualIconType,
  val screenX: Float,
  val screenY: Float,
  val confidence: Float,
)

/**
 * Multi-scale hybrid Luminance + Edge-Magnitude NCC visual template matcher.
 *
 * Scans only safe corner/edge ROIs (avoiding the center creative and bottom keyboard) to detect
 * graphics-rendered `>>`, `>|`, and corner `×` icons on Unity/OpenGL/Canvas game ads.
 */
object VisualTemplateMatcher {

  private const val TEMPLATE_SIZE = 20

  internal data class RoiBox(
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int,
    val allowSkip: Boolean,
    val allowClose: Boolean,
  )

  private val skipChevronTemplate: FloatArray by lazy { buildSkipChevronTemplate() }
  private val singleChevronTemplate: FloatArray by lazy { buildSingleChevronTemplate() }
  private val skipNextBarTemplate: FloatArray by lazy { buildSkipNextBarTemplate() }
  private val circledSkipNextBarTemplate: FloatArray by lazy { buildCircledSkipNextBarTemplate() }
  private val rightArrowTemplate: FloatArray by lazy { buildRightArrowTemplate() }
  private val circledRightArrowTemplate: FloatArray by lazy { buildCircledRightArrowTemplate() }
  private val closeTemplate: FloatArray by lazy { buildCloseXTemplate() }
  private val circledCloseTemplate: FloatArray by lazy { buildCircledCloseXTemplate() }

  private val skipChevronEdge: FloatArray by lazy { computeEdgeGrid(skipChevronTemplate, TEMPLATE_SIZE, TEMPLATE_SIZE) }
  private val singleChevronEdge: FloatArray by lazy { computeEdgeGrid(singleChevronTemplate, TEMPLATE_SIZE, TEMPLATE_SIZE) }
  private val skipNextBarEdge: FloatArray by lazy { computeEdgeGrid(skipNextBarTemplate, TEMPLATE_SIZE, TEMPLATE_SIZE) }
  private val circledSkipNextBarEdge: FloatArray by lazy { computeEdgeGrid(circledSkipNextBarTemplate, TEMPLATE_SIZE, TEMPLATE_SIZE) }
  private val rightArrowEdge: FloatArray by lazy { computeEdgeGrid(rightArrowTemplate, TEMPLATE_SIZE, TEMPLATE_SIZE) }
  private val circledRightArrowEdge: FloatArray by lazy { computeEdgeGrid(circledRightArrowTemplate, TEMPLATE_SIZE, TEMPLATE_SIZE) }
  private val closeEdge: FloatArray by lazy { computeEdgeGrid(closeTemplate, TEMPLATE_SIZE, TEMPLATE_SIZE) }
  private val circledCloseEdge: FloatArray by lazy { computeEdgeGrid(circledCloseTemplate, TEMPLATE_SIZE, TEMPLATE_SIZE) }

  fun findSkipOrCloseIcon(
    screenshot: Bitmap,
    closeButtonMode: CloseButtonMode,
    minConfidence: Float = 0.76f,
    imeVisible: Boolean = false,
    isCoordinateTrapped: (x: Int, y: Int) -> Boolean = { _, _ -> false },
  ): VisualMatchResult? {
    val w = screenshot.width
    val h = screenshot.height
    if (w < 200 || h < 200) return null

    val rois = buildEdgeRois(w, h, closeButtonMode, imeVisible)
    var bestSkip: VisualMatchResult? = null
    var bestClose: VisualMatchResult? = null

    for (roi in rois) {
      if (roi.width < 48 || roi.height < 48) continue
      val dsW = roi.width / 2
      val dsH = roi.height / 2
      val luma = extractLumaGrid(screenshot, roi.left, roi.top, roi.width, roi.height, dsW, dsH)
      val edges = computeEdgeGrid(luma, dsW, dsH)

      val match =
        scanRoiGrids(
          luma = luma,
          edges = edges,
          dsW = dsW,
          dsH = dsH,
          roiLeft = roi.left,
          roiTop = roi.top,
          allowSkip = roi.allowSkip,
          allowClose = roi.allowClose,
          minConfidence = minConfidence,
          isCoordinateTrapped = isCoordinateTrapped,
        )

      if (match != null) {
        if (match.type == VisualIconType.SKIP_CHEVRON) {
          if (bestSkip == null || match.confidence > bestSkip.confidence) bestSkip = match
        } else {
          if (bestClose == null || match.confidence > bestClose.confidence) bestClose = match
        }
      }
    }

    return bestSkip ?: bestClose
  }

  internal fun scanSyntheticGrayGrid(
    luma: FloatArray,
    gridW: Int,
    gridH: Int,
    allowSkip: Boolean,
    allowClose: Boolean,
    minConfidence: Float = 0.75f,
  ): VisualMatchResult? {
    val edges = computeEdgeGrid(luma, gridW, gridH)
    return scanRoiGrids(
      luma = luma,
      edges = edges,
      dsW = gridW,
      dsH = gridH,
      roiLeft = 0,
      roiTop = 0,
      allowSkip = allowSkip,
      allowClose = allowClose,
      minConfidence = minConfidence,
      downsampleFactor = 1f,
      isCoordinateTrapped = { _, _ -> false },
    )
  }

  private fun buildEdgeRois(
    w: Int,
    h: Int,
    closeButtonMode: CloseButtonMode,
    imeVisible: Boolean,
  ): List<RoiBox> {
    val allowClose = closeButtonMode == CloseButtonMode.STRICT_VERIFIED_CLOSE
    return buildList {
      if (!imeVisible) {
        // Bottom-right (video Skip >> / >| buttons)
        add(
          RoiBox(
            left = (w * 0.64f).toInt(),
            top = (h * 0.68f).toInt(),
            width = (w * 0.34f).toInt(),
            height = (h * 0.24f).toInt(),
            allowSkip = true,
            allowClose = false,
          )
        )
      }
      // Top-right (common for >>, >|, or verified × including slightly lower/larger buttons)
      add(
        RoiBox(
          left = (w * 0.68f).toInt(),
          top = (h * 0.02f).toInt(),
          width = (w * 0.30f).toInt(),
          height = (h * 0.30f).toInt(),
          allowSkip = true,
          allowClose = allowClose,
        )
      )
      // Top-left (common for verified × or >>)
      add(
        RoiBox(
          left = (w * 0.02f).toInt(),
          top = (h * 0.02f).toInt(),
          width = (w * 0.30f).toInt(),
          height = (h * 0.30f).toInt(),
          allowSkip = true,
          allowClose = allowClose,
        )
      )
    }
  }

  private fun scanRoiGrids(
    luma: FloatArray,
    edges: FloatArray,
    dsW: Int,
    dsH: Int,
    roiLeft: Int,
    roiTop: Int,
    allowSkip: Boolean,
    allowClose: Boolean,
    minConfidence: Float,
    downsampleFactor: Float = 2f,
    isCoordinateTrapped: (x: Int, y: Int) -> Boolean,
  ): VisualMatchResult? {
    var bestSkip: VisualMatchResult? = null
    var bestClose: VisualMatchResult? = null
    val scales = listOf(20, 26, 34, 42, 52, 66, 82)

    for (patchSize in scales) {
      if (patchSize >= dsW || patchSize >= dsH) continue
      val step = (patchSize / 8).coerceAtLeast(2)

      var y = 0
      while (y <= dsH - patchSize) {
        var x = 0
        while (x <= dsW - patchSize) {
          if (hasSufficientContrast(luma, dsW, x, y, patchSize)) {
            val screenX = roiLeft + (x + patchSize / 2f) * downsampleFactor
            val screenY = roiTop + (y + patchSize / 2f) * downsampleFactor
            if (!isCoordinateTrapped(screenX.toInt(), screenY.toInt())) {
              if (allowSkip) {
                val chevronScore =
                  hybridMatch(luma, edges, dsW, x, y, patchSize, skipChevronTemplate, skipChevronEdge)
                val singleChevronScore =
                  hybridMatch(luma, edges, dsW, x, y, patchSize, singleChevronTemplate, singleChevronEdge)
                val barScore =
                  hybridMatch(luma, edges, dsW, x, y, patchSize, skipNextBarTemplate, skipNextBarEdge)
                val circledBarScore =
                  hybridMatch(
                    luma,
                    edges,
                    dsW,
                    x,
                    y,
                    patchSize,
                    circledSkipNextBarTemplate,
                    circledSkipNextBarEdge,
                  )
                val arrowScore =
                  hybridMatch(luma, edges, dsW, x, y, patchSize, rightArrowTemplate, rightArrowEdge)
                val circledArrowScore =
                  hybridMatch(
                    luma,
                    edges,
                    dsW,
                    x,
                    y,
                    patchSize,
                    circledRightArrowTemplate,
                    circledRightArrowEdge,
                  )
                val skipScore =
                  maxOf(
                    chevronScore,
                    singleChevronScore,
                    barScore,
                    circledBarScore,
                    arrowScore,
                    circledArrowScore,
                  )
                if (skipScore >= minConfidence && (bestSkip == null || skipScore > bestSkip.confidence)) {
                  bestSkip =
                    VisualMatchResult(
                      type = VisualIconType.SKIP_CHEVRON,
                      screenX = screenX,
                      screenY = screenY,
                      confidence = skipScore,
                    )
                }
              }

              if (allowClose) {
                val plainCloseScore =
                  hybridMatch(luma, edges, dsW, x, y, patchSize, closeTemplate, closeEdge)
                val circledCloseScore =
                  hybridMatch(luma, edges, dsW, x, y, patchSize, circledCloseTemplate, circledCloseEdge)
                val closeScore = maxOf(plainCloseScore, circledCloseScore)
                val closeThreshold = (minConfidence + 0.02f).coerceAtMost(0.92f)
                if (closeScore >= closeThreshold &&
                  hasCleanOuterRing(luma, dsW, dsH, x, y, patchSize) &&
                  (bestClose == null || closeScore > bestClose.confidence)
                ) {
                  bestClose =
                    VisualMatchResult(
                      type = VisualIconType.CORNER_CLOSE_X,
                      screenX = screenX,
                      screenY = screenY,
                      confidence = closeScore,
                    )
                }
              }
            }
          }
          x += step
        }
        y += step
      }
    }

    return bestSkip ?: bestClose
  }

  private fun hybridMatch(
    luma: FloatArray,
    edges: FloatArray,
    gridW: Int,
    startX: Int,
    startY: Int,
    patchSize: Int,
    template: FloatArray,
    templateEdge: FloatArray,
  ): Float {
    val lumaScore = matchPatch(luma, gridW, startX, startY, patchSize, template, useAbsolute = true)
    if (lumaScore < 0.45f) return lumaScore
    val edgeScore = matchPatch(edges, gridW, startX, startY, patchSize, templateEdge, useAbsolute = false)
    return 0.62f * lumaScore + 0.38f * edgeScore.coerceAtLeast(0f)
  }

  private fun extractLumaGrid(
    bitmap: Bitmap,
    roiLeft: Int,
    roiTop: Int,
    roiWidth: Int,
    roiHeight: Int,
    dsW: Int,
    dsH: Int,
  ): FloatArray {
    val safeLeft = roiLeft.coerceIn(0, (bitmap.width - 1).coerceAtLeast(0))
    val safeTop = roiTop.coerceIn(0, (bitmap.height - 1).coerceAtLeast(0))
    val safeWidth = roiWidth.coerceAtMost(bitmap.width - safeLeft).coerceAtLeast(1)
    val safeHeight = roiHeight.coerceAtMost(bitmap.height - safeTop).coerceAtLeast(1)

    val pixels = IntArray(safeWidth * safeHeight)
    bitmap.getPixels(pixels, 0, safeWidth, safeLeft, safeTop, safeWidth, safeHeight)

    val out = FloatArray(dsW * dsH)
    for (dy in 0 until dsH) {
      val sy = (dy * 2).coerceAtMost(safeHeight - 1)
      val rowOffset = sy * safeWidth
      for (dx in 0 until dsW) {
        val sx = (dx * 2).coerceAtMost(safeWidth - 1)
        val c = pixels[rowOffset + sx]
        val luma =
          (0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)) / 255f
        out[dy * dsW + dx] = luma
      }
    }
    return out
  }

  private fun computeEdgeGrid(luma: FloatArray, w: Int, h: Int): FloatArray {
    val out = FloatArray(w * h)
    if (w < 3 || h < 3) return out
    for (y in 1 until h - 1) {
      val row = y * w
      for (x in 1 until w - 1) {
        val gx = luma[row + x + 1] - luma[row + x - 1]
        val gy = luma[(y + 1) * w + x] - luma[(y - 1) * w + x]
        out[row + x] = hypot(gx, gy).coerceAtMost(1f)
      }
    }
    return out
  }

  private fun hasSufficientContrast(
    luma: FloatArray,
    gridW: Int,
    startX: Int,
    startY: Int,
    size: Int,
  ): Boolean {
    var minVal = 1f
    var maxVal = 0f
    val step = (size / 6).coerceAtLeast(1)
    var y = startY
    while (y < startY + size) {
      var x = startX
      while (x < startX + size) {
        val v = luma[y * gridW + x]
        if (v < minVal) minVal = v
        if (v > maxVal) maxVal = v
        x += step
      }
      y += step
    }
    return (maxVal - minVal) >= 0.30f
  }

  private fun hasCleanOuterRing(
    luma: FloatArray,
    gridW: Int,
    gridH: Int,
    startX: Int,
    startY: Int,
    size: Int,
  ): Boolean {
    val pad = 3
    if (startX - pad < 0 || startY - pad < 0 || startX + size + pad >= gridW || startY + size + pad >= gridH) {
      return true
    }
    var sum = 0f
    var sumSq = 0f
    var count = 0
    for (x in (startX - pad)..(startX + size + pad) step 2) {
      val topV = luma[(startY - pad) * gridW + x]
      val botV = luma[(startY + size + pad) * gridW + x]
      sum += topV + botV
      sumSq += topV * topV + botV * botV
      count += 2
    }
    if (count == 0) return false
    val mean = sum / count
    val variance = (sumSq / count) - (mean * mean)
    return variance < 0.055f
  }

  private fun matchPatch(
    grid: FloatArray,
    gridW: Int,
    startX: Int,
    startY: Int,
    patchSize: Int,
    template: FloatArray,
    useAbsolute: Boolean,
  ): Float {
    val sample = FloatArray(TEMPLATE_SIZE * TEMPLATE_SIZE)
    var mean = 0f
    for (ty in 0 until TEMPLATE_SIZE) {
      val sy = startY + (ty * patchSize) / TEMPLATE_SIZE
      for (tx in 0 until TEMPLATE_SIZE) {
        val sx = startX + (tx * patchSize) / TEMPLATE_SIZE
        val v = grid[sy * gridW + sx]
        sample[ty * TEMPLATE_SIZE + tx] = v
        mean += v
      }
    }
    mean /= sample.size

    var tMean = 0f
    for (v in template) tMean += v
    tMean /= template.size

    var num = 0f
    var denA = 0f
    var denB = 0f
    for (i in sample.indices) {
      val a = sample[i] - mean
      val b = template[i] - tMean
      num += a * b
      denA += a * a
      denB += b * b
    }
    val denom = sqrt(denA * denB)
    if (denom <= 1e-5f) return 0f
    val raw = num / denom
    return if (useAbsolute) abs(raw) else raw
  }

  internal fun buildCloseXTemplate(): FloatArray {
    val arr = FloatArray(TEMPLATE_SIZE * TEMPLATE_SIZE)
    for (y in 0 until TEMPLATE_SIZE) {
      for (x in 0 until TEMPLATE_SIZE) {
        val margin = x in 4..15 && y in 4..15
        val onDiag1 = abs(x - y) <= 1
        val onDiag2 = abs((TEMPLATE_SIZE - 1 - x) - y) <= 1
        arr[y * TEMPLATE_SIZE + x] = if (margin && (onDiag1 || onDiag2)) 1f else 0f
      }
    }
    return arr
  }

  internal fun buildCircledCloseXTemplate(): FloatArray {
    val arr = FloatArray(TEMPLATE_SIZE * TEMPLATE_SIZE)
    val cx = 9.5f
    val cy = 9.5f
    for (y in 0 until TEMPLATE_SIZE) {
      for (x in 0 until TEMPLATE_SIZE) {
        val dist = hypot(x - cx, y - cy)
        val onRing = dist in 7.1f..8.7f
        val inInner = dist <= 5.5f
        val onDiag1 = abs(x - y) <= 1
        val onDiag2 = abs((TEMPLATE_SIZE - 1 - x) - y) <= 1
        arr[y * TEMPLATE_SIZE + x] = if (onRing || (inInner && (onDiag1 || onDiag2))) 1f else 0f
      }
    }
    return arr
  }

  internal fun buildSkipChevronTemplate(): FloatArray {
    val arr = FloatArray(TEMPLATE_SIZE * TEMPLATE_SIZE)
    for (y in 0 until TEMPLATE_SIZE) {
      for (x in 0 until TEMPLATE_SIZE) {
        val distFromMidY = abs(y - 9.5f)
        val firstChevronX = 8f - distFromMidY * 0.7f
        val secondChevronX = 14f - distFromMidY * 0.7f
        val inYRange = y in 4..15
        val onFirst = abs(x - firstChevronX) <= 1.1f
        val onSecond = abs(x - secondChevronX) <= 1.1f
        arr[y * TEMPLATE_SIZE + x] = if (inYRange && (onFirst || onSecond)) 1f else 0f
      }
    }
    return arr
  }

  internal fun buildSkipNextBarTemplate(): FloatArray {
    val arr = FloatArray(TEMPLATE_SIZE * TEMPLATE_SIZE)
    for (y in 0 until TEMPLATE_SIZE) {
      for (x in 0 until TEMPLATE_SIZE) {
        val distFromMidY = abs(y - 9.5f)
        val inYRange = y in 4..15
        val triLeft = 4f
        val triRight = 12f - distFromMidY * 1.2f
        val inTriangle = inYRange && x >= triLeft && x <= triRight
        val onBar = inYRange && x in 14..15
        arr[y * TEMPLATE_SIZE + x] = if (inTriangle || onBar) 1f else 0f
      }
    }
    return arr
  }

  internal fun buildCircledSkipNextBarTemplate(): FloatArray {
    val arr = FloatArray(TEMPLATE_SIZE * TEMPLATE_SIZE)
    val cx = 9.5f
    val cy = 9.5f
    for (y in 0 until TEMPLATE_SIZE) {
      for (x in 0 until TEMPLATE_SIZE) {
        val dist = hypot(x - cx, y - cy)
        val inCircle = dist <= 8.2f
        val distFromMidY = abs(y - cy)
        val inYRange = y in 6..13
        val triLeft = 6.2f
        val triRight = 11.4f - distFromMidY * 1.2f
        val inTriangle = inYRange && x >= triLeft && x <= triRight
        val onBar = inYRange && x in 12..13
        arr[y * TEMPLATE_SIZE + x] =
          when {
            inTriangle || onBar -> 1f
            inCircle -> 0.25f
            else -> 0.9f
          }
      }
    }
    return arr
  }

  internal fun buildRightArrowTemplate(): FloatArray {
    val arr = FloatArray(TEMPLATE_SIZE * TEMPLATE_SIZE)
    for (y in 0 until TEMPLATE_SIZE) {
      for (x in 0 until TEMPLATE_SIZE) {
        val distFromMidY = abs(y - 9.5f)
        val onShaft = abs(y - 9.5f) <= 1.0f && x in 4..14
        val onHead = distFromMidY <= 4.5f && abs(x - (15f - distFromMidY)) <= 1.1f
        arr[y * TEMPLATE_SIZE + x] = if (onShaft || onHead) 1f else 0f
      }
    }
    return arr
  }

  internal fun buildSingleChevronTemplate(): FloatArray {
    val arr = FloatArray(TEMPLATE_SIZE * TEMPLATE_SIZE)
    for (y in 0 until TEMPLATE_SIZE) {
      for (x in 0 until TEMPLATE_SIZE) {
        val distFromMidY = abs(y - 9.5f)
        val inYRange = y in 4..15
        val chevronX = 12.5f - distFromMidY * 0.9f
        arr[y * TEMPLATE_SIZE + x] = if (inYRange && abs(x - chevronX) <= 1.1f) 1f else 0f
      }
    }
    return arr
  }

  internal fun buildCircledRightArrowTemplate(): FloatArray {
    val arr = FloatArray(TEMPLATE_SIZE * TEMPLATE_SIZE)
    val cx = 9.5f
    val cy = 9.5f
    for (y in 0 until TEMPLATE_SIZE) {
      for (x in 0 until TEMPLATE_SIZE) {
        val dist = hypot(x - cx, y - cy)
        val onRing = dist in 7.1f..8.7f
        val distFromMidY = abs(y - cy)
        val onShaft = dist <= 5.5f && distFromMidY <= 0.9f && x in 5..12
        val onHead = dist <= 5.5f && distFromMidY <= 3.5f && abs(x - (13.5f - distFromMidY)) <= 1.0f
        arr[y * TEMPLATE_SIZE + x] = if (onRing || onShaft || onHead) 1f else 0f
      }
    }
    return arr
  }
}
