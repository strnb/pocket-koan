package app.pocketkoan.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.pocketkoan.R
import app.pocketkoan.api.UsageMeter
import app.pocketkoan.api.UsageReport

/** Usage report: a refresh action and one bar per window. */
@Composable
internal fun UsagePanel(
    usage: UsageReport?,
    loading: Boolean,
    onRefresh: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.settings_usage_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        TextButton(
            onClick = onRefresh,
            enabled = !loading,
            contentPadding = PaddingValues(horizontal = 0.dp),
        ) {
            if (loading) {
                CircularProgressIndicator(
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(16.dp),
                )
            } else {
                Text(stringResource(R.string.settings_usage_refresh))
            }
        }
    }
    val report = usage
    if (report == null) {
        Text(
            text = stringResource(R.string.settings_usage_unavailable),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    } else {
        Column(Modifier.padding(top = 6.dp, bottom = 6.dp)) {
            UsageBar(stringResource(R.string.settings_usage_rolling), report.rolling)
            Spacer(Modifier.height(10.dp))
            UsageBar(stringResource(R.string.settings_usage_weekly), report.weekly)
            Spacer(Modifier.height(10.dp))
            UsageBar(stringResource(R.string.settings_usage_monthly), report.monthly)
        }
    }
}

/** Percent as a bar: the number alone does not show how close a limit is. */
@Composable
private fun UsageBar(label: String, meter: UsageMeter?) {
    val percent = meter?.percent ?: 0
    val limited = meter?.status == "rate-limited" || percent >= 100
    val barColor = if (limited) {
        MaterialTheme.colorScheme.error
    } else {
        // No hard-coded amber: on the light track it was 2:1. The theme's primary keeps
        // enough contrast in both palettes.
        MaterialTheme.colorScheme.primary
    }
    Column(Modifier.padding(vertical = 4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(text = label, style = MaterialTheme.typography.bodyMedium)
            Text(
                text = meter?.let { "$percent%" } ?: "—",
                style = MaterialTheme.typography.bodyMedium,
                color = if (limited) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            )
        }
        Spacer(Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(percent.coerceIn(0, 100) / 100f)
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(barColor),
            )
        }
        meter?.resetsAt?.let { reset ->
            Spacer(Modifier.height(2.dp))
            Text(
                text = stringResource(R.string.settings_usage_resets, reset.replace('T', ' ').take(16)),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
