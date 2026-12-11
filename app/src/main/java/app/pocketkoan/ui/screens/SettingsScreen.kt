package app.pocketkoan.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import app.pocketkoan.ui.ThemeMode
import androidx.core.content.ContextCompat
import android.os.Build
import android.content.pm.PackageManager
import android.Manifest
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pocketkoan.AppContainer
import app.pocketkoan.BuildConfig
import app.pocketkoan.R
import app.pocketkoan.agent.ToolAccess
import app.pocketkoan.api.ProviderConfig
import app.pocketkoan.api.ProviderPreset
import app.pocketkoan.api.UsageMeter
import app.pocketkoan.api.UsageReport
import app.pocketkoan.files.ProjectFiles
import app.pocketkoan.ui.components.HeaderIcon
import app.pocketkoan.ui.components.ScreenHeader
import app.pocketkoan.ui.components.providerHint
import app.pocketkoan.ui.components.providerLabel
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Everything that can be configured, in one place: key, model, effort, export folder,
 * usage and storage. Each block states what it does instead of only showing a value.
 */
@Composable
fun SettingsScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onOpenModels: () -> Unit,
    onKeyRemoved: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var model by remember { mutableStateOf(container.settings.model) }
    var preset by remember { mutableStateOf(container.settings.preset) }
    var showProviderSheet by remember { mutableStateOf(false) }
    var customBase by remember { mutableStateOf(container.settings.customBaseUrl) }
    var baseError by remember { mutableStateOf(false) }
    var exportTree by remember { mutableStateOf(container.settings.exportTreeUri) }
    var usage by remember { mutableStateOf<UsageReport?>(null) }
    var loadingUsage by remember { mutableStateOf(false) }
    var webTools by remember { mutableStateOf(container.settings.networkToolsEnabled) }
    var themeMode by remember { mutableStateOf(ThemeMode.from(container.settings.themeMode)) }
    var languageTag by remember { mutableStateOf(container.settings.languageTag) }
    var keepInBackground by remember {
        mutableStateOf(container.settings.keepRunningInBackground)
    }
    var memoryOn by remember { mutableStateOf(container.settings.memoryAcrossChats) }
    val notificationsAllowed = remember {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            true
        } else {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        }
    }
    // Asked here, when the user turns background runs on, not over the chat mid-send.
    val notifyPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }
    var usedBytes by remember { mutableStateOf<Long?>(null) }
    var projectCount by remember { mutableStateOf(0) }
    var chatCount by remember { mutableStateOf(0) }
    val hasKey = remember(preset) { container.hasCredentials() }

    val modelInfo = remember(model) {
        container.cachedModels()?.firstOrNull { it.id == model }
    }
    var effort by remember { mutableStateOf(container.settings.reasoningEffort(model)) }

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
        val key = container.currentKey() ?: return
        scope.launch {
            loadingUsage = true
            usage = runCatching { container.client.usage(key) }.getOrNull()
            loadingUsage = false
        }
    }

    LaunchedEffect(model) {
        model = container.settings.model
        effort = container.settings.reasoningEffort(model)
    }

    LaunchedEffect(Unit) {
        loadUsage()
        withContext(Dispatchers.IO) {
            val projects = File(context.filesDir, "projects")
            val projectDirs = projects.listFiles()?.filter { it.isDirectory }.orEmpty()
            usedBytes = projectDirs.sumOf { dir -> dir.walkTopDown().filter { it.isFile }.sumOf { it.length() } }
            projectCount = projectDirs.size
            chatCount = projectDirs.sumOf { ProjectFiles.list(it).size }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding(),
    ) {
        ScreenHeader(
            title = stringResource(R.string.settings_title),
            subtitle = stringResource(R.string.settings_version, BuildConfig.VERSION_NAME),
            onBack = onBack,
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            SettingsSection(title = stringResource(R.string.tool_access_title)) {
                var access by remember { mutableStateOf(container.settings.toolAccess) }
                // A radio list, not chips. Three chips wrapped onto a second line in
                // Russian, the grey ones read as disabled, and one shared hint below could
                // not say which level it described. Each level now shows its own cost.
                Column(Modifier.padding(vertical = 4.dp)) {
                    ToolAccess.entries.forEach { level ->
                        ToolAccessOption(
                            title = stringResource(
                                when (level) {
                                    ToolAccess.READ_ONLY -> R.string.tool_access_read
                                    ToolAccess.PROJECT -> R.string.tool_access_project
                                    ToolAccess.FULL -> R.string.tool_access_full
                                },
                            ),
                            hint = stringResource(
                                when (level) {
                                    ToolAccess.READ_ONLY -> R.string.tool_access_read_hint
                                    ToolAccess.PROJECT -> R.string.tool_access_project_hint
                                    ToolAccess.FULL -> R.string.tool_access_full_hint
                                },
                            ),
                            selected = level == access,
                            // Only the level that can lose data is marked as risky.
                            risky = level == ToolAccess.FULL,
                            onSelect = {
                                access = level
                                container.settings.toolAccess = level
                            },
                        )
                        if (level != ToolAccess.entries.last()) {
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 44.dp),
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                            )
                        }
                    }
                }
            }

            SettingsSection(title = stringResource(R.string.settings_provider)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { showProviderSheet = true }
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
                            app.pocketkoan.api.ProviderGroup.OPENCODE ->
                                R.string.provider_note_subscription
                            app.pocketkoan.api.ProviderGroup.DIRECT -> R.string.provider_note_api
                            app.pocketkoan.api.ProviderGroup.CUSTOM -> R.string.provider_note_custom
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
                        ) {
                            Text(stringResource(R.string.provider_save))
                        }
                    }
                }
            }
            if (showProviderSheet) {
                app.pocketkoan.ui.components.ProviderPickerSheet(
                    current = preset,
                    onDismiss = { showProviderSheet = false },
                    onSelect = { next ->
                        if (next != preset) {
                            container.settings.selectProvider(next)
                            preset = next
                            model = container.settings.model
                            customBase = container.settings.customBaseUrl
                            baseError = false
                            container.forgetModels()
                        }
                    },
                )
            }

            SettingsSection(title = stringResource(R.string.settings_key)) {
                InfoRow(
                    title = if (hasKey) {
                        stringResource(R.string.settings_key_present)
                    } else {
                        stringResource(R.string.settings_key_missing)
                    },
                    detail = stringResource(R.string.settings_key_hint),
                    dotColor = if (hasKey) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.error
                    },
                )
                if (hasKey) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = onKeyRemoved) {
                            Text(stringResource(R.string.settings_key_replace))
                        }
                        TextButton(
                            onClick = {
                                container.removeKey()
                                container.forgetModels()
                                onKeyRemoved()
                            },
                        ) {
                            Text(
                                text = stringResource(R.string.settings_remove_key),
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
                if (!hasKey) {
                    TextButton(onClick = onKeyRemoved) {
                        Text(stringResource(R.string.settings_key_add))
                    }
                }
            }

            SettingsSection(title = stringResource(R.string.settings_model)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onOpenModels)
                        .padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        val displayName = modelInfo?.name ?: model.ifBlank {
                            stringResource(R.string.settings_no_model)
                        }
                        Text(
                            text = displayName,
                            style = MaterialTheme.typography.titleMedium,
                        )
                        // Only show the id when it adds something: with no catalog the name
                        // falls back to the id, and the row read "mock-1 / mock-1".
                        if (model.isNotBlank() && displayName != model) {
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = model,
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (modelInfo != null) {
                            Spacer(Modifier.height(4.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                modelInfo.contextLabel?.let { Badge(stringResource(R.string.settings_model_context, it)) }
                                if (modelInfo.supportsTools) Badge(stringResource(R.string.settings_model_tools))
                                if (modelInfo.supportsImages) Badge(stringResource(R.string.settings_model_images))
                            }
                        }
                    }
                    Icon(
                        imageVector = Icons.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                val efforts = modelInfo?.reasoningEfforts.orEmpty()
                if (efforts.isNotEmpty()) {
                    Divider()
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.settings_effort),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(6.dp))
                    EffortChips(
                        levels = efforts,
                        selected = effort,
                        onSelect = { level ->
                            container.settings.setReasoningEffort(model, level)
                            effort = level
                        },
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.settings_effort_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            SettingsSection(title = stringResource(R.string.settings_appearance)) {
                Text(
                    text = stringResource(R.string.settings_theme),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(top = 10.dp, bottom = 2.dp),
                )
                Spacer(Modifier.height(8.dp))
                ChoiceChips(
                    options = listOf(
                        ThemeMode.SYSTEM to stringResource(R.string.theme_system),
                        ThemeMode.DARK to stringResource(R.string.theme_dark),
                        ThemeMode.LIGHT to stringResource(R.string.theme_light),
                    ),
                    selected = themeMode,
                    onSelect = { mode ->
                        themeMode = mode
                        container.settings.themeMode = mode.storageValue
                    },
                )

                Divider()
                Text(
                    text = stringResource(R.string.settings_language),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
                )
                Spacer(Modifier.height(8.dp))
                ChoiceChips(
                    options = listOf(
                        "" to stringResource(R.string.language_system),
                        "en" to "English",
                        "ru" to "Русский",
                    ),
                    selected = languageTag,
                    onSelect = { tag ->
                        languageTag = tag
                        container.settings.languageTag = tag
                        // A locale change can only take effect after recreation.
                        (context as? android.app.Activity)?.recreate()
                    },
                )

                Divider()
                SettingsRow(
                    title = stringResource(R.string.settings_background_runs),
                    subtitle = stringResource(R.string.settings_background_runs_hint),
                    onClick = {
                        val enabled = !keepInBackground
                        keepInBackground = enabled
                        container.settings.keepRunningInBackground = enabled
                        if (enabled && !notificationsAllowed &&
                            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                        ) {
                            notifyPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    },
                    trailing = {
                        androidx.compose.material3.Switch(
                            checked = keepInBackground,
                            onCheckedChange = { enabled ->
                                keepInBackground = enabled
                                container.settings.keepRunningInBackground = enabled
                                if (enabled && !notificationsAllowed &&
                                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                                ) {
                                    notifyPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            },
                        )
                    },
                )
                if (!notificationsAllowed) {
                    Text(
                        text = stringResource(R.string.settings_notifications_blocked),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(bottom = 10.dp),
                    )
                }
            }

            SettingsSection(title = stringResource(R.string.settings_memory)) {
                SettingsRow(
                    // The section already says "Memory between chats"; repeating it as the
                    // row title read like a stutter.
                    title = stringResource(R.string.settings_memory_row),
                    subtitle = stringResource(R.string.settings_memory_hint),
                    onClick = {
                        container.settings.memoryAcrossChats =
                            !container.settings.memoryAcrossChats
                        memoryOn = container.settings.memoryAcrossChats
                    },
                    trailing = {
                        androidx.compose.material3.Switch(
                            checked = memoryOn,
                            onCheckedChange = { on ->
                                container.settings.memoryAcrossChats = on
                                memoryOn = on
                            },
                        )
                    },
                )
            }

            SettingsSection(title = stringResource(R.string.settings_web_tools)) {
                SettingsRow(
                    title = stringResource(
                        if (webTools) {
                            R.string.settings_web_tools_on
                        } else {
                            R.string.settings_web_tools_off
                        },
                    ),
                    subtitle = stringResource(R.string.settings_web_tools_hint),
                    onClick = {
                        container.settings.networkToolsEnabled =
                            !container.settings.networkToolsEnabled
                        webTools = container.settings.networkToolsEnabled
                    },
                    trailing = {
                        androidx.compose.material3.Switch(
                            checked = webTools,
                            onCheckedChange = { enabled ->
                                container.settings.networkToolsEnabled = enabled
                                webTools = enabled
                            },
                        )
                    },
                )
            }

            SettingsSection(title = stringResource(R.string.settings_export)) {
                Text(
                    text = container.exportLocationLabel(),
                    style = MaterialTheme.typography.bodyMedium,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.padding(top = 8.dp),
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.settings_export_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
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
            }

            // Usage exists only on the OpenCode subscription gateway; direct APIs bill
            // on the provider's own dashboard, so the section would be a lie there.
            if (preset.isSubscription) {
            SettingsSection(title = stringResource(R.string.settings_usage)) {
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.settings_usage_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { loadUsage() }, enabled = !loadingUsage) {
                        if (loadingUsage) {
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
                    UsageBar(stringResource(R.string.settings_usage_rolling), report.rolling)
                    UsageBar(stringResource(R.string.settings_usage_weekly), report.weekly)
                    UsageBar(stringResource(R.string.settings_usage_monthly), report.monthly)
                }
            }
            }

            SettingsSection(title = stringResource(R.string.settings_storage)) {
                Spacer(Modifier.height(8.dp))
                InfoRow(
                    title = stringResource(
                        R.string.settings_storage_size,
                        // ICU formatting: Latin "B" in English, "Б" in Russian, without a
                        // hand-written table of unit names.
                        usedBytes?.let { android.text.format.Formatter.formatFileSize(context, it) }
                            ?: "-",
                    ),
                    detail = pluralStringResource(
                        R.plurals.settings_projects,
                        projectCount,
                        projectCount,
                    ) + " · " + pluralStringResource(
                        R.plurals.settings_files,
                        chatCount,
                        chatCount,
                    ),
                )
                Text(
                    text = stringResource(R.string.settings_storage_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            SettingsSection(title = stringResource(R.string.settings_about_title)) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.settings_about),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                LinkRow(stringResource(R.string.settings_github), "https://github.com/strnb/pocket-koan")
                LinkRow(
                    stringResource(R.string.settings_security),
                    "https://github.com/strnb/pocket-koan/blob/main/SECURITY.md",
                )
                Text(
                    text = stringResource(R.string.settings_license),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(Modifier.height(8.dp))
        }
    }
}

/**
 * One permission level: a radio, a title, and what the level allows in plain words.
 *
 * The risky level carries a warning color on its hint text only; painting the whole row red
 * would make the normal choice look like an error.
 */
@Composable
private fun ToolAccessOption(
    title: String,
    hint: String,
    selected: Boolean,
    risky: Boolean,
    onSelect: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onSelect)
            .padding(horizontal = 4.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        RadioButton(selected = selected, onClick = onSelect)
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 4.dp, top = 10.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (selected) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = hint,
                style = MaterialTheme.typography.bodySmall,
                color = if (risky) {
                    MaterialTheme.colorScheme.error.copy(alpha = 0.9f)
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
    }
}

@Composable
private fun SettingsSection(title: String, content: @Composable () -> Unit) {
    Column {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
        )
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
        ) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 4.dp)) { content() }
        }
    }
}

/**
 * One setting: a title, an optional explanation, and a control on the right.
 *
 * Every toggle used to set its own padding, so rows sat at different heights and some were
 * glued to the card edge. One row, one height.
 */
@Composable
private fun SettingsRow(
    title: String,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) {
                    Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onClick)
                } else {
                    Modifier
                },
            )
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(12.dp))
            trailing()
        }
    }
}

