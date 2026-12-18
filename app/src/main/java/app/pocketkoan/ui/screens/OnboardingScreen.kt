package app.pocketkoan.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.pocketkoan.AppContainer
import app.pocketkoan.R
import app.pocketkoan.api.ProviderConfig
import app.pocketkoan.api.ProviderPreset
import app.pocketkoan.ui.apiErrorText
import app.pocketkoan.ui.components.ProviderChooser
import app.pocketkoan.ui.components.ProviderPickerSheet
import app.pocketkoan.ui.components.providerHint
import app.pocketkoan.ui.components.providerLabel
import kotlinx.coroutines.launch

@Composable
fun OnboardingScreen(container: AppContainer, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    var key by rememberSaveable { mutableStateOf("") }
    // Opening onboarding from Settings should keep the provider the user just chose.
    var provider by rememberSaveable { mutableStateOf(container.settings.preset) }
    var showProviderSheet by rememberSaveable { mutableStateOf(false) }
    var baseUrl by rememberSaveable { mutableStateOf(container.settings.customBaseUrl) }
    var modelId by rememberSaveable { mutableStateOf(container.settings.model) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Throwable?>(null) }
    var emptyKey by remember { mutableStateOf(false) }
    var emptyModels by remember { mutableStateOf(false) }
    var badUrl by remember { mutableStateOf(false) }
    var customNoModel by remember { mutableStateOf(false) }

    val clearErrors = {
        error = null
        emptyKey = false
        emptyModels = false
        badUrl = false
        customNoModel = false
    }

    val submit: () -> Unit = {
        val trimmed = key.trim()
        val normalizedBase = if (provider.isCustom) {
            ProviderConfig.normalizeBaseUrl(baseUrl)
        } else {
            null
        }
        when {
            trimmed.isEmpty() -> emptyKey = true
            provider.isCustom && normalizedBase == null -> badUrl = true
            else -> scope.launch {
                busy = true
                clearErrors()
                try {
                    container.settings.selectProvider(provider)
                    if (provider.isCustom) {
                        container.settings.customBaseUrl = normalizedBase!!
                    }
                    container.forgetModels()
                    val typed = modelId.trim()
                    var listFailure: Throwable? = null
                    val models = runCatching { container.client.listModels(trimmed) }
                        .onFailure { listFailure = it }
                        .getOrDefault(emptyList())
                    val chosen = typed.ifBlank {
                        models.firstOrNull { it.supportsChatCompletions }?.id.orEmpty()
                    }
                    when {
                        chosen.isBlank() && listFailure != null -> error = listFailure
                        chosen.isBlank() && provider.isCustom -> customNoModel = true
                        chosen.isBlank() -> emptyModels = true
                        else -> {
                            container.saveKey(trimmed)
                            container.settings.model = chosen
                            container.settings.rememberModel(chosen)
                            container.settings.rememberProviderModel(chosen)
                            onDone()
                        }
                    }
                } catch (failure: Exception) {
                    error = failure
                } finally {
                    busy = false
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .imePadding()
            .systemBarsPadding()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Image(
            painter = painterResource(R.drawable.ic_koan_mark),
            contentDescription = null,
            modifier = Modifier.size(72.dp),
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.onboarding_title),
            style = MaterialTheme.typography.headlineMedium,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.onboarding_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(Modifier.height(28.dp))
        Text(
            text = stringResource(R.string.onboarding_provider),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        // A single row keeps the form short; the full grouped list opens in a sheet.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                .clickable { showProviderSheet = true }
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = providerLabel(provider),
                    style = MaterialTheme.typography.bodyLarge,
                )
                Text(
                    text = providerHint(provider),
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
        if (showProviderSheet) {
            ProviderPickerSheet(
                current = provider,
                onDismiss = { showProviderSheet = false },
                onSelect = {
                    provider = it
                    clearErrors()
                    // A stored key and model mean there is nothing to fill in here.
                    val ready = container.hasKeyFor(it) &&
                        container.settings.storedModelFor(it).isNotBlank()
                    if (ready) {
                        container.settings.selectProvider(it)
                        container.forgetModels()
                        onDone()
                    }
                },
            )
        }

        if (provider.isCustom) {
            Spacer(Modifier.height(16.dp))
            OutlinedTextField(
                value = baseUrl,
                onValueChange = {
                    baseUrl = it
                    clearErrors()
                },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text(stringResource(R.string.provider_base_url)) },
                placeholder = { Text(ProviderConfig.CUSTOM_EXAMPLE) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            )
        }

        // Optional for every provider: some gateways hide /models, and a typed id still works.
        if (provider.isCustom || provider.group == app.pocketkoan.api.ProviderGroup.DIRECT) {
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = modelId,
                onValueChange = {
                    modelId = it
                    clearErrors()
                },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text(stringResource(R.string.provider_model_optional)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
            )
        }

        Spacer(Modifier.height(16.dp))
        OutlinedTextField(
            value = key,
            onValueChange = {
                key = it
                clearErrors()
            },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = {
                Text(
                    stringResource(
                        when {
                            provider.isCustom -> R.string.provider_key_label
                            provider.isSubscription -> R.string.onboarding_key_label
                            else -> R.string.onboarding_key_label_api
                        },
                    ),
                )
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        )

        Spacer(Modifier.height(16.dp))
        Button(
            onClick = submit,
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (busy) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    // Primary on the primary button is 1:1: the busy state was invisible.
                    color = MaterialTheme.colorScheme.onPrimary,
                )
            } else {
                Text(stringResource(R.string.onboarding_check))
            }
        }

        val message = when {
            emptyKey -> stringResource(R.string.onboarding_invalid_key)
            badUrl -> stringResource(R.string.provider_bad_url)
            customNoModel -> stringResource(R.string.provider_custom_no_model)
            emptyModels -> stringResource(R.string.error_empty_models)
            error != null -> apiErrorText(error!!)
            else -> null
        }
        if (message != null) {
            Spacer(Modifier.height(12.dp))
            Text(
                text = message,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }

        Spacer(Modifier.height(20.dp))
        Text(
            text = stringResource(
                when {
                    provider.isCustom -> R.string.provider_note_custom
                    provider.isSubscription -> R.string.onboarding_hint
                    else -> R.string.onboarding_hint_api
                },
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
