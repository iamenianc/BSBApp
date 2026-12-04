package com.bsbapp.web.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Minimal monochrome editorial icons with thin 1.5dp stroke weight
 * crafted to harmonize with book serif typography (Design Rule 11).
 */
object EditorialIcons {

    private fun icon(name: String, block: ImageVector.Builder.() -> Unit): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 22.dp,
            defaultHeight = 22.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply(block).build()

    private fun ImageVector.Builder.strokePath(d: ImageVector.Builder.() -> Unit) = d()

    private val strokeColor = SolidColor(Color.Black)

    val BookOpen: ImageVector by lazy {
        icon("BookOpen") {
            path(
                stroke = strokeColor,
                strokeLineWidth = 1.6f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(2f, 5.5f)
                curveTo(5.2f, 5.5f, 8.8f, 6.2f, 12f, 8.2f)
                curveTo(15.2f, 6.2f, 18.8f, 5.5f, 22f, 5.5f)
                verticalLineTo(18.5f)
                curveTo(18.8f, 18.5f, 15.2f, 19.2f, 12f, 21f)
                curveTo(8.8f, 19.2f, 5.2f, 18.5f, 2f, 18.5f)
                close()
                moveTo(12f, 8.2f)
                verticalLineTo(21f)
            }
        }
    }

    val Search: ImageVector by lazy {
        icon("Search") {
            path(
                stroke = strokeColor,
                strokeLineWidth = 1.6f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(10.5f, 3.5f)
                arcTo(7f, 7f, 0f, true, true, 10.49f, 3.5f)
                moveTo(15.8f, 15.8f)
                lineTo(20.5f, 20.5f)
            }
        }
    }

    val Sliders: ImageVector by lazy {
        icon("Sliders") {
            path(
                stroke = strokeColor,
                strokeLineWidth = 1.6f,
                strokeLineCap = StrokeCap.Round,
            ) {
                moveTo(4f, 7f)
                horizontalLineTo(9f)
                moveTo(13f, 7f)
                horizontalLineTo(20f)
                moveTo(11f, 5f)
                verticalLineTo(9f)

                moveTo(4f, 12f)
                horizontalLineTo(15f)
                moveTo(19f, 12f)
                horizontalLineTo(20f)
                moveTo(17f, 10f)
                verticalLineTo(14f)

                moveTo(4f, 17f)
                horizontalLineTo(7f)
                moveTo(11f, 17f)
                horizontalLineTo(20f)
                moveTo(9f, 15f)
                verticalLineTo(19f)
            }
        }
    }

    val ArrowBack: ImageVector by lazy {
        icon("ArrowBack") {
            path(
                stroke = strokeColor,
                strokeLineWidth = 1.6f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(19f, 12f)
                horizontalLineTo(5f)
                moveTo(11f, 6f)
                lineTo(5f, 12f)
                lineTo(11f, 18f)
            }
        }
    }

    val Close: ImageVector by lazy {
        icon("Close") {
            path(
                stroke = strokeColor,
                strokeLineWidth = 1.6f,
                strokeLineCap = StrokeCap.Round,
            ) {
                moveTo(6f, 6f)
                lineTo(18f, 18f)
                moveTo(18f, 6f)
                lineTo(6f, 18f)
            }
        }
    }

    val ChevronLeft: ImageVector by lazy {
        icon("ChevronLeft") {
            path(
                stroke = strokeColor,
                strokeLineWidth = 1.6f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(14.5f, 6f)
                lineTo(8.5f, 12f)
                lineTo(14.5f, 18f)
            }
        }
    }

    val ChevronRight: ImageVector by lazy {
        icon("ChevronRight") {
            path(
                stroke = strokeColor,
                strokeLineWidth = 1.6f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(9.5f, 6f)
                lineTo(15.5f, 12f)
                lineTo(9.5f, 18f)
            }
        }
    }

