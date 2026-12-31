package ru.babycheck

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.dp

internal enum class DiaryGlyph {
    MENU, CLOSE, PROFILE, CHEVRON, SUN, BOOK, CHART, CALENDAR, HEART, FOOD, SPARK, ARCHIVE, MOON, BOTTLE, DIAPER, BELL, TOOTH, WALK
}

@Composable
internal fun DiaryIcon(glyph: DiaryGlyph, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(22.dp)) {
        scale(size.width / 24f, size.height / 24f, pivot = Offset.Zero) {
            val stroke = Stroke(width = 1.8f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
                drawLine(color, Offset(x1, y1), Offset(x2, y2), stroke.width, cap = StrokeCap.Round)
            fun ring(x: Float, y: Float, radius: Float) = drawCircle(color, radius, Offset(x, y), style = stroke)
            fun rect(x: Float, y: Float, width: Float, height: Float, radius: Float) =
                drawRoundRect(color, Offset(x, y), Size(width, height), CornerRadius(radius), style = stroke)
            fun outline(block: Path.() -> Unit) = drawPath(Path().apply(block), color, style = stroke)

            when (glyph) {
                DiaryGlyph.WALK -> {
                    ring(7f, 16.5f, 2.5f)
                    ring(17f, 16.5f, 2.5f)
                    outline {
                        moveTo(2f, 5f)
                        lineTo(5f, 5f)
                        lineTo(7f, 14f)
                        lineTo(17f, 14f)
                        quadraticTo(21f, 14f, 21f, 9f)
                        lineTo(6f, 9f)
                        moveTo(21f, 9f)
                        quadraticTo(21f, 3f, 14f, 3f)
                        lineTo(14f, 9f)
                    }
                }
                DiaryGlyph.MENU -> {
                    line(4f, 6f, 20f, 6f)
                    line(4f, 12f, 17f, 12f)
                    line(4f, 18f, 13f, 18f)
                }
                DiaryGlyph.CLOSE -> {
                    line(6f, 6f, 18f, 18f)
                    line(18f, 6f, 6f, 18f)
                }
                DiaryGlyph.PROFILE -> {
                    ring(12f, 8f, 3.5f)
                    outline { moveTo(4.5f, 21f); cubicTo(4.5f, 12.5f, 19.5f, 12.5f, 19.5f, 21f) }
                }
                DiaryGlyph.CHEVRON -> outline { moveTo(9f, 5f); lineTo(16f, 12f); lineTo(9f, 19f) }
                DiaryGlyph.SUN -> {
                    ring(12f, 12f, 4.5f)
                    line(12f, 2f, 12f, 4f)
                    line(12f, 20f, 12f, 22f)
                    line(2f, 12f, 4f, 12f)
                    line(20f, 12f, 22f, 12f)
                    line(5f, 5f, 6.5f, 6.5f)
                    line(17.5f, 17.5f, 19f, 19f)
                    line(5f, 19f, 6.5f, 17.5f)
                    line(17.5f, 6.5f, 19f, 5f)
                }
                DiaryGlyph.BOOK -> {
                    rect(5f, 3f, 15f, 18f, 2.5f)
                    line(8f, 3.5f, 8f, 20.5f)
                    line(11f, 8f, 16f, 8f)
                    line(11f, 12f, 16f, 12f)
                }
                DiaryGlyph.CHART -> {
                    line(4f, 19.5f, 21f, 19.5f)
                    line(7f, 15.5f, 7f, 11f)
                    line(12f, 15.5f, 12f, 5f)
                    line(17f, 15.5f, 17f, 8f)
                }
                DiaryGlyph.CALENDAR -> {
                    rect(3.5f, 5f, 17f, 15.5f, 3f)
                    line(8f, 3f, 8f, 7f)
                    line(16f, 3f, 16f, 7f)
                    line(4f, 10f, 20f, 10f)
                    drawCircle(color, 1.7f, Offset(12f, 15f))
                }
                DiaryGlyph.HEART -> outline {
                    moveTo(12f, 20.5f)
                    cubicTo(9f, 18f, 3f, 14f, 3f, 9.5f)
                    cubicTo(3f, 4.5f, 9f, 3.5f, 12f, 8f)
                    cubicTo(15f, 3.5f, 21f, 4.5f, 21f, 9.5f)
                    cubicTo(21f, 14f, 15f, 18f, 12f, 20.5f)
                    close()
                }
                DiaryGlyph.FOOD -> outline {
                    moveTo(12f, 8.5f)
                    cubicTo(7f, 4.5f, 2.5f, 8.5f, 4f, 14f)
                    cubicTo(5.5f, 19f, 7.5f, 22f, 12f, 19.5f)
                    cubicTo(16.5f, 22f, 18.5f, 19f, 20f, 14f)
                    cubicTo(21.5f, 8.5f, 17f, 4.5f, 12f, 8.5f)
                    moveTo(12f, 8f)
                    quadraticTo(11f, 4f, 15f, 2.5f)
                }
                DiaryGlyph.SPARK -> drawPath(sparklePath(12f, 12f, 9f), color, style = stroke)
                DiaryGlyph.ARCHIVE -> {
                    rect(3f, 4.5f, 18f, 5f, 1.5f)
                    rect(5f, 9.5f, 14f, 10.5f, 1.5f)
                    line(10f, 13.5f, 14f, 13.5f)
                }
                DiaryGlyph.MOON -> outline {
                    moveTo(20.5f, 14.8f)
                    cubicTo(17f, 22f, 6f, 21.5f, 3.5f, 14f)
                    cubicTo(1.5f, 8f, 6f, 3.5f, 10.5f, 3.3f)
                    cubicTo(7.7f, 10f, 13.5f, 16.4f, 20.5f, 14.8f)
                    close()
                    moveTo(18f, 4f)
                    lineTo(18f, 9f)
                    moveTo(15.5f, 6.5f)
                    lineTo(20.5f, 6.5f)
                }
                DiaryGlyph.BOTTLE -> {
                    rect(7.3f, 8.5f, 9.4f, 12.5f, 2.6f)
                    outline {
                        moveTo(9f, 8.5f)
                        lineTo(9f, 6f)
                        quadraticTo(9f, 4.7f, 10.5f, 4.5f)
                        quadraticTo(10.5f, 1.5f, 12f, 1.5f)
                        quadraticTo(13.5f, 1.5f, 13.5f, 4.5f)
                        quadraticTo(15f, 4.7f, 15f, 6f)
                        lineTo(15f, 8.5f)
                    }
                    line(8f, 13f, 11f, 13f)
                    line(8f, 16.5f, 11f, 16.5f)
                }
                DiaryGlyph.DIAPER -> outline {
                    moveTo(3f, 6f); lineTo(21f, 6f); lineTo(20f, 13f)
                    quadraticTo(19f, 18.5f, 15f, 19f); lineTo(9f, 19f)
                    quadraticTo(5f, 18.5f, 4f, 13f); close()
                    moveTo(3.8f, 10.5f); quadraticTo(9f, 11f, 9.5f, 18.5f)
                    moveTo(20.2f, 10.5f); quadraticTo(15f, 11f, 14.5f, 18.5f)
                }
                DiaryGlyph.BELL -> {
                    outline {
                        moveTo(5f, 17f); lineTo(19f, 17f); lineTo(17.5f, 14f); lineTo(17.5f, 9f)
                        cubicTo(17.5f, 2f, 6.5f, 2f, 6.5f, 9f)
                        lineTo(6.5f, 14f); close()
                    }
                    outline { moveTo(9f, 20f); quadraticTo(12f, 22.5f, 15f, 20f) }
                }
                DiaryGlyph.TOOTH -> outline {
                    moveTo(12f, 4.5f)
                    cubicTo(4f, -0.5f, 1f, 7.5f, 4.7f, 13f)
                    cubicTo(6.7f, 16f, 5.2f, 21f, 8.2f, 21f)
                    cubicTo(10.3f, 21f, 9.5f, 15f, 12f, 15f)
                    cubicTo(14.5f, 15f, 13.7f, 21f, 15.8f, 21f)
                    cubicTo(18.8f, 21f, 17.3f, 16f, 19.3f, 13f)
                    cubicTo(23f, 7.5f, 20f, -0.5f, 12f, 4.5f)
                    close()
                }
            }
        }
    }
}

internal fun sparklePath(x: Float, y: Float, radius: Float) = Path().apply {
    moveTo(x, y - radius)
    quadraticTo(x + radius * 0.23f, y - radius * 0.23f, x + radius, y)
    quadraticTo(x + radius * 0.23f, y + radius * 0.23f, x, y + radius)
    quadraticTo(x - radius * 0.23f, y + radius * 0.23f, x - radius, y)
    quadraticTo(x - radius * 0.23f, y - radius * 0.23f, x, y - radius)
    close()
}
