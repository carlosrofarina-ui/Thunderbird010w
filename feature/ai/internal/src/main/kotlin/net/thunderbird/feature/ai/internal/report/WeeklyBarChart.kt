package net.thunderbird.feature.ai.internal.report

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.ImmutableList
import net.thunderbird.components.ui.bolt.atom.text.TextLabelSmall
import net.thunderbird.components.ui.bolt.theme.BoltTheme

/**
 * A plain bar chart, one bar per value, drawn with the theme colors. The tallest bar fills the height; a bar with a
 * value above zero is never thinner than 2 dp so small values stay visible.
 */
@Composable
internal fun WeeklyBarChart(
    values: ImmutableList<Int>,
    labels: ImmutableList<String>,
    modifier: Modifier = Modifier,
) {
    val barColor = BoltTheme.colors.primary
    val baseColor = BoltTheme.colors.outlineVariant
    val max = (values.maxOrNull() ?: 0).coerceAtLeast(1)

    Column(verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.half), modifier = modifier) {
        Canvas(modifier = Modifier.fillMaxWidth().height(CHART_HEIGHT_DP.dp)) {
            val count = values.size.coerceAtLeast(1)
            val slot = size.width / count
            val barWidth = slot * BAR_FILL
            val minHeight = MIN_BAR_HEIGHT_DP.dp.toPx()
            drawLine(baseColor, Offset(0f, size.height), Offset(size.width, size.height), strokeWidth = 1.dp.toPx())
            values.forEachIndexed { index, value ->
                if (value <= 0) return@forEachIndexed
                val height = (size.height * value / max).coerceAtLeast(minHeight)
                drawRoundRect(
                    color = barColor,
                    topLeft = Offset(index * slot + (slot - barWidth) / 2, size.height - height),
                    size = Size(barWidth, height),
                    cornerRadius = CornerRadius(CORNER_DP.dp.toPx()),
                )
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            labels.forEachIndexed { index, label ->
                Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    TextLabelSmall(text = label)
                    TextLabelSmall(text = values.getOrNull(index)?.toString().orEmpty())
                }
            }
        }
    }
}

private const val CHART_HEIGHT_DP = 120
private const val MIN_BAR_HEIGHT_DP = 2
private const val CORNER_DP = 4
private const val BAR_FILL = 0.6f
