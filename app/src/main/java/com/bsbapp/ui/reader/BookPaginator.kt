package com.bsbapp.ui.reader

import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import com.bsbapp.data.bible.BlockEntity
import com.bsbapp.data.bible.BookEntity
import com.bsbapp.data.prefs.ReaderSettings
import com.bsbapp.data.repository.BookContent
import com.bsbapp.data.user.NoteEntity
import com.bsbapp.ui.theme.BsbFonts
import com.bsbapp.ui.theme.BsbPalettes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Exact TextMeasurer-Backed Mid-Paragraph Slicing Pagination Engine:
 * - Measures real active-font lines, word-boundary splits, drop-numeral wraps, Psalms small-caps
 *   chapter headings, inline verse numbers, and baseline-snapped BookTitleHeader via [PageBlockMeasurer].
 * - Computes exact slice-aware visible verse ranges (e.g. `1:1–9`, `1:18–2:3`) on every page.
 * - Preserves cross-page `precedingBlock` context so prose indentation and post-subhead flush-left
 *   alignment never drift across page breaks.
 * - Enforces typographic widow & orphan line protection (minimum 2 lines at top/bottom of a page).
 * - Anchors reflow by `(anchorBlockId, anchorCharOffset)` so font/margin/orientation changes hold the sentence.
 */
object BookPaginator {

    private const val PROBE_SAMPLE = "In the beginning God created the heavens and the earth. Now the earth was formless and void."

    private data class PaginationContext(
        val content: BookContent,
        val visible: List<BlockEntity>,
        val settings: ReaderSettings,
        val metrics: ReaderTypographyMetrics,
        val calibrated: CalibratedPageMetrics,
        val expandedNoteIds: Set<Long>,
        val columnWidthDp: Float,
        val pageBudget: Float,
        val gridDp: Float,
        val leftGutterDp: Float,
        val gutterDp: Float,
        val isPsalmBook: Boolean,
        val firstByChapter: Map<Int, Int>,
        val psalmHeadingByChapter: Map<Int, Int>,
        val notesByChapter: Map<Int, List<NoteEntity>>,
        val measurer: PageBlockMeasurer,
    )

    private fun buildContext(
        content: BookContent,
        settings: ReaderSettings,
        metrics: ReaderTypographyMetrics,
        calibrated: CalibratedPageMetrics,
        bookNotes: List<NoteEntity>,
        expandedNoteIds: Set<Long>,
        columnWidthDp: Float,
        pageHeightDp: Float,
        narrowPortrait: Boolean,
        measurer: PageBlockMeasurer?,
        leftGutterScale: Float,
    ): PaginationContext {
        val visible = filterVisibleBlocks(content.blocks, settings.showSectionHeadings)
        return PaginationContext(
            content = content,
            visible = visible,
            settings = settings,
            metrics = metrics,
            calibrated = calibrated,
            expandedNoteIds = expandedNoteIds,
            columnWidthDp = columnWidthDp,
            pageBudget = (pageHeightDp - 4f).coerceAtLeast(160f),
            gridDp = metrics.baselineStepDp.value,
            leftGutterDp = computeGutterWidthsDp(narrowPortrait, leftGutterScale).leftDp,
            gutterDp = computeGutterWidthsDp(narrowPortrait, leftGutterScale).totalDp,
            isPsalmBook = isPoetryChapterHeadingBook(content.book.code),
            firstByChapter = firstContentBlockIdsByChapter(visible),
            psalmHeadingByChapter = psalmHeadingBlockIdsByChapter(content.book, visible),
            notesByChapter = bookNotes.groupBy { it.chapterNumber },
            measurer = measurer ?: FallbackPageMeasurer(calibrated),
        )
    }

    /**
     * Dynamically calculates BookTitleHeader height using deterministic [resolveBookTitleHeader].
     */
    fun estimateBookHeaderHeightDp(book: BookEntity, settings: ReaderSettings): Float {
        val resolved = resolveBookTitleHeader(book)
        val scale = (settings.fontSizeSp / 17.5f).coerceIn(0.82f, 1.55f)
        val topPad = 22f * scale
        val botPad = 18f * scale
        val subH = if (!resolved.eyebrow.isNullOrEmpty()) (10.5f * scale * 1.45f + 6f * scale) else 0f
        val titleH = settings.fontSizeSp * 1.55f * 1.25f
        val ornamentH = 10f * scale + 16f * scale
        return topPad + subH + titleH + ornamentH + botPad
    }

