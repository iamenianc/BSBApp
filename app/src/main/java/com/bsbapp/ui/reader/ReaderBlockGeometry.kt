package com.bsbapp.ui.reader

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.TextLayoutResult
import com.bsbapp.data.bible.BlockEntity

internal data class UnderlineLineSegment(
    val startX: Float,
    val endX: Float,
    val baselineY: Float,
    val lineBottomY: Float,
)

/**
 * Unified geometry facade supporting BOTH standard full-width blocks AND two-part
 * wrap-around Drop Chapter Numeral blocks so hit-testing, left-gutter highlight bars,
 * right-gutter typographic sigla, and on-canvas selection handles align to exact pixel lines!
 */
internal data class BlockTextGeometry(
    val topLayout: TextLayoutResult,
    val topLineCount: Int,
    val topHeightPx: Float,
    val topIndentPx: Float,
    val bottomLayout: TextLayoutResult? = null,
    val bottomStartOffset: Int = Int.MAX_VALUE,
    val totalLength: Int = topLayout.layoutInput.text.length,
) {
    fun offsetForPosition(pos: Offset): Int {
        if (bottomLayout != null && pos.y >= topHeightPx) {
            val local = bottomLayout.getOffsetForPosition(Offset(pos.x, pos.y - topHeightPx))
            return (bottomStartOffset + local).coerceIn(0, totalLength)
        }
        val adjX = (pos.x - topIndentPx).coerceAtLeast(0f)
        val raw = topLayout.getOffsetForPosition(Offset(adjX, pos.y.coerceAtLeast(0f)))
        return raw.coerceIn(0, (bottomStartOffset - 1).coerceAtLeast(0).coerceAtMost(totalLength))
    }

    fun lineTop(renderedOffset: Int): Float {
        if (bottomLayout != null && renderedOffset >= bottomStartOffset) {
            val local = (renderedOffset - bottomStartOffset).coerceIn(0, (bottomLayout.layoutInput.text.length - 1).coerceAtLeast(0))
            val line = bottomLayout.getLineForOffset(local).coerceIn(0, bottomLayout.lineCount - 1)
            return topHeightPx + bottomLayout.getLineTop(line)
        }
        val clamped = renderedOffset.coerceIn(0, (topLayout.layoutInput.text.length - 1).coerceAtLeast(0))
        val line = topLayout.getLineForOffset(clamped).coerceIn(0, (topLineCount - 1).coerceAtLeast(0))
        return topLayout.getLineTop(line)
    }

    fun lineBottom(renderedOffset: Int): Float {
        if (bottomLayout != null && renderedOffset >= bottomStartOffset) {
            val local = (renderedOffset - bottomStartOffset).coerceIn(0, (bottomLayout.layoutInput.text.length - 1).coerceAtLeast(0))
            val line = bottomLayout.getLineForOffset(local).coerceIn(0, bottomLayout.lineCount - 1)
            return topHeightPx + bottomLayout.getLineBottom(line)
        }
        val clamped = renderedOffset.coerceIn(0, (topLayout.layoutInput.text.length - 1).coerceAtLeast(0))
        val line = topLayout.getLineForOffset(clamped).coerceIn(0, (topLineCount - 1).coerceAtLeast(0))
        return topLayout.getLineBottom(line)
    }

    fun globalLineIndex(renderedOffset: Int): Int {
        if (bottomLayout != null && renderedOffset >= bottomStartOffset) {
            val local = (renderedOffset - bottomStartOffset).coerceIn(0, (bottomLayout.layoutInput.text.length - 1).coerceAtLeast(0))
            return topLineCount + bottomLayout.getLineForOffset(local).coerceIn(0, bottomLayout.lineCount - 1)
        }
        val clamped = renderedOffset.coerceIn(0, (topLayout.layoutInput.text.length - 1).coerceAtLeast(0))
        return topLayout.getLineForOffset(clamped).coerceIn(0, (topLineCount - 1).coerceAtLeast(0))
    }

    fun charStartHandle(renderedOffset: Int): Triple<Float, Float, Float>? {
        if (totalLength == 0) return null
        if (renderedOffset >= bottomStartOffset) {
            val bl = bottomLayout ?: return null
            val maxI = (bl.layoutInput.text.length - 1).coerceAtLeast(0)
            val box = bl.getBoundingBox((renderedOffset - bottomStartOffset).coerceIn(0, maxI))
            return Triple(box.left, topHeightPx + box.top, topHeightPx + box.bottom)
        }
        val maxI = (topLayout.layoutInput.text.length - 1).coerceAtLeast(0)
        val box = topLayout.getBoundingBox(renderedOffset.coerceIn(0, maxI))
        return Triple(topIndentPx + box.left, box.top, box.bottom)
    }

    fun charEndHandle(renderedOffsetInclusive: Int): Triple<Float, Float, Float>? {
        if (totalLength == 0) return null
        if (renderedOffsetInclusive >= bottomStartOffset) {
            val bl = bottomLayout ?: return null
            val maxI = (bl.layoutInput.text.length - 1).coerceAtLeast(0)
            val box = bl.getBoundingBox((renderedOffsetInclusive - bottomStartOffset).coerceIn(0, maxI))
            return Triple(box.right, topHeightPx + box.top, topHeightPx + box.bottom)
        }
        val maxI = (topLayout.layoutInput.text.length - 1).coerceAtLeast(0)
        val box = topLayout.getBoundingBox(renderedOffsetInclusive.coerceIn(0, maxI))
        return Triple(topIndentPx + box.right, box.top, box.bottom)
    }

    fun underlineLineSegments(renderedRange: IntRange): List<UnderlineLineSegment> {
        if (totalLength == 0 || renderedRange.isEmpty()) return emptyList()
        val result = ArrayList<UnderlineLineSegment>()

        fun collectFromLayout(
            layout: TextLayoutResult,
            localStart: Int,
            localEndInclusive: Int,
            xOffset: Float,
            yOffset: Float,
        ) {
            val len = layout.layoutInput.text.length
            if (len == 0 || layout.lineCount == 0) return
            val clampedS = localStart.coerceIn(0, len - 1)
            val clampedE = localEndInclusive.coerceIn(clampedS, len - 1)
            val firstLine = layout.getLineForOffset(clampedS).coerceIn(0, layout.lineCount - 1)
            val lastLine = layout.getLineForOffset(clampedE).coerceIn(firstLine, layout.lineCount - 1)
            for (line in firstLine..lastLine) {
                val lineStart = if (line == firstLine) clampedS else layout.getLineStart(line).coerceIn(0, len - 1)
                val lineEnd = if (line == lastLine) {
                    clampedE
                } else {
                    (layout.getLineEnd(line, visibleEnd = true) - 1).coerceIn(lineStart, len - 1)
                }
                if (lineEnd < lineStart) continue
                val startBox = layout.getBoundingBox(lineStart)
                val endBox = layout.getBoundingBox(lineEnd)
                val startX = xOffset + minOf(startBox.left, endBox.left)
                val endX = xOffset + maxOf(startBox.right, endBox.right)
                if (endX > startX) {
                    result.add(
                        UnderlineLineSegment(
                            startX = startX,
                            endX = endX,
                            baselineY = yOffset + layout.getLineBaseline(line),
                            lineBottomY = yOffset + layout.getLineBottom(line),
                        )
                    )
                }
            }
        }

        val rangeStart = renderedRange.first.coerceIn(0, totalLength - 1)
        val rangeEnd = renderedRange.last.coerceIn(rangeStart, totalLength - 1)
        val topLen = topLayout.layoutInput.text.length
        if (topLen > 0 && rangeStart < bottomStartOffset) {
            val topEnd = minOf(rangeEnd, (bottomStartOffset - 1).coerceAtLeast(0), topLen - 1)
            if (topEnd >= rangeStart) {
                collectFromLayout(
                    layout = topLayout,
                    localStart = rangeStart,
                    localEndInclusive = topEnd,
                    xOffset = topIndentPx,
                    yOffset = 0f,
                )
            }
        }
        val bl = bottomLayout
        if (bl != null && rangeEnd >= bottomStartOffset) {
            val bStart = (rangeStart - bottomStartOffset).coerceAtLeast(0)
            val bEnd = (rangeEnd - bottomStartOffset).coerceAtLeast(bStart)
            collectFromLayout(
                layout = bl,
                localStart = bStart,
                localEndInclusive = bEnd,
                xOffset = 0f,
                yOffset = topHeightPx,
            )
        }
        return result
    }
}

