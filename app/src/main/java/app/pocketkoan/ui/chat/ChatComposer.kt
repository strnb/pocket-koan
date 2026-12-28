package app.pocketkoan.ui.chat

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import app.pocketkoan.AppContainer
import app.pocketkoan.R
import app.pocketkoan.files.Attachment
import app.pocketkoan.files.ProjectFiles
import app.pocketkoan.tools.PathGuard
import app.pocketkoan.tools.SlashCommand
import app.pocketkoan.tools.SlashCommandRules
import app.pocketkoan.ui.LocalAnimationsEnabled
import app.pocketkoan.ui.components.AttachmentMenu

/** Attachment chips with a remove button, above the input field. */
@Composable
internal fun AttachmentsRow(
    attachments: List<Attachment>,
    projectId: String?,
    container: AppContainer,
    onRemove: (Attachment) -> Unit,
    /** Moves a photo earlier or later; the order is what the model receives. */
    onMove: ((Int, Int) -> Unit)? = null,
) {
    var root by remember(projectId) { mutableStateOf<java.io.File?>(null) }
    LaunchedEffect(projectId) {
        root = projectId?.let { container.projectDirById(it) }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        attachments.forEachIndexed { index, attachment ->
            val removeLabel = stringResource(R.string.attachment_remove, attachment.name)
            val base = root
            // An image chip shows the picture itself, so the user sees what will be sent.
            val preview = if (attachment.isImage && base != null) {
                runCatching { PathGuard.resolve(base, attachment.relativePath) }.getOrNull()
            } else {
                null
            }
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
            ) {
                Row(
                    modifier = Modifier.padding(start = 6.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (preview != null) {
                        ImageThumb(
                            file = preview,
                            size = 34.dp,
                            modifier = Modifier.padding(end = 6.dp),
                        )
                    }
                    Column(
                        modifier = Modifier.widthIn(min = 48.dp, max = 160.dp),
                    ) {
                        Text(
                            text = attachment.name,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = ProjectFiles.formatSize(attachment.size),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (onMove != null && attachments.size > 1) {
                        // Buttons, not a drag: a drag across a horizontal scroll is fiddly,
                        // and buttons work for TalkBack.
                        val backLabel = stringResource(R.string.attachment_move_back)
                        val forwardLabel = stringResource(R.string.attachment_move_forward)
                        if (index > 0) {
                            Icon(
                                imageVector = Icons.Filled.KeyboardArrowLeft,
                                contentDescription = backLabel,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .clickable { onMove(index, index - 1) }
                                    .padding(6.dp),
                            )
                        }
                        if (index < attachments.lastIndex) {
                            Icon(
                                imageVector = Icons.Filled.KeyboardArrowRight,
                                contentDescription = forwardLabel,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .clickable { onMove(index, index + 1) }
                                    .padding(6.dp),
                            )
                        }
                    }
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = removeLabel,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        // A 48 dp target around an 18 dp glyph: the icon is small, the tap
                        // area is not.
                        modifier = Modifier
                            .padding(start = 2.dp)
                            .size(34.dp)
                            .clip(CircleShape)
                            .clickable { onRemove(attachment) }
                            .padding(8.dp),
                    )
                }
            }
        }
    }
}

/** The input row: a growing field with an attach icon and a round send button inside it. */
@Composable
internal fun Composer(
    value: String,
    onValueChange: (String) -> Unit,
    running: Boolean,
    canSend: Boolean,
    canAttach: Boolean,
    onPickPhoto: () -> Unit,
    onCamera: () -> Unit,
    onAttach: () -> Unit,
    onDictate: (String) -> Unit,
    onSkills: () -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    /** False until the stored draft is loaded, so early typing cannot overwrite it. */
    enabled: Boolean = true,
    /** Project slash commands offered while the input starts with "/". */
    commands: List<SlashCommand> = emptyList(),
) {
    var attachMenu by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val animations = LocalAnimationsEnabled.current
    val microphone = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (!granted) {
            Toast.makeText(
                context,
                context.getString(R.string.voice_permission),
                Toast.LENGTH_LONG,
            ).show()
        }
    }
    fun hasMicrophone(): Boolean = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.RECORD_AUDIO,
    ) == PackageManager.PERMISSION_GRANTED

    val voice = rememberVoiceInput(
        onResult = onDictate,
        onError = { error ->
            Toast.makeText(
                context,
                context.getString(
                    when (error) {
                        VoiceError.MissingPermission -> R.string.voice_permission
                        VoiceError.NotRecognised -> R.string.voice_unavailable
                    },
                ),
                Toast.LENGTH_LONG,
            ).show()
        },
    )
    val activeQuery = SlashCommandRules.activeQuery(value)
    val commandHints = remember(activeQuery, commands) {
        if (activeQuery == null) emptyList() else SlashCommandRules.suggestions(commands, activeQuery)
    }
    Column(modifier = Modifier.fillMaxWidth()) {
    if (commandHints.isNotEmpty() && enabled) {
        // Suggestion palette for "/name": tapping fills the template in, the user completes
        // the arguments; sending a typed "/name args" expands the same way without a tap.
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
        ) {
            Column(Modifier.padding(vertical = 4.dp)) {
                commandHints.forEach { cmd ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                val inserted = SlashCommandRules.insertSuggestion(cmd)
                                    .replace("{{args}}", "")
                                    .trimEnd()
                                onValueChange(inserted)
                            }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "/" + cmd.name,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        if (cmd.description.isNotBlank()) {
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = cmd.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
    OutlinedTextField(
        value = value,
        onValueChange = { if (enabled) onValueChange(it) },
        enabled = enabled,
        modifier = Modifier
            .fillMaxWidth()
            // The mode row above ends 2 dp from the field outline; the pills' 48 dp
            // touch areas still reach down to it, so the controls read as attached to
            // the composer instead of hovering above it.
            .padding(start = 12.dp, end = 12.dp, top = 2.dp, bottom = 6.dp)
            .navigationBarsPadding()
            .then(if (animations) Modifier.animateContentSize() else Modifier),
        placeholder = {
            Text(
                text = stringResource(R.string.chat_input_hint),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        maxLines = 6,
        shape = RoundedCornerShape(22.dp),
        leadingIcon = {
            if (canAttach) {
                Box {
                    IconButton(onClick = { attachMenu = true }, enabled = !running) {
                        Icon(
                            painter = painterResource(R.drawable.ic_attach),
                            contentDescription = stringResource(R.string.chat_attach),
                            tint = if (running) {
                                MaterialTheme.colorScheme.outline
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                    AttachmentMenu(
                        expanded = attachMenu,
                        onDismiss = { attachMenu = false },
                        onPhoto = onPickPhoto,
                        onCamera = onCamera,
                        onFile = onAttach,
                        onSkills = onSkills,
                    )
                }
            }
        },
        trailingIcon = {
            Row(
                modifier = Modifier.padding(end = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Only one extra icon fits beside the action button on a 360 dp phone.
                // While a run is active the send button stays available for the queue and
                // the stop button sits next to it, so the microphone steps aside; once the
                // composer is empty and idle again it comes back.
                //
                // An empty idle field shows only the microphone, not a dead Send circle
                // too: the 48 dp targets had squeezed the placeholder into an ellipsis on
                // 360 dp screens ("Спросите что угодн..."). Send appears as soon as there
                // is something to send; a bare Stop needs no disabled neighbour either.
                val showMic = voice.available.value && !running && value.isBlank()
                if (showMic) {
                    // A listening microphone pulses, so the user knows the phone is recording.
                    // With animations off the amber tint alone says so: no endless scale.
                    val pulse by animateFloatAsState(
                        targetValue = if (animations && voice.listening.value) 1.18f else 1f,
                        animationSpec = if (animations && voice.listening.value) {
                            infiniteRepeatable(
                                tween(620),
                                repeatMode = RepeatMode.Reverse,
                            )
                        } else {
                            if (animations) tween(160) else snap()
                        },
                        label = "micPulse",
                    )
                    // 48 dp touch area around the icon, a whole-row target like the
                    // action buttons; the glyph itself stays 24 dp.
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable {
                                when {
                                    voice.listening.value -> voice.stop()
                                    hasMicrophone() -> voice.start()
                                    else -> microphone.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_mic),
                            contentDescription = stringResource(R.string.voice_input),
                            tint = if (voice.listening.value) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.scale(pulse),
                        )
                    }
                }
                // While a run is active the send button stays available for the queue:
                // the stop button is separate, so typing during an answer still works.
                if (animations) {
                    AnimatedVisibility(visible = canSend, enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) {
                        SendButton(enabled = true, queued = running, onClick = onSend)
                    }
                    // Stop used to pop into the row on the same frame. A short scale/fade
                    // matches the send button and makes the swap feel like one control.
                    AnimatedVisibility(
                        visible = running,
                        enter = scaleIn(tween(160)) + fadeIn(tween(120)),
                        exit = scaleOut(tween(120)) + fadeOut(tween(100)),
                    ) {
                        StopButton(onClick = onStop)
                    }
                } else {
                    if (canSend) SendButton(enabled = true, queued = running, onClick = onSend)
                    if (running) StopButton(onClick = onStop)
                }
                if (!running && !canSend && !showMic) {
                    SendButton(enabled = false, queued = false, onClick = onSend)
                }

                // The mic is hidden while typing so the text area is not squeezed by a
                // second icon column on narrow screens; dictation still restores when the
                // field is cleared.
            }
        },
    )
    }
}

/**
 * Send: a round accent button with an up arrow. The previous dark rounded square with the
 * app's ring mark inside the outlined field read as a second attach icon, and its grey
 * disabled fill blended into the field border. Now the shape is a circle (the one primary
 * control in the row), the arrow says "send" without text, and the disabled state is a
 * quiet outlined circle.
 *
 * [queued] is the send-while-running state: the text will queue, so the button steps back
 * to a neutral circle and Stop keeps the accent.
 */
@Composable
private fun SendButton(enabled: Boolean, queued: Boolean, onClick: () -> Unit) {
    val sendLabel = stringResource(R.string.chat_send)
    val animations = LocalAnimationsEnabled.current
    val container by androidx.compose.animation.animateColorAsState(
        targetValue = when {
            queued -> MaterialTheme.colorScheme.surfaceVariant
            enabled -> MaterialTheme.colorScheme.primary
            else -> Color.Transparent
        },
        animationSpec = if (animations) tween(160) else snap(),
        label = "sendContainer",
    )
    val content by androidx.compose.animation.animateColorAsState(
        targetValue = when {
            queued -> MaterialTheme.colorScheme.onSurface
            enabled -> MaterialTheme.colorScheme.onPrimary
            else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
        },
        animationSpec = if (animations) tween(160) else snap(),
        label = "sendContent",
    )
    ComposerCircleButton(
        container = container,
        contentColor = content,
        border = if (!queued && !enabled) {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.9f))
        } else {
            null
        },
        enabled = enabled,
        onClickLabel = sendLabel,
        onClick = onClick,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_send),
            contentDescription = null,
            tint = content,
            modifier = Modifier.size(20.dp),
        )
    }
}

/** Stop: the same round accent button as Send with a rounded square, the active action. */
@Composable
private fun StopButton(onClick: () -> Unit) {
    val stopLabel = stringResource(R.string.chat_stop)
    ComposerCircleButton(
        container = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
        onClickLabel = stopLabel,
        onClick = onClick,
    ) {
        Box(
            modifier = Modifier
                .size(12.dp)
                .clip(RoundedCornerShape(2.5.dp))
                .background(MaterialTheme.colorScheme.onPrimary),
        )
    }
}

/**
 * One round action inside the field's trailing slot: a 48 dp touch target with the visible
 * 40 dp circle centred in it, plus a press dip that respects motion settings. The target
 * used to be the visible 40 dp square, too easy to miss with a thumb on a narrow phone.
 */
@Composable
private fun ComposerCircleButton(
    container: Color,
    contentColor: Color,
    onClickLabel: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    border: BorderStroke? = null,
    content: @Composable () -> Unit,
) {
    val animations = LocalAnimationsEnabled.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (animations && pressed && enabled) 0.9f else 1f,
        animationSpec = if (animations) spring(stiffness = Spring.StiffnessMediumLow) else snap(),
        label = "composerButtonScale",
    )
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClickLabel = onClickLabel,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = CircleShape,
            color = container,
            contentColor = contentColor,
            border = border,
            modifier = Modifier
                .size(40.dp)
                .scale(scale),
        ) {
            Box(contentAlignment = Alignment.Center) { content() }
        }
    }
}
