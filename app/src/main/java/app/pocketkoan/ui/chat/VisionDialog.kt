package app.pocketkoan.ui.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import app.pocketkoan.R

/** Why the send was held back by the model's vision support. */
enum class VisionChoice {
    /** The catalog says this model has no image input. */
    Unsupported,

    /** The model is not in the catalog, so its vision support is unknown. */
    Unknown,
}

/**
 * Asked before sending photos to a model that cannot see them.
 *
 * Silently dropping the images, which the old `take(4)` did, is the one outcome that is not
 * allowed: the user chose those files. For an unknown model the wording is softer, because
 * the catalog may simply not know.
 *
 * A plain [Dialog], not an `AlertDialog`: four actions plus a paragraph overflowed the
 * alert's fixed action area and the last button was cut off. Here the text scrolls and the
 * buttons always fit.
 */
@Composable
fun VisionDialog(
    choice: VisionChoice,
    onSwitchModel: () -> Unit,
    onRecognize: () -> Unit,
    onTryAnyway: (() -> Unit)?,
    onCancel: () -> Unit,
) {
    Dialog(onDismissRequest = onCancel) {
        // A fixed 620 dp cap plus a fixed button block left the last action clipped in
        // landscape (~360 dp tall). Bound to the current window and scroll the whole
        // content so every action stays reachable at any height or font scale.
        val windowHeight = with(LocalDensity.current) {
            LocalWindowInfo.current.containerSize.height.toDp()
        }
        val maxHeight = windowHeight * 0.9f
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            tonalElevation = 6.dp,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier
                .widthIn(min = 280.dp, max = 400.dp)
                .heightIn(max = maxHeight),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 12.dp),
            ) {
                Text(
                    text = stringResource(
                        if (choice == VisionChoice.Unsupported) {
                            R.string.vision_unsupported_title
                        } else {
                            R.string.vision_unknown_title
                        },
                    ),
                    style = MaterialTheme.typography.headlineSmall,
                )
                Column(
                    modifier = Modifier.padding(vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        stringResource(
                            if (choice == VisionChoice.Unsupported) {
                                R.string.vision_unsupported_text
                            } else {
                                R.string.vision_unknown_text
                            },
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        stringResource(R.string.vision_ocr_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                // One per line, full width: four short actions across the bottom is how the
                // last one got clipped.
                ActionRow(stringResource(R.string.vision_choose_model), onSwitchModel)
                ActionRow(stringResource(R.string.vision_recognize), onRecognize)
                if (onTryAnyway != null) {
                    ActionRow(stringResource(R.string.vision_try_anyway), onTryAnyway)
                }
                ActionRow(stringResource(R.string.common_cancel), onCancel)
            }
        }
    }
}

@Composable
private fun ActionRow(label: String, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(label)
    }
}
