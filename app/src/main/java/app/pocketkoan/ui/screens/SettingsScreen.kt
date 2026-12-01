package app.pocketkoan.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.pocketkoan.AppContainer
import app.pocketkoan.R
import app.pocketkoan.api.ModelInfo
import app.pocketkoan.api.UsageMeter
import app.pocketkoan.api.UsageReport
import app.pocketkoan.ui.apiErrorText
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onKeyRemoved: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var models by remember { mutableStateOf<List<ModelInfo>>(emptyList()) }
    var loadingModels by remember { mutableStateOf(false) }
    var modelError by remember { mutableStateOf<Throwable?>(null) }
    var selected by remember { mutableStateOf(container.settings.model) }
    var usage by remember { mutableStateOf<UsageReport?>(null) }
    var loadingUsage by remember { mutableStateOf(false) }
    val hasKey = container.secrets.hasKey()

    fun loadModels() {
        val key = container.secrets.load() ?: return
        scope.launch {
            loadingModels = true
            modelError = null
            try {
                models = container.client.listModels(key)
            } catch (failure: Exception) {
                modelError = failure
            } finally {
                loadingModels = false
            }
        }
    }

    fun loadUsage() {
        val key = container.secrets.load() ?: return
        scope.launch {
            loadingUsage = true
            usage = runCatching { container.client.usage(key) }.getOrNull()
            loadingUsage = false
        }
    }

    LaunchedEffect(Unit) {
        loadModels()
        loadUsage()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.settings_back),
                )
            }
            Text(
                text = stringResource(R.string.settings_title),
                style = MaterialTheme.typography.titleLarge,
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            SettingsSection(title = stringResource(R.string.settings_key)) {
                Text(
                    text = if (hasKey) {
                        stringResource(R.string.settings_key_present)
                    } else {
                        stringResource(R.string.settings_key_missing)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (hasKey) {
                    Spacer(Modifier.height(4.dp))
                    TextButton(
                        onClick = {
                            container.secrets.clear()
                            onKeyRemoved()
                        },
                    ) {
                        Text(stringResource(R.string.settings_remove_key))
                    }
                }
            }

            SettingsSection(title = stringResource(R.string.settings_model)) {
                Text(
                    text = selected.ifBlank { stringResource(R.string.settings_no_model) },
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { loadModels() }, enabled = !loadingModels) {
                        Text(stringResource(R.string.settings_refresh_models))
                    }
                    if (loadingModels) {
                        Spacer(Modifier.width(8.dp))
                        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.height(16.dp))
                    }
                }
                modelError?.let {
                    Text(
                        text = apiErrorText(it),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                models.forEach { model ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                selected = model.id
                                container.settings.model = model.id
                            }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = model.id == selected,
                            onClick = {
                                selected = model.id
                                container.settings.model = model.id
                            },
                        )
                        Column {
                            Text(text = model.id, style = MaterialTheme.typography.bodyMedium)
                            if (model.name != model.id) {
                                Text(
                                    text = model.name,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            SettingsSection(title = stringResource(R.string.settings_usage)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { loadUsage() }, enabled = !loadingUsage) {
                        Text(stringResource(R.string.settings_usage_refresh))
                    }
                    if (loadingUsage) {
                        Spacer(Modifier.width(8.dp))
                        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.height(16.dp))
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
                    UsageRow(stringResource(R.string.settings_usage_rolling), report.rolling)
                    UsageRow(stringResource(R.string.settings_usage_weekly), report.weekly)
                    UsageRow(stringResource(R.string.settings_usage_monthly), report.monthly)
                }
            }

            Text(
                text = stringResource(R.string.settings_about),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SettingsSection(title: String, content: @Composable () -> Unit) {
    Column {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(6.dp))
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(Modifier.padding(12.dp)) { content() }
        }
    }
}

@Composable
private fun UsageRow(label: String, meter: UsageMeter?) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(text = label, style = MaterialTheme.typography.bodyMedium)
        val value = meter?.let { "${it.percent}%" } ?: "—"
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = if (meter?.status == "rate-limited") {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.onSurface
            },
        )
    }
    meter?.resetsAt?.let { reset ->
        Text(
            text = reset.replace('T', ' ').take(16) + " UTC",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
