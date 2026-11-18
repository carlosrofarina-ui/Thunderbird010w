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
import net.thunderbird.feature.ai.internal.R

private const val BRAND_PINK = 0xFFE7358F
private const val BRAND_PURPLE = 0xFF7A3CF0
private const val BRAND_TEAL = 0xFF2CC9C9
private const val ON_CARD = 0xFF14161A
private const val ON_CARD_VARIANT = 0xFF5A6066
private const val CARD_ERROR = 0xFFB3261E

/** The MandAI logo colors: pink, purple and teal. */
internal val AiGradientColors = listOf(
    Color(BRAND_PINK),
    Color(BRAND_PURPLE),
    Color(BRAND_TEAL),
)

internal val AiShape = RoundedCornerShape(16.dp)

/**
 * The AI cards keep a white background and dark text in both themes, so they read as a distinct "AI" surface and
 * match the MandAI brand. Use [AiOnCard] / [AiOnCardVariant] / [AiCardError] for text on this surface, never the
 * theme's onSurface colors, which are light in dark mode and would vanish on white.
 */
internal val AiCardBackground = Color.White
internal val AiOnCard = Color(ON_CARD)
internal val AiOnCardVariant = Color(ON_CARD_VARIANT)
internal val AiCardError = Color(CARD_ERROR)

/** Rounded white surface with the MandAI gradient border used by the AI features, in both light and dark mode. */
@Composable
internal fun Modifier.aiSurface(): Modifier = this
    .clip(AiShape)
    .background(AiCardBackground)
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
