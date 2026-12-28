package app.pocketkoan.ui.files

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import app.pocketkoan.AppContainer
import app.pocketkoan.BuildConfig
import app.pocketkoan.data.ImportResult
import app.pocketkoan.data.ProjectArchive
import app.pocketkoan.data.SessionExport
import app.pocketkoan.data.SessionExportIo
import app.pocketkoan.data.TexExport
import app.pocketkoan.data.TranscriptExport
import app.pocketkoan.files.DocxWriter
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val DOCX_MIME =
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document"

/** What the screen should say after an export or an import. */
sealed interface TransferOutcome {
    data class Exported(val fileName: String) : TransferOutcome
    data class Imported(
        val messages: Int,
        /** Attachment entries whose files were not in the chosen source. */
        val missingAttachments: Int = 0,
    ) : TransferOutcome
    data class ProjectExported(val fileName: String) : TransferOutcome
    data class ProjectImported(
        val name: String,
        val missingAttachments: Int = 0,
    ) : TransferOutcome
    data class Failed(val reason: String?) : TransferOutcome
}

/** Handles returned by [rememberSessionTransfer]. */
class SessionTransfer(
    private val exportAction: (sessionId: String, title: String) -> Unit,
    private val importAction: (projectId: String) -> Unit,
    private val exportMarkdownAction: (sessionId: String, title: String) -> Unit,
    private val exportPdfAction: (sessionId: String, title: String) -> Unit,
    private val exportTexAction: (sessionId: String, title: String) -> Unit,
    private val exportDocxAction: (sessionId: String, title: String) -> Unit,
    private val exportProjectAction: (projectId: String, name: String) -> Unit,
    private val importProjectAction: () -> Unit,
) {
    fun export(sessionId: String, title: String) = exportAction(sessionId, title)

    fun import(projectId: String) = importAction(projectId)

    fun exportMarkdown(sessionId: String, title: String) =
        exportMarkdownAction(sessionId, title)

    fun exportPdf(sessionId: String, title: String) = exportPdfAction(sessionId, title)

    fun exportTex(sessionId: String, title: String) = exportTexAction(sessionId, title)

    fun exportDocx(sessionId: String, title: String) = exportDocxAction(sessionId, title)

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
    val attachmentLabels = remember(container) {
        TranscriptExport.Labels(
            image = container.context.getString(app.pocketkoan.R.string.transcript_image),
            file = container.context.getString(app.pocketkoan.R.string.transcript_file),
        )
    }

    // The picker returns asynchronously, so the target has to outlive the button press.
    // Saveable: the system picker can recreate the activity, and a target held in plain
    // remember made a save or export return and do nothing.
    var pendingExport by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingImportProject by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingMarkdown by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingPdf by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingTex by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingDocx by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingProject by rememberSaveable { mutableStateOf<String?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri: Uri? ->
        val target = pendingExport
        pendingExport = null
        if (uri == null || target == null) return@rememberLauncherForActivityResult
        scope.launch {
            val session = container.sessions.get(target)
            if (session == null) {
                onOutcome(TransferOutcome.Failed(null))
                return@launch
            }
            val messages = withContext(Dispatchers.IO) { container.sessions.history(target) }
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
            val session = container.sessions.get(target)
            if (session == null) {
                onOutcome(TransferOutcome.Failed(null))
                return@launch
            }
            val projectName = container.projects.get(session.projectId)?.name.orEmpty()
            val messages = withContext(Dispatchers.IO) { container.sessions.history(target) }
            val text = TranscriptExport.markdown(
                title = session.title.ifBlank { "chat" },
                projectName = projectName,
                messages = messages,
                labels = attachmentLabels,
            )
            val name = TranscriptExport.fileName(session.title.ifBlank { "chat" }, "md")
            val written = withContext(Dispatchers.IO) {
                runCatching {
                    container.context.contentResolver.openOutputStream(uri, "wt")?.use {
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
            val session = container.sessions.get(target)
            if (session == null) {
                onOutcome(TransferOutcome.Failed(null))
                return@launch
            }
            val messages = withContext(Dispatchers.IO) { container.sessions.history(target) }
            val name = TranscriptExport.fileName(session.title.ifBlank { "chat" }, "pdf")
            val written = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = TranscriptExport.pdf(
                        session.title.ifBlank { "chat" },
                        messages,
                        attachmentLabels,
                    )
                    container.context.contentResolver.openOutputStream(uri, "wt")?.use {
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

    val texLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/x-tex"),
    ) { uri: Uri? ->
        val target = pendingTex
        pendingTex = null
        if (uri == null || target == null) return@rememberLauncherForActivityResult
        scope.launch {
            val session = container.sessions.get(target)
            if (session == null) {
                onOutcome(TransferOutcome.Failed(null))
                return@launch
            }
            val title = session.title.ifBlank { "chat" }
            val projectName = container.projects.get(session.projectId)?.name.orEmpty()
            val messages = withContext(Dispatchers.IO) { container.sessions.history(target) }
            val text = TexExport.render(
                title = title,
                markdown = TranscriptExport.markdown(
                    title = title,
                    projectName = projectName,
                    messages = messages,
                    labels = attachmentLabels,
                ),
            )
            val name = TranscriptExport.fileName(title, "tex")
            val written = withContext(Dispatchers.IO) {
                runCatching {
                    container.context.contentResolver.openOutputStream(uri, "wt")?.use {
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

    val docxLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(DOCX_MIME),
    ) { uri: Uri? ->
        val target = pendingDocx
        pendingDocx = null
        if (uri == null || target == null) return@rememberLauncherForActivityResult
        scope.launch {
            val session = container.sessions.get(target)
            if (session == null) {
                onOutcome(TransferOutcome.Failed(null))
                return@launch
            }
            val title = session.title.ifBlank { "chat" }
            val messages = withContext(Dispatchers.IO) { container.sessions.history(target) }
            val name = TranscriptExport.fileName(title, "docx")
            val written = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = DocxWriter { null }.build(
                        title,
                        TranscriptExport.blocks(title, messages, attachmentLabels),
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
            val project = container.projects.get(target)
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
                    container.context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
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
                    // A standalone JSON carries references only. Count what the project
                    // really has, but keep every entry and never invent a file.
                    val root = container.projects.get(projectId)?.let { container.projectDir(it) }
                    val missing = SessionExport.missingAttachments(result.session.messages) { path ->
                        root != null && File(root, path).isFile
                    }
                    val checked = result.copy(missingAttachments = missing)
                    var session: app.pocketkoan.data.db.SessionEntity? = null
                    val imported = runCatching {
                        val created = container.sessions.create(
                            projectId = projectId,
                            title = checked.session.title.take(60).ifBlank { "Imported" },
                        )
                        session = created
                        container.inTransaction {
                            checked.session.messages.forEach { message ->
                                container.sessions.addImportedMessage(
                                    sessionId = created.id,
                                    role = message.role,
                                    content = message.content,
                                    createdAt = message.createdAt,
                                    toolCallsJson = message.toolCallsJson,
                                    toolCallId = message.toolCallId,
                                    toolName = message.toolName,
                                    attachmentsJson = SessionExport.attachmentsJson(
                                        message.attachments,
                                    ),
                                    durationMs = message.durationMs,
                                    generationMs = message.generationMs,
                                )
                            }
                        }
                    }
                    if (imported.isFailure) {
                        session?.let { runCatching { container.sessions.delete(it.id) } }
                        TransferOutcome.Failed(imported.exceptionOrNull()?.message ?: "import failed")
                    } else {
                        TransferOutcome.Imported(
                            checked.session.messages.size,
                            checked.missingAttachments,
                        )
                    }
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
                    // An import that dies halfway used to leave a broken project behind.
                    // Create, write files and insert chats as one unit; on any failure the
                    // project row cascades away and the folder is removed.
                    var project: app.pocketkoan.data.db.ProjectEntity? = null
                    val imported = runCatching {
                        val created = container.projects.create(
                            result.archive.name.ifBlank { "Imported project" },
                        )
                        project = created
                        val root = container.projectDir(created)
                        val rootPrefix = root.canonicalPath + File.separator
                        withContext(Dispatchers.IO) {
                            result.archive.files.forEach { (path, bytes) ->
                                val target = File(root, path)
                                // The archive codec already refused traversal; the canonical
                                // check here is the second lock on the same door. The trailing
                                // separator stops a sibling folder like projects/foo2 passing.
                                if (target.canonicalPath.startsWith(rootPrefix)) {
                                    target.parentFile?.mkdirs()
                                    target.writeBytes(bytes)
                                } else {
                                    error("unsafe file path in archive")
                                }
                            }
                        }
                        container.inTransaction {
                            result.archive.sessions.forEach { chat ->
                                val session = container.sessions.create(
                                    projectId = created.id,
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
                                        attachmentsJson = SessionExport.attachmentsJson(
                                            message.attachments,
                                        ),
                                        durationMs = message.durationMs,
                                        generationMs = message.generationMs,
                                    )
                                }
                            }
                        }
                    }
                    if (imported.isFailure) {
                        project?.let { failed ->
                            runCatching { container.projects.delete(failed.id) }
                            runCatching { container.projectDir(failed).deleteRecursively() }
                        }
                        TransferOutcome.Failed(imported.exceptionOrNull()?.message ?: "import failed")
                    } else {
                        TransferOutcome.ProjectImported(
                            project?.name.orEmpty(),
                            result.archive.missingAttachments,
                        )
                    }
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
        texLauncher,
        docxLauncher,
        projectLauncher,
        importLauncher,
        importProjectLauncher,
    ) {
        SessionTransfer(
            exportAction = { sessionId, title ->
                pendingExport = sessionId
                exportLauncher.launch(io.suggestedName(title))
            },
            importAction = { projectId ->
                pendingImportProject = projectId
                importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
            },
            exportMarkdownAction = { sessionId, title ->
                pendingMarkdown = sessionId
                markdownLauncher.launch(TranscriptExport.fileName(title, "md"))
            },
            exportPdfAction = { sessionId, title ->
                pendingPdf = sessionId
                pdfLauncher.launch(TranscriptExport.fileName(title, "pdf"))
            },
            exportTexAction = { sessionId, title ->
                pendingTex = sessionId
                texLauncher.launch(TranscriptExport.fileName(title, "tex"))
            },
            exportDocxAction = { sessionId, title ->
                pendingDocx = sessionId
                docxLauncher.launch(TranscriptExport.fileName(title, "docx"))
            },
            exportProjectAction = { projectId, name ->
                pendingProject = projectId
                projectLauncher.launch("${name.ifBlank { "project" }}.zip")
            },
            importProjectAction = {
                importProjectLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
            },
        )
    }
}