/**
 * Viewport-global horizontal bounds of the paginated canvas for unified bezel rejection
 * and left/right edge-tap evaluation (Item 2).
 */
data class PaginatedTapViewport(
    val rootLeftPx: Float = 0f,
    val widthPx: Float = 0f,
)

/**
 * Evaluates bezel-rejection (outer dead zone) and left/right pagination tap zones (0..22% and 78..100%)
 * in viewport-global X coordinates.
 *
 * Returns:
 * - `null` if the tap falls inside the bezel dead zone (must be ignored)
 * - `-1` for left page-turn zone
 * - `+1` for right page-turn zone
 * - `0` for center reading zone
 */
internal fun evaluatePaginationTapZone(
    rootTapX: Float,
    viewportRootLeft: Float,
    viewportWidthPx: Float,
    bezelDeadZonePx: Float,
    allowLeftEdge: Boolean = true,
    allowRightEdge: Boolean = true,
): Int? {
    if (viewportWidthPx <= 0f) return 0
    val localX = rootTapX - viewportRootLeft
    if (localX < bezelDeadZonePx || localX > viewportWidthPx - bezelDeadZonePx) {
        return null
    }
    val frac = localX / viewportWidthPx
    return when {
        allowLeftEdge && frac < 0.22f -> -1
        allowRightEdge && frac > 0.78f -> 1
        else -> 0
    }
}

