package com.bsbapp.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.bsbapp.data.bible.BlockEntity
import com.bsbapp.data.bible.BookEntity
import com.bsbapp.data.prefs.ChapterNumeralStyle
import com.bsbapp.data.prefs.ReaderSettings
import com.bsbapp.ui.theme.BsbFonts
import com.bsbapp.ui.theme.LocalBsbPalette

data class ResolvedBookTitle(
    val eyebrow: String?,
    val mainTitle: String,
)

private val NUMBERED_HISTORY_BOOKS = setOf("1SA", "2SA", "1KI", "2KI", "1CH", "2CH")
private val SELF_CONTAINED_MT2_BOOKS = setOf("ACT", "REV")

/**
 * Deterministic title hierarchy resolver for all 66 USX books (Item #2):
 * - Epistles & Gospels (`2PE`, `MAT`, `ROM`, `ECC`, `SNG`, etc.): eyebrow = `mt2` lead-in
 *   ("The Second Letter of"), mainTitle = `mt1` climax ("Peter").
 * - 1–2 Samuel / Kings / Chronicles: `eyebrow = null`, `mainTitle = book.name` ("1 Samuel").
 * - Acts & Revelation: `eyebrow = null`, `mainTitle = mt2` ("The Acts of the Apostles").
 * - Single-title books (`GEN`, `PSA`, `ISA`, etc.): `eyebrow = null`, `mainTitle = book.name`.
 */
fun resolveBookTitleHeader(book: BookEntity): ResolvedBookTitle {
    val mt1 = book.mt1.trim()
    val mt2 = book.mt2.trim()
    return when {
        book.code in NUMBERED_HISTORY_BOOKS -> ResolvedBookTitle(
            eyebrow = null,
            mainTitle = book.name,
        )
        book.code in SELF_CONTAINED_MT2_BOOKS -> ResolvedBookTitle(
            eyebrow = null,
            mainTitle = mt2.ifEmpty { book.name },
        )
        mt1.isNotEmpty() && mt2.isNotEmpty() -> ResolvedBookTitle(
            eyebrow = mt2,
            mainTitle = mt1,
        )
        else -> ResolvedBookTitle(
            eyebrow = null,
            mainTitle = book.name,
        )
    }
}

@Composable
fun BookTitleHeader(
    book: BookEntity,
    settings: ReaderSettings,
    metrics: ReaderTypographyMetrics? = null,
    modifier: Modifier = Modifier,
) {
    val resolved = remember(book.id, book.code, book.name, book.mt1, book.mt2) {
        resolveBookTitleHeader(book)
    }
    BookTitleHeaderRaw(
        bookName = resolved.mainTitle,
        subtitle = resolved.eyebrow,
        settings = settings,
        metrics = metrics,
        modifier = modifier,
    )
}

/**
 * Proportionally scaled editorial book title header with Literata Display optical sizing
 * (`opsz = 42` display / `opsz = 10` eyebrow) and baseline-grid height snapping so facing
 * Verso and Recto pages lock horizontally across spreads.
 */
