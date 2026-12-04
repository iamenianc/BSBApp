package com.bsbapp.ui.reader

import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import com.bsbapp.data.prefs.FontChoice
import com.bsbapp.ui.theme.BsbFonts
import com.bsbapp.ui.theme.LocalBsbPalette
import kotlin.math.roundToInt

@Composable
internal fun WrapAroundDropNumeralParagraph(
    builtText: BuiltBlockText,
    chapterNumber: Int,
    textStyle: TextStyle,
    fontChoice: FontChoice,
    fontSizeSp: Float,
    lineHeightMultiplier: Float,
    estimatedColumnWidthDp: Dp,
    onGeometryUpdated: (BlockTextGeometry) -> Unit,
) {
    val palette = LocalBsbPalette.current
    val density = LocalDensity.current
    val fontFamilyResolver = LocalFontFamilyResolver.current
    val textMeasurer = rememberTextMeasurer(cacheSize = 8)
    val numeralText = chapterNumber.toString()
    val liningFeatures = BsbFonts.liningNumeralFeatureSettings(fontChoice)
    val displayFontFamily = BsbFonts.forChoice(fontChoice, opticalSizeSp = 42f)
    val bodyFontFamily = BsbFonts.forChoice(fontChoice, opticalSizeSp = fontSizeSp)

    // Resolve actual Android Typefaces for exact Paint.getTextBounds ink metrics (fontScale-safe!)
    val bodyTypeface = remember(bodyFontFamily, fontFamilyResolver) {
        fontFamilyResolver.resolve(bodyFontFamily, FontWeight.Normal, FontStyle.Normal).value as? Typeface
            ?: Typeface.SERIF
    }
    val leadTypeface = remember(displayFontFamily, fontFamilyResolver) {
        fontFamilyResolver.resolve(displayFontFamily, FontWeight.SemiBold, FontStyle.Normal).value as? Typeface
            ?: Typeface.SERIF
    }

    val bodyFontSizePx = with(density) { fontSizeSp.sp.toPx() }
    val unitMetrics = remember(bodyTypeface, leadTypeface, numeralText, liningFeatures, bodyFontSizePx) {
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = bodyTypeface
            textSize = bodyFontSizePx
        }
        val hRect = Rect()
        bodyPaint.getTextBounds("H", 0, 1, hRect)
        val bodyCapH = (-hRect.top).toFloat().coerceAtLeast(bodyFontSizePx * 0.68f)

        val probeSize = 1000f
        val leadPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = leadTypeface
            textSize = probeSize
            fontFeatureSettings = liningFeatures
        }
        val lRect = Rect()
        leadPaint.getTextBounds(numeralText, 0, numeralText.length, lRect)
        val unitTop = (-lRect.top / probeSize).coerceAtLeast(0.65f)
        val unitBottom = (lRect.bottom / probeSize).coerceAtLeast(0f)
        val unitLeft = lRect.left / probeSize
        val unitRight = (lRect.right / probeSize).coerceAtLeast(unitLeft + 0.25f)
        FloatArray(5).apply {
            this[0] = bodyCapH
            this[1] = unitTop
            this[2] = unitBottom
            this[3] = unitLeft
            this[4] = unitRight
        }
    }
    val bodyCapHPx = unitMetrics[0]
    val unitInkTop = unitMetrics[1]
    val unitInkBottom = unitMetrics[2]
    val unitInkLeft = unitMetrics[3]
    val unitInkRight = unitMetrics[4]

    val wrapLines = DROP_NUMERAL_WRAP_LINES

    // IntrinsicSize.Min-safe width tracking: exact frame-1 estimate refined via onSizeChanged
    val initialWidthPx = with(density) { estimatedColumnWidthDp.toPx().roundToInt().coerceAtLeast(120) }
    var measuredWidthPx by remember(estimatedColumnWidthDp) { mutableIntStateOf(0) }
    val maxWidthPx = (if (measuredWidthPx > 0) measuredWidthPx else initialWidthPx).coerceAtLeast(120)

    // Probe baseline spacing using body lineHeight
    val lineStepPx = with(density) { (fontSizeSp * lineHeightMultiplier).sp.toPx() }
    val approxTargetSpanPx = (wrapLines - 1) * lineStepPx + bodyCapHPx
    val effectiveUnitSpan = if (unitInkBottom > 0.04f) {
        unitInkTop + unitInkBottom
    } else {
        unitInkTop
    }
    val initialDropNumeralPx = (approxTargetSpanPx / effectiveUnitSpan)
        .coerceAtLeast(bodyFontSizePx * 1.45f)
    val inkWidthPx = (unitInkRight - unitInkLeft) * initialDropNumeralPx

    val line1GapPx = bodyFontSizePx * DROP_NUMERAL_LINE1_GAP_FACTOR
    val restGapPx = bodyFontSizePx * DROP_NUMERAL_REST_GAP_FACTOR
    val maxSafeIndentPx = (maxWidthPx - bodyFontSizePx).coerceAtLeast(0f)
    val line1IndentPx = (inkWidthPx + line1GapPx).coerceAtMost(maxSafeIndentPx)
    val restIndentPx = (inkWidthPx + restGapPx).coerceAtMost(maxSafeIndentPx)

    val line1IndentSp = with(density) { line1IndentPx.toSp() }
    val restIndentSp = with(density) { restIndentPx.toSp() }
    val topTextStyle = remember(textStyle, line1IndentSp, restIndentSp) {
        textStyle.copy(textIndent = TextIndent(firstLine = line1IndentSp, restLine = restIndentSp))
    }

    val topLayout = remember(builtText.annotated, topTextStyle, maxWidthPx) {
        textMeasurer.measure(
            text = builtText.annotated,
            style = topTextStyle,
            constraints = Constraints(maxWidth = maxWidthPx),
        )
    }

    val hasWrappedTail = topLayout.lineCount > wrapLines

    // Lock exact cap-height to line 0 top and baseline to line (wrapLines - 1) baseline!
    val b0 = if (topLayout.lineCount > 0) topLayout.getLineBaseline(0) else lineStepPx * 0.78f
    val bLast = if (topLayout.lineCount >= wrapLines) {
        topLayout.getLineBaseline(wrapLines - 1)
    } else {
        b0 + (wrapLines - 1) * lineStepPx
    }
    val exactTargetSpanPx = (bLast - b0) + bodyCapHPx
    val dropNumeralFontSizePx = (exactTargetSpanPx / effectiveUnitSpan)
        .coerceAtLeast(bodyFontSizePx * 1.45f)
    val leadBaselineY = if (unitInkBottom > 0.04f) {
        (b0 - bodyCapHPx) + unitInkTop * dropNumeralFontSizePx
    } else {
        bLast
    }
    val leadDrawX = -(unitInkLeft * dropNumeralFontSizePx)

    val topClipHeightPx = if (hasWrappedTail) {
        topLayout.getLineBottom(wrapLines - 1)
    } else {
        maxOf(topLayout.size.height.toFloat(), leadBaselineY + unitInkBottom * dropNumeralFontSizePx + 2f)
    }
    val topClipHeightDp = with(density) { topClipHeightPx.toDp() }

    val bottomStartOffset = remember(topLayout, hasWrappedTail, wrapLines, builtText.annotated) {
        if (!hasWrappedTail) {
            builtText.annotated.length
        } else {
            var cut = topLayout.getLineEnd(wrapLines - 1, visibleEnd = false)
                .coerceIn(0, builtText.annotated.length)
            while (cut < builtText.annotated.length && builtText.annotated[cut] == ' ') cut++
            cut
        }
    }
    val bottomAnnotated = remember(builtText.annotated, bottomStartOffset, hasWrappedTail) {
        if (hasWrappedTail && bottomStartOffset < builtText.annotated.length) {
            builtText.annotated.subSequence(bottomStartOffset, builtText.annotated.length)
        } else {
            null
        }
    }
    var bottomLayout by remember(bottomAnnotated?.text, textStyle, maxWidthPx) {
        mutableStateOf<TextLayoutResult?>(null)
    }

    SideEffect {
        onGeometryUpdated(
            BlockTextGeometry(
                topLayout = topLayout,
                topLineCount = if (hasWrappedTail) wrapLines else topLayout.lineCount,
                topHeightPx = topClipHeightPx,
                topIndentPx = 0f,
                bottomLayout = bottomLayout,
                bottomStartOffset = if (hasWrappedTail) bottomStartOffset else Int.MAX_VALUE,
                totalLength = builtText.annotated.length,
            )
        )
    }

    val accentArgb = palette.accent.toArgb()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .onSizeChanged { sz ->
                if (sz.width > 0 && sz.width != measuredWidthPx) {
                    measuredWidthPx = sz.width
                }
            }
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(topClipHeightDp)
                .semantics {
                    heading()
                    contentDescription = "Chapter $chapterNumber"
                }
                .clipToBounds()
        ) {
            drawIntoCanvas { canvas ->
                val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                    typeface = leadTypeface
                    textSize = dropNumeralFontSizePx
                    color = accentArgb
                    fontFeatureSettings = liningFeatures
                }
                canvas.nativeCanvas.drawText(numeralText, leadDrawX, leadBaselineY, paint)
            }
            drawText(textLayoutResult = topLayout, topLeft = Offset.Zero)
        }
        if (bottomAnnotated != null && bottomAnnotated.isNotEmpty()) {
            BasicText(
                text = bottomAnnotated,
                style = textStyle.copy(textIndent = TextIndent.None),
                onTextLayout = { bottomLayout = it },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
