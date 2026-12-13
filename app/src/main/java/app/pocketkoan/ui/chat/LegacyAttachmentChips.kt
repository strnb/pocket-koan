package app.pocketkoan.ui.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pocketkoan.R

/**
 * Attachment chips for messages written before structured attachments existed.
 *
 * Their notes are plain text in `content`; the parser pulls them out so the bubble does not
 * show "Attached file: uploads/…" as prose, and this puts them back as readable chips
 * instead of hiding them.
 */
@Composable
internal fun LegacyAttachmentChips(notes: List<String>) {
    if (notes.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        notes.forEach { note ->
            val isImage = note.startsWith("Attached image:", ignoreCase = true)
            val label = note.substringAfter(':', "").trim().substringAfterLast('/')
            if (label.isBlank()) return@forEach
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .widthIn(max = 220.dp)
                    .padding(top = 2.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        painter = painterResource(
                            if (isImage) {
                                R.drawable.ic_file_image
                            } else {
                                R.drawable.ic_file_generic
                            },
                        ),
                        contentDescription = stringResource(
                            if (isImage) R.string.attachment_image_generic else R.string.files_title,
                        ),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
