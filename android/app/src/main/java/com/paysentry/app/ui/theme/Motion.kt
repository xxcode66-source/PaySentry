package com.paysentry.app.ui.theme

import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import java.math.BigInteger

// ---------------------------------------------------------------------------
// Motion helpers — Compose only, no 3D/OpenGL engine.
// Mirrors the web's keyframes (globals.css) and its `prefers-reduced-motion`
// handling: when Android's "Remove animations" is on (animator duration
// scale == 0), motion collapses to instant state changes.
// ---------------------------------------------------------------------------

/** True when the system "Remove animations" accessibility setting is on. */
@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        ) == 0f
    }
}

/** Card entrance: fade + slight rise, staggered by [delayMs]. Instant when reduced motion is on. */
@Composable
fun Entrance(delayMs: Int = 0, content: @Composable () -> Unit) {
    if (rememberReducedMotion()) {
        content()
        return
    }
    AnimatedVisibility(
        visible = true,
        enter = fadeIn(animationSpec = tween(450, delayMillis = delayMs)) +
            slideInVertically(
                animationSpec = tween(450, delayMillis = delayMs, easing = FastOutSlowInEasing),
            ) { it / 5 },
    ) {
        content()
    }
}

/**
 * Animated count-up for a token balance (wei → display units).
 * Returns the formatted string; jumps straight to the target when reduced
 * motion is on or when the value has not changed.
 */
@Composable
fun rememberCountUp(targetWei: BigInteger, decimals: Int = 6): String {
    val reduced = rememberReducedMotion()
    val target = targetWei.toDouble() / Math.pow(10.0, decimals.toDouble())
    val animated by animateFloatAsState(
        targetValue = target.toFloat(),
        animationSpec = tween(900, easing = FastOutSlowInEasing),
        label = "countUp",
    )
    val value = if (reduced) target else animated.toDouble()
    return "%.2f".format(value)
}

/** Shimmer skeleton block (web: `shimmer` 2.2s). Static cream when reduced motion is on. */
@Composable
fun ShimmerBox(modifier: Modifier) {
    val reduced = rememberReducedMotion()
    if (reduced) {
        Box(modifier.background(Cream, RoundedCornerShape(8.dp)))
        return
    }
    val transition = rememberInfiniteTransition(label = "shimmer")
    val x by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1400, easing = LinearEasing)),
        label = "shimmerX",
    )
    Box(
        modifier.background(
            brush = Brush.linearGradient(
                colors = listOf(Cream, Color.White, Cream),
                start = Offset(-200f + 500f * x, 0f),
                end = Offset(200f + 500f * x, 0f),
            ),
            shape = RoundedCornerShape(8.dp),
        ),
    )
}

/**
 * Mascot bob — mirrors the web's `mascot-bob` keyframes (3.2s ease-in-out:
 * translateY 0 → -4px, rotate -1.5° → +1.5°).
 */