@Composable
fun BookTitleHeaderRaw(
    bookName: String,
    subtitle: String? = null,
    settings: ReaderSettings,
    metrics: ReaderTypographyMetrics? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalBsbPalette.current
    val displayFontFamily = BsbFonts.forChoice(settings.fontChoice, opticalSizeSp = 42f)
    val microFontFamily = BsbFonts.forChoice(settings.fontChoice, opticalSizeSp = 10f)
    val scale = (settings.fontSizeSp / 17.5f).coerceIn(0.82f, 1.55f)

    val rawEstimateDp = (24f * scale) + (20f * scale) +
        (if (!subtitle.isNullOrEmpty()) 10.5f * scale * 1.45f + 6f * scale else 0f) +
        (settings.fontSizeSp * 1.55f * 1.25f) + (26f * scale)
    val snappedMinHeightDp = if (metrics != null && !metrics.isLargePrintMode) {
        snapToBaselineGridDp(rawEstimateDp, metrics.baselineStepDp.value).dp
    } else {
        0.dp
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(if (snappedMinHeightDp > 0.dp) Modifier.defaultMinSize(minHeight = snappedMinHeightDp) else Modifier)
            .padding(top = (22f * scale).dp, bottom = (18f * scale).dp, start = 20.dp, end = 20.dp)
            .semantics { heading() },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (!subtitle.isNullOrEmpty()) {
            BasicText(
                text = subtitle.uppercase(),
                style = TextStyle(
                    fontFamily = microFontFamily,
                    fontSize = (10.5f * scale).coerceIn(9.5f, 15f).sp,
                    letterSpacing = 0.22.em,
                    color = palette.inkSecondary,
                    textAlign = TextAlign.Center,
                    lineBreak = LineBreak.Heading,
                ),
            )
            Spacer(Modifier.height((6f * scale).dp))
        }
        BasicText(
            text = bookName,
            style = TextStyle(
                fontFamily = displayFontFamily,
                fontSize = (settings.fontSizeSp * 1.55f).sp,
                fontWeight = FontWeight.Normal,
                letterSpacing = 0.03.em,
                color = palette.ink,
                textAlign = TextAlign.Center,
                lineBreak = LineBreak.Heading,
                platformStyle = PlatformTextStyle(includeFontPadding = false),
            ),
        )
        Spacer(Modifier.height((10f * scale).dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Box(Modifier.width((32f * scale).dp).height(0.75.dp).background(palette.hairline))
            BasicText(
                text = "  ✦  ",
                style = TextStyle(
                    fontFamily = microFontFamily,
                    fontSize = (10f * scale).coerceIn(9f, 14f).sp,
                    color = palette.accent.copy(alpha = 0.72f),
                ),
            )
            Box(Modifier.width((32f * scale).dp).height(0.75.dp).background(palette.hairline))
        }
    }
}

internal const val PSALMS_BOOK_CODE = "PSA"
internal val POETRY_BOOK_CODES = setOf("JOB", "PSA", "PRO", "ECC", "SNG")
internal const val DROP_NUMERAL_WRAP_LINES = 2

internal fun isPoetryChapterHeadingBook(bookCode: String): Boolean = bookCode in POETRY_BOOK_CODES

enum class ChapterMarkerMode {
    NONE,
    MARGIN_NUMERAL,
    DROP_NUMERAL,
}

/**
 * Returns true for Psalm Book I–V division headers (`ms`, `mr`, and range `d` with `startVerse == null`,
 * e.g., `"Psalms 1–41"`), which precede the individual `"PSALM X"` heading line.
 */
internal fun isPsalmBookDivisionBlock(block: BlockEntity): Boolean =
    block.style == "ms" || block.style == "mr" || (block.style == "d" && block.startVerse == null)

internal fun isPsalmHeadingAfterBookOrDivisionHeader(
    chapterNumber: Int,
    previousBlock: BlockEntity?,
): Boolean = (previousBlock != null && isPsalmBookDivisionBlock(previousBlock)) ||
    (chapterNumber == 1 && previousBlock == null)

/**
 * Canonical small-caps heading text introducing each chapter in Poetry & Wisdom books:
 * `"PSALM X"` for Psalms and `"CHAPTER X"` for Job, Proverbs, Ecclesiastes, and Song of Solomon.
 */
fun formatPsalmChapterHeadingText(
    chapterNumber: Int,
    bookCode: String = PSALMS_BOOK_CODE,
): String = if (bookCode == PSALMS_BOOK_CODE) "PSALM $chapterNumber" else "CHAPTER $chapterNumber"

/**
 * Maps each chapter number in a Poetry & Wisdom book to the first visible non-division block that
 * should render the small-caps chapter heading immediately above it. Returns an empty map for
 * non-poetry books.
 */
fun psalmHeadingBlockIdsByChapter(
    book: BookEntity,
    visibleBlocks: List<BlockEntity>,
): Map<Int, Int> {
    if (!isPoetryChapterHeadingBook(book.code)) return emptyMap()
    val map = HashMap<Int, Int>()
    for (b in visibleBlocks) {
        if (b.isParallelRef == 1) continue
        if (b.style == "b") continue
        if (isPsalmBookDivisionBlock(b)) continue
        if (b.text.isBlank()) continue
        map.putIfAbsent(b.chapterNumber, b.id)
    }
    return map
}

/**
 * Resolves chapter-numeral presentation for a block:
 * - Letter drop caps on words are strictly banned everywhere in the app.
 * - Drop-cap styling is restricted exclusively to chapter numerals in multi-chapter books
 *   outside Poetry & Wisdom (`JOB`, `PSA`, `PRO`, `ECC`, `SNG`), and falls back to margin numerals
 *   only on mid-sentence chapter continuations or poetry/list openings.
 * - Poetry & Wisdom books use a dedicated small-caps heading line (`"PSALM X"` / `"CHAPTER X"`)
 *   instead of margin or drop numerals.
 * - Single-chapter books omit chapter numerals.
 */
fun resolveChapterNumeralMode(
    bookCode: String,
    chapterCount: Int,
    continuesFromPrevChapter: Boolean,
    isFirstContentBlockOfChapter: Boolean,
    isContinuationSlice: Boolean,
    charSliceStart: Int,
    chapterNumeralStyle: ChapterNumeralStyle,
    blockStyle: String = "p",
): ChapterMarkerMode {
    if (isPoetryChapterHeadingBook(bookCode)) return ChapterMarkerMode.NONE
    if (chapterCount <= 1) return ChapterMarkerMode.NONE
    if (isContinuationSlice || charSliceStart != 0 || !isFirstContentBlockOfChapter) {
        return ChapterMarkerMode.NONE
    }
    return if (
        chapterNumeralStyle == ChapterNumeralStyle.DROP &&
        !continuesFromPrevChapter &&
        blockStyle !in POETRY_OR_LIST_BLOCK_STYLES
    ) {
        ChapterMarkerMode.DROP_NUMERAL
    } else {
        ChapterMarkerMode.MARGIN_NUMERAL
    }
}

/**
 * Exact baseline-grid height (in dp) of [PsalmChapterHeading]:
 * - After a Book I–V division header (or at book start): `0.5g + 1.0g + 0.5g = 2.0 * grid`.
 * - Standard inter-Psalm transition: `1.5g + 1.0g + 0.5g = 3.0 * grid`.
 */
internal fun psalmChapterHeadingHeightDp(
    isAfterBookDivision: Boolean,
    metrics: ReaderTypographyMetrics,
): Float {
    val grid = metrics.baselineStepDp.value
    val topPad = if (isAfterBookDivision) grid * 0.5f else grid * 1.5f
    val botPad = grid * 0.5f
    return topPad + grid + botPad
}

/**
 * Quiet small-caps chapter heading line introducing each chapter in the Book of Psalms
 * (e.g., `"PSALM 96"`), locked to the vertical baseline grid and rendered with true OpenType
 * small caps (`c2sc`) on Literata / EB Garamond and optically compensated scaled caps on Atkinson.
 */
@Composable
fun PsalmChapterHeading(
    chapterNumber: Int,
    isAfterBookDivision: Boolean,
    settings: ReaderSettings,
    metrics: ReaderTypographyMetrics,
    leftGutterW: Dp,
    rightGutterW: Dp,
    modifier: Modifier = Modifier,
    bookCode: String = PSALMS_BOOK_CODE,
) {
    val palette = LocalBsbPalette.current
    val fontFamily = BsbFonts.forChoice(settings.fontChoice, opticalSizeSp = settings.fontSizeSp)
    val grid = metrics.baselineStepDp
    val topPad = if (isAfterBookDivision) grid * 0.5f else grid * 1.5f
    val botPad = grid * 0.5f

    BasicText(
        text = formatPsalmChapterHeadingText(chapterNumber, bookCode),
        style = TextStyle(
            fontFamily = fontFamily,
            fontSize = (settings.fontSizeSp * 0.84f).sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.16.em,
            lineHeight = metrics.lineHeightSp.sp,
            lineBreak = LineBreak.Heading,
            color = palette.accent,
            fontFeatureSettings = BsbFonts.liningNumeralFeatureSettings(settings.fontChoice),
            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
            platformStyle = PlatformTextStyle(includeFontPadding = false),
        ),
        modifier = modifier
            .fillMaxWidth()
            .padding(start = leftGutterW, end = rightGutterW, top = topPad, bottom = botPad)
            .semantics {
                heading()
                contentDescription = if (bookCode == PSALMS_BOOK_CODE) {
                    "Psalm $chapterNumber"
                } else {
                    "Chapter $chapterNumber"
                }
            },
    )
}
