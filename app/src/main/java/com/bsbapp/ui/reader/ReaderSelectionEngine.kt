package com.bsbapp.ui.reader

import com.bsbapp.data.bible.BlockEntity
import com.bsbapp.data.prefs.CopyFormat
import com.bsbapp.data.repository.AnnotationAnchorResolver
import com.bsbapp.data.repository.BookContent
import com.bsbapp.data.user.HighlightEntity

/**
 * Pure stateless selection & highlight hit-testing engine for the Reader.
 * Performs whole-verse word anchoring across multi-block poetry and prose,
 * handle/drag/nudge bounds resolution, and passage copy formatting with zero I/O or coroutines.
 */
internal object ReaderSelectionEngine {

    /**
     * Resolves the verse number for a tap at [rawCharOffset] in [block],
     * falling back to nearest segment, then block start verse, then [fallbackVerse].
     */
    fun resolveTappedVerse(
        content: BookContent,
        block: BlockEntity,
        rawCharOffset: Int,
        fallbackVerse: Int,
    ): Int {
        val segs = content.segmentsByBlock[block.id].orEmpty()
        val tappedSeg = segs.firstOrNull { rawCharOffset in it.startChar..it.endChar }
            ?: segs.minByOrNull { seg ->
                when {
                    rawCharOffset < seg.startChar -> seg.startChar - rawCharOffset
                    rawCharOffset > seg.endChar -> rawCharOffset - seg.endChar
                    else -> 0
                }
            }
        return tappedSeg?.verseNumber ?: block.startVerse ?: fallbackVerse
    }

    /**
     * Finds the first existing highlight covering [rawCharOffset] in [block].
     * When [fallbackToNearestSegment] is false (edge-tap Rule 15 check), [rawCharOffset]
     * must strictly fall inside a verse segment. When true (1-tap editing), falls back to
     * the closest segment in the block.
     */
    fun findHighlightAt(
        content: BookContent,
        highlights: List<HighlightEntity>,
        block: BlockEntity,
        rawCharOffset: Int,
        fallbackToNearestSegment: Boolean,
    ): HighlightEntity? {
        if (highlights.isEmpty()) return null
        val segs = content.segmentsByBlock[block.id].orEmpty()
        val tappedSeg = segs.firstOrNull { rawCharOffset in it.startChar..it.endChar }
            ?: if (fallbackToNearestSegment) {
                segs.minByOrNull { seg ->
                    when {
                        rawCharOffset < seg.startChar -> seg.startChar - rawCharOffset
                        rawCharOffset > seg.endChar -> rawCharOffset - seg.endChar
                        else -> 0
                    }
                }
            } else {
                null
            }
            ?: return null

        val segText = block.text.substring(
            tappedSeg.startChar.coerceIn(0, block.text.length),
            tappedSeg.endChar.coerceIn(0, block.text.length),
        )
        val localChar = (rawCharOffset - tappedSeg.startChar).coerceIn(0, segText.length)
        val tappedWord = AnnotationAnchorResolver.findWordAtChar(segText, localChar)
        val wholeWordIdx = if (tappedWord != null) {
            content.wordOffsetForSegment(tappedSeg) + tappedWord.wordIndex
        } else {
            -1
        }
        val verseNum = tappedSeg.verseNumber
        return highlights.firstOrNull { hl ->
            hl.chapterNumber == block.chapterNumber && when {
                hl.startVerse == hl.endVerse ->
                    verseNum == hl.startVerse && wholeWordIdx >= 0 && wholeWordIdx in hl.startWordIdx..hl.endWordIdx
                verseNum == hl.startVerse -> wholeWordIdx < 0 || wholeWordIdx >= hl.startWordIdx
                verseNum == hl.endVerse -> wholeWordIdx < 0 || wholeWordIdx <= hl.endWordIdx
                else -> verseNum in (hl.startVerse + 1) until hl.endVerse
            }
        }
    }

    /**
     * Resolve (verseNumber, wholeVerseWordIdx) for a raw character offset in [block].
     */
    fun resolveWholeVerseWordAt(
        content: BookContent,
        block: BlockEntity,
        rawCharOffset: Int,
    ): Pair<Int, Int>? {
        val segs = content.segmentsByBlock[block.id].orEmpty()
        if (segs.isEmpty()) return null
        val clamped = rawCharOffset.coerceIn(0, block.text.length)
        val seg = segs.firstOrNull { clamped in it.startChar..it.endChar }
            ?: segs.minByOrNull { s ->
                when {
                    clamped < s.startChar -> s.startChar - clamped
                    clamped > s.endChar -> clamped - s.endChar
                    else -> 0
                }
            }
            ?: return null
        val segText = block.text.substring(
            seg.startChar.coerceIn(0, block.text.length),
            seg.endChar.coerceIn(0, block.text.length),
        )
        val localChar = (clamped - seg.startChar).coerceIn(0, segText.length)
        val word = AnnotationAnchorResolver.findWordAtChar(segText, localChar) ?: return null
        val wholeIdx = content.wordOffsetForSegment(seg) + word.wordIndex
        return seg.verseNumber to wholeIdx
    }

