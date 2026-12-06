package app.pocketkoan.ui.files

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import app.pocketkoan.AppContainer
import app.pocketkoan.BuildConfig
import app.pocketkoan.data.ImportResult
import app.pocketkoan.data.ProjectArchive
import app.pocketkoan.data.SessionExportIo
import app.pocketkoan.data.TranscriptExport
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the screen should say after an export or an import. */
sealed interface TransferOutcome {
    data class Exported(val fileName: String) : TransferOutcome
    data class Imported(val messages: Int) : TransferOutcome
    data class ProjectExported(val fileName: String) : TransferOutcome
    data class ProjectImported(val name: String) : TransferOutcome
    data class Failed(val reason: String?) : TransferOutcome
}

/** Handles returned by [rememberSessionTransfer]. */
class SessionTransfer(
    private val exportAction: (sessionId: String, title: String) -> Unit,
    private val importAction: (projectId: String) -> Unit,
    private val exportMarkdownAction: (sessionId: String, title: String) -> Unit,
    private val exportPdfAction: (sessionId: String, title: String) -> Unit,
    private val exportProjectAction: (projectId: String, name: String) -> Unit,
    private val importProjectAction: () -> Unit,
) {
    fun export(sessionId: String, title: String) = exportAction(sessionId, title)

    fun import(projectId: String) = importAction(projectId)

    fun exportMarkdown(sessionId: String, title: String) =
        exportMarkdownAction(sessionId, title)

    fun exportPdf(sessionId: String, title: String) = exportPdfAction(sessionId, title)

    fun exportProject(projectId: String, name: String) =
        exportProjectAction(projectId, name)

    fun importProject() = importProjectAction()
}

/**
 * Wires the file pickers. Codecs do the work; this only drives SAF and Room.
 *
 * Every export is a copy: nothing is moved out of the app, and import always creates new
 * rows, so a stray tap cannot overwrite a conversation.
 */
