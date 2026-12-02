package app.pocketkoan.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import app.pocketkoan.AppContainer
import app.pocketkoan.R
import app.pocketkoan.api.UsageMeter
import app.pocketkoan.api.UsageReport
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onOpenModels: () -> Unit,
    onKeyRemoved: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var selected by remember { mutableStateOf(container.settings.model) }
    var selectedName by remember { mutableStateOf("") }
    var exportTree by remember { mutableStateOf(container.settings.exportTreeUri) }
    var usage by remember { mutableStateOf<UsageReport?>(null) }
    var loadingUsage by remember { mutableStateOf(false) }
    val hasKey = container.secrets.hasKey()

    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
            container.settings.exportTreeUri = uri.toString()
            exportTree = uri.toString()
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
        selected = container.settings.model
        selectedName = container.cachedModels()
            ?.firstOrNull { it.id == selected }
            ?.name
            .orEmpty()
        loadUsage()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding(),
    ) {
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
                            container.forgetModels()
                            onKeyRemoved()
                        },
                    ) {
                        Text(stringResource(R.string.settings_remove_key))
                    }
                }
            }

            SettingsSection(title = stringResource(R.string.settings_model)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenModels)
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = selectedName.ifBlank {
                                selected.ifBlank { stringResource(R.string.settings_no_model) }
                            },
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        if (selected.isNotBlank()) {
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = selected,
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Icon(
                        imageVector = Icons.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            SettingsSection(title = stringResource(R.string.settings_export)) {
                Text(
                    text = container.exportLocationLabel(),
                    style = MaterialTheme.typography.bodyMedium,
                    fontFamily = FontFamily.Monospace,
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { folderPicker.launch(null) }) {
                        Text(stringResource(R.string.settings_export_change))
                    }
                    if (exportTree.isNotBlank()) {
                        TextButton(
                            onClick = {
                                container.settings.exportTreeUri = ""
                                exportTree = ""
                            },
                        ) {
                            Text(stringResource(R.string.settings_export_reset))
                        }
                    }
                }
                Text(
                    text = stringResource(R.string.settings_export_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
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