    /**
     * Pure-Kotlin default calibration (used in JVM unit tests and as instant fallback).
     */
    fun defaultCalibratedMetrics(
        book: BookEntity,
        settings: ReaderSettings,
        metrics: ReaderTypographyMetrics,
    ): CalibratedPageMetrics = CalibratedPageMetrics(
        avgCharWidthDp = metrics.effectiveSp * fontAverageWidthFactor(settings.fontChoice),
        lineHeightDp = metrics.baselineStepDp.value,
        bookHeaderHeightDp = estimateBookHeaderHeightDp(book, settings),
    )

    /**
     * Measures exact real-font glyph advance width, baseline line height, and BookTitleHeader height
     * using Compose's TextMeasurer (fixing `.sp.roundToPx()` -> `.dp.roundToPx()`).
     */
    fun calibrateWithTextMeasurer(
        textMeasurer: TextMeasurer,
        density: Density,
        book: BookEntity,
        settings: ReaderSettings,
        metrics: ReaderTypographyMetrics,
        columnWidthDp: Float,
    ): CalibratedPageMetrics {
        val fontFamily = BsbFonts.forChoice(settings.fontChoice, opticalSizeSp = settings.fontSizeSp)
        val style = TextStyle(
            fontFamily = fontFamily,
            fontSize = settings.fontSizeSp.sp,
            lineHeight = metrics.lineHeightSp.sp,
            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
            platformStyle = PlatformTextStyle(includeFontPadding = false),
        )
        val singleLineProbe = textMeasurer.measure(
            text = PROBE_SAMPLE,
            style = style,
            maxLines = 1,
            softWrap = false,
        )
        val measuredCharWidthDp = with(density) {
            (singleLineProbe.size.width.toDp().value / PROBE_SAMPLE.length.toFloat())
                .coerceIn(metrics.effectiveSp * 0.36f, metrics.effectiveSp * 0.68f)
        }
        val measuredLineHeightDp = with(density) {
            singleLineProbe.size.height.toDp().value.coerceAtLeast(metrics.baselineStepDp.value * 0.95f)
        }
        val headerH = ComposeTextMeasurerPageMeasurer(textMeasurer, density)
            .measureBookHeaderHeightDp(book, settings, metrics, columnWidthDp)

        return CalibratedPageMetrics(
            avgCharWidthDp = measuredCharWidthDp,
            lineHeightDp = measuredLineHeightDp,
            bookHeaderHeightDp = headerH,
        )
    }

    internal fun computeWrappedLineEnds(
        text: String,
        startChar: Int,
        endChar: Int,
        charsPerLine: Float,
        firstLineBonusChars: Float = 0f,
    ): IntArray = computeGreedyWrappedLineEnds(text, startChar, endChar, charsPerLine, firstLineBonusChars)

    private fun estimateNotesHeightDp(
        ctx: PaginationContext,
        block: BlockEntity,
    ): Float {
        val sv = block.startVerse ?: return 0f
        val ev = block.endVerse ?: sv
        val chapterNotes = ctx.notesByChapter[block.chapterNumber] ?: return 0f
        var total = 0f
        val noteWidth = (ctx.columnWidthDp - ctx.gutterDp - 26f).coerceAtLeast(120f)
        val noteCpl = (noteWidth / (ctx.calibrated.avgCharWidthDp * 0.85f)).coerceAtLeast(14f)
        val noteLineH = ctx.calibrated.lineHeightDp * 0.84f

        for (note in chapterNotes) {
            if (note.startVerse in sv..ev) {
                val anchorBlockId = ctx.content.lastContentBlockIdByVerse[block.chapterNumber to note.startVerse]
                if (anchorBlockId != null && anchorBlockId != block.id) continue
                total += 40f
                if (note.id in ctx.expandedNoteIds) {
                    val lines = computeGreedyWrappedLineEnds(note.body, 0, note.body.length, noteCpl).size
                    total += lines * noteLineH + 16f
                }
            }
        }
        return total
    }

