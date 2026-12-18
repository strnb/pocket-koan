package app.pocketkoan.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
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
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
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
import app.pocketkoan.api.UsageReport
import app.pocketkoan.files.FileGrouping
import app.pocketkoan.files.FileSortField
import app.pocketkoan.files.ProjectFiles
import app.pocketkoan.ui.chat.ProviderSection
import app.pocketkoan.ui.components.ScreenHeader
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The five settings pages. Order is the tab order. */
enum class SettingsTab(@StringRes val label: Int) {
    MAIN(R.string.settings_tab_main),
    CHAT(R.string.settings_tab_chat),
    MEDIA(R.string.settings_tab_media),
    FILES(R.string.settings_tab_files),
    ABOUT(R.string.settings_tab_about),
}

/**
 * Everything that can be configured, in one place: key, model, effort, export folder,
 * usage and storage. Each block states what it does instead of only showing a value.
 *
 * Tabs keep related work together: a chat setting is not buried under image options, and
 * the hundreds-of-rows screen stays one flick. The selected tab survives rotation.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onOpenModels: () -> Unit,
    onKeyRemoved: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var tab by rememberSaveable { mutableStateOf(SettingsTab.MAIN) }
    var model by remember { mutableStateOf(container.settings.model) }
    var preset by remember { mutableStateOf(container.settings.preset) }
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
    var appLock by remember { mutableStateOf(container.settings.appLock) }
    var hideInRecents by remember { mutableStateOf(container.settings.hideInRecents) }
    var draftAutoSave by remember { mutableStateOf(container.settings.draftAutoSave) }
    var draftCount by remember { mutableStateOf(0) }
    var confirmClearDrafts by remember { mutableStateOf(false) }
    var imageMaxSide by remember { mutableStateOf(container.settings.imageMaxSide) }
    var imageQuality by remember { mutableStateOf(container.settings.imageQuality) }
    var openEditorAfterCamera by remember {
        mutableStateOf(container.settings.openEditorAfterCamera)
    }
    var keepCameraOriginal by remember { mutableStateOf(container.settings.keepCameraOriginal) }
    var extraAnimations by remember { mutableStateOf(container.settings.extraAnimations) }
    var fileSortField by remember {
        mutableStateOf(FileSortField.from(container.settings.fileSortField))
    }
    var fileSortAscending by remember { mutableStateOf(container.settings.fileSortAscending) }
    var fileGrouping by remember {
        mutableStateOf(FileGrouping.from(container.settings.fileGrouping))
    }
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

    // Read counts and persisted file choices when the tab that shows them opens: another
    // screen may have changed them while this one sat in the back stack.
    // From the activity's CompositionLocal: flipping "extra animations" in MEDIA updates
    // this flag live and the next swipe already uses it.
    val tabAnimationAllowed = app.pocketkoan.ui.LocalAnimationsEnabled.current

    LaunchedEffect(tab) {
        // A tab is a new page: it starts at the top (its state is created fresh there).
        when (tab) {
            SettingsTab.CHAT -> draftCount = container.drafts.count()
            SettingsTab.FILES -> {
                fileSortField = FileSortField.from(container.settings.fileSortField)
                fileSortAscending = container.settings.fileSortAscending
                fileGrouping = FileGrouping.from(container.settings.fileGrouping)
            }
            else -> Unit
        }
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

        PrimaryScrollableTabRow(
            selectedTabIndex = tab.ordinal,
            edgePadding = 8.dp,
        ) {
            SettingsTab.entries.forEach { entry ->
                Tab(
                    selected = entry == tab,
                    onClick = { tab = entry },
                    text = { Text(stringResource(entry.label)) },
                )
            }
        }

        // A tab is a page, so the change is animated in the direction the tab sits: moving
        // right slides the new content in from the right. The scroll position is reset by the
        // LaunchedEffect above, and a fade hides the moment the old column scrolls away.
        AnimatedContent(
            targetState = tab,
            transitionSpec = {
                // The phone may be set to remove animations; then the content just swaps.
                // Both flags are read once, not on every transition: a Settings lookup and a
                // prefs read inside this spec ran on the main thread for every swipe.
                if (!tabAnimationAllowed) {
                    fadeIn(animationSpec = tween(0)).togetherWith(fadeOut(animationSpec = tween(0)))
                } else {
                    val forward = targetState.ordinal > initialState.ordinal
                    val width = if (forward) 1 else -1
                    (
                        slideInHorizontally(animationSpec = tween(220)) { full -> full * width / 3 } +
                            fadeIn(animationSpec = tween(160))
                        ).togetherWith(
                        slideOutHorizontally(animationSpec = tween(220)) { full -> -full * width / 3 } +
                            fadeOut(animationSpec = tween(120)),
                        )
                }
            },
            label = "settingsTab",
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) { current ->
        // One scroll state per tab: the outgoing and incoming columns exist together for
        // the length of the animation, and two scrollables cannot share one state.
        val tabScroll = rememberScrollState()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(tabScroll)
                .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 4.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            when (current) {
                SettingsTab.MAIN -> {
                    SettingsSection(title = stringResource(R.string.tool_access_title)) {
                        var access by remember { mutableStateOf(container.settings.toolAccess) }
                        // The access level governs the agent's tools in Work only; Chat has
                        // none, so say so before the radio list instead of letting the user
                        // wonder why "Full access" changes nothing there.
                        Text(
                            text = stringResource(R.string.tool_access_work_only_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(
                                start = 4.dp,
                                end = 4.dp,
                                top = 2.dp,
                                bottom = 6.dp,
                            ),
                        )
                        // A radio list, not chips. Three chips wrapped onto a second line in
                        // Russian, the grey ones read as disabled, and one shared hint below could
                        // not say which level it described. Each level now shows its own cost.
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

                    SettingsSection(title = stringResource(R.string.settings_provider)) {
                        ProviderSection(
                            container = container,
                            preset = preset,
                            onProviderSelected = { next ->
                                preset = next
                                model = container.settings.model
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
                            // FlowRow, not one Row: at 200 % font scale the two labels
                            // together are wider than the card and the second was clipped
                            // off. The old manual 16 dp Spacer doubled the built-in gap.
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalArrangement = Arrangement.spacedBy(0.dp),
                            ) {
                                TextButton(
                                    onClick = onKeyRemoved,
                                    contentPadding = PaddingValues(horizontal = 4.dp),
                                ) {
                                    Text(stringResource(R.string.settings_key_replace))
                                }
                                TextButton(
                                    onClick = {
                                        container.removeKey()
                                        container.forgetModels()
                                        onKeyRemoved()
                                    },
                                    contentPadding = PaddingValues(horizontal = 4.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.settings_remove_key),
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                        }
                        if (!hasKey) {
                            TextButton(
                                onClick = onKeyRemoved,
                                contentPadding = PaddingValues(horizontal = 0.dp),
                            ) {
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
                                    // FlowRow: the three badges together overflowed the
                                    // card at 200 % and the last ones clipped behind the
                                    // chevron.
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        modelInfo.contextLabel?.let {
                                            Badge(stringResource(R.string.settings_model_context, it))
                                        }
                                        if (modelInfo.supportsTools) Badge(stringResource(R.string.settings_model_tools))
                                        if (modelInfo.supportsImages) Badge(stringResource(R.string.settings_model_images))
                                    }
                                }
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    // Usage exists only on the OpenCode subscription gateway; direct APIs bill
                    // on the provider's own dashboard, so the section would be a lie there.
                    if (preset.isSubscription) {
                        SettingsSection(title = stringResource(R.string.settings_usage)) {
                            UsagePanel(
                                usage = usage,
                                loading = loadingUsage,
                                onRefresh = { loadUsage() },
                            )
                        }
                    }

                    SettingsSection(title = stringResource(R.string.settings_appearance)) {
                        // One block = label, chips, 10 dp below. Every block is spaced the same
                        // way, so the card reads as a list instead of a pile of manual paddings.
                        Column(Modifier.padding(vertical = 6.dp)) {
                            Text(
                                text = stringResource(R.string.settings_theme),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            Spacer(Modifier.height(8.dp))
                            InlineChips(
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
                        }

                        Divider()
                        Column(Modifier.padding(vertical = 6.dp)) {
                            Text(
                                text = stringResource(R.string.settings_language),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            Spacer(Modifier.height(8.dp))
                            InlineChips(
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
                        }
                    }

                    SettingsSection(title = stringResource(R.string.settings_privacy)) {
                        SettingsRow(
                            title = stringResource(R.string.settings_app_lock),
                            subtitle = stringResource(R.string.settings_app_lock_hint),
                            onClick = {
                                container.settings.appLock = !container.settings.appLock
                                appLock = container.settings.appLock
                            },
                            trailing = {
                                androidx.compose.material3.Switch(
                                    checked = appLock,
                                    onCheckedChange = { on ->
                                        container.settings.appLock = on
                                        appLock = on
                                    },
                                )
                            },
                        )
                        SettingsRow(
                            title = stringResource(R.string.settings_hide_recents),
                            subtitle = stringResource(R.string.settings_hide_recents_hint),
                            onClick = {
                                container.settings.hideInRecents = !container.settings.hideInRecents
                                hideInRecents = container.settings.hideInRecents
                            },
                            trailing = {
                                androidx.compose.material3.Switch(
                                    checked = hideInRecents,
                                    onCheckedChange = { on ->
                                        container.settings.hideInRecents = on
                                        hideInRecents = on
                                    },
                                )
                            },
                        )
                    }
                }

                SettingsTab.CHAT -> {
                    SettingsSection(title = stringResource(R.string.settings_background)) {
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

                    val efforts = modelInfo?.reasoningEfforts.orEmpty()
                    if (efforts.isNotEmpty()) {
                        SettingsSection(title = stringResource(R.string.settings_effort)) {
                            Spacer(Modifier.height(6.dp))
                            EffortChips(
                                levels = efforts,
                                selected = effort,
                                onSelect = { level ->
                                    container.settings.setReasoningEffort(model, level)
                                    effort = level
                                },
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = stringResource(R.string.settings_effort_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(6.dp))
                        }
                    }

                    SettingsSection(title = stringResource(R.string.settings_drafts)) {
                        SettingsRow(
                            title = stringResource(R.string.settings_draft_autosave),
                            subtitle = stringResource(R.string.settings_draft_autosave_hint),
                            onClick = {
                                container.settings.draftAutoSave = !container.settings.draftAutoSave
                                draftAutoSave = container.settings.draftAutoSave
                            },
                            trailing = {
                                androidx.compose.material3.Switch(
                                    checked = draftAutoSave,
                                    onCheckedChange = { on ->
                                        container.settings.draftAutoSave = on
                                        draftAutoSave = on
                                    },
                                )
                            },
                        )
                        Text(
                            text = pluralStringResource(
                                R.plurals.draft_saved_count,
                                draftCount,
                                draftCount,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        TextButton(
                            onClick = { confirmClearDrafts = true },
                            contentPadding = PaddingValues(horizontal = 0.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.settings_draft_clear),
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }

                SettingsTab.MEDIA -> {
                    SettingsSection(title = stringResource(R.string.settings_images)) {
                        Column(Modifier.padding(vertical = 6.dp)) {
                            Text(
                                text = stringResource(R.string.settings_image_max_side),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            Spacer(Modifier.height(8.dp))
                            InlineChips(
                                options = listOf(1024, 1536, 2048).map { it to it.toString() },
                                selected = imageMaxSide,
                                onSelect = { side ->
                                    container.settings.imageMaxSide = side
                                    imageMaxSide = container.settings.imageMaxSide
                                },
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = stringResource(R.string.settings_image_max_side_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Divider()
                        Column(Modifier.padding(vertical = 6.dp)) {
                            Text(
                                text = stringResource(R.string.settings_image_quality),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            Spacer(Modifier.height(8.dp))
                            InlineChips(
                                options = listOf(75, 85, 95).map { it to it.toString() },
                                selected = imageQuality,
                                onSelect = { quality ->
                                    container.settings.imageQuality = quality
                                    imageQuality = container.settings.imageQuality
                                },
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = stringResource(R.string.settings_image_quality_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    SettingsSection(title = stringResource(R.string.settings_camera)) {
                        SettingsRow(
                            title = stringResource(R.string.settings_open_editor),
                            subtitle = stringResource(R.string.settings_open_editor_hint),
                            onClick = {
                                container.settings.openEditorAfterCamera =
                                    !container.settings.openEditorAfterCamera
                                openEditorAfterCamera = container.settings.openEditorAfterCamera
                            },
                            trailing = {
                                androidx.compose.material3.Switch(
                                    checked = openEditorAfterCamera,
                                    onCheckedChange = { on ->
                                        container.settings.openEditorAfterCamera = on
                                        openEditorAfterCamera = on
                                    },
                                )
                            },
                        )
                        SettingsRow(
                            title = stringResource(R.string.settings_keep_original),
                            subtitle = stringResource(R.string.settings_keep_original_hint),
                            onClick = {
                                container.settings.keepCameraOriginal =
                                    !container.settings.keepCameraOriginal
                                keepCameraOriginal = container.settings.keepCameraOriginal
                            },
                            trailing = {
                                androidx.compose.material3.Switch(
                                    checked = keepCameraOriginal,
                                    onCheckedChange = { on ->
                                        container.settings.keepCameraOriginal = on
                                        keepCameraOriginal = on
                                    },
                                )
                            },
                        )
                    }

                    SettingsSection(title = stringResource(R.string.settings_animations)) {
                        SettingsRow(
                            title = stringResource(R.string.settings_extra_animations),
                            subtitle = stringResource(R.string.settings_extra_animations_hint),
                            onClick = {
                                container.settings.extraAnimations = !container.settings.extraAnimations
                                extraAnimations = container.settings.extraAnimations
                            },
                            trailing = {
                                androidx.compose.material3.Switch(
                                    checked = extraAnimations,
                                    onCheckedChange = { on ->
                                        container.settings.extraAnimations = on
                                        extraAnimations = on
                                    },
                                )
                            },
                        )
                    }
                }

                SettingsTab.FILES -> {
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
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            TextButton(
                                onClick = { folderPicker.launch(null) },
                                contentPadding = PaddingValues(horizontal = 0.dp),
                            ) {
                                Text(stringResource(R.string.settings_export_change))
                            }
                            if (exportTree.isNotBlank()) {
                                TextButton(
                                    onClick = {
                                        container.settings.exportTreeUri = ""
                                        exportTree = ""
                                    },
                                    contentPadding = PaddingValues(horizontal = 0.dp),
                                ) {
                                    Text(stringResource(R.string.settings_export_reset))
                                }
                            }
                        }
                    }

                    SettingsSection(title = stringResource(R.string.settings_storage)) {
                        InfoRow(
                            modifier = Modifier.padding(top = 8.dp),
                            title = stringResource(
                                R.string.settings_storage_size,
                                // ICU formatting: Latin "B" in English, "Б" in Russian, without a
                                // hand-written table of unit names.
                                usedBytes?.let {
                                    android.text.format.Formatter.formatFileSize(context, it)
                                } ?: "-",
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
                            modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
                        )
                    }

                    SettingsSection(title = stringResource(R.string.settings_files_sort)) {
                        Text(
                            text = stringResource(R.string.settings_files_sort_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                        Spacer(Modifier.height(8.dp))
                        InfoRow(
                            title = stringResource(sortFieldLabel(fileSortField)),
                            detail = stringResource(
                                if (fileSortAscending) {
                                    R.string.files_sort_ascending
                                } else {
                                    R.string.files_sort_descending
                                },
                            ) + " · " + stringResource(groupingLabel(fileGrouping)),
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                }

                SettingsTab.ABOUT -> {
                    SettingsSection(title = stringResource(R.string.settings_about_title)) {
                        Text(
                            text = stringResource(
                                R.string.settings_version,
                                BuildConfig.VERSION_NAME,
                            ),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.settings_about),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(6.dp))
                        LinkRow(
                            stringResource(R.string.settings_github),
                            "https://github.com/strnb/pocket-koan",
                        )
                        LinkRow(
                            stringResource(R.string.settings_security),
                            "https://github.com/strnb/pocket-koan/blob/main/SECURITY.md",
                        )
                        Text(
                            text = stringResource(R.string.settings_license),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
        }
        }
    }

    if (confirmClearDrafts) {
        AlertDialog(
            onDismissRequest = { confirmClearDrafts = false },
            title = { Text(stringResource(R.string.draft_clear_title)) },
            text = { Text(stringResource(R.string.draft_clear_text)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmClearDrafts = false
                        scope.launch {
                            container.drafts.clearAll()
                            draftCount = 0
                        }
                    },
                ) {
                    Text(
                        text = stringResource(R.string.common_delete),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearDrafts = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }
}

private fun sortFieldLabel(field: FileSortField): Int = when (field) {
    FileSortField.NAME -> R.string.files_sort_name
    FileSortField.DATE -> R.string.files_sort_date
    FileSortField.SIZE -> R.string.files_sort_size
    FileSortField.TYPE -> R.string.files_sort_type
}

private fun groupingLabel(grouping: FileGrouping): Int = when (grouping) {
    FileGrouping.SECTIONS -> R.string.files_group_sections
    FileGrouping.TYPE -> R.string.files_group_type
    FileGrouping.NONE -> R.string.files_group_none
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
        val titleColor by animateColorAsState(
            targetValue = if (selected) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            animationSpec = if (app.pocketkoan.ui.LocalAnimationsEnabled.current) {
                tween(160)
            } else {
                snap()
            },
            label = "toolAccessTitle",
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 4.dp, top = 10.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = titleColor,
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
            Column(Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) { content() }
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
private fun InfoRow(
    title: String,
    detail: String,
    dotColor: Color? = null,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier, verticalAlignment = Alignment.Top) {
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

/**
 * A row of single-choice chips. Wraps to a second line instead of clipping.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> InlineChips(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        options.forEach { (value, label) ->
            val active = value == selected
            val background by animateColorAsState(
                targetValue = if (active) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                },
                animationSpec = if (app.pocketkoan.ui.LocalAnimationsEnabled.current) {
                    tween(160)
                } else {
                    snap()
                },
                label = "choiceChip",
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
                    .clickable { onSelect(value) }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
    }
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
        animationSpec = if (app.pocketkoan.ui.LocalAnimationsEnabled.current) {
            tween(160)
        } else {
            snap()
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
