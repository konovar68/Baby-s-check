package ru.babycheck

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp

private val chartRows = listOf(30.dp, 66.dp, 105.dp, 154.dp, 204.dp)
private val chartSpread = listOf(.24f, .59f, .88f, 1f, 1f)

internal val ToothPair.tint: DiaryTint
    get() = when (position) {
        1 -> Rose
        2 -> Peach
        3 -> Mint
        4 -> Sky
        else -> Lilac
    }

@Composable
internal fun TeethChart(
    recorded: Set<String>, currentPairs: List<ToothPair>, enabled: Boolean, openTooth: (BabyTooth) -> Unit,
) {
    Surface(
        modifier = Modifier.widthIn(max = 400.dp).fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = Color(0xFFFFF6F5),
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth().height(474.dp).testTag("teeth-chart")) {
            val middle = maxWidth / 2
            val halfSpread = (middle - 27.dp).coerceAtLeast(0.dp)
            val height = maxHeight
            Canvas(Modifier.matchParentSize().padding(horizontal = 10.dp)) {
                val center = size.width / 2f
                val edges = (halfSpread.toPx())
                fun jawCurve(upper: Boolean) = Path().apply {
                    fun row(position: Int): Float {
                        val y = chartRows[position - 1].toPx()
                        return if (upper) y else size.height - y
                    }
                    moveTo(center - edges, row(5))
                    cubicTo(center - edges, row(2), center - edges * .50f, row(1), center, row(1))
                    cubicTo(center + edges * .50f, row(1), center + edges, row(2), center + edges, row(5))
                }
                for (upper in listOf(true, false)) {
                    drawPath(jawCurve(upper), Rose.surface, style = Stroke(42.dp.toPx(), cap = StrokeCap.Round))
                    drawPath(jawCurve(upper), Rose.sticker, style = Stroke(25.dp.toPx(), cap = StrokeCap.Round))
                }
            }
            Column(
                Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text("Верхняя челюсть", style = MaterialTheme.typography.labelMedium, color = Rose.ink)
                DiarySticker(DiaryGlyph.TOOTH, Rose, Modifier.size(38.dp))
                Text("Нижняя челюсть", style = MaterialTheme.typography.labelMedium, color = Rose.ink)
            }
            for (tooth in babyTeeth) {
                val index = tooth.pair.position - 1
                val spread = halfSpread * chartSpread[index]
                val x = if (tooth.left) middle + spread else middle - spread
                val y = if (tooth.pair.upper) chartRows[index] else height - chartRows[index]
                ToothButton(
                    tooth, tooth.id in recorded, tooth.pair in currentPairs, enabled,
                    Modifier.offset(x = x - 24.dp, y = y - 24.dp), onClick = { openTooth(tooth) },
                )
            }
        }
    }
}

@Composable
private fun ToothButton(
    tooth: BabyTooth, recorded: Boolean, typicalNow: Boolean, enabled: Boolean, modifier: Modifier, onClick: () -> Unit,
) {
    val tint = tooth.pair.tint
    val border = if (recorded) Mint.ink else if (typicalNow) tint.ink else tint.ink.copy(alpha = .7f)
    val fill = if (recorded) Mint.sticker else if (typicalNow) tint.sticker else Color.White
    Box(
        modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).testTag(tooth.id)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription = tooth.label
                stateDescription = when {
                    recorded -> "Дата отмечена"
                    typicalNow -> "Обычный период прорезывания"
                    else -> "Дата не отмечена"
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(if (tooth.pair.position >= 4) 42.dp else 38.dp)) {
            val w = size.width
            val h = size.height
            val crown = Path().apply {
                moveTo(w * .50f, h * .11f)
                cubicTo(w * .28f, h * .02f, w * .06f, h * .08f, w * .08f, h * .42f)
                cubicTo(w * .12f, h * .91f, w * .30f, h * .94f, w * .50f, h * .89f)
                cubicTo(w * .70f, h * .94f, w * .88f, h * .91f, w * .92f, h * .42f)
                cubicTo(w * .94f, h * .08f, w * .72f, h * .02f, w * .50f, h * .11f)
                close()
            }
            drawPath(crown, fill)
            drawPath(crown, border, style = Stroke(if (recorded || typicalNow) 1.8.dp.toPx() else 1.2.dp.toPx()))
        }
        Text(
            if (recorded) "✓" else tooth.pair.position.toString(),
            Modifier.clearAndSetSemantics { }, style = MaterialTheme.typography.titleSmall, color = border,
        )
    }
}