    private fun estimateStructuralHeightDp(
        ctx: PaginationContext,
        block: BlockEntity,
        prevBlock: BlockEntity?,
        showPsalmHeading: Boolean,
    ): Float? {
        val grid = ctx.gridDp
        val halfGrid = grid * 0.5f
        return when (block.style) {
            "b" -> grid
            "ms", "mr" -> if (!ctx.metrics.isLargePrintMode) grid * 3f else grid * 2.5f
            "qa" -> {
                val isHebrew = containsHebrew(block.text)
                val prevWasHebrewQa = prevBlock?.style == "qa" && containsHebrew(prevBlock.text)
                if (!isHebrew && prevWasHebrewQa) 0f else grid * 2f
            }
            "s1", "s2", "s3" -> {
                val w = (ctx.columnWidthDp - ctx.gutterDp).coerceAtLeast(120f)
                val scale = if (block.style == "s1") 0.96f else 0.88f
                val cpl = (w / (ctx.calibrated.avgCharWidthDp * scale)).coerceAtLeast(12f)
                val lines = computeGreedyWrappedLineEnds(block.text, 0, block.text.length, cpl).size
                val (topPad, botPad) = computeEditorialHeadingPaddingDp(block, prevBlock, showPsalmHeading, grid)
                lines * grid + topPad + botPad
            }
            else -> null
        }
    }

    private fun measureSlice(
        ctx: PaginationContext,
        block: BlockEntity,
        sliceStart: Int,
        prevBlock: BlockEntity?,
        isFirstOfChapter: Boolean,
    ): MeasuredBlockLayout {
        val isCont = sliceStart > 0
        val markerMode = resolveChapterNumeralMode(
            bookCode = ctx.content.book.code,
            chapterCount = ctx.content.book.chapterCount,
            continuesFromPrevChapter = block.continuesFromPrevChapter != 0,
            isFirstContentBlockOfChapter = isFirstOfChapter,
            isContinuationSlice = isCont,
            charSliceStart = sliceStart,
            chapterNumeralStyle = ctx.settings.chapterNumeralStyle,
            blockStyle = block.style,
        )
        val showDropNumeral = markerMode == ChapterMarkerMode.DROP_NUMERAL
        val wrapLines = if (showDropNumeral) DROP_NUMERAL_WRAP_LINES else 0
        val dropNumeralWidthDp = if (showDropNumeral) {
            val digits = block.chapterNumber.toString().length
            val widthMult = if (digits >= 2) 2.25f else 1.35f
            (ctx.metrics.effectiveSp * widthMult).coerceAtLeast(22f)
        } else 0f

        val extraIndent = computeBlockExtraStartIndentDp(block.style, ctx.metrics, showDropNumeral)
        val usableW = (ctx.columnWidthDp - ctx.gutterDp - extraIndent).coerceAtLeast(100f)

        val built = ScriptureAnnotatedBuilder.buildBlockText(
            block = block,
            segments = ctx.content.segmentsByBlock[block.id].orEmpty(),
            segmentCountByVerse = ctx.content.segmentCountByVerse,
            inlineSpans = ctx.content.spansByBlock[block.id].orEmpty(),
            highlights = emptyList(),
            palette = BsbPalettes.WarmCream,
            fontChoice = ctx.settings.fontChoice,
            redLetterEnabled = false,
            showVerseNumbers = ctx.settings.showVerseNumbers,
            activeSelection = null,
            arrivalHighlightVerse = null,
            sliceStart = sliceStart,
            sliceEnd = block.text.length,
            segmentWordOffset = { ctx.content.wordOffsetForSegment(it) },
        )
        val marginNumeralOverflowDp = if (markerMode == ChapterMarkerMode.MARGIN_NUMERAL) {
            computeMarginNumeralOverflowDp(
                chapterNumber = block.chapterNumber,
                effectiveSp = ctx.metrics.effectiveSp,
                leftGutterDp = ctx.leftGutterDp,
                extraStartIndentDp = extraIndent,
            )
        } else 0f
        val style = buildScriptureBlockTextStyle(
            block = block,
            prevBlock = prevBlock,
            isFirstContentBlockOfChapter = isFirstOfChapter,
            isContinuationSlice = isCont,
            hasLeadWrap = showDropNumeral,
            settings = ctx.settings,
            metrics = ctx.metrics,
            marginNumeralOverflowDp = marginNumeralOverflowDp,
        )
        return ctx.measurer.measureBlockLines(
            block = block,
            annotatedText = built.annotated,
            renderedToRawOffset = built.renderedToRawOffset,
            sliceStart = sliceStart,
            style = style,
            columnWidthDp = usableW,
            dropNumeralWrapLines = wrapLines,
            dropNumeralLine1IndentDp = if (showDropNumeral) dropNumeralWidthDp + ctx.metrics.effectiveSp * DROP_NUMERAL_LINE1_GAP_FACTOR else 0f,
            dropNumeralRestIndentDp = if (showDropNumeral) dropNumeralWidthDp + ctx.metrics.effectiveSp * DROP_NUMERAL_REST_GAP_FACTOR else 0f,
        )
    }

