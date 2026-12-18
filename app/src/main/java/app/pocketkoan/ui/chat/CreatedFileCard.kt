package app.pocketkoan.ui.chat

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pocketkoan.R
import app.pocketkoan.files.FileContent
import app.pocketkoan.files.FileIcon
import app.pocketkoan.files.FileKind
import app.pocketkoan.files.FileKinds
import app.pocketkoan.files.PdfPreview
import app.pocketkoan.files.ProjectFiles
import app.pocketkoan.ui.screens.FileActionsRow
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Files a tool can produce; the chat shows them with Open / Share / Save. */
val FILE_TOOLS = setOf("create_docx", "create_pdf", "write_file")

/**
 * A file the agent wrote, shown in the conversation. Tapping the header expands a preview
 * of the real content — the first PDF page, the document text, or the image — so the user
 * does not have to leave the chat to check the result.
 */
@Composable
fun CreatedFileCard(
    file: File,
    displayPath: String,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember(file) { mutableStateOf(false) }
    val animations = app.pocketkoan.ui.LocalAnimationsEnabled.current
    val size = if (file.exists()) ProjectFiles.formatSize(file.length()) else null
    val label = fileName(displayPath)

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FileIcon(file.name, size = 26)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodyMedium,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = size?.let {
                            stringResource(R.string.chat_file_created_size, typeLabel(file.name), it)
                        } ?: typeLabel(file.name),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = stringResource(
                        if (expanded) R.string.file_hide else R.string.file_show,
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = if (animations) fadeIn() + expandVertically() else EnterTransition.None,
                exit = if (animations) fadeOut() + shrinkVertically() else ExitTransition.None,
            ) {
                Column {
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp),
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.background.copy(alpha = 0.6f),
                    ) {
                        InlinePreview(file)
                    }
                }
            }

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

@Composable
private fun InlinePreview(file: File) {
    when (FileKinds.of(file.name)) {
        FileKind.PDF -> PdfPage(file)
        FileKind.IMAGE -> Picture(file)
        FileKind.MARKDOWN, FileKind.DOCUMENT, FileKind.CODE, FileKind.OTHER -> TextBody(file)
        FileKind.ARCHIVE -> Message(R.string.preview_unsupported)
    }
}

@Composable
private fun PdfPage(file: File) {
    val page by produceState<Bitmap?>(initialValue = null, file) {
        value = PdfPreview.renderPage(file, 0)
    }
    val bitmap = page
    if (bitmap == null) {
        Loading()
    } else {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = stringResource(R.string.preview_page, 1),
            modifier = Modifier
                .fillMaxWidth()
                .padding(6.dp),
        )
    }
}

@Composable
private fun Picture(file: File) {
    val bitmap by produceState<Bitmap?>(initialValue = null, file) {
        // A full-resolution decode of a 12 MP photo is 48 MB and can kill the app; the
        // card shows a thumbnail, so decode at the size it is drawn.
        value = withContext(Dispatchers.IO) {
            runCatching { Thumbnails.load(file, sizePx = 720) }.getOrNull()
        }
    }
    val image = bitmap
    if (image == null) {
        Loading()
    } else {
        Image(
            bitmap = image.asImageBitmap(),
            contentDescription = file.name,
            modifier = Modifier
                .fillMaxWidth()
                .padding(6.dp),
        )
    }
}

@Composable
private fun TextBody(file: File) {
    // A distinct loading value: `null` means "the read failed", so starting at null made
    // every preview flash "Preview failed" before the text arrived.
    val text by produceState<Any>(initialValue = LOADING, file) {
        value = withContext(Dispatchers.IO) {
            if (FileKinds.extension(file.name) == "docx") {
                FileContent.docxText(file, limit = 4_000)
            } else {
                FileContent.text(file, limit = 4_000)
            } ?: FAILED
        }
    }
    val body = text
    when {
        body === LOADING -> Loading()
        body === FAILED -> Message(R.string.preview_failed)
        (body as? String).isNullOrBlank() -> Message(R.string.preview_empty)
        else -> Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(10.dp),
        ) {
            Text(
                text = body as String,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
            )
        }
    }
}

private val LOADING = Any()
private val FAILED = Any()

@Composable
private fun Loading() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.height(18.dp))
    }
}

@Composable
private fun Message(res: Int) {
    Text(
        text = stringResource(res),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(12.dp),
    )
}

/** "DOCX" — the extension, or "FILE" when there is none. */
private fun typeLabel(fileName: String): String =
    fileName.substringAfterLast('.', "").uppercase().ifBlank { "FILE" }

private fun fileName(path: String): String = path.substringAfterLast('/')