internal data class SelectionHandleAnchor(
    val rootEdgeX: Float,
    val rootLineTopY: Float,
    val rootLineBottomY: Float,
) {
    val rootLineCenterY: Float get() = (rootLineTopY + rootLineBottomY) * 0.5f
}

/**
 * Root-coordinate vertical & horizontal bounds of the active text selection,
 * used to float CompactSelectionBar intelligently above or below the selected verse.
 */
data class SelectionAnchorBounds(
    val topRootY: Float,
    val bottomRootY: Float,
    val centerRootX: Float,
)

internal data class SelectionHandlesSnapshot(
    val start: SelectionHandleAnchor? = null,
    val end: SelectionHandleAnchor? = null,
) {
    val verticalCenterRootY: Float?
        get() = when {
            start != null && end != null -> (start.rootLineTopY + end.rootLineBottomY) * 0.5f
            start != null -> start.rootLineCenterY
            end != null -> end.rootLineCenterY
            else -> null
        }

    val anchorBounds: SelectionAnchorBounds?
        get() = when {
            start != null && end != null -> SelectionAnchorBounds(
                topRootY = minOf(start.rootLineTopY, end.rootLineTopY),
                bottomRootY = maxOf(start.rootLineBottomY, end.rootLineBottomY),
                centerRootX = (start.rootEdgeX + end.rootEdgeX) * 0.5f,
            )
            start != null -> SelectionAnchorBounds(
                topRootY = start.rootLineTopY,
                bottomRootY = start.rootLineBottomY,
                centerRootX = start.rootEdgeX,
            )
            end != null -> SelectionAnchorBounds(
                topRootY = end.rootLineTopY,
                bottomRootY = end.rootLineBottomY,
                centerRootX = end.rootEdgeX,
            )
            else -> null
        }
}

/**
 * Shared reader-level coordinate registry of currently visible blocks' LayoutCoordinates,
 * BlockTextGeometry, and BuiltBlockText offset maps (Items 9 & 11).
 */
class ReaderBlockLayoutRegistry {
    private data class Entry(
        val block: BlockEntity,
        val coordinates: LayoutCoordinates?,
        val geometry: BlockTextGeometry?,
        val builtText: BuiltBlockText,
    )

    private val entries = LinkedHashMap<String, Entry>()

    /**
     * Incremented only when an entry with an active selection range updates or is removed,
     * keeping idle scroll recomposition cost at zero while keeping canvas selection handles synced.
     */
    var selectionLayoutVersion by mutableIntStateOf(0)
        private set

    internal fun update(
        key: String,
        block: BlockEntity,
        coordinates: LayoutCoordinates?,
        geometry: BlockTextGeometry?,
        builtText: BuiltBlockText,
    ) {
        val prev = entries[key]
        entries[key] = Entry(block, coordinates, geometry, builtText)
        val hadSelection = prev?.builtText?.selectionRenderedRange != null
        val hasSelection = builtText.selectionRenderedRange != null
        if (hadSelection || hasSelection) {
            selectionLayoutVersion++
        }
    }

    fun remove(key: String) {
        val removed = entries.remove(key)
        if (removed?.builtText?.selectionRenderedRange != null) {
            selectionLayoutVersion++
        }
    }

