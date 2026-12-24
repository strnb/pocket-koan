package app.pocketkoan.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.pocketkoan.AppContainer
import app.pocketkoan.ui.Dates
import app.pocketkoan.ui.components.HeaderIcon
import app.pocketkoan.ui.components.ScreenHeader
import app.pocketkoan.R
import app.pocketkoan.data.db.ProjectEntity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Composable
fun ProjectsScreen(
    container: AppContainer,
    onOpenProject: (String) -> Unit,
    onOpenChat: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSearch: () -> Unit = {},
) {
    // null until Room emits the first list, so the empty state does not flash on launch.
    // Remembered: an unremembered flow is a new instance on every recomposition, and
    // collectAsState restarts the database observer each time.
    val projectFlow = remember { container.projects.observeAll() }
    val projects by projectFlow.collectAsState(initial = null)
    val scope = rememberCoroutineScope()
    var showNewDialog by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<ProjectEntity?>(null) }
    var renamingProject by remember { mutableStateOf<ProjectEntity?>(null) }
    var newName by remember { mutableStateOf("") }
    val context = androidx.compose.ui.platform.LocalContext.current
    var transferMessage by remember { mutableStateOf<String?>(null) }
    val transfer = app.pocketkoan.ui.files.rememberSessionTransfer(container) { outcome ->
        transferMessage = when (outcome) {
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
            is app.pocketkoan.ui.files.TransferOutcome.ProjectExported ->
                context.getString(R.string.export_project_done, outcome.fileName)
            is app.pocketkoan.ui.files.TransferOutcome.Failed ->
                context.getString(R.string.import_project_failed, outcome.reason.orEmpty())
            else -> null
        }
    }
    val untitled = stringResource(R.string.projects_untitled)
    val drawerState = androidx.compose.material3.rememberDrawerState(
        androidx.compose.material3.DrawerValue.Closed,
    )

    fun openProject(project: ProjectEntity) {
        scope.launch { container.projects.touch(project.id) }
        onOpenProject(project.id)
    }

    androidx.compose.material3.ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = true,
        drawerContent = {
            app.pocketkoan.ui.components.ProjectsDrawerSheet(
                projects = projects.orEmpty().map {
                    app.pocketkoan.ui.components.DrawerProject(
                        id = it.id,
                        name = it.name.ifBlank { untitled },
                        updatedAt = it.lastOpenedAt,
                        pinned = it.pinnedAt != 0L,
                    )
                },
                currentProjectId = null,
                onSelect = { id ->
                    scope.launch { drawerState.close() }
                    onOpenProject(id)
                },
                onNewProject = {
                    scope.launch { drawerState.close() }
                    showNewDialog = true
                },
                onOpenSettings = {
                    scope.launch { drawerState.close() }
                    onOpenSettings()
                },
            )
        },
    ) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding(),
    ) {
        ScreenHeader(
            title = stringResource(R.string.projects_title),
            onMenu = { scope.launch { drawerState.open() } },
            actions = {
                HeaderIcon(
                    resource = R.drawable.ic_search,
                    description = stringResource(R.string.search_title),
                    onClick = onOpenSearch,
                )
                HeaderIcon(
                    resource = R.drawable.ic_import,
                    description = stringResource(R.string.import_project),
                    onClick = { transfer.importProject() },
                )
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
        LaunchedEffect(transferMessage) {
            if (transferMessage != null) {
                delay(4_000)
                transferMessage = null
            }
        }

        val list = projects
        if (list == null) {
            // First emission pending: keep the area empty instead of claiming "no projects".
            Box(modifier = Modifier.fillMaxWidth().weight(1f))
        } else if (list.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.projects_empty),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(list, key = { it.id }) { project ->
                    Box(modifier = Modifier.animateItem()) {
                    ProjectCard(
                        project = project,
                        onOpen = { openProject(project) },
                        onRename = { renamingProject = project },
                        onDelete = { pendingDelete = project },
                        onTogglePin = {
                            scope.launch {
                                container.projects.setPinned(project.id, project.pinnedAt == 0L)
                            }
                        },
                    )
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            contentAlignment = Alignment.CenterEnd,
        ) {
            // A round button in the corner, not a full-width bar: the bar reads as a banner.
            androidx.compose.material3.FloatingActionButton(
                onClick = { showNewDialog = true },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = stringResource(R.string.projects_new),
                )
            }
        }
    }

    if (showNewDialog) {
        AlertDialog(
            onDismissRequest = { showNewDialog = false },
            containerColor = MaterialTheme.colorScheme.background,
            tonalElevation = 0.dp,
            shape = RoundedCornerShape(16.dp),
            title = { Text(stringResource(R.string.projects_new)) },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.projects_name)) },
                )
            },
            confirmButton = {
                TextButton(
                    enabled = newName.isNotBlank(),
                    onClick = {
                        val name = newName.trim()
                        showNewDialog = false
                        newName = ""
                        scope.launch {
                            val project = container.projects.create(name)
                            val session = container.sessions.create(project.id)
                            onOpenChat(session.id)
                        }
                    },
                ) {
                    Text(stringResource(R.string.projects_create))
                }
            },
            dismissButton = {
                TextButton(onClick = { showNewDialog = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }

    renamingProject?.let { project ->
        var name by remember(project.id) { mutableStateOf(project.name) }
        AlertDialog(
            onDismissRequest = { renamingProject = null },
            containerColor = MaterialTheme.colorScheme.background,
            tonalElevation = 0.dp,
            shape = RoundedCornerShape(16.dp),
            title = { Text(stringResource(R.string.projects_rename)) },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.projects_name)) },
                )
            },
            confirmButton = {
                TextButton(
                    enabled = name.isNotBlank(),
                    onClick = {
                        val target = project
                        renamingProject = null
                        scope.launch { container.projects.rename(target.id, name.trim()) }
                    },
                ) {
                    Text(stringResource(R.string.sessions_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { renamingProject = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }

    pendingDelete?.let { project ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            containerColor = MaterialTheme.colorScheme.background,
            tonalElevation = 0.dp,
            shape = RoundedCornerShape(16.dp),
            title = { Text(stringResource(R.string.projects_delete)) },
            text = { Text(stringResource(R.string.settings_delete_confirm)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDelete = null
                        scope.launch {
                            // Stop every run of the project first: otherwise a tool could
                            // recreate the folder just deleted and keep burning tokens.
                            runCatching { container.sessions.idsInProject(project.id) }.getOrDefault(emptyList()).forEach { container.runs.stop(it) }
                            container.deleteProjectFiles(project)
                            container.projects.delete(project.id)
                        }
                    },
                ) {
                    Text(stringResource(R.string.common_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }
    }
}

@Composable
private fun ProjectCard(
    project: ProjectEntity,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onTogglePin: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onOpen, onLongClick = onRename),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        // A hairline edge keeps the card readable even when a display crushes near-blacks.
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (project.pinnedAt != 0L) {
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
                        text = project.name.ifBlank {
                            stringResource(R.string.projects_untitled)
                        },
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = Dates.short(project.lastOpenedAt),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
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
                        text = {
                            Text(
                                stringResource(
                                    if (project.pinnedAt == 0L) {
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
                        text = { Text(stringResource(R.string.projects_rename)) },
                        onClick = {
                            menuOpen = false
                            onRename()
                        },
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = stringResource(R.string.projects_delete),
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
