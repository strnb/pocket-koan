package app.pocketkoan.ui.files

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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

/**
 * In-app preview of a produced file: images and PDF pages are rendered, documents and
 * text are shown as text. Anything else falls back to a short explanation and the Open
 * action, so the user still sees the file exists and can act on it.
 */
@Composable
fun FilePreviewDialog(
    file: File,
    displayPath: String,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onSave: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.9f)
                .padding(12.dp),
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FileIcon(file.name, size = 24)
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = displayPath,
                            style = MaterialTheme.typography.titleSmall,
                            fontFamily = FontFamily.Monospace,
                        )
                        Text(
                            text = if (file.exists()) {
                                ProjectFiles.formatSize(file.length())
                            } else {
                                stringResource(R.string.preview_missing)
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                ) {
                    PreviewBody(file)
                }

                Spacer(Modifier.height(6.dp))
                FileActionsRow(
                    size = null,
                    onOpen = {
                        onDismiss()
                        onOpen()
                    },
                    onShare = onShare,
                    onSave = onSave,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.preview_close))
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewBody(file: File) {
    when (FileKinds.of(file.name)) {
        FileKind.IMAGE -> ImagePreview(file)
        FileKind.PDF -> PdfPreviewBody(file)
        FileKind.MARKDOWN -> MarkdownPreview(file)
        FileKind.DOCUMENT -> TextPreviewBody(file)
        FileKind.CODE, FileKind.OTHER -> TextPreviewBody(file)
        FileKind.ARCHIVE -> Unsupported()
    }
}

/**
 * Renders a `.md` file the way the chat renders an answer: headings, lists, tables,
 * formulas. The same reader the model works with, so what it wrote is what you see.
 */
@Composable
private fun MarkdownPreview(file: File) {
    var text by remember(file) { mutableStateOf<String?>(null) }
    LaunchedEffect(file) {
        text = withContext(Dispatchers.IO) {
            runCatching { file.readText(Charsets.UTF_8) }.getOrNull()
        }
    }
    val body = text
    if (body == null) {
        Loading()
        return
    }
    val markwon = app.pocketkoan.ui.rememberMarkwon()
    androidx.compose.foundation.layout.Box(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
    ) {
        app.pocketkoan.ui.MarkdownText(
            markdown = body,
            markwon = markwon,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun ImagePreview(file: File) {
    val bitmap by produceState<Bitmap?>(initialValue = null, file) {
        value = withContext(Dispatchers.IO) {
            runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
        }
    }
    val image = bitmap
    if (image == null) {
        Loading()
        return
    }
    Image(
        bitmap = image.asImageBitmap(),
        contentDescription = file.name,
        modifier = Modifier
            .fillMaxWidth()
            .padding(8.dp),
    )
}

@Composable
private fun PdfPreviewBody(file: File) {
    var pageCount by remember(file) { mutableStateOf<Int?>(null) }
    androidx.compose.runtime.LaunchedEffect(file) {
        pageCount = PdfPreview.pageCount(file)
    }
    val count = pageCount
    if (count == null) {
        Loading()
        return
    }
    if (count == 0) {
        Text(
            text = stringResource(R.string.preview_failed),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(12.dp),
        )
        return
    }
    // Each page bitmap is ~5 MB; rendering 50 at once would be killed by the system.
    val shown = count.coerceAtMost(PREVIEW_PAGE_LIMIT)
    LazyColumn(
        modifier = Modifier.padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items((0 until shown).toList(), key = { it }) { index ->
            val page by produceState<Bitmap?>(initialValue = null, file, index) {
                value = PdfPreview.renderPage(file, index)
            }
            val bitmap = page
            if (bitmap == null) {
                Loading()
            } else {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = stringResource(R.string.preview_page, index + 1),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        if (count > shown) {
            item(key = "more") {
                Text(
                    text = stringResource(R.string.preview_more_pages, shown, count),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(8.dp),
                )
            }
        }
    }
}

private const val PREVIEW_PAGE_LIMIT = 20

@Composable
private fun TextPreviewBody(file: File) {
    // A distinct loading value: `null` means "the read failed", so starting at null made
    // every preview flash "Could not read this file" before the text arrived.
    val text by produceState<Any>(initialValue = LOADING, file) {
        value = withContext(Dispatchers.IO) {
            if (FileKinds.extension(file.name) == "docx") {
                FileContent.docxText(file)
            } else {
                FileContent.text(file)
            } ?: FAILED
        }
    }
    val body = text
    when {
        body === LOADING -> Loading()
        body === FAILED -> Text(
            text = stringResource(R.string.preview_failed),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(12.dp),
        )
        (body as? String).isNullOrBlank() -> Text(
            text = stringResource(R.string.preview_empty),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(12.dp),
        )
        else -> Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
        ) {
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
            )
        }
    }
}

private val LOADING = Any()
private val FAILED = Any()

@Composable
private fun Unsupported() {
    Text(
        text = stringResource(R.string.preview_unsupported),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(12.dp),
    )
}

@Composable
private fun Loading() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CircularProgressIndicator(strokeWidth = 2.dp)
    }
}