    private fun findBlockIdForWordInVerse(
        content: BookContent,
        chapterNumber: Int,
        verseNumber: Int,
        wordIdx: Int,
        fallbackFirst: Boolean,
        fallbackBlockId: Int,
    ): Int {
        val verseSegs = content.segmentsForVerse(chapterNumber, verseNumber)
        if (verseSegs.isEmpty()) return fallbackBlockId
        val fallback = if (fallbackFirst) verseSegs.first().first.id else verseSegs.last().first.id
        for ((blk, seg) in verseSegs) {
            val segText = blk.text.substring(
                seg.startChar.coerceIn(0, blk.text.length),
                seg.endChar.coerceIn(0, blk.text.length),
            )
            val count = AnnotationAnchorResolver.tokenize(segText).size
            if (count == 0) continue
            val segStart = content.wordOffsetForSegment(seg)
            val segEnd = segStart + count - 1
            if (wordIdx in segStart..segEnd) return blk.id
        }
        return fallback
    }

    fun resolveSelectionBlockBounds(
        content: BookContent,
        chapterNumber: Int,
        startVerse: Int,
        endVerse: Int,
        startWordIdx: Int,
        endWordIdx: Int,
        isMultiVerse: Boolean,
        fallbackBlockId: Int,
    ): Pair<Int, Int> {
        if (endVerse > startVerse) {
            val sId = findBlockIdForWordInVerse(
                content = content,
                chapterNumber = chapterNumber,
                verseNumber = startVerse,
                wordIdx = startWordIdx,
                fallbackFirst = true,
                fallbackBlockId = fallbackBlockId,
            )
            val eId = findBlockIdForWordInVerse(
                content = content,
                chapterNumber = chapterNumber,
                verseNumber = endVerse,
                wordIdx = endWordIdx,
                fallbackFirst = false,
                fallbackBlockId = fallbackBlockId,
            )
            return sId to eId
        }
        if (isMultiVerse) {
            val verseSegs = content.segmentsForVerse(chapterNumber, startVerse)
            val sId = verseSegs.firstOrNull()?.first?.id ?: fallbackBlockId
            val eId = verseSegs.lastOrNull()?.first?.id ?: fallbackBlockId
            return sId to eId
        }
        val sId = findBlockIdForWordInVerse(
            content = content,
            chapterNumber = chapterNumber,
            verseNumber = startVerse,
            wordIdx = startWordIdx,
            fallbackFirst = true,
            fallbackBlockId = fallbackBlockId,
        )
        val eId = findBlockIdForWordInVerse(
            content = content,
            chapterNumber = chapterNumber,
            verseNumber = startVerse,
            wordIdx = endWordIdx,
            fallbackFirst = false,
            fallbackBlockId = fallbackBlockId,
        )
        return sId to eId
    }

    fun resolveSingleBlockRawRange(
        content: BookContent,
        blockId: Int,
        verseNumber: Int,
        startWordIdx: Int,
        endWordIdx: Int,
    ): IntRange? {
        val blk = content.blocks.firstOrNull { it.id == blockId } ?: return null
        val seg = content.segmentsByBlock[blockId]?.firstOrNull { it.verseNumber == verseNumber } ?: return null
        val segText = blk.text.substring(
            seg.startChar.coerceIn(0, blk.text.length),
            seg.endChar.coerceIn(0, blk.text.length),
        )
        val tokens = AnnotationAnchorResolver.tokenize(segText)
        if (tokens.isEmpty()) return null
        val offset = content.wordOffsetForSegment(seg)
        val localS = (startWordIdx - offset).coerceIn(0, tokens.lastIndex)
        val localE = (endWordIdx - offset).coerceIn(localS, tokens.lastIndex)
        val rawS = seg.startChar + tokens[localS].startChar
        val rawE = seg.startChar + tokens[localE].endChar - 1
        return rawS..rawE
    }

