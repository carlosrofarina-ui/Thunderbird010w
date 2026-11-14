package net.thunderbird.feature.ai.internal.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.dp
import net.thunderbird.components.ui.bolt.atom.icon.Icon
import net.thunderbird.components.ui.bolt.theme.BoltTheme
import net.thunderbird.feature.ai.internal.R

/** The MandAI logo colors: pink, purple and teal. */
internal val AiGradientColors = listOf(
    Color(0xFFE7358F),
    Color(0xFF7A3CF0),
    Color(0xFF2CC9C9),
)

internal val AiShape = RoundedCornerShape(16.dp)

/** Rounded surface with the MandAI gradient border used by the AI features. */
@Composable
internal fun Modifier.aiSurface(): Modifier = this
    .clip(AiShape)
    .background(BoltTheme.colors.surfaceContainerHigh)
    .border(width = 1.dp, brush = Brush.linearGradient(AiGradientColors), shape = AiShape)

/** The sparkle icon, painted with the MandAI gradient. */
@Composable
internal fun AiSparkleIcon(modifier: Modifier = Modifier) {
    Icon(
        imageVector = ImageVector.vectorResource(R.drawable.ai_internal_ic_sparkle),
        tint = Color.White,
        modifier = modifier
            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
            .drawWithContent {
                drawContent()
                drawRect(brush = Brush.linearGradient(AiGradientColors), blendMode = BlendMode.SrcAtop)
            },
    )
}