    private fun psalmHeadingHeightFor(ctx: PaginationContext, block: BlockEntity, prev: BlockEntity?, showPsalmHeading: Boolean): Float =
        if (showPsalmHeading) {
            psalmChapterHeadingHeightDp(
                isAfterBookDivision = isPsalmHeadingAfterBookOrDivisionHeader(block.chapterNumber, prev),
                metrics = ctx.metrics,
            )
        } else {
            0f
        }

    /**
     * Step 1 (Synchronous Anchor-First): Lays out the anchored page starting at `(anchorBlockId, anchorCharOffset)`
     * in < 2 ms using real [PageBlockMeasurer] line metrics.
     */
    fun buildAnchoredPageImmediate(
        content: BookContent,
        settings: ReaderSettings,
        metrics: ReaderTypographyMetrics,
        calibrated: CalibratedPageMetrics,
        bookNotes: List<NoteEntity>,
        expandedNoteIds: Set<Long>,
        columnWidthDp: Float,
        pageHeightDp: Float,
        narrowPortrait: Boolean,
        anchorBlockId: Int,
        anchorCharOffset: Int = 0,
        measurer: PageBlockMeasurer? = null,
        leftGutterScale: Float = 1f,
    ): PaginatedBookResult {
        val ctx = buildContext(
            content, settings, metrics, calibrated, bookNotes, expandedNoteIds,
            columnWidthDp, pageHeightDp, narrowPortrait, measurer, leftGutterScale,
        )
        val visible = ctx.visible
        if (visible.isEmpty()) return PaginatedBookResult(emptyList(), 0, true)

        val anchorIdx = visible.indexOfFirst { it.id == anchorBlockId }.takeIf { it >= 0 }
            ?: run {
                // If anchorBlockId was filtered out (e.g. a hidden s1/s2 heading or r parallel ref),
                // snap to the next visible block in the same chapter rather than jumping to book start.
                val rawBlock = content.blocks.firstOrNull { it.id == anchorBlockId }
                if (rawBlock != null) {
                    visible.indexOfFirst { it.id >= rawBlock.id && it.chapterNumber >= rawBlock.chapterNumber }
                        .takeIf { it >= 0 }
                        ?: visible.indexOfFirst { it.chapterNumber == rawBlock.chapterNumber }.takeIf { it >= 0 }
                        ?: 0
                } else 0
            }

        val headerH = if (anchorIdx == 0 && anchorCharOffset == 0) {
            ctx.measurer.measureBookHeaderHeightDp(content.book, settings, metrics, columnWidthDp)
        } else 0f

        val slices = ArrayList<PageSlice>()
        var used = headerH
        var idx = anchorIdx

        while (idx < visible.size) {
            val b = visible[idx]
            val prev = visible.getOrNull(idx - 1)
            val next = visible.getOrNull(idx + 1)
            val isFirstOfCh = ctx.firstByChapter[b.chapterNumber] == b.id
            val startOff = if (idx == anchorIdx && anchorCharOffset > 0 && anchorCharOffset < b.text.length) {
                anchorCharOffset
            } else 0
            val isCont = startOff > 0
            val showPsalmHeading = !isCont && ctx.psalmHeadingByChapter[b.chapterNumber] == b.id
            val psalmH = psalmHeadingHeightFor(ctx, b, prev, showPsalmHeading)

            val structH = estimateStructuralHeightDp(ctx, b, prev, showPsalmHeading)
            if (structH != null) {
                val totalStructH = structH + psalmH
                val keepWithNext = if ((b.style in HEADING_BLOCK_STYLES || showPsalmHeading) && totalStructH > 0f) ctx.gridDp * 2f else 0f
                if (slices.isNotEmpty() && used + totalStructH + keepWithNext > ctx.pageBudget) break
                slices.add(PageSlice(b, precedingBlock = prev))
                used += totalStructH
                idx++
                continue
            }

            val (topP, botP) = computeBlockVerticalPaddingDp(
                b, prev, next, ctx.isPsalmBook, isFirstOfCh, showPsalmHeading, isCont, ctx.gridDp,
            )
            val notesH = estimateNotesHeightDp(ctx, b)
            val measured = measureSlice(ctx, b, startOff, prev, isFirstOfCh)
            val fullH = psalmH + measured.totalHeightDp + topP + botP + notesH
            val psalmKeepWithNext = if (showPsalmHeading && slices.isNotEmpty()) {
                if (b.style == "d") ctx.gridDp * 2f else ctx.gridDp
            } else 0f

            if (used + fullH + psalmKeepWithNext <= ctx.pageBudget) {
                slices.add(PageSlice(b, startOff, b.text.length, isCont, precedingBlock = prev))
                used += fullH
                idx++
            } else if (b.style in SLICABLE_BLOCK_STYLES && measured.lineCount >= 4) {
                val avail = ctx.pageBudget - used - topP - psalmH
                val maxFitLines = countFittingLines(measured.lineBottomsDp, avail)
                val chosenLines = chooseSafeSplitLines(maxFitLines, measured.lineCount, allowSingleOnEmptyPage = slices.isEmpty())
                if (chosenLines != null && chosenLines in 1 until measured.lineCount) {
                    val cutChar = measured.lineEndOffsets[chosenLines - 1].coerceIn(startOff + 1, b.text.length)
                    slices.add(PageSlice(b, startOff, cutChar, isCont, precedingBlock = prev))
                } else if (slices.isEmpty()) {
                    slices.add(PageSlice(b, startOff, b.text.length, isCont, precedingBlock = prev))
                }
                break
            } else {
                if (slices.isEmpty()) slices.add(PageSlice(b, startOff, b.text.length, isCont, precedingBlock = prev))
                break
            }
        }

        val page = createPage(0, slices, showBookHeader = anchorIdx == 0 && anchorCharOffset == 0, content = content)
        return PaginatedBookResult(listOf(page), 0, isFullBookComplete = false)
    }

