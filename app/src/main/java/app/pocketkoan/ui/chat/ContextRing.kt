package app.pocketkoan.ui.chat

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pocketkoan.R
import app.pocketkoan.ui.LocalAnimationsEnabled

/**
 * Round context-load gauge for the chat header: a thin track ring with a coloured arc
 * that fills clockwise from 12 o'clock as the next request grows, and the percentage in
 * the middle. The tap area is a full 48 dp circle (the ring itself is smaller), and the
 * digits do not follow the system font scale so they can never spill out of the ring;
 * TalkBack reads the full "Context N%" label instead.
 *
 * Everything animates from one value: the sweep, the colour change past the warning
 * threshold and the number counting to its new value. With system animations off all of
 * it snaps.
 */
@Composable
fun ContextRing(
    /** Share of the window used, 0..1 (values outside are clamped for drawing). */
    share: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** Outer diameter of the visible ring. */
    diameter: androidx.compose.ui.unit.Dp = 38.dp,
    strokeWidth: androidx.compose.ui.unit.Dp = 3.dp,
) {
    val animations = LocalAnimationsEnabled.current
    val target = ContextBudget.ringFraction(share)
    val animated by animateFloatAsState(
        targetValue = target,
        animationSpec = if (animations) tween(durationMillis = 650, easing = FastOutSlowInEasing) else snap(),
        label = "contextRingFill",
    )
    val high = ContextBudget.isHigh(share)
    val accentColor by animateColorAsState(
        targetValue = if (high) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
        animationSpec = if (animations) tween(durationMillis = 300) else snap(),
        label = "contextRingColor",
    )
    val numberColor by animateColorAsState(
        targetValue = if (high) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        animationSpec = if (animations) tween(durationMillis = 300) else snap(),
        label = "contextRingNumber",
    )
    val track = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
    // A gentle press-in: the gauge dips under the finger and springs back on release.
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.9f else 1f,
        animationSpec = if (animations) {
            spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium)
        } else {
            snap()
        },
        label = "contextRingPress",
    )
    val targetPercent = ContextBudget.formatPercent(share)
    val contentLabel = stringResource(R.string.chat_context_badge, targetPercent)
    val openLabel = stringResource(R.string.chat_open_info)

    // The visible percentage follows the animated fill, so the digits count up with the arc.
    val shownPercent = ContextBudget.formatPercent(animated)

    Box(
        modifier = modifier
            .size(48.dp)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clip(CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                role = Role.Button,
                onClickLabel = openLabel,
                onClick = onClick,
            )
            .semantics(mergeDescendants = true) { contentDescription = contentLabel },
        contentAlignment = Alignment.Center,
    ) {
        val density = LocalDensity.current
        Box(modifier = Modifier.size(diameter), contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val stroke = strokeWidth.toPx()
                val inset = stroke / 2f
                val arcSize = Size(size.width - stroke, size.height - stroke)
                val topLeft = Offset(inset, inset)
                val strokeStyle = Stroke(width = stroke, cap = StrokeCap.Round)
                // Full track first: the unfilled rest of the circle stays visible as a thin ring.
                drawArc(
                    color = track,
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = strokeStyle,
                )
                val sweep = ContextBudget.ringSweepDegrees(animated)
                if (sweep > 0f) {
                    drawArc(
                        color = accentColor,
                        startAngle = -90f,
                        sweepAngle = sweep,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = strokeStyle,
                    )
                }
            }
            // Fixed font scale: the number is part of the gauge geometry, not body text.
            CompositionLocalProvider(
                LocalDensity provides Density(density = density.density, fontScale = 1f),
            ) {
                Text(
                    text = shownPercent,
                    color = numberColor,
                    fontSize = (diameter.value * 0.27f).sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
    }
}
