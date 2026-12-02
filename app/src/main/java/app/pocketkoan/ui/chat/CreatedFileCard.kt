package app.pocketkoan.ui.chat

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pocketkoan.R
import app.pocketkoan.files.FileIcon
import app.pocketkoan.files.FileKinds
import app.pocketkoan.files.ProjectFiles
import app.pocketkoan.ui.screens.FileActionsRow
import java.io.File

/** Files a tool can produce; the chat shows them with Open / Share / Save. */
val FILE_TOOLS = setOf("create_docx", "create_pdf", "write_file")

/** A finished file written by the agent, rendered right in the conversation. */
@Composable
fun CreatedFileCard(
    file: File,
    displayPath: String,
    onPreview: () -> Unit,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val size = if (file.exists()) ProjectFiles.formatSize(file.length()) else null
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        onClick = onPreview,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FileIcon(file.name, size = 28)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = displayPath,
                    style = MaterialTheme.typography.bodyMedium,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = size?.let {
                        stringResource(R.string.chat_file_created_size, formatLabel(file.name), it)
                    } ?: formatLabel(file.name),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(2.dp))
                FileActionsRow(
                    size = null,
                    onOpen = onOpen,
                    onShare = onShare,
                    onSave = onSave,
                )
            }
        }
    }
}

/** "DOCX" — the extension plus the fact that the file is ready. */
private fun formatLabel(fileName: String): String =
    fileName.substringAfterLast('.', "").uppercase().ifBlank { "FILE" }