@Composable
fun rememberSessionTransfer(
    container: AppContainer,
    onOutcome: (TransferOutcome) -> Unit,
): SessionTransfer {
    val scope = rememberCoroutineScope()
    val io = remember(container) { SessionExportIo(container.context) }
    val archive = remember { ProjectArchive() }

    // The picker returns asynchronously, so the target has to outlive the button press.
    var pendingExport by remember { mutableStateOf<Pair<String, String>?>(null) }
    var pendingImportProject by remember { mutableStateOf<String?>(null) }
    var pendingMarkdown by remember { mutableStateOf<Pair<String, String>?>(null) }
    var pendingPdf by remember { mutableStateOf<Pair<String, String>?>(null) }
    var pendingProject by remember { mutableStateOf<Pair<String, String>?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri: Uri? ->
        val target = pendingExport
        pendingExport = null
        if (uri == null || target == null) return@rememberLauncherForActivityResult
        scope.launch {
            val session = container.sessions.get(target.first)
            if (session == null) {
                onOutcome(TransferOutcome.Failed(null))
                return@launch
            }
            val messages = withContext(Dispatchers.IO) { container.sessions.history(target.first) }
            val result = io.write(
                uri = uri,
                title = session.title.ifBlank { "chat" },
                messages = io.toExportMessages(messages),
                appVersion = BuildConfig.VERSION_NAME,
            )
            onOutcome(
                when (result) {
                    is SessionExportIo.WriteResult.Ok -> TransferOutcome.Exported(result.fileName)
                    is SessionExportIo.WriteResult.Failed -> TransferOutcome.Failed(result.reason)
                },
            )
        }
    }

    val markdownLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/markdown"),
    ) { uri: Uri? ->
        val target = pendingMarkdown
        pendingMarkdown = null
        if (uri == null || target == null) return@rememberLauncherForActivityResult
        scope.launch {
            val session = container.sessions.get(target.first)
            if (session == null) {
                onOutcome(TransferOutcome.Failed(null))
                return@launch
            }
            val projectName = container.projects.get(session.projectId)?.name.orEmpty()
            val messages = withContext(Dispatchers.IO) { container.sessions.history(target.first) }
            val text = TranscriptExport.markdown(
                title = session.title.ifBlank { "chat" },
                projectName = projectName,
                messages = messages,
            )
            val name = TranscriptExport.fileName(session.title.ifBlank { "chat" }, "md")
            val written = withContext(Dispatchers.IO) {
                runCatching {
                    container.context.contentResolver.openOutputStream(uri)?.use {
                        it.write(text.toByteArray(Charsets.UTF_8))
                    } ?: error("cannot open")
                }.isSuccess
            }
            onOutcome(
                if (written) {
                    TransferOutcome.Exported(name)
                } else {
                    TransferOutcome.Failed(null)
                },
            )
        }
    }

    val pdfLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf"),
    ) { uri: Uri? ->
        val target = pendingPdf
        pendingPdf = null
        if (uri == null || target == null) return@rememberLauncherForActivityResult
        scope.launch {
            val session = container.sessions.get(target.first)
            if (session == null) {
                onOutcome(TransferOutcome.Failed(null))
                return@launch
            }
            val messages = withContext(Dispatchers.IO) { container.sessions.history(target.first) }
            val name = TranscriptExport.fileName(session.title.ifBlank { "chat" }, "pdf")
            val written = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = TranscriptExport.pdf(
                        session.title.ifBlank { "chat" },
                        messages,
                    )
                    container.context.contentResolver.openOutputStream(uri)?.use {
                        it.write(bytes)
                    } ?: error("cannot open")
                }.isSuccess
            }
            onOutcome(
                if (written) {
                    TransferOutcome.Exported(name)
                } else {
                    TransferOutcome.Failed(null)
                },
            )
        }
    }

    val projectLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip"),
    ) { uri: Uri? ->
        val target = pendingProject
        pendingProject = null
        if (uri == null || target == null) return@rememberLauncherForActivityResult
        scope.launch {
            val project = container.projects.get(target.first)
            if (project == null) {
                onOutcome(TransferOutcome.Failed(null))
                return@launch
            }
            val chats = withContext(Dispatchers.IO) {
                container.sessions.observeAll(project.id).first().map { session ->
                    session.title to container.sessions.history(session.id)
                }
            }
            val root = container.projectDir(project)
            val files = withContext(Dispatchers.IO) {
                root.walkTopDown()
                    .filter { it.isFile && !it.path.contains("/.koan/") && !it.path.contains("\\.koan\\") }
                    .map { it.relativeTo(root).invariantSeparatorsPath to it }
                    .toList()
            }
            val written = withContext(Dispatchers.IO) {
                runCatching {
                    container.context.contentResolver.openOutputStream(uri)?.use { out ->
                        archive.write(
                            projectName = project.name,
                            sessions = chats,
                            files = files,
                            out = out,
                        )
                    } ?: error("cannot open")
                }.isSuccess
            }
            val name = "${project.name.ifBlank { "project" }}.zip"
            onOutcome(
                if (written) {
                    TransferOutcome.ProjectExported(name)
                } else {
                    TransferOutcome.Failed(null)
                },
            )
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        val projectId = pendingImportProject
        pendingImportProject = null
        if (uri == null || projectId == null) return@rememberLauncherForActivityResult
        scope.launch {
            val outcome = when (val result = io.read(uri)) {
                is ImportResult.Ok -> {
                    val session = container.sessions.create(
                        projectId = projectId,
                        title = result.session.title.take(60).ifBlank { "Imported" },
                    )
                    result.session.messages.forEach { message ->
                        container.sessions.addImportedMessage(
                            sessionId = session.id,
                            role = message.role,
                            content = message.content,
                            createdAt = message.createdAt,
                            toolCallsJson = message.toolCallsJson,
                            toolCallId = message.toolCallId,
                            toolName = message.toolName,
                        )
                    }
                    TransferOutcome.Imported(result.session.messages.size)
                }
                is ImportResult.Invalid -> TransferOutcome.Failed(
                    ImportMessages.text(container.context, result),
                )
            }
            onOutcome(outcome)
        }
    }

    val importProjectLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val read = withContext(Dispatchers.IO) {
                runCatching {
                    container.context.contentResolver.openInputStream(uri)?.use { input ->
                        archive.read(input)
                    }
                }.getOrNull()
            }
            val outcome = when (val result = read) {
                is ProjectArchive.Result.Ok -> {
                    val project = container.projects.create(
                        result.archive.name.ifBlank { "Imported project" },
                    )
                    withContext(Dispatchers.IO) {
                        val root = container.projectDir(project)
                        result.archive.files.forEach { (path, bytes) ->
                            val target = File(root, path)
                            // The archive codec already refused traversal; the canonical
                            // check here is the second lock on the same door.
                            if (target.canonicalPath.startsWith(root.canonicalPath)) {
                                target.parentFile?.mkdirs()
                                runCatching { target.writeBytes(bytes) }
                            }
                        }
                    }
                    result.archive.sessions.forEach { chat ->
                        val session = container.sessions.create(
                            projectId = project.id,
                            title = chat.title.take(60).ifBlank { "Imported" },
                        )
                        chat.messages.forEach { message ->
                            container.sessions.addImportedMessage(
                                sessionId = session.id,
                                role = message.role,
                                content = message.content,
                                createdAt = message.createdAt,
                                toolCallsJson = message.toolCallsJson,
                                toolCallId = message.toolCallId,
                                toolName = message.toolName,
                            )
                        }
                    }
                    TransferOutcome.ProjectImported(project.name)
                }
                is ProjectArchive.Result.Failed -> TransferOutcome.Failed(result.reason.name)
                null -> TransferOutcome.Failed(null)
            }
            onOutcome(outcome)
        }
    }

    return remember(
        exportLauncher,
        markdownLauncher,
        pdfLauncher,
        projectLauncher,
        importLauncher,
        importProjectLauncher,
    ) {
        SessionTransfer(
            exportAction = { sessionId, title ->
                pendingExport = sessionId to title
                exportLauncher.launch(io.suggestedName(title))
            },
            importAction = { projectId ->
                pendingImportProject = projectId
                importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
            },
            exportMarkdownAction = { sessionId, title ->
                pendingMarkdown = sessionId to title
                markdownLauncher.launch(TranscriptExport.fileName(title, "md"))
            },
            exportPdfAction = { sessionId, title ->
                pendingPdf = sessionId to title
                pdfLauncher.launch(TranscriptExport.fileName(title, "pdf"))
            },
            exportProjectAction = { projectId, name ->
                pendingProject = projectId to name
                projectLauncher.launch("${name.ifBlank { "project" }}.zip")
            },
            importProjectAction = {
                importProjectLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
            },
        )
    }
}