    fun clear() {
        val hadAnySelection = entries.values.any { it.builtText.selectionRenderedRange != null }
        entries.clear()
        if (hadAnySelection) {
            selectionLayoutVersion++
        }
    }

    internal fun resolveSelectionHandles(selection: ActiveWordSelection): SelectionHandlesSnapshot {
        // Read version so Compose observers re-evaluate whenever selected blocks re-layout or scroll
        @Suppress("UNUSED_VARIABLE")
        val v = selectionLayoutVersion

        var bestStartEntry: Entry? = null
        var bestEndEntry: Entry? = null

        for (entry in entries.values) {
            if (entry.block.bookId != selection.bookId || entry.block.chapterNumber != selection.chapterNumber) continue
            val selRange = entry.builtText.selectionRenderedRange ?: continue
            if (selRange.isEmpty()) continue
            val coords = entry.coordinates ?: continue
            if (!coords.isAttached) continue
            if (entry.geometry == null) continue

            if (entry.block.id == selection.startBlockId) {
                if (bestStartEntry == null || entry.builtText.sliceStart < bestStartEntry.builtText.sliceStart) {
                    bestStartEntry = entry
                }
            }
            if (entry.block.id == selection.endBlockId) {
                if (bestEndEntry == null || entry.builtText.sliceEnd > bestEndEntry.builtText.sliceEnd) {
                    bestEndEntry = entry
                }
            }
        }

        val startAnchor = bestStartEntry?.let { entry ->
            val coords = entry.coordinates ?: return@let null
            val geom = entry.geometry ?: return@let null
            val selRange = entry.builtText.selectionRenderedRange ?: return@let null
            geom.charStartHandle(selRange.first)?.let { (hx, hTop, hBot) ->
                val topRoot = coords.localToRoot(Offset(hx, hTop))
                val botRoot = coords.localToRoot(Offset(hx, hBot))
                SelectionHandleAnchor(
                    rootEdgeX = botRoot.x,
                    rootLineTopY = topRoot.y,
                    rootLineBottomY = botRoot.y,
                )
            }
        }

        val endAnchor = bestEndEntry?.let { entry ->
            val coords = entry.coordinates ?: return@let null
            val geom = entry.geometry ?: return@let null
            val selRange = entry.builtText.selectionRenderedRange ?: return@let null
            geom.charEndHandle(selRange.last)?.let { (hx, hTop, hBot) ->
                val topRoot = coords.localToRoot(Offset(hx, hTop))
                val botRoot = coords.localToRoot(Offset(hx, hBot))
                SelectionHandleAnchor(
                    rootEdgeX = botRoot.x,
                    rootLineTopY = topRoot.y,
                    rootLineBottomY = botRoot.y,
                )
            }
        }

        return SelectionHandlesSnapshot(start = startAnchor, end = endAnchor)
    }

    fun hitTest(rootPosition: Offset): Pair<BlockEntity, Int>? {
        var bestEntry: Entry? = null
        var bestScore = Float.MAX_VALUE

        for (entry in entries.values) {
            val coords = entry.coordinates ?: continue
            if (!coords.isAttached) continue
            if (entry.geometry == null) continue

            val topLeft = coords.positionInRoot()
            val left = topLeft.x
            val right = left + coords.size.width.toFloat()
            val top = topLeft.y
            val bottom = top + coords.size.height.toFloat()

            val distX = when {
                rootPosition.x < left -> left - rootPosition.x
                rootPosition.x > right -> rootPosition.x - right
                else -> 0f
            }
            val distY = when {
                rootPosition.y < top -> top - rootPosition.y
                rootPosition.y > bottom -> rootPosition.y - bottom
                else -> 0f
            }
            // Weight horizontal column distance higher so two-page spreads (Verso/Recto) never cross-hit
            val score = distX * 4f + distY
            if (score < bestScore) {
                bestScore = score
                bestEntry = entry
                if (score == 0f) break
            }
        }

        val target = bestEntry ?: return null
        val coords = target.coordinates ?: return null
        val geom = target.geometry ?: return null
        val local = rootPosition - coords.positionInRoot()
        val clampedLocal = Offset(
            x = local.x.coerceIn(0f, coords.size.width.toFloat().coerceAtLeast(1f)),
            y = local.y.coerceIn(0f, coords.size.height.toFloat().coerceAtLeast(1f)),
        )
        val renderedOff = geom.offsetForPosition(clampedLocal)
        val rawOff = target.builtText.rawOffsetFor(renderedOff)
        return target.block to rawOff
    }
}
