package com.vietphrase.browser.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Lightweight 24x24 vector icons (zero extra Gradle dependencies).
 */
object VpIcons {
    private val strokeBrush = SolidColor(Color.Black)

    val ArrowBack: ImageVector by lazy {
        ImageVector.Builder("ArrowBack", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = strokeBrush,
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(19f, 12f)
                lineTo(5f, 12f)
                moveTo(11f, 18f)
                lineTo(5f, 12f)
                lineTo(11f, 6f)
            }
        }.build()
    }

    val ArrowForward: ImageVector by lazy {
        ImageVector.Builder("ArrowForward", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = strokeBrush,
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(5f, 12f)
                lineTo(19f, 12f)
                moveTo(13f, 6f)
                lineTo(19f, 12f)
                lineTo(13f, 18f)
            }
        }.build()
    }

    val Refresh: ImageVector by lazy {
        ImageVector.Builder("Refresh", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = strokeBrush,
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(20f, 12f)
                arcTo(8f, 8f, 0f, isMoreThanHalf = true, isPositiveArc = true, 17.66f, 6.34f)
                moveTo(20f, 4f)
                lineTo(20f, 9f)
                lineTo(15f, 9f)
            }
        }.build()
    }

    val StarFilled: ImageVector by lazy {
        ImageVector.Builder("StarFilled", 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = strokeBrush, pathFillType = PathFillType.NonZero) {
                moveTo(12f, 2.8f)
                lineTo(14.8f, 8.6f)
                lineTo(21.2f, 9.5f)
                lineTo(16.6f, 14.0f)
                lineTo(17.7f, 20.4f)
                lineTo(12f, 17.4f)
                lineTo(6.3f, 20.4f)
                lineTo(7.4f, 14.0f)
                lineTo(2.8f, 9.5f)
                lineTo(9.2f, 8.6f)
                close()
            }
        }.build()
    }

    val StarOutline: ImageVector by lazy {
        ImageVector.Builder("StarOutline", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = strokeBrush,
                strokeLineWidth = 1.9f,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 3.2f)
                lineTo(14.6f, 8.6f)
                lineTo(20.6f, 9.4f)
                lineTo(16.3f, 13.6f)
                lineTo(17.3f, 19.6f)
                lineTo(12f, 16.8f)
                lineTo(6.7f, 19.6f)
                lineTo(7.7f, 13.6f)
                lineTo(3.4f, 9.4f)
                lineTo(9.4f, 8.6f)
                close()
            }
        }.build()
    }

    val BookOpen: ImageVector by lazy {
        ImageVector.Builder("BookOpen", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = strokeBrush,
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 6.5f)
                curveTo(10f, 5f, 6.5f, 4.5f, 3f, 5.5f)
                lineTo(3f, 18.5f)
                curveTo(6.5f, 17.5f, 10f, 18f, 12f, 19.5f)
                curveTo(14f, 18f, 17.5f, 17.5f, 21f, 18.5f)
                lineTo(21f, 5.5f)
                curveTo(17.5f, 4.5f, 14f, 5f, 12f, 6.5f)
                moveTo(12f, 6.5f)
                lineTo(12f, 19.5f)
            }
        }.build()
    }

    val Library: ImageVector by lazy {
        ImageVector.Builder("Library", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = strokeBrush,
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4f, 6f)
                lineTo(20f, 6f)
                moveTo(4f, 12f)
                lineTo(20f, 12f)
                moveTo(4f, 18f)
                lineTo(14f, 18f)
            }
        }.build()
    }

    val Sparkles: ImageVector by lazy {
        ImageVector.Builder("Sparkles", 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = strokeBrush) {
                moveTo(11f, 3f)
                lineTo(12.9f, 8.6f)
                lineTo(18.5f, 10.5f)
                lineTo(12.9f, 12.4f)
                lineTo(11f, 18f)
                lineTo(9.1f, 12.4f)
                lineTo(3.5f, 10.5f)
                lineTo(9.1f, 8.6f)
                close()
                moveTo(18.5f, 14f)
                lineTo(19.4f, 16.6f)
                lineTo(22f, 17.5f)
                lineTo(19.4f, 18.4f)
                lineTo(18.5f, 21f)
                lineTo(17.6f, 18.4f)
                lineTo(15f, 17.5f)
                lineTo(17.6f, 16.6f)
                close()
            }
        }.build()
    }

    val Play: ImageVector by lazy {
        ImageVector.Builder("Play", 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = strokeBrush) {
                moveTo(7f, 5f)
                lineTo(19f, 12f)
                lineTo(7f, 19f)
                close()
            }
        }.build()
    }

    val Pause: ImageVector by lazy {
        ImageVector.Builder("Pause", 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = strokeBrush) {
                moveTo(6f, 5f)
                lineTo(10f, 5f)
                lineTo(10f, 19f)
                lineTo(6f, 19f)
                close()
                moveTo(14f, 5f)
                lineTo(18f, 5f)
                lineTo(18f, 19f)
                lineTo(14f, 19f)
                close()
            }
        }.build()
    }

    val Stop: ImageVector by lazy {
        ImageVector.Builder("Stop", 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = strokeBrush) {
                moveTo(6f, 6f)
                lineTo(18f, 6f)
                lineTo(18f, 18f)
                lineTo(6f, 18f)
                close()
            }
        }.build()
    }

    val MoreVert: ImageVector by lazy {
        ImageVector.Builder("MoreVert", 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = strokeBrush) {
                // Top dot
                moveTo(12f, 4.5f)
                arcTo(1.75f, 1.75f, 0f, true, true, 12f, 8f)
                arcTo(1.75f, 1.75f, 0f, true, true, 12f, 4.5f)
                // Middle dot
                moveTo(12f, 10.25f)
                arcTo(1.75f, 1.75f, 0f, true, true, 12f, 13.75f)
                arcTo(1.75f, 1.75f, 0f, true, true, 12f, 10.25f)
                // Bottom dot
                moveTo(12f, 16f)
                arcTo(1.75f, 1.75f, 0f, true, true, 12f, 19.5f)
                arcTo(1.75f, 1.75f, 0f, true, true, 12f, 16f)
            }
        }.build()
    }

    val Close: ImageVector by lazy {
        ImageVector.Builder("Close", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = strokeBrush,
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round
            ) {
                moveTo(6f, 6f)
                lineTo(18f, 18f)
                moveTo(18f, 6f)
                lineTo(6f, 18f)
            }
        }.build()
    }

    val ChevronLeft: ImageVector by lazy {
        ImageVector.Builder("ChevronLeft", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = strokeBrush,
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(15f, 6f)
                lineTo(9f, 12f)
                lineTo(15f, 18f)
            }
        }.build()
    }

    val ChevronRight: ImageVector by lazy {
        ImageVector.Builder("ChevronRight", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = strokeBrush,
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(9f, 6f)
                lineTo(15f, 12f)
                lineTo(9f, 18f)
            }
        }.build()
    }

    val Search: ImageVector by lazy {
        ImageVector.Builder("Search", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = strokeBrush,
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(11f, 4f)
                arcTo(7f, 7f, 0f, true, true, 10.99f, 4f)
                moveTo(20f, 20f)
                lineTo(16.1f, 16.1f)
            }
        }.build()
    }

    val Home: ImageVector by lazy {
        ImageVector.Builder("Home", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = strokeBrush,
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4f, 10.5f)
                lineTo(12f, 4f)
                lineTo(20f, 10.5f)
                moveTo(6f, 9.5f)
                lineTo(6f, 19.5f)
                lineTo(18f, 19.5f)
                lineTo(18f, 9.5f)
            }
        }.build()
    }

    val Translate: ImageVector by lazy {
        ImageVector.Builder("Translate", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = strokeBrush,
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4f, 7f)
                lineTo(13f, 7f)
                moveTo(8.5f, 4.5f)
                lineTo(8.5f, 7f)
                moveTo(11f, 7f)
                curveTo(10.5f, 11f, 7.8f, 14.5f, 4.5f, 16.5f)
                moveTo(6f, 10.5f)
                curveTo(7.5f, 12.5f, 9.5f, 14f, 11.5f, 15f)
                moveTo(13.5f, 19.5f)
                lineTo(16.8f, 11f)
                lineTo(20f, 19.5f)
                moveTo(14.7f, 16.5f)
                lineTo(18.8f, 16.5f)
            }
        }.build()
    }

    val Check: ImageVector by lazy {
        ImageVector.Builder("Check", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = strokeBrush,
                strokeLineWidth = 2.4f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(5f, 12.5f)
                lineTo(10f, 17.5f)
                lineTo(19f, 7f)
            }
        }.build()
    }

    val Tune: ImageVector by lazy {
        ImageVector.Builder("Tune", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = strokeBrush,
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4f, 7f)
                lineTo(20f, 7f)
                moveTo(4f, 12f)
                lineTo(20f, 12f)
                moveTo(4f, 17f)
                lineTo(20f, 17f)
            }
            path(fill = strokeBrush) {
                moveTo(9f, 5f)
                arcTo(2f, 2f, 0f, true, true, 9f, 9f)
                arcTo(2f, 2f, 0f, true, true, 9f, 5f)
                moveTo(15f, 10f)
                arcTo(2f, 2f, 0f, true, true, 15f, 14f)
                arcTo(2f, 2f, 0f, true, true, 15f, 10f)
                moveTo(10f, 15f)
                arcTo(2f, 2f, 0f, true, true, 10f, 19f)
                arcTo(2f, 2f, 0f, true, true, 10f, 15f)
            }
        }.build()
    }

    val Trash: ImageVector by lazy {
        ImageVector.Builder("Trash", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = strokeBrush,
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4.5f, 6.5f)
                lineTo(19.5f, 6.5f)
                moveTo(9.5f, 4f)
                lineTo(14.5f, 4f)
                moveTo(6.5f, 6.5f)
                lineTo(7.4f, 19f)
                arcTo(1.5f, 1.5f, 0f, false, false, 8.9f, 20.5f)
                lineTo(15.1f, 20.5f)
                arcTo(1.5f, 1.5f, 0f, false, false, 16.6f, 19f)
                lineTo(17.5f, 6.5f)
                moveTo(10f, 10.5f)
                lineTo(10f, 16.5f)
                moveTo(14f, 10.5f)
                lineTo(14f, 16.5f)
            }
        }.build()
    }
}
