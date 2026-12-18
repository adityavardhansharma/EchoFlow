@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.echoflow.ui.screens.bots

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.graphics.shapes.RoundedPolygon
import com.echoflow.bots.Bot
import com.echoflow.bots.BotShape
import com.echoflow.bots.BotTone
import com.echoflow.ui.theme.RoundedPolygonShape

/** Container/content pair for a bot's tone, read from the live colour scheme so it fits every palette. */
data class BotColors(val container: Color, val content: Color, val solid: Color)

@Composable
fun botColors(tone: String): BotColors {
    val cs = MaterialTheme.colorScheme
    return when (runCatching { BotTone.valueOf(tone) }.getOrDefault(BotTone.Primary)) {
        BotTone.Primary -> BotColors(cs.primaryContainer, cs.onPrimaryContainer, cs.primary)
        BotTone.Secondary -> BotColors(cs.secondaryContainer, cs.onSecondaryContainer, cs.secondary)
        BotTone.Tertiary -> BotColors(cs.tertiaryContainer, cs.onTertiaryContainer, cs.tertiary)
        BotTone.Error -> BotColors(cs.errorContainer, cs.onErrorContainer, cs.error)
    }
}

fun botPolygon(shape: String): RoundedPolygon = when (runCatching { BotShape.valueOf(shape) }.getOrDefault(BotShape.Cookie)) {
    BotShape.Cookie -> MaterialShapes.Cookie9Sided
    BotShape.Clover -> MaterialShapes.Clover4Leaf
    BotShape.Flower -> MaterialShapes.Flower
    BotShape.Sunny -> MaterialShapes.Sunny
    BotShape.Pill -> MaterialShapes.Pill
    BotShape.Gem -> MaterialShapes.Gem
    BotShape.Burst -> MaterialShapes.SoftBurst
    BotShape.Heart -> MaterialShapes.Heart
    BotShape.Arch -> MaterialShapes.Arch
    BotShape.Puffy -> MaterialShapes.Puffy
}

/**
 * A bot's face: its initial in its own [MaterialShapes] silhouette and tone. Shape and colour
 * together keep a list of bots tellable apart at a glance, even in a monochrome palette.
 * While [working], the silhouette turns slowly, a quiet "busy" cue that needs no spinner.
 */
@Composable
fun BotAvatar(
    name: String,
    shape: String,
    tone: String,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    working: Boolean = false,
    attention: Boolean = false,
) {
    val colors = botColors(tone)
    val polygon = remember(shape) { RoundedPolygonShape(botPolygon(shape)) }
    val rotation = if (working) {
        val transition = rememberInfiniteTransition(label = "bot-working")
        val angle by transition.animateFloat(0f, 360f, infiniteRepeatable(tween(6_000), RepeatMode.Restart), label = "spin")
        angle
    } else 0f
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(size).graphicsLayer { rotationZ = rotation }.clip(polygon).background(colors.container),
        )
        Text(
            name.trim().firstOrNull()?.uppercase() ?: "?",
            color = colors.content,
            fontWeight = FontWeight.SemiBold,
            fontSize = (size.value * 0.42f).sp,
        )
        if (attention) {
            Box(
                Modifier.align(Alignment.TopEnd).size(size * 0.28f).clip(CircleShape)
                    .background(MaterialTheme.colorScheme.error)
                    .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape),
            )
        }
    }
}

@Composable
fun BotAvatar(bot: Bot, modifier: Modifier = Modifier, size: Dp = 44.dp, working: Boolean = false, attention: Boolean = false) =
    BotAvatar(bot.name, bot.shape, bot.tone, modifier, size, working, attention)
