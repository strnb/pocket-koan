package app.pocketkoan.ui.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.pocketkoan.R
import app.pocketkoan.agent.AgentMode
import app.pocketkoan.agent.InteractionMode

/**
 * Space kept for the model chip on the left of the dock row, in dp. The dock may only
 * take the rest of the row; this is the chip's guaranteed width (long names ellipsize).
 */
internal const val MODE_DOCK_MIN_CHIP_DP = 88f

/**
 * Maximum width the mode capsules may take on a row with [rowWidthDp] dp of content.
 * Capsules wrap into a right-aligned second line beyond this, never push the model chip
 * off the left edge and never move under it.
 */
internal fun modeDockMaxWidth(rowWidthDp: Float): Float =
    (rowWidthDp - MODE_DOCK_MIN_CHIP_DP).coerceAtLeast(0f)

/**
 * The only mode control in the chat: a quiet capsule with Chat | Work and, while Work is
 * active, a lighter second capsule for Plan | Build. Plan/Build is hidden in Chat because
 * there is no agent to plan or build there.
 *
 * The control lives in the selector row above the composer, always on the right of the
 * model chip. Capsules keep their natural compact width (never stretched). When the two
 * capsules cannot share one line within the caller's max width, the second one wraps onto
 * a right-aligned line under the first — still to the right of the chip, which keeps its
 * own column on the left. Only on an extremely large font does that column become tight.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun ModeDock(
    interaction: InteractionMode,
    agentMode: AgentMode,
    onInteractionChange: (InteractionMode) -> Unit,
    onAgentModeChange: (AgentMode) -> Unit,
    modifier: Modifier = Modifier,
    animate: Boolean = true,
) {
    val work = interaction == InteractionMode.WORK
    androidx.compose.foundation.layout.FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        PrimaryModeCapsule(
            interaction = interaction,
            onInteractionChange = onInteractionChange,
            animate = animate,
        )
        if (animate) {
            // Expand from the primary capsule's edge: the model chip on the left gives up
            // the width smoothly instead of the row jumping when Plan/Build appears.
            AnimatedVisibility(
                visible = work,
                enter = expandHorizontally(animationSpec = tween(190)) + fadeIn(tween(150)),
                exit = shrinkHorizontally(animationSpec = tween(150)) + fadeOut(tween(90)),
            ) {
                WorkSubMode(
                    agentMode = agentMode,
                    onAgentModeChange = onAgentModeChange,
                    animate = true,
                )
            }
        } else if (work) {
            WorkSubMode(
                agentMode = agentMode,
                onAgentModeChange = onAgentModeChange,
                animate = false,
            )
        }
    }
}

/** The `Chat | Work` capsule on its own. */
@Composable
internal fun PrimaryModeCapsule(
    interaction: InteractionMode,
    onInteractionChange: (InteractionMode) -> Unit,
    animate: Boolean,
    modifier: Modifier = Modifier,
) {
    ModeSegments(
        options = listOf(
            InteractionMode.CHAT to stringResource(R.string.mode_chat),
            InteractionMode.WORK to stringResource(R.string.mode_work),
        ),
        selected = interaction,
        primary = true,
        animate = animate,
        onSelect = onInteractionChange,
        modifier = modifier,
    )
}

/** The `Plan | Build` capsule alone; shown only while Work is selected. */
@Composable
internal fun WorkSubMode(
    agentMode: AgentMode,
    onAgentModeChange: (AgentMode) -> Unit,
    animate: Boolean,
    modifier: Modifier = Modifier,
) {
    ModeSegments(
        options = listOf(
            AgentMode.PLAN to stringResource(R.string.mode_plan),
            AgentMode.BUILD to stringResource(R.string.mode_build),
        ),
        selected = agentMode,
        primary = false,
        animate = animate,
        onSelect = onAgentModeChange,
        modifier = modifier,
    )
}

/**
 * One capsule, sized to its labels. [primary] is the Chat/Work choice; the secondary
 * Plan/Build one sits quieter.
 */
@Composable
private fun <T> ModeSegments(
    options: List<Pair<T, String>>,
    selected: T,
    primary: Boolean,
    animate: Boolean,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    // In the light palette surfaceVariant and surface are only 6-9 levels from the
    // background, so a plain tonal capsule nearly vanished. The light theme therefore
    // draws an outline and tints the active secondary segment with the accent; the dark
    // theme keeps its original quieter surface pill.
    val lightTheme = MaterialTheme.colorScheme.background.luminance() > 0.5f
    val trackColor = if (primary) {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.36f)
    }
    val outlineColor = MaterialTheme.colorScheme.outlineVariant.copy(
        alpha = if (primary) 0.9f else 0.7f,
    )
    val segmentShape = RoundedCornerShape(8.dp)
    Row(
        modifier = modifier
            // 48 dp touch height. The visible capsule stays 40 dp: the track and its
            // outline are drawn inset by 4 dp top and bottom, so the hit area is a full
            // finger target without making the dock look like stacked bars.
            .height(48.dp)
            .drawBehind {
                val inset = (48.dp - 40.dp).toPx() / 2f
                val corner = CornerRadius(11.dp.toPx())
                val boxSize = Size(size.width, size.height - inset * 2)
                val topLeft = Offset(0f, inset)
                drawRoundRect(
                    color = trackColor,
                    topLeft = topLeft,
                    size = boxSize,
                    cornerRadius = corner,
                )
                drawRoundRect(
                    color = outlineColor,
                    topLeft = topLeft,
                    size = boxSize,
                    cornerRadius = corner,
                    style = Stroke(width = 1.dp.toPx()),
                )
            }
            .padding(horizontal = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEach { (value, label) ->
            val active = value == selected
            val background by animateColorAsState(
                targetValue = when {
                    !active -> Color.Transparent
                    primary -> MaterialTheme.colorScheme.primaryContainer
                    lightTheme -> MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                    else -> MaterialTheme.colorScheme.surface
                },
                animationSpec = if (animate) tween(170) else snap(),
                label = "modeSegmentBackground",
            )
            val foreground by animateColorAsState(
                targetValue = when {
                    !active -> MaterialTheme.colorScheme.onSurfaceVariant
                    primary -> MaterialTheme.colorScheme.onPrimaryContainer
                    lightTheme -> MaterialTheme.colorScheme.onPrimaryContainer
                    else -> MaterialTheme.colorScheme.primary
                },
                animationSpec = if (animate) tween(170) else snap(),
                label = "modeSegmentForeground",
            )
            val source = remember { MutableInteractionSource() }
            val pressed by source.collectIsPressedAsState()
            val scale by animateFloatAsState(
                targetValue = if (pressed) 0.94f else 1f,
                animationSpec = if (animate) {
                    spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMediumLow,
                    )
                } else {
                    snap()
                },
                label = "modeSegmentScale",
            )
            // The outer box is the 48 dp tap target and the label; the inner pill is
            // only the visible 36 dp highlight that dips on press.
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .selectable(
                        selected = active,
                        onClick = { if (!active) onSelect(value) },
                        role = Role.Tab,
                        interactionSource = source,
                        indication = null,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                        }
                        .defaultMinSize(minHeight = 36.dp)
                        .clip(segmentShape)
                        .background(background)
                        .padding(horizontal = 9.dp, vertical = 5.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                        color = foreground,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}
