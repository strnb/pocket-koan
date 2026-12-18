package app.pocketkoan.ui.screens

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import android.widget.Toast
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import app.pocketkoan.files.FileIcon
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import app.pocketkoan.AppContainer
import app.pocketkoan.ui.components.ScreenHeader
import app.pocketkoan.R
import app.pocketkoan.files.FileActions
import app.pocketkoan.files.FileGrouping
import app.pocketkoan.files.FileKind
import app.pocketkoan.files.FileSortField
import app.pocketkoan.files.ProjectFile
import app.pocketkoan.files.ProjectFiles
import app.pocketkoan.ui.files.FilePreviewDialog
import app.pocketkoan.ui.files.FileSection
import app.pocketkoan.ui.files.FileSections
import app.pocketkoan.ui.files.ProjectFileView
import app.pocketkoan.ui.files.FilesViewModel
import app.pocketkoan.ui.files.SaveOutcome
import app.pocketkoan.ui.files.rememberSaveToPhone
import app.pocketkoan.ui.viewModelFactoryFor
import androidx.documentfile.provider.DocumentFile
import androidx.core.net.toUri

/**
 * Files the agent produced in a project. Saving copies them out of the sandbox into
 * the folder chosen in Settings (Downloads/PocketKoan by default).
 */
@Composable
fun FilesScreen(
    container: AppContainer,
    projectId: String,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val vm: FilesViewModel = viewModel(
        key = "files-$projectId",
        factory = remember(projectId) {
            viewModelFactoryFor<FilesViewModel> { FilesViewModel(container, projectId) }
        },
    )
    val ui = vm.ui
    var outcome by remember { mutableStateOf<SaveOutcome?>(null) }
    var preview by remember { mutableStateOf<ProjectFile?>(null) }
    var showSort by remember { mutableStateOf(false) }
    val save = rememberSaveToPhone(container) { outcome = it }
    val noViewer = stringResource(R.string.files_no_viewer)

    LaunchedEffect(projectId) { vm.refresh() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding(),
    ) {
        ScreenHeader(
            title = stringResource(R.string.files_title),
            subtitle = container.exportLocationLabel(),
            onBack = onBack,
            actions = {
                IconButton(onClick = { showSort = true }) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.List,
                        contentDescription = stringResource(R.string.files_sort_title),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
        )

        outcome?.let { result ->
            val text = when (result) {
                is SaveOutcome.Saved -> if (result.fellBackToDownloads) {
                    stringResource(R.string.files_saved_fallback, result.location)
                } else {
                    stringResource(R.string.files_saved, result.name, result.location)
                }
                is SaveOutcome.Failed -> stringResource(R.string.files_save_failed, result.reason)
            }
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = if (result is SaveOutcome.Failed) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.primary
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
            )
        }

        when {
            ui.loading -> Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(strokeWidth = 2.dp)
            }
            ui.files.isEmpty() -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = stringResource(R.string.files_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            else -> {
                Column(modifier = Modifier.weight(1f)) {
                // Grouping is derived, not sorted: the ViewModel already applied the order.
                val sections = remember(ui.files, ui.grouping) {
                    FileSections.group(
                        ui.files.map {
                            ProjectFileView(
                                relativePath = it.relativePath,
                                name = it.file.name,
                                size = it.size,
                            )
                        },
                        ui.grouping,
                    )
                }
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(bottom = 24.dp),
                ) {
                    sections.forEach { section ->
                        when (section.kind) {
                            FileSection.Kind.WORKING -> item(key = "working-header") {
                                WorkingFilesHeader(count = section.items.size)
                            }
                            FileSection.Kind.TYPE -> item(key = "type-${section.fileKind}") {
                                section.fileKind?.let { TypeHeader(it) }
                            }
                            FileSection.Kind.DELIVERABLES, FileSection.Kind.ALL -> Unit
                        }
                        items(section.items, key = { it.relativePath }) { view ->
                            val file = ui.files.first { it.relativePath == view.relativePath }
                            FileRow(
                                file = file,
                                onSave = { save(file.file) },
                                onShare = { FileActions.share(context, file.file) },
                                onOpen = {
                                    if (!FileActions.open(context, file.file)) {
                                        Toast.makeText(context, noViewer, Toast.LENGTH_LONG).show()
                                    }
                                },
                                onPreview = { preview = file },
                            )
                            HorizontalDivider(
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f),
                                modifier = Modifier.padding(start = 16.dp),
                            )
                        }
                    }
                }
                }
            }
        }
    }

    if (showSort) {
        FileSortSheet(
            field = ui.sortField,
            ascending = ui.ascending,
            grouping = ui.grouping,
            onField = { vm.setSort(it, ui.ascending) },
            onAscending = { vm.setSort(ui.sortField, it) },
            onGrouping = { vm.setGrouping(it) },
            onDismiss = { showSort = false },
        )
    }

    preview?.let { file ->
        FilePreviewDialog(
            file = file.file,
            displayPath = file.relativePath,
            onDismiss = { preview = null },
            onOpen = {
                if (!FileActions.open(context, file.file)) {
                    Toast.makeText(context, noViewer, Toast.LENGTH_LONG).show()
                }
            },
            onShare = { FileActions.share(context, file.file) },
            onSave = { save(file.file) },
        )
    }
}