    fun buildExistingHighlightSelection(
        content: BookContent,
        tappedBlock: BlockEntity,
        hl: HighlightEntity,
    ): ActiveWordSelection {
        val isMulti = hl.endVerse > hl.startVerse
        val (startBlkId, endBlkId) = resolveSelectionBlockBounds(
            content = content,
            chapterNumber = hl.chapterNumber,
            startVerse = hl.startVerse,
            endVerse = hl.endVerse,
            startWordIdx = hl.startWordIdx,
            endWordIdx = hl.endWordIdx,
            isMultiVerse = isMulti,
            fallbackBlockId = tappedBlock.id,
        )
        val singleRange = if (!isMulti && startBlkId == endBlkId) {
            resolveSingleBlockRawRange(content, startBlkId, hl.startVerse, hl.startWordIdx, hl.endWordIdx)
        } else {
            null
        }
        val quote = hl.exactQuote.ifBlank {
            if (isMulti) {
                (hl.startVerse..hl.endVerse).mapNotNull { v ->
                    content.verseText(hl.chapterNumber, v).takeIf { it.isNotEmpty() }
                }.joinToString("\n")
            } else {
                content.verseText(hl.chapterNumber, hl.startVerse)
            }
        }
        return ActiveWordSelection(
            bookId = content.book.id,
            anchorBlockId = startBlkId,
            chapterNumber = hl.chapterNumber,
            startVerse = hl.startVerse,
            endVerse = hl.endVerse,
            startWordIdx = hl.startWordIdx,
            endWordIdx = hl.endWordIdx,
            isMultiVerseOrWholeVerse = isMulti,
            singleBlockRawRange = singleRange,
            exactQuote = quote,
            prefixQuote = hl.prefixQuote,
            suffixQuote = hl.suffixQuote,
            existingHighlightId = hl.id,
            existingHighlightColorKey = hl.colorKey,
            existingHighlightStyleKey = hl.styleKey,
            startBlockId = startBlkId,
            endBlockId = endBlkId,
        )
    }

    fun buildWholeVerseWordSelection(
        content: BookContent,
        highlights: List<HighlightEntity>,
        previousSelection: ActiveWordSelection?,
        chapterNumber: Int,
        verseNumber: Int,
        newStartWord: Int,
        newEndWord: Int,
        fallbackBlockId: Int,
    ): ActiveWordSelection? {
        val fullVerseText = content.verseText(chapterNumber, verseNumber)
        val tokens = AnnotationAnchorResolver.tokenize(fullVerseText)
        if (tokens.isEmpty()) return null
        val sIdx = newStartWord.coerceIn(0, tokens.lastIndex)
        val eIdx = newEndWord.coerceIn(sIdx, tokens.lastIndex)
        val anchor = AnnotationAnchorResolver.buildAnchor(fullVerseText, sIdx, eIdx)
        val (startBlkId, endBlkId) = resolveSelectionBlockBounds(
            content = content,
            chapterNumber = chapterNumber,
            startVerse = verseNumber,
            endVerse = verseNumber,
            startWordIdx = sIdx,
            endWordIdx = eIdx,
            isMultiVerse = false,
            fallbackBlockId = fallbackBlockId,
        )
        val singleRange = if (startBlkId == endBlkId) {
            resolveSingleBlockRawRange(content, startBlkId, verseNumber, sIdx, eIdx)
        } else {
            null
        }
        val existingHl = highlights.firstOrNull {
            it.chapterNumber == chapterNumber &&
                it.startVerse == verseNumber &&
                it.endVerse == verseNumber &&
                sIdx <= it.endWordIdx && eIdx >= it.startWordIdx
        }
        return ActiveWordSelection(
            bookId = content.book.id,
            anchorBlockId = startBlkId,
            chapterNumber = chapterNumber,
            startVerse = verseNumber,
            endVerse = verseNumber,
            startWordIdx = anchor.startWordIdx,
            endWordIdx = anchor.endWordIdx,
            isMultiVerseOrWholeVerse = false,
            singleBlockRawRange = singleRange,
            exactQuote = anchor.exactQuote,
            prefixQuote = anchor.prefixQuote,
            suffixQuote = anchor.suffixQuote,
            existingHighlightId = existingHl?.id,
            existingHighlightColorKey = existingHl?.colorKey,
            existingHighlightStyleKey = existingHl?.styleKey,
            startBlockId = startBlkId,
            endBlockId = endBlkId,
        )
    }

