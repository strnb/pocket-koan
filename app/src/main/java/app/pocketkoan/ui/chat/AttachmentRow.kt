package app.pocketkoan.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pocketkoan.R
import app.pocketkoan.files.StoredAttachment
import java.io.File

private val GRID_SIZE = 96.dp
private val SINGLE_SIZE = 180.dp
private const val COLUMNS = 3
private const val MAX_TILES = 6

/**
 * The attachments of a sent message: photos as a small grid, documents as name chips.
 *
 * [onOpen] receives the index inside the image-only list, which is the list the viewer gets.
 */
@Composable
fun AttachmentRow(
    attachments: List<StoredAttachment>,
    projectRoot: File,
    onOpen: (index: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (attachments.isEmpty()) return
    val images = attachments.filter { it.isImage }
    val documents = attachments.filterNot { it.isImage }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        PhotoGrid(images, projectRoot, onOpen)
        documents.forEach { document ->
            DocumentChip(document)
        }
    }
}

@Composable
private fun PhotoGrid(
    images: List<StoredAttachment>,
    projectRoot: File,
    onOpen: (Int) -> Unit,
) {
    if (images.isEmpty()) return
    if (images.size == 1) {
        ImageThumb(
            file = File(projectRoot, images[0].path),
            size = SINGLE_SIZE,
            onClick = { onOpen(0) },
        )
        return
    }

    // Ten photos would make four rows under a bubble; six plus a counter keeps it compact.
    val visible = images.take(MAX_TILES)
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        visible.chunked(COLUMNS).forEachIndexed { rowIndex, row ->
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                row.forEachIndexed { columnIndex, image ->
                    val index = rowIndex * COLUMNS + columnIndex
                    val hidden = images.size - visible.size
                    val isLast = index == visible.lastIndex
                    Box(
                        modifier = if (isLast && hidden > 0) {
                            Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onOpen(index) }
                        } else {
                            Modifier
                        },
                        contentAlignment = Alignment.Center,
                    ) {
                        ImageThumb(
                            file = File(projectRoot, image.path),
                            size = GRID_SIZE,
                            onClick = if (isLast && hidden > 0) null else ({ onOpen(index) }),
                        )
                        if (isLast && hidden > 0) {
                            Box(
                                modifier = Modifier
                                    .size(GRID_SIZE)
                                    .background(Color.Black.copy(alpha = 0.45f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "+$hidden",
                                    color = Color.White,
                                    style = MaterialTheme.typography.titleMedium,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DocumentChip(attachment: StoredAttachment) {
    Row(
        modifier = Modifier
            .widthIn(max = 220.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_file_generic),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = attachment.name,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
