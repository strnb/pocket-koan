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
import app.pocketkoan.data.SessionExportIo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the screen should say after an export or an import. */
sealed interface TransferOutcome {
    data class Exported(val fileName: String) : TransferOutcome
    data class Imported(val messages: Int) : TransferOutcome
    data class Failed(val reason: String?) : TransferOutcome
}

/** Handles returned by [rememberSessionTransfer]. */
class SessionTransfer(
    private val exportAction: (sessionId: String, title: String) -> Unit,
    private val importAction: (projectId: String) -> Unit,
) {
    fun export(sessionId: String, title: String) = exportAction(sessionId, title)

    fun import(projectId: String) = importAction(projectId)
}

/**
 * Wires the two file pickers. The codec does the work; this only drives SAF and Room.
 *
 * Export writes one JSON file the user chooses. Import always creates a NEW chat in the
 * current project: overwriting an existing conversation by importing a file would be
 * surprising and impossible to undo.
 */
@Composable
fun rememberSessionTransfer(
    container: AppContainer,
    onOutcome: (TransferOutcome) -> Unit,
): SessionTransfer {
    val scope = rememberCoroutineScope()
    val io = remember(container) { SessionExportIo(container.context) }

    // The picker returns asynchronously, so the target has to outlive the button press.
    var pendingExport by remember { mutableStateOf<Pair<String, String>?>(null) }
    var pendingImportProject by remember { mutableStateOf<String?>(null) }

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

    return remember(exportLauncher, importLauncher, io) {
        SessionTransfer(
            exportAction = { sessionId, title ->
                pendingExport = sessionId to title
                exportLauncher.launch(io.suggestedName(title))
            },
            importAction = { projectId ->
                pendingImportProject = projectId
                importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
            },
        )
    }
}
