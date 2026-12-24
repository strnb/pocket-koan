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
import kotlinx.coroutines.delay

/** "Работаю… 0:12" with a live clock, so a long run never looks frozen. */
@Composable
fun WorkingRow(
    startedAt: Long,
    modifier: Modifier = Modifier,
    stepLabel: String? = null,
    progressLine: String? = null,
    /** Current model step, 0 before the first one starts. */
    step: Int = 0,
    /** Step budget of this run; 0 when unlimited. */
    stepLimit: Int = 0,
) {
    // A zero anchor (state from before the run recorded its start) would print 57 years;
    // fall back to the first composition instead.
    val anchor = remember(startedAt) {
        if (startedAt > 0L) startedAt else System.currentTimeMillis()
    }
    var elapsed by remember(anchor) { mutableLongStateOf(0L) }

    LaunchedEffect(anchor) {
        while (true) {
            elapsed = ((System.currentTimeMillis() - anchor) / 1000L).coerceAtLeast(0L)
            delay(1_000)
        }
    }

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
            val clock = formatDuration(elapsed)
            Text(
                text = if (stepLabel != null) {
                    stringResource(
                        R.string.chat_working,
                        stringResource(R.string.notif_running, stepLabel, clock),
                    )
                } else if (step > 0 && stepLimit > 0) {
                    // Finite budget chosen in Settings: show how far along the run is.
                    stringResource(
                        R.string.chat_working,
                        stringResource(R.string.chat_step_of, step, stepLimit) + " · " + clock,
                    )
                } else {
                    stringResource(R.string.chat_working, clock)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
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