fun Modifier.mascotBob(enabled: Boolean = true): Modifier = composed {
    if (!enabled) return@composed this
    val density = LocalDensity.current
    val transition = rememberInfiniteTransition(label = "mascotBob")
    val y by transition.animateDp(
        initialValue = 0.dp,
        targetValue = (-4).dp,
        animationSpec = infiniteRepeatable(tween(1600, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "bobY",
    )
    val rot by transition.animateFloat(
        initialValue = -1.5f,
        targetValue = 1.5f,
        animationSpec = infiniteRepeatable(tween(1600, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "bobR",
    )
    val yPx = with(density) { y.toPx() }
    graphicsLayer {
        translationY = yPx
        rotationZ = rot
    }
}

/**
 * Slow background drift for the decorative mascot — mirrors the web's
 * `mascot-drift` (14s): a gentle wander, kept subtle so text stays readable.
 */
fun Modifier.mascotDrift(enabled: Boolean = true): Modifier = composed {
    if (!enabled) return@composed this
    val density = LocalDensity.current
    val transition = rememberInfiniteTransition(label = "mascotDrift")
    val x by transition.animateDp(
        initialValue = 0.dp,
        targetValue = (-16).dp,
        animationSpec = infiniteRepeatable(tween(3500, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "driftX",
    )
    val y by transition.animateDp(
        initialValue = 0.dp,
        targetValue = (-6).dp,
        animationSpec = infiniteRepeatable(tween(3500, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "driftY",
    )
    val rot by transition.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(3500, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "driftR",
    )
    val xPx = with(density) { x.toPx() }
    val yPx = with(density) { y.toPx() }
    graphicsLayer {
        translationX = xPx
        translationY = yPx
        rotationZ = rot
    }
}

/**
 * Subtle 3D tilt on press (Compose `graphicsLayer` only): the card leans a
 * few degrees toward the finger (`rotationX`/`rotationY` ≤ 6°), scales to
 * 0.98 and lifts its shadow, then springs back on release. Driven by the
 * press position from the [MutableInteractionSource], so it never fights the
 * click handler. Disabled when reduced motion is on.
 */
@Composable
fun TiltCard(
    modifier: Modifier = Modifier,
    maxTiltDeg: Float = 6f,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    val reduced = rememberReducedMotion()
    val density = LocalDensity.current
    val interactionSource = remember { MutableInteractionSource() }
    var sizePx by remember { mutableStateOf(IntSize.Zero) }
    var tilt by remember { mutableStateOf(Offset.Zero) }
    var pressed by remember { mutableStateOf(false) }

    LaunchedEffect(interactionSource) {
        interactionSource.interactions.collect { interaction ->
            when (interaction) {
                is PressInteraction.Press -> {
                    if (sizePx.width > 0 && sizePx.height > 0) {
                        val nx = (interaction.pressPosition.x / sizePx.width) * 2f - 1f
                        val ny = (interaction.pressPosition.y / sizePx.height) * 2f - 1f
                        tilt = Offset(nx * maxTiltDeg, -ny * maxTiltDeg)
                    }
                    pressed = true
                }
                is PressInteraction.Release,
                is PressInteraction.Cancel -> pressed = false
            }
        }
    }

    val rotX by animateFloatAsState(
        targetValue = if (pressed && !reduced) tilt.y else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "tiltX",
    )
    val rotY by animateFloatAsState(
        targetValue = if (pressed && !reduced) tilt.x else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "tiltY",
    )
    val scale by animateFloatAsState(
        targetValue = if (pressed && !reduced) 0.98f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "tiltScale",
    )
    val elevRestPx = with(density) { 6.dp.toPx() }
    val elevPressedPx = with(density) { 16.dp.toPx() }

    Surface(
        modifier = modifier
            .onSizeChanged { sizePx = it }
            .graphicsLayer {
                rotationX = rotX
                rotationY = rotY
                scaleX = scale
                scaleY = scale
                cameraDistance = 12f * density.density
                shadowElevation = if (pressed) elevPressedPx else elevRestPx
            },
        onClick = onClick,
        interactionSource = interactionSource,
        shape = RoundedCornerShape(20.dp),
        color = CardWhite,
        border = androidx.compose.foundation.BorderStroke(1.dp, CardBorder),
    ) {
        content()
    }
}

/** Press scale for buttons — observes the button's own interaction source (no gesture conflicts). */
@Composable
fun rememberPressScale(interactionSource: MutableInteractionSource): Float {
    val reduced = rememberReducedMotion()
    val pressed by interactionSource.collectIsPressedAsState()
    return animateFloatAsState(
        targetValue = if (pressed && !reduced) 0.97f else 1f,
        animationSpec = spring(
            stiffness = Spring.StiffnessMediumLow,
            dampingRatio = Spring.DampingRatioMediumBouncy,
        ),
        label = "pressScale",
    ).value
}