    val Note: ImageVector by lazy {
        icon("Note") {
            path(
                stroke = strokeColor,
                strokeLineWidth = 1.6f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(5f, 4f)
                horizontalLineTo(19f)
                verticalLineTo(16f)
                lineTo(15f, 20f)
                horizontalLineTo(5f)
                close()
                moveTo(15f, 16f)
                horizontalLineTo(19f)
                moveTo(8.5f, 9f)
                horizontalLineTo(15.5f)
                moveTo(8.5f, 13f)
                horizontalLineTo(13f)
            }
        }
    }

    val Copy: ImageVector by lazy {
        icon("Copy") {
            path(
                stroke = strokeColor,
                strokeLineWidth = 1.6f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(9f, 9f)
                horizontalLineTo(19f)
                verticalLineTo(19f)
                horizontalLineTo(9f)
                close()
                moveTo(5f, 15f)
                verticalLineTo(5f)
                horizontalLineTo(15f)
            }
        }
    }

    val Share: ImageVector by lazy {
        icon("Share") {
            path(
                stroke = strokeColor,
                strokeLineWidth = 1.6f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(12f, 4f)
                verticalLineTo(15f)
                moveTo(8f, 8f)
                lineTo(12f, 4f)
                lineTo(16f, 8f)
                moveTo(5f, 14f)
                verticalLineTo(19f)
                horizontalLineTo(19f)
                verticalLineTo(14f)
            }
        }
    }

    val Trash: ImageVector by lazy {
        icon("Trash") {
            path(
                stroke = strokeColor,
                strokeLineWidth = 1.6f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(4f, 6.5f)
                horizontalLineTo(20f)
                moveTo(9f, 6.5f)
                verticalLineTo(4.5f)
                horizontalLineTo(15f)
                verticalLineTo(6.5f)
                moveTo(6.5f, 6.5f)
                lineTo(7.5f, 19.5f)
                horizontalLineTo(16.5f)
                lineTo(17.5f, 6.5f)
            }
        }
    }

    val Plus: ImageVector by lazy {
        icon("Plus") {
            path(
                stroke = strokeColor,
                strokeLineWidth = 1.6f,
                strokeLineCap = StrokeCap.Round,
            ) {
                moveTo(12f, 5f)
                verticalLineTo(19f)
                moveTo(5f, 12f)
                horizontalLineTo(19f)
            }
        }
    }

    val Check: ImageVector by lazy {
        icon("Check") {
            path(
                stroke = strokeColor,
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(5f, 12.5f)
                lineTo(9.5f, 17f)
                lineTo(19f, 7.5f)
            }
        }
    }

    val ReturnArrow: ImageVector by lazy {
        icon("ReturnArrow") {
            path(
                stroke = strokeColor,
                strokeLineWidth = 1.6f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(9f, 7f)
                lineTo(4f, 11.5f)
                lineTo(9f, 16f)
                moveTo(4.5f, 11.5f)
                horizontalLineTo(15f)
                curveTo(18f, 11.5f, 20f, 13.5f, 20f, 16.5f)
            }
        }
    }

    val FootnoteCue: ImageVector by lazy {
        icon("FootnoteCue") {
            path(
                stroke = strokeColor,
                strokeLineWidth = 1.6f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(12f, 4f)
                verticalLineTo(20f)
                moveTo(7.5f, 8.5f)
                horizontalLineTo(16.5f)
            }
        }
    }

    /** Classical editorial dagger (â€ ) for footnote sigla in the right margin. */
    val DaggerFootnote: ImageVector by lazy {
        icon("DaggerFootnote") {
            path(
                stroke = strokeColor,
                strokeLineWidth = 1.75f,
                strokeLineCap = StrokeCap.Round,
            ) {
                moveTo(12f, 3.5f)
                verticalLineTo(20.5f)
                moveTo(7.2f, 8.8f)
                horizontalLineTo(16.8f)
            }
        }
    }

