package com.bsbapp

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.bsbapp.data.bible.BlockEntity
import com.bsbapp.data.bible.BookEntity
import com.bsbapp.data.bible.InlineSpanEntity
import com.bsbapp.data.prefs.ChapterNumeralStyle
import com.bsbapp.data.prefs.FontChoice
import com.bsbapp.data.prefs.PageTapMode
import com.bsbapp.data.prefs.ReaderSettings
import com.bsbapp.data.prefs.ReadingTheme
import com.bsbapp.ui.reader.ChapterMarkerMode
import com.bsbapp.ui.reader.ReaderTypographyMetrics
import com.bsbapp.ui.reader.ScriptureAnnotatedBuilder
import com.bsbapp.ui.reader.buildScriptureBlockTextStyle
import com.bsbapp.ui.reader.computeBlockExtraStartIndentDp
import com.bsbapp.ui.reader.computeIndentUnitDp
import com.bsbapp.ui.reader.effectiveFontScale
import com.bsbapp.ui.reader.evaluatePaginationTapZone
import com.bsbapp.ui.reader.formatPsalmChapterHeadingText
import com.bsbapp.ui.reader.psalmHeadingBlockIdsByChapter
import com.bsbapp.ui.reader.resolveBookTitleHeader
import com.bsbapp.ui.reader.resolveChapterNumeralMode
import com.bsbapp.ui.search.highlightMatches
import com.bsbapp.ui.theme.BsbPalettes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorialTypographyAndSearchTest {

    private fun book(
        code: String,
        name: String,
        mt1: String = "",
        mt2: String = "",
        genre: String = "Narrative",
    ) = BookEntity(
        id = 1,
        code = code,
        name = name,
        shortName = name.take(4),
        toc1 = name,
        toc2 = name,
        toc3 = code,
        mt1 = mt1,
        mt2 = mt2,
        testament = "NT",
        genre = genre,
        protestantOrder = 1,
        tanakhOrder = 1,
        tanakhSection = "New Testament",
        chapterCount = 3,
        verseCount = 61,
    )

    @Test
    fun highlightMatchesRespectsWordBoundariesAndCurlyPunctuation() {
        val text = "In that season Paul’s son left the prison with reason."
        val res = highlightMatches(
            text = text,
            query = "son",
            caseSensitive = false,
            accentColor = Color.Red,
            bgColor = Color.Yellow,
        )
        assertEquals("Only whole word 'son' should be highlighted, not season/prison/reason", 1, res.spanStyles.size)
        val span = res.spanStyles.first()
        assertEquals("son", text.substring(span.start, span.end))

        // Curly apostrophe normalization keeps exact indices in original text
        val apos = highlightMatches(
            text = text,
            query = "Paul's",
            caseSensitive = false,
            accentColor = Color.Red,
            bgColor = Color.Yellow,
        )
        assertEquals(1, apos.spanStyles.size)
        assertEquals("Paul’s", text.substring(apos.spanStyles[0].start, apos.spanStyles[0].end))

        // Case-sensitive LORD vs Lord highlighting
        val lordText = "The LORD said to my Lord, sit at my right hand."
        val upperOnly = highlightMatches(lordText, "LORD", caseSensitive = true, accentColor = Color.Red, bgColor = Color.Yellow)
        assertEquals(1, upperOnly.spanStyles.size)
        assertEquals("LORD", lordText.substring(upperOnly.spanStyles[0].start, upperOnly.spanStyles[0].end))

        // Prefix wildcard matches word stem without requiring end boundary
        val prefix = highlightMatches("The shepherd was shepherding sheep.", "shepherd*", caseSensitive = false, accentColor = Color.Red, bgColor = Color.Yellow)
        assertEquals(2, prefix.spanStyles.size)

        // Single-char tokens and empty inputs produce zero spans cleanly
        assertTrue(highlightMatches(lordText, "a", caseSensitive = false, accentColor = Color.Red, bgColor = Color.Yellow).spanStyles.isEmpty())
        assertTrue(highlightMatches("", "LORD", caseSensitive = false, accentColor = Color.Red, bgColor = Color.Yellow).spanStyles.isEmpty())
    }

    @Test
    fun openingQuotePreservesFullWordTextNdSmallCapsAndWjOffsets() {
        val raw = "“LORD, hear my prayer.”"
        val block = BlockEntity(
            id = 1,
            bookId = 19,
            chapterNumber = 1,
            blockIndex = 1,
            style = "p",
            text = raw,
            startVerse = 1,
            endVerse = 1,
            continuesFromPrevChapter = 0,
            isHeading = 0,
            isParallelRef = 0,
            hasFootnotes = 0,
            hasCrossRefs = 0,
        )
        // "LORD" is at raw indices 1..5, full quote is wj 0..raw.length
        val spans = listOf(
            InlineSpanEntity(id = 1, blockId = 1, verseNumber = 1, startChar = 0, endChar = raw.length, style = "wj"),
            InlineSpanEntity(id = 2, blockId = 1, verseNumber = 1, startChar = 1, endChar = 5, style = "nd"),
        )
        // Letter drop caps are banned: full opening quote and initial 'L' stay intact in body text
        val built = ScriptureAnnotatedBuilder.buildBlockText(
            block = block,
            segments = emptyList(),
            segmentCountByVerse = emptyMap(),
            inlineSpans = spans,
            highlights = emptyList(),
            palette = BsbPalettes.WarmCream,
            fontChoice = FontChoice.LITERATA,
            redLetterEnabled = true,
            showVerseNumbers = false,
            activeSelection = null,
            arrivalHighlightVerse = null,
        )
        assertEquals(raw, built.annotated.text)
        val ndSpan = built.annotated.spanStyles.firstOrNull {
            it.item.fontFeatureSettings?.contains("c2sc") == true
        }
        assertTrue("Expected c2sc small-caps span on 'ORD'", ndSpan != null)
        assertEquals("ORD", built.annotated.text.substring(ndSpan!!.start, ndSpan.end))

        val wjSpan = built.annotated.spanStyles.firstOrNull { it.item.color == BsbPalettes.WarmCream.accent }
        assertTrue("Expected wj red-letter span across full quote", wjSpan != null)
        assertEquals(0, wjSpan!!.start)
        assertEquals(built.annotated.text.length, wjSpan.end)
    }

    @Test
    fun resolveBookTitleHeaderHandlesAllCanonicalPatterns() {
        val twoPeter = resolveBookTitleHeader(book("2PE", "2 Peter", mt1 = "Peter", mt2 = "The Second Letter of"))
        assertEquals("The Second Letter of", twoPeter.eyebrow)
        assertEquals("Peter", twoPeter.mainTitle)

        val matthew = resolveBookTitleHeader(book("MAT", "Matthew", mt1 = "Matthew", mt2 = "The Gospel According to"))
        assertEquals("The Gospel According to", matthew.eyebrow)
        assertEquals("Matthew", matthew.mainTitle)

        val oneSam = resolveBookTitleHeader(book("1SA", "1 Samuel", mt1 = "Samuel", mt2 = "1"))
        assertNull(oneSam.eyebrow)
        assertEquals("1 Samuel", oneSam.mainTitle)

        val twoChr = resolveBookTitleHeader(book("2CH", "2 Chronicles", mt1 = "Chronicles", mt2 = "2"))
        assertNull(twoChr.eyebrow)
        assertEquals("2 Chronicles", twoChr.mainTitle)

        val acts = resolveBookTitleHeader(book("ACT", "Acts", mt1 = "Acts", mt2 = "The Acts of the Apostles"))
        assertNull(acts.eyebrow)
        assertEquals("The Acts of the Apostles", acts.mainTitle)

        val rev = resolveBookTitleHeader(book("REV", "Revelation", mt1 = "Revelation", mt2 = "The Revelation to John"))
        assertNull(rev.eyebrow)
        assertEquals("The Revelation to John", rev.mainTitle)

        val sng = resolveBookTitleHeader(book("SNG", "Song of Solomon", mt1 = "Song of Songs", mt2 = "The Song of Solomon, or"))
        assertEquals("The Song of Solomon, or", sng.eyebrow)
        assertEquals("Song of Songs", sng.mainTitle)

        val ecc = resolveBookTitleHeader(book("ECC", "Ecclesiastes", mt1 = "Ecclesiastes", mt2 = "The Preacher, or"))
        assertEquals("The Preacher, or", ecc.eyebrow)
        assertEquals("Ecclesiastes", ecc.mainTitle)

        val gen = resolveBookTitleHeader(book("GEN", "Genesis", mt1 = "", mt2 = "Genesis"))
        assertNull(gen.eyebrow)
        assertEquals("Genesis", gen.mainTitle)

        val psa = resolveBookTitleHeader(book("PSA", "Psalms", mt1 = "", mt2 = "Psalm"))
        assertNull(psa.eyebrow)
        assertEquals("Psalms", psa.mainTitle)
    }

    @Test
    fun atkinsonSmallCapsAppliesOpticalWeightCompensationWhileSerifsUseC2sc() {
        val raw = "The LORD is my shepherd."
        val block = BlockEntity(
            id = 2, bookId = 19, chapterNumber = 23, blockIndex = 1, style = "p",
            text = raw, startVerse = 1, endVerse = 1, continuesFromPrevChapter = 0,
            isHeading = 0, isParallelRef = 0, hasFootnotes = 0, hasCrossRefs = 0,
        )
        val spans = listOf(InlineSpanEntity(id = 1, blockId = 2, verseNumber = 1, startChar = 4, endChar = 8, style = "nd"))

        val atkinson = ScriptureAnnotatedBuilder.buildBlockText(
            block = block, segments = emptyList(), segmentCountByVerse = emptyMap(),
            inlineSpans = spans, highlights = emptyList(), palette = BsbPalettes.WarmCream,
            fontChoice = FontChoice.ATKINSON_HYPERLEGIBLE, redLetterEnabled = true,
            showVerseNumbers = false, activeSelection = null, arrivalHighlightVerse = null,
        )
        val atkTail = atkinson.annotated.spanStyles.firstOrNull {
            it.item.fontWeight == FontWeight.Medium && it.item.fontSize == 0.84.em
        }
        assertTrue("Expected Atkinson optical weight compensation (Medium + 0.84em) on 'ORD'", atkTail != null)
        assertEquals("ORD", atkinson.annotated.text.substring(atkTail!!.start, atkTail.end))

        for (serif in listOf(
            FontChoice.LITERATA,
            FontChoice.EB_GARAMOND,
            FontChoice.SOURCE_SERIF_4,
            FontChoice.SPECTRAL,
            FontChoice.ALEGREYA,
        )) {
            val built = ScriptureAnnotatedBuilder.buildBlockText(
                block = block, segments = emptyList(), segmentCountByVerse = emptyMap(),
                inlineSpans = spans, highlights = emptyList(), palette = BsbPalettes.WarmCream,
                fontChoice = serif, redLetterEnabled = true,
                showVerseNumbers = false, activeSelection = null, arrivalHighlightVerse = null,
            )
            val serifTail = built.annotated.spanStyles.firstOrNull {
                it.item.fontFeatureSettings == "c2sc, kern, liga"
            }
            assertTrue("Expected ${serif.name} 'c2sc, kern, liga' on 'ORD'", serifTail != null)
            assertEquals("ORD", built.annotated.text.substring(serifTail!!.start, serifTail.end))
        }
    }

    @Test
    fun dropCapsOnlyApplyToNonPsalmChapterNumeralsNeverLettersOrPsalms() {
        // Multi-chapter non-Psalm book with DROP style -> numeric drop cap on chapter openings
        assertEquals(
            ChapterMarkerMode.DROP_NUMERAL,
            resolveChapterNumeralMode(
                bookCode = "GEN",
                chapterCount = 50,
                continuesFromPrevChapter = false,
                isFirstContentBlockOfChapter = true,
                isContinuationSlice = false,
                charSliceStart = 0,
                chapterNumeralStyle = ChapterNumeralStyle.DROP,
            ),
        )
        // Multi-chapter non-Psalm book falls back to MARGIN numeral on mid-sentence continuations
        assertEquals(
            ChapterMarkerMode.MARGIN_NUMERAL,
            resolveChapterNumeralMode(
                bookCode = "ROM",
                chapterCount = 16,
                continuesFromPrevChapter = true,
                isFirstContentBlockOfChapter = true,
                isContinuationSlice = false,
                charSliceStart = 0,
                chapterNumeralStyle = ChapterNumeralStyle.DROP,
            ),
        )
        // MARGIN style -> margin numeral (never drop numeral)
        assertEquals(
            ChapterMarkerMode.MARGIN_NUMERAL,
            resolveChapterNumeralMode(
                bookCode = "GEN",
                chapterCount = 50,
                continuesFromPrevChapter = false,
                isFirstContentBlockOfChapter = true,
                isContinuationSlice = false,
                charSliceStart = 0,
                chapterNumeralStyle = ChapterNumeralStyle.MARGIN,
            ),
        )
        // Single-chapter books omit chapter numerals entirely
        assertEquals(
            ChapterMarkerMode.NONE,
            resolveChapterNumeralMode(
                bookCode = "JUD",
                chapterCount = 1,
                continuesFromPrevChapter = false,
                isFirstContentBlockOfChapter = true,
                isContinuationSlice = false,
                charSliceStart = 0,
                chapterNumeralStyle = ChapterNumeralStyle.DROP,
            ),
        )
        // Poetry & Wisdom books NEVER use drop numerals or margin numerals in any style
        for (poetryCode in listOf("JOB", "PSA", "PRO", "ECC", "SNG")) {
            assertEquals(
                ChapterMarkerMode.NONE,
                resolveChapterNumeralMode(
                    bookCode = poetryCode,
                    chapterCount = 42,
                    continuesFromPrevChapter = false,
                    isFirstContentBlockOfChapter = true,
                    isContinuationSlice = false,
                    charSliceStart = 0,
                    chapterNumeralStyle = ChapterNumeralStyle.DROP,
                ),
            )
            assertEquals(
                ChapterMarkerMode.NONE,
                resolveChapterNumeralMode(
                    bookCode = poetryCode,
                    chapterCount = 42,
                    continuesFromPrevChapter = false,
                    isFirstContentBlockOfChapter = true,
                    isContinuationSlice = false,
                    charSliceStart = 0,
                    chapterNumeralStyle = ChapterNumeralStyle.MARGIN,
                ),
            )
        }
    }

    @Test
    fun psalmsIntroduceEachChapterWithSmallCapsHeadingInExactStructuralPosition() {
        assertEquals("PSALM 1", formatPsalmChapterHeadingText(1))
        assertEquals("PSALM 96", formatPsalmChapterHeadingText(96))
        assertEquals("PSALM 150", formatPsalmChapterHeadingText(150))
        assertEquals("CHAPTER 1", formatPsalmChapterHeadingText(1, "JOB"))
        assertEquals("CHAPTER 3", formatPsalmChapterHeadingText(3, "PRO"))
        assertEquals("CHAPTER 12", formatPsalmChapterHeadingText(12, "ECC"))
        assertEquals("CHAPTER 8", formatPsalmChapterHeadingText(8, "SNG"))

        fun blk(id: Int, ch: Int, style: String, text: String, sv: Int? = 1, heading: Int = if (style == "s1") 1 else 0) =
            BlockEntity(
                id = id, bookId = 19, chapterNumber = ch, blockIndex = id, style = style, text = text,
                startVerse = sv, endVerse = sv, continuesFromPrevChapter = 0,
                isHeading = heading, isParallelRef = if (style == "r") 1 else 0,
                hasFootnotes = 0, hasCrossRefs = 0,
            )

        val psaBook = book("PSA", "Psalms", genre = "Poetry & Wisdom").copy(chapterCount = 150)
        val genBook = book("GEN", "Genesis").copy(chapterCount = 50)

        val allBlocks = listOf(
            // Psalm 42 (Book II division + section heading + superscription + poem)
            blk(10, 42, "ms", "BOOK II", sv = null),
            blk(11, 42, "d", "Psalms 42–72", sv = null),
            blk(12, 42, "s1", "As the Deer Pants for the Water", sv = 1),
            blk(13, 42, "d", "For the choirmaster. A Maskil of the sons of Korah.", sv = 1),
            blk(14, 42, "b", "", sv = 1),
            blk(15, 42, "q1", "As the deer pants for streams of water,", sv = 1),
            // Psalm 96 (no superscription)
            blk(20, 96, "s1", "Sing to the LORD, All the Earth", sv = 1),
            blk(21, 96, "r", "(1 Chronicles 16:23–36)", sv = null),
            blk(22, 96, "q1", "Sing to the LORD a new song;", sv = 1),
            // Psalm 119 (Hebrew acrostic)
            blk(30, 119, "s1", "Your Word Is a Lamp to My Feet", sv = 1),
            blk(31, 119, "qa", "א", sv = null),
            blk(32, 119, "qa", "ALEPH", sv = null),
            blk(33, 119, "b", "", sv = null),
            blk(34, 119, "q1", "Blessed are those whose way is blameless,", sv = 1),
        )

        // Non-poetry books never emit small-caps chapter headings
        assertTrue(psalmHeadingBlockIdsByChapter(genBook, allBlocks).isEmpty())

        // Other Poetry & Wisdom books also emit small-caps chapter headings
        for (poetryCode in listOf("JOB", "PRO", "ECC", "SNG")) {
            val poetryBook = book(poetryCode, poetryCode, genre = "Poetry & Wisdom").copy(chapterCount = 10)
            val poetryBlocks = listOf(
                blk(1, 1, "s1", "Heading", sv = 1),
                blk(2, 1, "q1", "First line", sv = 1),
                blk(3, 3, "p", "Chapter three opening", sv = 1),
            )
            val map = psalmHeadingBlockIdsByChapter(poetryBook, poetryBlocks.filter { it.isHeading == 0 })
            assertEquals(2, map[1])
            assertEquals(3, map[3])
        }

        // With section headings hidden (default): heading attaches after BOOK II / Psalms 42-72,
        // above Psalm 42's superscription, Psalm 96's q1, and Psalm 119's א acrostic
        val visibleNoHeadings = allBlocks.filter { it.isParallelRef == 0 && it.isHeading == 0 }
        val mapNoHeadings = psalmHeadingBlockIdsByChapter(psaBook, visibleNoHeadings)
        assertEquals(13, mapNoHeadings[42])
        assertEquals(22, mapNoHeadings[96])
        assertEquals(31, mapNoHeadings[119])

        // With section headings shown: heading attaches above s1 (still below BOOK II / Psalms 42-72)
        val visibleWithHeadings = allBlocks.filter { it.isParallelRef == 0 }
        val mapWithHeadings = psalmHeadingBlockIdsByChapter(psaBook, visibleWithHeadings)
        assertEquals(12, mapWithHeadings[42])
        assertEquals(20, mapWithHeadings[96])
        assertEquals(30, mapWithHeadings[119])
    }

    @Test
    fun paginationDefaultsToStandardEdgeTapsAndZonesEvaluateCleanly() {
        assertEquals(PageTapMode.STANDARD, ReaderSettings().pageTapMode)
        // Bezel dead zones return null
        assertNull(evaluatePaginationTapZone(rootTapX = 8f, viewportRootLeft = 0f, viewportWidthPx = 400f, bezelDeadZonePx = 16f))
        assertNull(evaluatePaginationTapZone(rootTapX = 392f, viewportRootLeft = 0f, viewportWidthPx = 400f, bezelDeadZonePx = 16f))
        // Left & right edge zones turn pages (-1 / +1); center returns 0
        assertEquals(-1, evaluatePaginationTapZone(rootTapX = 40f, viewportRootLeft = 0f, viewportWidthPx = 400f, bezelDeadZonePx = 16f))
        assertEquals(0, evaluatePaginationTapZone(rootTapX = 200f, viewportRootLeft = 0f, viewportWidthPx = 400f, bezelDeadZonePx = 16f))
        assertEquals(1, evaluatePaginationTapZone(rootTapX = 360f, viewportRootLeft = 0f, viewportWidthPx = 400f, bezelDeadZonePx = 16f))
    }

    @Test
    fun onInkAccentMeetsWcagAaaContrastAcrossAllSixPalettes() {
        fun contrastRatio(a: Color, b: Color): Float {
            val l1 = maxOf(a.luminance(), b.luminance())
            val l2 = minOf(a.luminance(), b.luminance())
            return (l1 + 0.05f) / (l2 + 0.05f)
        }
        for (theme in ReadingTheme.entries) {
            val p = BsbPalettes.forTheme(theme)
            val ratio = contrastRatio(p.onInkAccent, p.ink)
            assertTrue("Expected >= 7.0:1 WCAG AAA contrast for ${theme.name} onInkAccent on ink, got $ratio", ratio >= 7.0f)
        }
    }

    @Test
    fun largePrintAndFontScaleCapListAndPoetryIndentationProportionally() {
        fun metricsFor(fontSizeSp: Float, fontScale: Float = 1f, colWidthDp: Float = 280.4f): ReaderTypographyMetrics {
            val eff = fontSizeSp * fontScale
            val lineH = fontSizeSp * 1.58f
            return ReaderTypographyMetrics(
                fontSizeSp = fontSizeSp,
                effectiveSp = eff,
                lineHeightSp = lineH,
                baselineStepDp = (lineH * fontScale).dp,
                isLargePrintMode = eff >= 24f,
                allowJustification = eff < 24f,
                allowTwoPageSpread = false,
                maxMeasureDp = 560.dp,
                actualColumnTextWidthDp = colWidthDp.dp,
            )
        }

        val li1Block = BlockEntity(
            id = 7611, bookId = 11, chapterNumber = 4, blockIndex = 106, style = "li1",
            text = "Elihoreph and Ahijah, the sons of Shisha, were secretaries;",
            startVerse = 3, endVerse = 3, continuesFromPrevChapter = 0,
            isHeading = 0, isParallelRef = 0, hasFootnotes = 1, hasCrossRefs = 1,
        )

        // 1. Default 17.5 sp keeps exact classic 1:1 em indentation
        val defaultM = metricsFor(17.5f)
        assertEquals(17.5f, computeIndentUnitDp(defaultM), 0.01f)
        val defaultExtra = computeBlockExtraStartIndentDp("li1", defaultM, hasLeadWrap = false)
        val defaultStyle = buildScriptureBlockTextStyle(
            block = li1Block, prevBlock = null, isFirstContentBlockOfChapter = false,
            isContinuationSlice = false, hasLeadWrap = false,
            settings = ReaderSettings(fontSizeSp = 17.5f), metrics = defaultM,
        )
        assertEquals(17.5f * 0.55f, defaultExtra, 0.01f)
        assertEquals(17.5f * 0.85f, defaultStyle.textIndent!!.restLine.value, 0.01f)

        // 2. Large print (34 sp and 38 sp on 280.4 dp portrait column) caps total li1 indent under 10% of column
        val large34 = metricsFor(34f)
        val large38 = metricsFor(38f)
        val extra34 = computeBlockExtraStartIndentDp("li1", large34, hasLeadWrap = false)
        val style34 = buildScriptureBlockTextStyle(
            block = li1Block, prevBlock = null, isFirstContentBlockOfChapter = false,
            isContinuationSlice = false, hasLeadWrap = false,
            settings = ReaderSettings(fontSizeSp = 34f), metrics = large34,
        )
        val total34Dp = extra34 + style34.textIndent!!.restLine.value * large34.effectiveFontScale
        assertTrue("Expected total li1 indent at 34sp ($total34Dp dp) <= 28 dp", total34Dp <= 28f)
        assertTrue("Expected total li1 indent at 34sp ($total34Dp dp) < 10% of column", total34Dp / 280.4f < 0.10f)
        assertEquals(computeIndentUnitDp(large34), computeIndentUnitDp(large38), 0.01f)

        // 3. System fontScale = 1.5x does NOT double-scale TextIndent.restLine in rendered dp
        val scaledM = metricsFor(fontSizeSp = 24f, fontScale = 1.5f)
        val scaledExtra = computeBlockExtraStartIndentDp("li1", scaledM, hasLeadWrap = false)
        val scaledStyle = buildScriptureBlockTextStyle(
            block = li1Block, prevBlock = null, isFirstContentBlockOfChapter = false,
            isContinuationSlice = false, hasLeadWrap = false,
            settings = ReaderSettings(fontSizeSp = 24f), metrics = scaledM,
        )
        val renderedRestDp = scaledStyle.textIndent!!.restLine.value * scaledM.effectiveFontScale
        assertEquals(computeIndentUnitDp(scaledM) * 0.85f, renderedRestDp, 0.05f)
        assertEquals(total34Dp, scaledExtra + renderedRestDp, 0.05f)

        // 4. Narrow column (wide margins) tightens indent further proportionally to column width
        val narrowM = metricsFor(fontSizeSp = 34f, colWidthDp = 150f)
        val narrowExtra = computeBlockExtraStartIndentDp("li1", narrowM, hasLeadWrap = false)
        val narrowStyle = buildScriptureBlockTextStyle(
            block = li1Block, prevBlock = null, isFirstContentBlockOfChapter = false,
            isContinuationSlice = false, hasLeadWrap = false,
            settings = ReaderSettings(fontSizeSp = 34f), metrics = narrowM,
        )
        val narrowTotalDp = narrowExtra + narrowStyle.textIndent!!.restLine.value
        assertTrue("Expected narrow-column li1 total indent ($narrowTotalDp dp) < 16 dp", narrowTotalDp < 16f)

        // 5. Poetry (q1/q2) uses flush-left q1 + clean two-stop hierarchy at both default and max 38sp
        val q1Block = li1Block.copy(id = 7612, style = "q1")
        val q2Block = li1Block.copy(id = 7613, style = "q2")
        assertEquals(0f, computeBlockExtraStartIndentDp("q1", large38, hasLeadWrap = false), 0.01f)
        assertEquals(0f, computeBlockExtraStartIndentDp("q2", large38, hasLeadWrap = false), 0.01f)
        val q1Style38 = buildScriptureBlockTextStyle(
            block = q1Block, prevBlock = null, isFirstContentBlockOfChapter = false,
            isContinuationSlice = false, hasLeadWrap = false,
            settings = ReaderSettings(fontSizeSp = 38f), metrics = large38,
        )
        val q2Style38 = buildScriptureBlockTextStyle(
            block = q2Block, prevBlock = null, isFirstContentBlockOfChapter = false,
            isContinuationSlice = false, hasLeadWrap = false,
            settings = ReaderSettings(fontSizeSp = 38f), metrics = large38,
        )
        assertEquals(0f, q1Style38.textIndent!!.firstLine.value, 0.01f)
        assertEquals(q1Style38.textIndent!!.restLine.value, q2Style38.textIndent!!.firstLine.value, 0.01f)
        assertEquals(q2Style38.textIndent!!.firstLine.value * 1.50f, q2Style38.textIndent!!.restLine.value, 0.01f)
        assertEquals(28f, q2Style38.textIndent!!.firstLine.value, 0.01f)
    }
}
