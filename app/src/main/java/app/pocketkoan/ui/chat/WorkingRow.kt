package app.pocketkoan.ui.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pocketkoan.R
import app.pocketkoan.agent.RunPhase
import app.pocketkoan.agent.RunTelemetry
import kotlinx.coroutines.delay

/**
 * Live status of the run: the phase ("Thinking…", "Writing…", "Python · 0:07"), the clock,
 * the live token speed while text streams, and how long the last event has been silent.
 * Ticks four times a second so the speed meter and the heartbeat move smoothly; the text
 * itself is throttled upstream in AgentRuns.
 */
@Composable
fun WorkingRow(
    startedAt: Long,
    modifier: Modifier = Modifier,
    stepLabel: String? = null,
    progressLine: String? = null,
    phase: RunPhase = RunPhase.THINKING,
    stepStartedAt: Long = 0L,
    firstTokenAt: Long = 0L,
    streamedChars: Int = 0,
    lastEventAt: Long = 0L,
    toolStartedAt: Long = 0L,
) {
    // A zero anchor (state from before the run recorded its start) would print 57 years;
    // fall back to the first composition instead.
    val anchor = remember(startedAt) {
        if (startedAt > 0L) startedAt else System.currentTimeMillis()
    }
    var now by remember(anchor) { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(anchor) {
        while (true) {
            now = System.currentTimeMillis()
            delay(TICK_MS)
        }
    }

    val stepBase = if (stepStartedAt > 0L) stepStartedAt else anchor
    val toolBase = if (toolStartedAt > 0L) toolStartedAt else stepBase
    val overallSeconds = ((now - anchor) / 1000L).coerceAtLeast(0L)
    val stepSeconds = ((now - stepBase) / 1000L).coerceAtLeast(0L)
    val toolSeconds = ((now - toolBase) / 1000L).coerceAtLeast(0L)

    Row(
        modifier = modifier.padding(horizontal = 16.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CircularProgressIndicator(
            strokeWidth = 2.dp,
            modifier = Modifier.size(12.dp),
            color = MaterialTheme.colorScheme.primary,
        )
        Column(Modifier.weight(1f)) {
            val primary = when {
                phase == RunPhase.STOPPING -> stringResource(R.string.working_phase_stopping)
                phase == RunPhase.TOOL && stepLabel != null ->
                    stringResource(
                        R.string.notif_running,
                        stepLabel,
                        formatDuration(if (toolStartedAt > 0L) toolSeconds else stepSeconds),
                    )
                phase == RunPhase.STREAMING ->
                    stringResource(R.string.working_phase_streaming) + " · " +
                        formatDuration(overallSeconds)
                else ->
                    stringResource(R.string.working_phase_thinking) + " · " +
                        formatDuration(if (stepStartedAt > 0L) stepSeconds else overallSeconds)
            }
            // No "step N of M" here: the step is already named in the notification and the
            // working row is about what is happening now and how fast, not how many turns
            // the agent may still take. Tabular digits stop the clock from jittering.
            Text(
                text = primary,
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val extras = mutableListOf<String>()
            if (phase == RunPhase.STREAMING) {
                val live = RunTelemetry.liveRate(streamedChars, firstTokenAt, now)
                if (live.tokens > 0L) {
                    extras += stringResource(
                        R.string.working_tokens_approx,
                        ContextBudget.formatTokens(live.tokens),
                    )
                }
                RunTelemetry.formatRate(live.rate).takeIf { it.isNotEmpty() }?.let { extras += it }
            }
            // Heartbeat only while waiting on the model: a long Python run or a slow tool is
            // normal and must not be reported as a silent provider.
            if (phase == RunPhase.THINKING || phase == RunPhase.STREAMING) {
                val silence = RunTelemetry.silenceSeconds(now, lastEventAt)
                if (RunTelemetry.isQuiet(silence)) {
                    extras += stringResource(R.string.working_silence, silence)
                    if (RunTelemetry.looksStalled(silence, phase)) {
                        extras += stringResource(R.string.working_stalled)
                    }
                }
            }
            if (extras.isNotEmpty()) {
                Text(
                    text = extras.joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = if (
                        (phase == RunPhase.THINKING || phase == RunPhase.STREAMING) &&
                        RunTelemetry.looksStalled(RunTelemetry.silenceSeconds(now, lastEventAt), phase)
                    ) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
            progressLine?.takeIf { it.isNotBlank() }?.let { line ->
                Text(
                    text = line,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = FontFamily.Monospace,
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** 250 ms: fast enough for a smooth speed meter and heartbeat without busy looping. */
private const val TICK_MS = 250L

/** m:ss, or h:mm:ss past an hour. */
internal fun formatDuration(seconds: Long): String {
    val safe = seconds.coerceAtLeast(0)
    val hours = safe / 3600
    val minutes = (safe % 3600) / 60
    val rest = safe % 60
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, rest)
    } else {
        "%d:%02d".format(minutes, rest)
    }
}