    /** Classical double-dagger (â€¡) for cross-reference sigla in the right margin. */
    val DoubleDaggerCrossRef: ImageVector by lazy {
        icon("DoubleDaggerCrossRef") {
            path(
                stroke = strokeColor,
                strokeLineWidth = 1.65f,
                strokeLineCap = StrokeCap.Round,
            ) {
                moveTo(12f, 3.5f)
                verticalLineTo(20.5f)
                moveTo(7.4f, 8.2f)
                horizontalLineTo(16.6f)
                moveTo(7.4f, 15.8f)
                horizontalLineTo(16.6f)
            }
        }
    }

    /** Subtle archival margin-note nib siglum for user notes. */
    val MarginNoteMark: ImageVector by lazy {
        icon("MarginNoteMark") {
            path(
                stroke = strokeColor,
                strokeLineWidth = 1.65f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(7f, 4.5f)
                horizontalLineTo(17f)
                verticalLineTo(15.5f)
                lineTo(13.5f, 19.5f)
                horizontalLineTo(7f)
                close()
                moveTo(13.5f, 15.5f)
                horizontalLineTo(17f)
            }
        }
    }

    val Minus: ImageVector by lazy {
        icon("Minus") {
            path(
                stroke = strokeColor,
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
            ) {
                moveTo(5.5f, 12f)
                horizontalLineTo(18.5f)
            }
        }
    }

    val GridView: ImageVector by lazy {
        icon("GridView") {
            path(
                stroke = strokeColor,
                strokeLineWidth = 1.6f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(4f, 4f); horizontalLineTo(10.5f); verticalLineTo(10.5f); horizontalLineTo(4f); close()
                moveTo(13.5f, 4f); horizontalLineTo(20f); verticalLineTo(10.5f); horizontalLineTo(13.5f); close()
                moveTo(4f, 13.5f); horizontalLineTo(10.5f); verticalLineTo(20f); horizontalLineTo(4f); close()
                moveTo(13.5f, 13.5f); horizontalLineTo(20f); verticalLineTo(20f); horizontalLineTo(13.5f); close()
            }
        }
    }

    val ListView: ImageVector by lazy {
        icon("ListView") {
            path(
                stroke = strokeColor,
                strokeLineWidth = 1.6f,
                strokeLineCap = StrokeCap.Round,
            ) {
                moveTo(4.5f, 6.5f); horizontalLineTo(19.5f)
                moveTo(4.5f, 12f); horizontalLineTo(19.5f)
                moveTo(4.5f, 17.5f); horizontalLineTo(19.5f)
            }
        }
    }

    val Info: ImageVector by lazy {
        icon("Info") {
            path(
                stroke = strokeColor,
                strokeLineWidth = 1.6f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(12f, 3.5f)
                arcTo(8.5f, 8.5f, 0f, true, true, 11.99f, 3.5f)
                moveTo(12f, 11f)
                verticalLineTo(16.5f)
                moveTo(12f, 8f)
                verticalLineTo(8.2f)
            }
        }
    }

    /** Classical Aa typographic monogram for the Display settings dock button. */
    val TypographyAa: ImageVector by lazy {
        icon("TypographyAa") {
            path(
                stroke = strokeColor,
                strokeLineWidth = 1.6f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                // Capital A
                moveTo(3.5f, 18.5f)
                lineTo(8.5f, 5.5f)
                lineTo(13.5f, 18.5f)
                moveTo(5.2f, 14.2f)
                horizontalLineTo(11.8f)
                // Lowercase a
                moveTo(15.6f, 11.6f)
                curveTo(16.4f, 10.6f, 19.6f, 10.4f, 19.8f, 12.8f)
                verticalLineTo(18.5f)
                moveTo(19.8f, 14.5f)
                horizontalLineTo(16.8f)
                curveTo(14.8f, 14.5f, 14.6f, 18.5f, 17.2f, 18.5f)
                curveTo(18.5f, 18.5f, 19.3f, 17.8f, 19.8f, 17.0f)
            }
        }
    }