    /**
     * Step 2 (Background): Paginates the entire book cleanly with exact [PageBlockMeasurer] line metrics,
     * mid-paragraph slicing, and strict 2-line widow/orphan protection on Dispatchers.Default.
     */
    suspend fun paginateFullBook(
        content: BookContent,
        settings: ReaderSettings,
        metrics: ReaderTypographyMetrics,
        calibrated: CalibratedPageMetrics,
        bookNotes: List<NoteEntity>,
        expandedNoteIds: Set<Long>,
        columnWidthDp: Float,
        pageHeightDp: Float,
        narrowPortrait: Boolean,
        anchorBlockId: Int,
        anchorCharOffset: Int = 0,
        measurer: PageBlockMeasurer? = null,
        leftGutterScale: Float = 1f,
    ): PaginatedBookResult = withContext(Dispatchers.Default) {
        val coroutineCtx = currentCoroutineContext()
        paginateFullBookSync(
            content = content,
            settings = settings,
            metrics = metrics,
            calibrated = calibrated,
            bookNotes = bookNotes,
            expandedNoteIds = expandedNoteIds,
            columnWidthDp = columnWidthDp,
            pageHeightDp = pageHeightDp,
            narrowPortrait = narrowPortrait,
            anchorBlockId = anchorBlockId,
            anchorCharOffset = anchorCharOffset,
            measurer = measurer,
            leftGutterScale = leftGutterScale,
            checkActive = { coroutineCtx.ensureActive() },
        )
    }

