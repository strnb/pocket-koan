package app.pocketkoan.ui.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.graphics.Color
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
 * The only mode control in the chat: a quiet capsule with Chat | Work and, while Work is
 * active, a lighter second capsule for Plan | Build. Plan/Build is hidden in Chat because
 * there is no agent to plan or build there.
 *
 * The control lives in the selector row above the composer. It is intentionally two
 * capsules rather than one four-segment bar: the first answers "does it act?", the second
 * "how?", and when Chat is selected the second question disappears instead of sitting
 * there disabled.
 *
 * [fillWidth] is the stacked layout used on narrow screens or at large font scales: the
 * primary capsule takes the leftover width and each of its segments splits it evenly, so
 * Russian labels never run past the screen edge.
 */
@Composable
internal fun ModeDock(
    interaction: InteractionMode,
    agentMode: AgentMode,
    onInteractionChange: (InteractionMode) -> Unit,
    onAgentModeChange: (AgentMode) -> Unit,
    modifier: Modifier = Modifier,
    animate: Boolean = true,
    fillWidth: Boolean = false,
) {
    val work = interaction == InteractionMode.WORK
    if (fillWidth) {
        // One full-width capsule per row. A side-by-side pair cannot share the width
        // fairly when its segments are weighted inside a wrapper that is itself measured
        // freely: the unweighted capsule would grow to the full row and the weighted one
        // would collapse to zero.
        Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            ModeSegments(
                options = listOf(
                    InteractionMode.CHAT to stringResource(R.string.mode_chat),
                    InteractionMode.WORK to stringResource(R.string.mode_work),
                ),
                selected = interaction,
                primary = true,
                animate = animate,
                stretch = true,
                onSelect = onInteractionChange,
                modifier = Modifier.fillMaxWidth(),
            )
            if (animate) {
                AnimatedVisibility(
                    visible = work,
                    enter = expandVertically(animationSpec = tween(190)) + fadeIn(tween(150)),
                    exit = shrinkVertically(animationSpec = tween(150)) + fadeOut(tween(90)),
                ) {
                    WorkSubMode(
                        agentMode = agentMode,
                        onAgentModeChange = onAgentModeChange,
                        animate = true,
                        stretch = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            } else if (work) {
                WorkSubMode(
                    agentMode = agentMode,
                    onAgentModeChange = onAgentModeChange,
                    animate = false,
                    stretch = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        return
    }
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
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

@Composable
private fun WorkSubMode(
    agentMode: AgentMode,
    onAgentModeChange: (AgentMode) -> Unit,
    animate: Boolean,
    modifier: Modifier = Modifier,
    stretch: Boolean = false,
) {
    ModeSegments(
        options = listOf(
            AgentMode.PLAN to stringResource(R.string.mode_plan),
            AgentMode.BUILD to stringResource(R.string.mode_build),
        ),
        selected = agentMode,
        primary = false,
        animate = animate,
        stretch = stretch,
        onSelect = onAgentModeChange,
        modifier = modifier,
    )
}

/**
 * One capsule. [primary] is the Chat/Work choice; the secondary Plan/Build one sits quieter.
 * [stretch] makes every segment an equal share of the capsule (stacked, narrow layout).
 */
@Composable
private fun <T> ModeSegments(
    options: List<Pair<T, String>>,
    selected: T,
    primary: Boolean,
    animate: Boolean,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    stretch: Boolean = false,
) {
    // In the light palette surfaceVariant and surface are only 6-9 levels from the
    // background, so a plain tonal capsule nearly vanished. The light theme therefore
    // draws an outline and tints the active secondary segment with the accent; the dark
    // theme keeps its original quieter surface pill.
    val lightTheme = MaterialTheme.colorScheme.background.luminance() > 0.5f
    val capsuleShape = RoundedCornerShape(11.dp)
    Row(
        modifier = modifier
            .clip(capsuleShape)
            .background(
                if (primary) {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
                } else {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.36f)
                },
            )
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(
                    alpha = if (primary) 0.9f else 0.7f,
                ),
                shape = capsuleShape,
            )
            .padding(2.dp),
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
            Box(
                modifier = Modifier
                    .then(if (stretch) Modifier.weight(1f) else Modifier)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    }
                    // A 44 dp visual capsule keeps the pill comfortable to hit without
                    // making the composer dock look heavy.
                    .defaultMinSize(minHeight = 40.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(background)
                    .selectable(
                        selected = active,
                        onClick = { if (!active) onSelect(value) },
                        role = Role.Tab,
                        interactionSource = source,
                        indication = null,
                    )
                    .padding(horizontal = if (stretch) 4.dp else 9.dp, vertical = 7.dp),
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
