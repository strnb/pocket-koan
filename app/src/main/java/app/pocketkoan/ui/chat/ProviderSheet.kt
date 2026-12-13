package app.pocketkoan.ui.chat

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.pocketkoan.AppContainer
import app.pocketkoan.R
import app.pocketkoan.api.ProviderConfig
import app.pocketkoan.api.ProviderGroup
import app.pocketkoan.api.ProviderPreset
import app.pocketkoan.ui.components.ProviderPickerSheet
import app.pocketkoan.ui.components.providerHint
import app.pocketkoan.ui.components.providerLabel

/**
 * Provider block on the settings screen: the current preset, its hint, the custom base
 * URL form and the sheet that changes the preset.
 */
@Composable
internal fun ProviderSection(
    container: AppContainer,
    preset: ProviderPreset,
    onProviderSelected: (ProviderPreset) -> Unit,
) {
    var showSheet by remember { mutableStateOf(false) }
    var customBase by remember { mutableStateOf(container.settings.customBaseUrl) }
    var baseError by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable { showSheet = true }
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = providerLabel(preset),
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                text = providerHint(preset),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            text = stringResource(R.string.provider_change),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
    }
    Text(
        text = stringResource(
            when (preset.group) {
                ProviderGroup.OPENCODE -> R.string.provider_note_subscription
                ProviderGroup.DIRECT -> R.string.provider_note_api
                ProviderGroup.CUSTOM -> R.string.provider_note_custom
            },
        ),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 8.dp),
    )
    if (preset.isCustom) {
        OutlinedTextField(
            value = customBase,
            onValueChange = {
                customBase = it
                baseError = false
            },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text(stringResource(R.string.provider_base_url)) },
            placeholder = { Text(ProviderConfig.CUSTOM_EXAMPLE) },
            isError = baseError,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        )
        if (baseError) {
            Text(
                text = stringResource(R.string.provider_bad_url),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(
                onClick = {
                    val normalized = ProviderConfig.normalizeBaseUrl(customBase)
                    if (normalized == null) {
                        baseError = true
                    } else {
                        baseError = false
                        container.settings.customBaseUrl = normalized
                        customBase = normalized
                        container.forgetModels()
                    }
                },
                enabled = customBase.isNotBlank(),
                contentPadding = PaddingValues(horizontal = 0.dp),
            ) {
                Text(stringResource(R.string.provider_save))
            }
        }
    }
    if (showSheet) {
        ProviderPickerSheet(
            current = preset,
            onDismiss = { showSheet = false },
            onSelect = { next ->
                if (next != preset) {
                    container.settings.selectProvider(next)
                    onProviderSelected(next)
                    customBase = container.settings.customBaseUrl
                    baseError = false
                    container.forgetModels()
                }
            },
        )
    }
}