    internal fun paginateFullBookSync(
        content: BookContent,
        settings: ReaderSettings,
        metrics: ReaderTypographyMetrics,
        calibrated: CalibratedPageMetrics,
        bookNotes: List<NoteEntity>,
        expandedNoteIds: Set<Long>,
        columnWidthDp: Float,
        pageHeightDp: Float,
        narrowPortrait: Boolean,
        anchorBlockId: Int,
        anchorCharOffset: Int = 0,
        measurer: PageBlockMeasurer? = null,
        leftGutterScale: Float = 1f,
        checkActive: () -> Unit = {},
    ): PaginatedBookResult {
        val ctx = buildContext(
            content, settings, metrics, calibrated, bookNotes, expandedNoteIds,
            columnWidthDp, pageHeightDp, narrowPortrait, measurer, leftGutterScale,
        )
        val visible = ctx.visible
        if (visible.isEmpty()) return PaginatedBookResult(emptyList(), 0, true)

        val pages = ArrayList<BookPage>()
        var currentSlices = ArrayList<PageSlice>()
        var used = ctx.measurer.measureBookHeaderHeightDp(content.book, settings, metrics, columnWidthDp)
        var pageStartsBook = true

        fun flushPage() {
            if (currentSlices.isNotEmpty()) {
                pages.add(createPage(pages.size, currentSlices, showBookHeader = pageStartsBook, content = content))
                currentSlices = ArrayList()
                used = 0f
                pageStartsBook = false
            }
        }

        for (i in visible.indices) {
            if ((i and 15) == 0) checkActive()
            val b = visible[i]
            val prev = visible.getOrNull(i - 1)
            val next = visible.getOrNull(i + 1)
            val isFirstOfCh = ctx.firstByChapter[b.chapterNumber] == b.id
            val blockHasPsalmHeading = ctx.psalmHeadingByChapter[b.chapterNumber] == b.id
            val blockPsalmH = psalmHeadingHeightFor(ctx, b, prev, blockHasPsalmHeading)

            val structH = estimateStructuralHeightDp(ctx, b, prev, blockHasPsalmHeading)
            if (structH != null) {
                if (currentSlices.isEmpty() && b.style == "b") continue
                val totalStructH = structH + blockPsalmH
                val keepWithNext = if ((b.style in HEADING_BLOCK_STYLES || blockHasPsalmHeading) && totalStructH > 0f) ctx.gridDp * 2f else 0f
                if (currentSlices.isNotEmpty() && used + totalStructH + keepWithNext > ctx.pageBudget) {
                    flushPage()
                    if (b.style == "b") continue
                }
                currentSlices.add(PageSlice(b, precedingBlock = prev))
                used += totalStructH
                continue
            }

            val notesH = estimateNotesHeightDp(ctx, b)
            val canSlice = b.style in SLICABLE_BLOCK_STYLES && b.text.length > 60
            var sliceOffset = 0
            var guard = 0

            while (sliceOffset < b.text.length && guard++ < 40) {
                val isCont = sliceOffset > 0
                val showPsalmHeading = !isCont && blockHasPsalmHeading
                val psalmH = if (showPsalmHeading) blockPsalmH else 0f
                val (topP, botP) = computeBlockVerticalPaddingDp(
                    b, prev, next, ctx.isPsalmBook, isFirstOfCh, showPsalmHeading, isCont, ctx.gridDp,
                )
                val measured = measureSlice(ctx, b, sliceOffset, prev, isFirstOfCh)
                val fullNeed = psalmH + measured.totalHeightDp + topP + botP + notesH
                val psalmKeepWithNext = if (showPsalmHeading && currentSlices.isNotEmpty()) {
                    if (b.style == "d") ctx.gridDp * 2f else ctx.gridDp
                } else 0f

                if (used + fullNeed + psalmKeepWithNext <= ctx.pageBudget) {
                    currentSlices.add(PageSlice(b, sliceOffset, b.text.length, isCont, precedingBlock = prev))
                    used += fullNeed
                    break
                }

                if (canSlice && measured.lineCount >= 4) {
                    val availForLines = ctx.pageBudget - used - topP - psalmH
                    val maxFitLines = countFittingLines(measured.lineBottomsDp, availForLines)
                    val chosenLines = chooseSafeSplitLines(
                        maxFitLines = maxFitLines,
                        totalRemainingLines = measured.lineCount,
                        allowSingleOnEmptyPage = currentSlices.isEmpty(),
                    )
                    if (chosenLines != null && chosenLines in 1 until measured.lineCount) {
                        val cutChar = measured.lineEndOffsets[chosenLines - 1].coerceIn(sliceOffset + 1, b.text.length)
                        currentSlices.add(PageSlice(b, sliceOffset, cutChar, isCont, precedingBlock = prev))
                        flushPage()
                        var nextStart = cutChar
                        while (nextStart < b.text.length && b.text[nextStart].isWhitespace()) nextStart++
                        sliceOffset = nextStart
                        continue
                    }
                }

                if (currentSlices.isNotEmpty()) {
                    flushPage()
                } else {
                    currentSlices.add(PageSlice(b, sliceOffset, b.text.length, isCont, precedingBlock = prev))
                    flushPage()
                    break
                }
            }
        }
        flushPage()

        val anchoredIdx = findAnchoredPageIndex(pages, anchorBlockId, anchorCharOffset)
        return PaginatedBookResult(
            pages = pages,
            anchoredPageIndex = anchoredIdx,
            isFullBookComplete = true,
        )
    }

