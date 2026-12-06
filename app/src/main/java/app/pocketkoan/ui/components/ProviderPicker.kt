package app.pocketkoan.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.pocketkoan.R
import app.pocketkoan.api.ProviderGroup
import app.pocketkoan.api.ProviderPreset

/** Display name of a preset, already translated. */
@Composable
fun providerLabel(preset: ProviderPreset): String = stringResource(
    when (preset) {
        ProviderPreset.OPENCODE_GO -> R.string.provider_go
        ProviderPreset.OPENCODE_PLUS -> R.string.provider_plus
        ProviderPreset.OPENCODE_TEAMS -> R.string.provider_teams
        ProviderPreset.OPENCODE_ZEN -> R.string.provider_zen
        ProviderPreset.OPENAI -> R.string.provider_openai
        ProviderPreset.ANTHROPIC -> R.string.provider_anthropic
        ProviderPreset.XAI -> R.string.provider_xai
        ProviderPreset.OPENROUTER -> R.string.provider_openrouter
        ProviderPreset.DEEPSEEK -> R.string.provider_deepseek
        ProviderPreset.GROQ -> R.string.provider_groq
        ProviderPreset.CUSTOM -> R.string.provider_custom
    },
)

/** One-line explanation of what the preset is and what it requires. */
@Composable
fun providerHint(preset: ProviderPreset): String = stringResource(
    when (preset) {
        ProviderPreset.OPENCODE_GO -> R.string.provider_go_hint
        ProviderPreset.OPENCODE_PLUS -> R.string.provider_plus_hint
        ProviderPreset.OPENCODE_TEAMS -> R.string.provider_teams_hint
        ProviderPreset.OPENCODE_ZEN -> R.string.provider_zen_hint
        ProviderPreset.OPENAI -> R.string.provider_openai_hint
        ProviderPreset.ANTHROPIC -> R.string.provider_anthropic_hint
        ProviderPreset.XAI -> R.string.provider_xai_hint
        ProviderPreset.OPENROUTER -> R.string.provider_openrouter_hint
        ProviderPreset.DEEPSEEK -> R.string.provider_deepseek_hint
        ProviderPreset.GROQ -> R.string.provider_groq_hint
        ProviderPreset.CUSTOM -> R.string.provider_custom_hint
    },
)

/**
 * Grouped provider list. Used inside the bottom sheet on Settings and as the
 * onboarding choice, so the two screens cannot drift apart.
 */
@Composable
fun ProviderChooser(
    selected: ProviderPreset,
    onSelect: (ProviderPreset) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
    ) {
        ProviderGroup.entries.forEach { group ->
            val presets = ProviderPreset.entries.filter { it.group == group }
            if (presets.isEmpty()) return@forEach
            Text(
                text = stringResource(
                    when (group) {
                        ProviderGroup.OPENCODE -> R.string.provider_group_subscription
                        ProviderGroup.DIRECT -> R.string.provider_group_api
                        ProviderGroup.CUSTOM -> R.string.provider_group_other
                    },
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp, top = 14.dp, bottom = 4.dp),
            )
            presets.forEach { preset ->
                ProviderOption(
                    preset = preset,
                    selected = preset == selected,
                    onClick = { onSelect(preset) },
                )
            }
        }
    }
}

@Composable
private fun ProviderOption(
    preset: ProviderPreset,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .background(
                if (selected) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                } else {
                    MaterialTheme.colorScheme.background
                },
            )
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = providerLabel(preset),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (preset.isSubscription) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = providerHint(preset),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(8.dp))
        if (selected) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = stringResource(R.string.provider_current),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
    HorizontalDivider(
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
    )
}

/** Bottom sheet wrapper for [ProviderChooser]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProviderPickerSheet(
    current: ProviderPreset,
    onDismiss: () -> Unit,
    onSelect: (ProviderPreset) -> Unit,
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
        ) {
            Text(
                text = stringResource(R.string.settings_provider),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(bottom = 4.dp),
            )
            Text(
                text = stringResource(R.string.onboarding_provider_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))
            ProviderChooser(
                selected = current,
                onSelect = { preset ->
                    onSelect(preset)
                    onDismiss()
                },
            )
        }
    }
}