/** Sort field, direction and grouping; every change is saved and applied immediately. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun FileSortSheet(
    field: FileSortField,
    ascending: Boolean,
    grouping: FileGrouping,
    onField: (FileSortField) -> Unit,
    onAscending: (Boolean) -> Unit,
    onGrouping: (FileGrouping) -> Unit,
    onDismiss: () -> Unit,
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
                // At 200 % font scale four chip groups plus the title were taller than
                // the sheet, so "Done" sat below the screen with no way to scroll.
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
        ) {
            Text(
                text = stringResource(R.string.files_sort_title),
                style = MaterialTheme.typography.titleLarge,
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.files_sort_by),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(6.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                FileSortField.entries.forEach { option ->
                    FilterChip(
                        selected = option == field,
                        onClick = { onField(option) },
                        label = { Text(stringResource(option.label)) },
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.files_sort_direction),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(6.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                FilterChip(
                    selected = ascending,
                    onClick = { onAscending(true) },
                    label = { Text(stringResource(R.string.files_sort_ascending)) },
                )
                FilterChip(
                    selected = !ascending,
                    onClick = { onAscending(false) },
                    label = { Text(stringResource(R.string.files_sort_descending)) },
                )
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.files_group_title),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(6.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                FileGrouping.entries.forEach { option ->
                    FilterChip(
                        selected = option == grouping,
                        onClick = { onGrouping(option) },
                        label = { Text(stringResource(option.label)) },
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.files_sort_done))
            }
        }
    }
}

private val FileSortField.label: Int
    get() = when (this) {
        FileSortField.NAME -> R.string.files_sort_name
        FileSortField.DATE -> R.string.files_sort_date
        FileSortField.SIZE -> R.string.files_sort_size
        FileSortField.TYPE -> R.string.files_sort_type
    }

private val FileGrouping.label: Int
    get() = when (this) {
        FileGrouping.SECTIONS -> R.string.files_group_sections
        FileGrouping.TYPE -> R.string.files_group_type
        FileGrouping.NONE -> R.string.files_group_none
    }

/** Divider between the deliverables and the intermediate files the agent left behind. */
@Composable
private fun WorkingFilesHeader(count: Int) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 6.dp),
    ) {
        Text(
            text = stringResource(R.string.files_working_title),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = stringResource(R.string.files_working_hint, count),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** One type group when the user groups by kind instead of deliverables/working. */
@Composable
private fun TypeHeader(kind: FileKind) {
    Text(
        text = stringResource(
            when (kind) {
                FileKind.DOCUMENT -> R.string.files_group_document
                FileKind.PDF -> R.string.files_group_pdf
                FileKind.CODE -> R.string.files_group_code
                FileKind.IMAGE -> R.string.files_group_image
                FileKind.ARCHIVE -> R.string.files_group_archive
                FileKind.MARKDOWN -> R.string.files_group_markdown
                FileKind.OTHER -> R.string.files_group_other
            },
        ),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 6.dp),
    )
}

@Composable
private fun FileRow(
    file: ProjectFile,
    onSave: () -> Unit,
    onShare: () -> Unit,
    onOpen: () -> Unit,
    onPreview: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onPreview)
            .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Spacer(Modifier.height(2.dp))
        FileIcon(file.file.name, size = 22)
        Spacer(Modifier.width(10.dp))
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(top = 1.dp),
        ) {
            Text(
                text = file.relativePath,
                style = MaterialTheme.typography.bodyMedium,
                fontFamily = FontFamily.Monospace,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = ProjectFiles.formatSize(file.size),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FileActionsRow(
                size = null,
                onOpen = onOpen,
                onShare = onShare,
                onSave = onSave,
            )
        }
    }
}

/** The three file actions, shared by the Files screen and chat cards. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FileActionsRow(
    size: String?,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // FlowRow instead of Row: at 200 % font scale the three labels together are wider
    // than a card, and "Download" was clipped off the right edge on every file.
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalArrangement = Arrangement.spacedBy(0.dp),
    ) {
        FileAction(
            text = stringResource(R.string.files_open),
            onClick = onOpen,
        )
        FileAction(
            text = stringResource(R.string.files_share),
            onClick = onShare,
        )
        FileAction(
            text = stringResource(R.string.files_save),
            onClick = onSave,
        )
        if (size != null) {
            Text(
                text = size,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .align(Alignment.CenterVertically)
                    .padding(start = 8.dp, end = 12.dp),
            )
        }
    }
}

/** A text button with a 48 dp touch target so these are easy to hit with a thumb. */
@Composable
private fun FileAction(text: String, onClick: () -> Unit) {
    Text(
        text = text,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .heightIn(min = 48.dp)
            .wrapContentHeight(Alignment.CenterVertically)
            .padding(horizontal = 8.dp),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** Human label for the current export target, shared by Files and Settings. */
fun AppContainer.exportLocationLabel(): String {
    val tree = settings.exportTreeUri
    if (tree.isBlank()) return exports.defaultLocation()
    val name = DocumentFile.fromTreeUri(context, tree.toUri())?.name
    return name ?: exports.defaultLocation()
}