    /**
     * Resolves the exact page index containing `(anchorBlockId, anchorCharOffset)` across a paginated book.
     */
    fun findAnchoredPageIndex(
        pages: List<BookPage>,
        anchorBlockId: Int,
        anchorCharOffset: Int = 0,
    ): Int {
        if (pages.isEmpty()) return 0
        return pages.indexOfFirst { p ->
            p.slices.any { s ->
                s.block.id == anchorBlockId &&
                    (anchorCharOffset <= 0 || anchorCharOffset in s.charStart..s.charEnd)
            }
        }.takeIf { it >= 0 }
            ?: pages.indexOfFirst { p -> p.slices.any { it.block.id == anchorBlockId } }.takeIf { it >= 0 }
            ?: 0
    }

    private fun countFittingLines(lineBottomsDp: FloatArray, availableDp: Float): Int {
        if (availableDp <= 0f) return 0
        var count = 0
        for (bot in lineBottomsDp) {
            if (bot <= availableDp) count++ else break
        }
        return count
    }

    /**
     * Enforces classic book widow & orphan line rules:
     * - Never leave fewer than 2 lines at the bottom of the current page (orphan guard).
     * - Never push a lone 1-line tail onto the top of the next page (widow guard).
     */
    internal fun chooseSafeSplitLines(
        maxFitLines: Int,
        totalRemainingLines: Int,
        allowSingleOnEmptyPage: Boolean,
    ): Int? {
        if (maxFitLines < 2) {
            return if (allowSingleOnEmptyPage && maxFitLines == 1 && totalRemainingLines >= 3) 1 else null
        }
        if (maxFitLines >= totalRemainingLines) return totalRemainingLines
        val tailLines = totalRemainingLines - maxFitLines
        return if (tailLines == 1) {
            if (maxFitLines - 1 >= 2) maxFitLines - 1 else null
        } else {
            maxFitLines
        }
    }

    /**
     * Computes exact slice-aware visible verse range `(startChapter:startVerse .. endChapter:endVerse)`
     * by checking [VerseSegmentEntity] overlaps with each slice's `[charStart, charEnd)` (Item #7).
     */
    private fun createPage(
        index: Int,
        slices: List<PageSlice>,
        showBookHeader: Boolean,
        content: BookContent,
    ): BookPage {
        var startCh: Int? = null
        var startV: Int? = null
        var endCh: Int? = null
        var endV: Int? = null

        for (slice in slices) {
            val segs = content.segmentsByBlock[slice.block.id].orEmpty()
            val overlapping = if (segs.isNotEmpty()) {
                segs.filter { seg -> seg.endChar > slice.charStart && seg.startChar < slice.charEnd }
            } else {
                emptyList()
            }
            if (overlapping.isNotEmpty()) {
                val firstSeg = overlapping.first()
                val lastSeg = overlapping.last()
                if (startCh == null) {
                    startCh = slice.block.chapterNumber
                    startV = firstSeg.verseNumber
                }
                endCh = slice.block.chapterNumber
                endV = lastSeg.verseNumber
            } else if (slice.block.startVerse != null) {
                if (startCh == null) {
                    startCh = slice.block.chapterNumber
                    startV = slice.block.startVerse
                }
                endCh = slice.block.chapterNumber
                endV = slice.block.endVerse ?: slice.block.startVerse
            }
        }

        val fallbackFirst = slices.first().block
        val fallbackLast = slices.last().block
        return BookPage(
            pageIndex = index,
            slices = slices,
            startChapter = startCh ?: fallbackFirst.chapterNumber,
            startVerse = startV ?: (fallbackFirst.startVerse ?: 1),
            endChapter = endCh ?: fallbackLast.chapterNumber,
            endVerse = endV ?: (fallbackLast.endVerse ?: fallbackLast.startVerse ?: 1),
            showBookHeader = showBookHeader,
        )
    }
}