@Composable
private fun InfoRow(title: String, detail: String, dotColor: Color? = null) {
    Row(verticalAlignment = Alignment.Top) {
        if (dotColor != null) {
            Box(
                modifier = Modifier
                    .padding(top = 6.dp, end = 10.dp)
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
        }
        Column {
            Text(text = title, style = MaterialTheme.typography.bodyMedium)
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Divider() {
    HorizontalDivider(
        modifier = Modifier.padding(vertical = 6.dp),
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.7f),
    )
}

@Composable
private fun Badge(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(5.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EffortChips(
    levels: List<String>,
    selected: String?,
    onSelect: (String?) -> Unit,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        EffortChip(
            label = stringResource(R.string.effort_default),
            active = selected == null,
            onClick = { onSelect(null) },
        )
        levels.forEach { level ->
            EffortChip(
                label = level,
                active = selected == level,
                onClick = { onSelect(level) },
            )
        }
    }
}

@Composable
private fun EffortChip(label: String, active: Boolean, onClick: () -> Unit) {
    val background by androidx.compose.animation.animateColorAsState(
        targetValue = if (active) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.surfaceVariant
        },
        label = "effortChip",
    )
    Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        color = if (active) {
            MaterialTheme.colorScheme.onPrimary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        maxLines = 1,
        softWrap = false,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(background)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    )
}

/** Percent as a bar: the number alone does not show how close a limit is. */
@Composable
private fun UsageBar(label: String, meter: UsageMeter?) {
    val percent = meter?.percent ?: 0
    val limited = meter?.status == "rate-limited" || percent >= 100
    val barColor = when {
        limited -> MaterialTheme.colorScheme.error
        percent >= 80 -> Color(0xFFE0A05A)
        else -> MaterialTheme.colorScheme.primary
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

@Composable
private fun LinkRow(label: String, url: String) {
    val context = LocalContext.current
    Text(
        text = label,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .clickable {
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                }
            }
            .padding(vertical = 6.dp),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}
