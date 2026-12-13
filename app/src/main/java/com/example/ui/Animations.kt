package com.example.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * Shared motion helpers (v1.5.7 UI v2, 13 Dec 2026 — Sk: "animation thoda
 * high chahiye"). Richer motion everywhere, but every infinite animation
 * only runs while its state is active (monitoring on / alert showing), so
 * an idle phone pays nothing.
 */

/**
 * Staggered entrance: fade + rise + slight scale, delayed by [index] so a
 * screen's cards cascade in one after another. Plays once per screen entry.
 */
@Composable
fun AnimatedEntrance(
    index: Int = 0,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay((index.coerceIn(0, 10) * 55).toLong())
        progress.animateTo(
            targetValue = 1f,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMediumLow
            )
        )
    }
    Box(
        modifier = modifier.graphicsLayer {
            val p = progress.value
            alpha = p.coerceIn(0f, 1f)
            translationY = (1f - p) * 48f
            val s = 0.96f + 0.04f * p
            scaleX = s
            scaleY = s
        }
    ) {
        content()
    }
}

/**
 * Press feedback for Material buttons: scales down slightly while pressed.
 * Pass the same [interactionSource] to the Button.
 */
@Composable
fun Modifier.pressScale(interactionSource: MutableInteractionSource): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.95f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessHigh
        ),
        label = "pressScale"
    )
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Clickable with press-scale feedback (for cards / rows). Keeps the theme
 * ripple and adds a springy shrink while the finger is down.
 */
@Composable
fun Modifier.animatedClickable(onClick: () -> Unit): Modifier {
    val interactionSource = remember { MutableInteractionSource() }
    return this
        .pressScale(interactionSource)
        .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
}

/**
 * Gentle breathing pulse (scale) that only runs while [active] is true —
 * used for the Monitoring-on state and the ride-confirm prompt. When
 * inactive the modifier is inert and no animation is composed.
 */
@Composable
fun Modifier.pulseWhile(active: Boolean, maxScale: Float = 1.05f): Modifier {
    if (!active) return this
    val transition = rememberInfiniteTransition(label = "pulse")
    val scale by transition.animateFloat(
        initialValue = 1f,
        targetValue = maxScale,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 750, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseScale"
    )
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Status dot with an expanding halo ring while [active] (e.g. monitoring
 * running). Static dot when inactive — no idle animation.
 */
@Composable
fun PulsingDot(
    active: Boolean,
    activeColor: Color = MaterialTheme.colorScheme.secondary,
    inactiveColor: Color = MaterialTheme.colorScheme.outline,
    modifier: Modifier = Modifier
) {
    val dotColor by animateColorAsState(
        targetValue = if (active) activeColor else inactiveColor,
        animationSpec = tween(350),
        label = "dotColor"
    )
    Box(modifier = modifier.size(18.dp), contentAlignment = Alignment.Center) {
        if (active) {
            val transition = rememberInfiniteTransition(label = "dotHalo")
            val haloScale by transition.animateFloat(
                initialValue = 0.55f,
                targetValue = 1.5f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 1100, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Restart
                ),
                label = "haloScale"
            )
            val haloAlpha by transition.animateFloat(
                initialValue = 0.45f,
                targetValue = 0f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 1100, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Restart
                ),
                label = "haloAlpha"
            )
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .graphicsLayer {
                        scaleX = haloScale
                        scaleY = haloScale
                        alpha = haloAlpha
                    }
                    .clip(CircleShape)
                    .background(activeColor)
            )
        }
        Box(
            modifier = Modifier
                .size(9.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
    }
}

/**
 * Integer counter that counts up/down smoothly when [value] changes
 * (today's accepted rides, earnings, free rides used).
 */
@Composable
fun AnimatedCounter(
    value: Int,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    prefix: String = ""
) {
    val animated by animateIntAsState(
        targetValue = value,
        animationSpec = tween(durationMillis = 650, easing = FastOutSlowInEasing),
        label = "counter"
    )
    Text(
        text = "$prefix$animated",
        style = style,
        color = color,
        modifier = modifier
    )
}