    fun buildStartWordSelection(
        content: BookContent,
        highlights: List<HighlightEntity>,
        block: BlockEntity,
        rawCharOffset: Int,
    ): ActiveWordSelection? {
        val existingHl = findHighlightAt(
            content = content,
            highlights = highlights,
            block = block,
            rawCharOffset = rawCharOffset,
            fallbackToNearestSegment = false,
        )
        if (existingHl != null) {
            return buildExistingHighlightSelection(content, block, existingHl)
        }
        val (verseNum, wholeWordIdx) = resolveWholeVerseWordAt(content, block, rawCharOffset) ?: return null
        val fullVerseText = content.verseText(block.chapterNumber, verseNum)
        val anchor = AnnotationAnchorResolver.buildAnchor(fullVerseText, wholeWordIdx, wholeWordIdx)
        val (startBlkId, endBlkId) = resolveSelectionBlockBounds(
            content = content,
            chapterNumber = block.chapterNumber,
            startVerse = verseNum,
            endVerse = verseNum,
            startWordIdx = anchor.startWordIdx,
            endWordIdx = anchor.endWordIdx,
            isMultiVerse = false,
            fallbackBlockId = block.id,
        )
        val singleRange = if (startBlkId == endBlkId) {
            resolveSingleBlockRawRange(content, startBlkId, verseNum, anchor.startWordIdx, anchor.endWordIdx)
        } else {
            null
        }
        return ActiveWordSelection(
            bookId = content.book.id,
            anchorBlockId = block.id,
            chapterNumber = block.chapterNumber,
            startVerse = verseNum,
            endVerse = verseNum,
            startWordIdx = anchor.startWordIdx,
            endWordIdx = anchor.endWordIdx,
            isMultiVerseOrWholeVerse = false,
            singleBlockRawRange = singleRange,
            exactQuote = anchor.exactQuote,
            prefixQuote = anchor.prefixQuote,
            suffixQuote = anchor.suffixQuote,
            existingHighlightId = null,
            existingHighlightColorKey = null,
            existingHighlightStyleKey = null,
            startBlockId = startBlkId,
            endBlockId = endBlkId,
        )
    }

    fun buildMultiVerseWordSelection(
        content: BookContent,
        highlights: List<HighlightEntity>,
        existingSelection: ActiveWordSelection?,
        chapterNumber: Int,
        startVerse: Int,
        startWordIdx: Int,
        endVerse: Int,
        endWordIdx: Int,
        fallbackBlockId: Int,
    ): ActiveWordSelection? {
        if (startVerse == endVerse) {
            return buildWholeVerseWordSelection(
                content = content,
                highlights = highlights,
                previousSelection = existingSelection,
                chapterNumber = chapterNumber,
                verseNumber = startVerse,
                newStartWord = minOf(startWordIdx, endWordIdx),
                newEndWord = maxOf(startWordIdx, endWordIdx),
                fallbackBlockId = fallbackBlockId,
            )
        }
        val firstVerseText = content.verseText(chapterNumber, startVerse)
        val firstTokens = AnnotationAnchorResolver.tokenize(firstVerseText)
        val clampedStartWord = if (firstTokens.isNotEmpty()) startWordIdx.coerceIn(0, firstTokens.lastIndex) else 0

        val lastVerseText = content.verseText(chapterNumber, endVerse)
        val lastTokens = AnnotationAnchorResolver.tokenize(lastVerseText)
        val clampedEndWord = if (lastTokens.isNotEmpty()) endWordIdx.coerceIn(0, lastTokens.lastIndex) else 0

        val combined = buildString {
            for (v in startVerse..endVerse) {
                val vt = content.verseText(chapterNumber, v)
                if (vt.isEmpty()) continue
                val slice = when (v) {
                    startVerse -> {
                        val t = AnnotationAnchorResolver.tokenize(vt)
                        if (t.isNotEmpty()) vt.substring(t[clampedStartWord.coerceIn(0, t.lastIndex)].startChar) else vt
                    }
                    endVerse -> {
                        val t = AnnotationAnchorResolver.tokenize(vt)
                        if (t.isNotEmpty()) vt.substring(0, t[clampedEndWord.coerceIn(0, t.lastIndex)].endChar) else vt
                    }
                    else -> vt
                }
                if (slice.isNotEmpty()) {
                    if (isNotEmpty()) append("\n")
                    append(slice)
                }
            }
        }
        val (startBlkId, endBlkId) = resolveSelectionBlockBounds(
            content = content,
            chapterNumber = chapterNumber,
            startVerse = startVerse,
            endVerse = endVerse,
            startWordIdx = clampedStartWord,
            endWordIdx = clampedEndWord,
            isMultiVerse = true,
            fallbackBlockId = existingSelection?.anchorBlockId ?: fallbackBlockId,
        )
        val existingHl = highlights.firstOrNull { hl ->
            hl.chapterNumber == chapterNumber &&
                hl.startVerse <= endVerse && hl.endVerse >= startVerse
        }
        return ActiveWordSelection(
            bookId = content.book.id,
            anchorBlockId = startBlkId,
            chapterNumber = chapterNumber,
            startVerse = startVerse,
            endVerse = endVerse,
            startWordIdx = clampedStartWord,
            endWordIdx = clampedEndWord,
            isMultiVerseOrWholeVerse = true,
            singleBlockRawRange = null,
            exactQuote = combined,
            prefixQuote = "",
            suffixQuote = "",
            existingHighlightId = existingHl?.id,
            existingHighlightColorKey = existingHl?.colorKey,
            existingHighlightStyleKey = existingHl?.styleKey,
            startBlockId = startBlkId,
            endBlockId = endBlkId,
        )
    }