    /** Archival bookmark icon. */
    val Bookmark: ImageVector by lazy {
        icon("Bookmark") {
            path(
                stroke = strokeColor,
                strokeLineWidth = 1.6f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(5.5f, 4.5f)
                horizontalLineTo(18.5f)
                verticalLineTo(19.5f)
                lineTo(12f, 15.5f)
                lineTo(5.5f, 19.5f)
                close()
                moveTo(9f, 9f)
                horizontalLineTo(15f)
            }
        }
    }

    /** Opening & closing quotation marks for copy-format toggle. */
    val QuoteFormat: ImageVector by lazy {
        icon("QuoteFormat") {
            path(
                stroke = strokeColor,
                strokeLineWidth = 1.6f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(9.5f, 7.5f)
                curveTo(6.5f, 7.5f, 5f, 9.8f, 5f, 12.8f)
                verticalLineTo(16.5f)
                horizontalLineTo(9.5f)
                verticalLineTo(12f)
                horizontalLineTo(6.5f)
                moveTo(18.5f, 7.5f)
                curveTo(15.5f, 7.5f, 14f, 9.8f, 14f, 12.8f)
                verticalLineTo(16.5f)
                horizontalLineTo(18.5f)
                verticalLineTo(12f)
                horizontalLineTo(15.5f)
            }
        }
    }

    val ChevronUp: ImageVector by lazy {
        icon("ChevronUp") {
            path(
                stroke = strokeColor,
                strokeLineWidth = 1.6f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(6f, 14.5f)
                lineTo(12f, 8.5f)
                lineTo(18f, 14.5f)
            }
        }
    }

    val ChevronDown: ImageVector by lazy {
        icon("ChevronDown") {
            path(
                stroke = strokeColor,
                strokeLineWidth = 1.6f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(6f, 9.5f)
                lineTo(12f, 15.5f)
                lineTo(18f, 9.5f)
            }
        }
    }

    /** Chisel-tip highlight marker icon for WASH highlight style. */
    val HighlightMarker: ImageVector by lazy {
        icon("HighlightMarker") {
            path(
                stroke = strokeColor,
                strokeLineWidth = 1.6f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(15.5f, 4.5f)
                lineTo(19.5f, 8.5f)
                lineTo(10.5f, 17.5f)
                lineTo(6f, 18f)
                lineTo(6.5f, 13.5f)
                close()
                moveTo(13f, 7f)
                lineTo(17f, 11f)
                moveTo(4.5f, 20.5f)
                horizontalLineTo(19.5f)
            }
        }
    }

    /** Typographic U with underline rule for UNDERLINE annotation style. */
    val Underline: ImageVector by lazy {
        icon("Underline") {
            path(
                stroke = strokeColor,
                strokeLineWidth = 1.6f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(7f, 4.5f)
                verticalLineTo(11f)
                curveTo(7f, 14.5f, 9f, 16.5f, 12f, 16.5f)
                curveTo(15f, 16.5f, 17f, 14.5f, 17f, 11f)
                verticalLineTo(4.5f)
                moveTo(5.5f, 19.5f)
                horizontalLineTo(18.5f)
            }
        }
    }

    /** Vertical left margin bar beside text lines for MARGIN_BAR annotation style. */
    val MarginBar: ImageVector by lazy {
        icon("MarginBar") {
            path(
                stroke = strokeColor,
                strokeLineWidth = 2.4f,
                strokeLineCap = StrokeCap.Round,
            ) {
                moveTo(5.5f, 5f)
                verticalLineTo(19f)
            }
            path(
                stroke = strokeColor,
                strokeLineWidth = 1.5f,
                strokeLineCap = StrokeCap.Round,
            ) {
                moveTo(10f, 7.5f)
                horizontalLineTo(19f)
                moveTo(10f, 12f)
                horizontalLineTo(19f)
                moveTo(10f, 16.5f)
                horizontalLineTo(16.5f)
            }
        }
    }
}
