package app.pocketkoan.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import app.pocketkoan.AppContainer
import app.pocketkoan.ui.Dates
import app.pocketkoan.ui.components.HeaderAction
import app.pocketkoan.ui.components.HeaderIcon
import app.pocketkoan.ui.components.ScreenHeader
import app.pocketkoan.ui.components.trackDragKey
import app.pocketkoan.ui.components.dragSelect
import app.pocketkoan.ui.components.rememberDragSelectionState
import app.pocketkoan.R
import app.pocketkoan.data.db.SessionEntity
import app.pocketkoan.ui.sessions.SessionsViewModel
import app.pocketkoan.ui.viewModelFactoryFor
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Chats inside one project: pick one, start a new one, rename or delete. */
@Composable
fun SessionsScreen(
    container: AppContainer,
    projectId: String,
    onBack: () -> Unit,
    onOpenChat: (String) -> Unit,
    onOpenFiles: () -> Unit,
    onOpenSettings: () -> Unit = {},
) {
    val vm: SessionsViewModel = viewModel(
        key = "sessions-$projectId",
        factory = remember(projectId) {
            viewModelFactoryFor<SessionsViewModel> { SessionsViewModel(container, projectId) }
        },
    )
    var renaming by remember { mutableStateOf<SessionEntity?>(null) }
    var deleting by remember { mutableStateOf<SessionEntity?>(null) }
    var transferMessage by remember { mutableStateOf<String?>(null) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val transfer = app.pocketkoan.ui.files.rememberSessionTransfer(container) { outcome ->
        transferMessage = when (outcome) {
            is app.pocketkoan.ui.files.TransferOutcome.Exported ->
                context.getString(R.string.chat_export_done, outcome.fileName)
            is app.pocketkoan.ui.files.TransferOutcome.Imported -> buildString {
                append(context.getString(R.string.chat_import_done, outcome.messages))
                if (outcome.missingAttachments > 0) {
                    append('\n').append(
                        context.getString(
                            R.string.import_missing_attachments,
                            outcome.missingAttachments,
                        ),
                    )
                }
            }
            is app.pocketkoan.ui.files.TransferOutcome.ProjectExported ->
                context.getString(R.string.export_project_done, outcome.fileName)
            is app.pocketkoan.ui.files.TransferOutcome.ProjectImported -> buildString {
                append(context.getString(R.string.import_project_done, outcome.name))
                if (outcome.missingAttachments > 0) {
                    append('\n').append(
                        context.getString(
                            R.string.import_missing_attachments,
                            outcome.missingAttachments,
                        ),
                    )
                }
            }
            is app.pocketkoan.ui.files.TransferOutcome.Failed ->
                context.getString(R.string.chat_import_failed, outcome.reason.orEmpty())
        }
    }
    var menuOpen by remember { mutableStateOf(false) }
    // Empty set = normal mode. A long press enters selection mode; tapping toggles.
    var selection by remember { mutableStateOf<Set<String>>(emptySet()) }
    val drag = rememberDragSelectionState()
    var bulkDeleting by remember { mutableStateOf(false) }
    val drawerState = androidx.compose.material3.rememberDrawerState(
        androidx.compose.material3.DrawerValue.Closed,
    )
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var previews by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    LaunchedEffect(vm.sessions.map { it.id to it.updatedAt }) {
        previews = container.sessions.previews(vm.sessions.map { it.id })
    }

    androidx.compose.material3.ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = true,
        drawerContent = {
            app.pocketkoan.ui.components.ChatDrawerSheet(
                projectName = vm.projectName,
                sessions = vm.sessions.map {
                    app.pocketkoan.ui.components.DrawerSession(
                        id = it.id,
                        title = it.title.ifBlank { stringResource(R.string.sessions_untitled) },
                        updatedAt = it.updatedAt,
                        preview = previews[it.id].orEmpty(),
                        pinned = it.pinnedAt != 0L,
                    )
                },
                currentSessionId = "",
                onSelect = { id ->
                    scope.launch { drawerState.close() }
                    onOpenChat(id)
                },
                onNewChat = {
                    scope.launch { drawerState.close() }
                    vm.newChat(onOpenChat)
                },
                onOpenFiles = {
                    scope.launch { drawerState.close() }
                    onOpenFiles()
                },
                onOpenSettings = {
                    scope.launch { drawerState.close() }
                    onOpenSettings()
                },
            )
        },
    ) {
    Scaffold(
        floatingActionButton = {
            if (selection.isEmpty()) {
                FloatingActionButton(
                    onClick = { vm.newChat(onOpenChat) },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = stringResource(R.string.sessions_new),
                    )
                }
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            ScreenHeader(
                title = if (selection.isEmpty()) {
                    vm.projectName.ifBlank { stringResource(R.string.projects_untitled) }
                } else {
                    stringResource(R.string.sessions_selected, selection.size)
                },
                subtitle = if (selection.isEmpty()) {
                    stringResource(R.string.sessions_subtitle)
                } else {
                    null
                },
                onBack = if (selection.isEmpty()) onBack else ({ selection = emptySet() }),
                onMenu = if (selection.isEmpty()) {
                    { scope.launch { drawerState.open() } }
                } else {
                    null
                },
                actions = {
                    if (selection.isNotEmpty()) {
                        IconButton(onClick = { bulkDeleting = true }) {
                            Icon(
                                imageVector = Icons.Filled.Delete,
                                contentDescription = stringResource(R.string.common_delete),
                                tint = MaterialTheme.colorScheme.error,
                            )
                        }
                    } else {
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(
                                imageVector = Icons.Filled.MoreVert,
                                contentDescription = stringResource(R.string.sessions_actions),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        DropdownMenu(
                            expanded = menuOpen,
                            onDismissRequest = { menuOpen = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.chat_import)) },
                                onClick = {
                                    menuOpen = false
                                    transfer.import(projectId)
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.files_title)) },
                                onClick = {
                                    menuOpen = false
                                    onOpenFiles()
                                },
                            )
                        }
                    }
                    }
                },
            )

            transferMessage?.let { message ->
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }

            if (vm.sessions.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = stringResource(R.string.sessions_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        // Long press, then drag: every chat the finger crosses is selected.
                        .dragSelect(drag) { id -> selection = selection + id },
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(vm.sessions, key = { it.id }) { session ->
                        val inSelection = selection.isNotEmpty()
                        Box(
                            modifier = Modifier
                                .animateItem()
                                .trackDragKey(drag, session.id),
                        ) {
                        SessionCard(
                            session = session,
                            selected = if (inSelection) session.id in selection else null,
                            onOpen = {
                                if (inSelection) {
                                    selection = selection.toggleId(session.id)
                                } else {
                                    onOpenChat(session.id)
                                }
                            },
                            onRename = { renaming = session },
                            onExport = { transfer.export(session.id, session.title.ifBlank { "chat" }) },
                            onDelete = { deleting = session },
                            onTogglePin = { vm.setPinned(session.id, session.pinnedAt == 0L) },
                        )
                        }
                    }
                }
            }
        }
    }

    renaming?.let { session ->
        var title by remember(session.id) { mutableStateOf(session.title) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            containerColor = MaterialTheme.colorScheme.background,
            tonalElevation = 0.dp,
            shape = RoundedCornerShape(16.dp),
            title = { Text(stringResource(R.string.sessions_rename)) },
            text = {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.projects_name)) },
                )
            },
            confirmButton = {
                TextButton(
                    enabled = title.isNotBlank(),
                    onClick = {
                        vm.rename(session.id, title.trim())
                        renaming = null
                    },
                ) {
                    Text(stringResource(R.string.sessions_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { renaming = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }

    deleting?.let { session ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            containerColor = MaterialTheme.colorScheme.background,
            tonalElevation = 0.dp,
            shape = RoundedCornerShape(16.dp),
            title = { Text(stringResource(R.string.sessions_delete)) },
            text = { Text(stringResource(R.string.sessions_delete_confirm)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.delete(session.id)
                        deleting = null
                    },
                ) {
                    Text(stringResource(R.string.common_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { deleting = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }

    if (bulkDeleting) {
        AlertDialog(
            onDismissRequest = { bulkDeleting = false },
            containerColor = MaterialTheme.colorScheme.background,
            tonalElevation = 0.dp,
            shape = RoundedCornerShape(16.dp),
            title = { Text(stringResource(R.string.sessions_delete)) },
            text = {
                Text(stringResource(R.string.sessions_delete_many_confirm, selection.size))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.deleteMany(selection)
                        selection = emptySet()
                        bulkDeleting = false
                    },
                ) {
                    Text(stringResource(R.string.common_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { bulkDeleting = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }
    }
}

private fun Set<String>.toggleId(id: String): Set<String> =
    if (id in this) this - id else this + id

@Composable
private fun SessionCard(
    session: SessionEntity,
    selected: Boolean?,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onExport: () -> Unit,
    onTogglePin: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val selecting = selected != null

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (selected == true) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surface
            },
        ),
        border = BorderStroke(
            1.dp,
            if (selected == true) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outline
            },
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selecting) {
                Checkbox(
                    checked = selected == true,
                    onCheckedChange = { onOpen() },
                )
            }
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (session.pinnedAt != 0L) {
                        Icon(
                            painter = painterResource(R.drawable.ic_pin),
                            contentDescription = stringResource(R.string.sessions_pin),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .padding(end = 4.dp)
                                .size(13.dp),
                        )
                    }
                    Text(
                        text = session.title.ifBlank { stringResource(R.string.sessions_untitled) },
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = Dates.short(session.updatedAt),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (!selecting) {
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(
                        imageVector = Icons.Filled.MoreVert,
                        contentDescription = stringResource(R.string.sessions_actions),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                stringResource(
                                    if (session.pinnedAt == 0L) {
                                        R.string.sessions_pin
                                    } else {
                                        R.string.sessions_unpin
                                    },
                                ),
                            )
                        },
                        onClick = {
                            menuOpen = false
                            onTogglePin()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.chat_export)) },
                        onClick = {
                            menuOpen = false
                            onExport()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.sessions_rename)) },
                        onClick = {
                            menuOpen = false
                            onRename()
                        },
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = stringResource(R.string.sessions_delete),
                                color = MaterialTheme.colorScheme.error,
                            )
                        },
                        onClick = {
                            menuOpen = false
                            onDelete()
                        },
                    )
                }
            }
            }
        }
    }
}