    fun buildVerseRangeSelection(
        content: BookContent,
        existingSelection: ActiveWordSelection?,
        chapterNumber: Int,
        startVerse: Int,
        endVerse: Int,
    ): ActiveWordSelection? {
        val base = existingSelection ?: return null
        val lastVerseTokens = AnnotationAnchorResolver.tokenize(content.verseText(chapterNumber, endVerse))
        val endWordIdx = lastVerseTokens.lastIndex.coerceAtLeast(0)
        val combined = buildString {
            for (v in startVerse..endVerse) {
                val vt = content.verseText(chapterNumber, v)
                if (vt.isNotEmpty()) {
                    if (isNotEmpty()) append("\n")
                    append(vt)
                }
            }
        }
        val (startBlkId, endBlkId) = resolveSelectionBlockBounds(
            content = content,
            chapterNumber = chapterNumber,
            startVerse = startVerse,
            endVerse = endVerse,
            startWordIdx = 0,
            endWordIdx = endWordIdx,
            isMultiVerse = true,
            fallbackBlockId = base.anchorBlockId,
        )
        return base.copy(
            startVerse = startVerse,
            endVerse = endVerse,
            startWordIdx = 0,
            endWordIdx = endWordIdx,
            isMultiVerseOrWholeVerse = true,
            singleBlockRawRange = null,
            exactQuote = combined,
            prefixQuote = "",
            suffixQuote = "",
            startBlockId = startBlkId,
            endBlockId = endBlkId,
        )
    }

    fun formatSelectionForCopy(
        content: BookContent,
        sel: ActiveWordSelection,
        format: CopyFormat,
    ): String {
        val numbered = (sel.startVerse..sel.endVerse).mapNotNull { v ->
            val vt = content.verseText(sel.chapterNumber, v)
            if (vt.isEmpty()) return@mapNotNull null
            val slice = when {
                sel.startVerse == sel.endVerse && !sel.isMultiVerseOrWholeVerse -> sel.exactQuote.ifEmpty { vt }
                sel.startVerse == sel.endVerse -> vt
                v == sel.startVerse && sel.startWordIdx > 0 -> {
                    val t = AnnotationAnchorResolver.tokenize(vt)
                    if (t.isNotEmpty()) vt.substring(t[sel.startWordIdx.coerceIn(0, t.lastIndex)].startChar) else vt
                }
                v == sel.endVerse -> {
                    val t = AnnotationAnchorResolver.tokenize(vt)
                    if (t.isNotEmpty()) vt.substring(0, t[sel.endWordIdx.coerceIn(0, t.lastIndex)].endChar) else vt
                }
                else -> vt
            }
            if (slice.isNotEmpty()) v to slice else null
        }
        val textToCopy = if (sel.isMultiVerseOrWholeVerse || sel.endVerse > sel.startVerse) {
            numbered.joinToString("\n") { it.second }.ifEmpty { sel.exactQuote }
        } else {
            sel.exactQuote
        }
        return ScriptureAnnotatedBuilder.formatPassageForShare(
            bookName = content.book.name,
            chapterNumber = sel.chapterNumber,
            startVerse = sel.startVerse,
            endVerse = sel.endVerse,
            selectedText = textToCopy,
            numberedVerses = if (sel.isMultiVerseOrWholeVerse || sel.endVerse > sel.startVerse) {
                numbered
            } else {
                listOf(sel.startVerse to sel.exactQuote)
            },
            format = format,
        )
    }
}
