package app.pocketkoan.ui.photos

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.pocketkoan.R
import app.pocketkoan.files.BoxF
import app.pocketkoan.files.CropGeometry
import app.pocketkoan.files.EditState
import app.pocketkoan.files.ImageEditor
import app.pocketkoan.ui.components.ScreenHeader
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the caller should do with the photo after the editor closes. */
sealed interface PhotoEditorResult {
    /** A new, metadata-free copy in `cache/camera`. Import it, then delete it. */
    data class Edited(val file: File) : PhotoEditorResult

    /** Keep the original file untouched. */
    data object Original : PhotoEditorResult

    /** A fresh capture was discarded; there is nothing to import. */
    data object Deleted : PhotoEditorResult
}

/**
 * Full-screen photo editor: crop, rotate and flip with a live preview. [freshCapture]
 * makes Cancel ask whether the camera shot should be kept or deleted.
 */
@Composable
fun PhotoEditorScreen(
    source: File,
    freshCapture: Boolean,
    onResult: (PhotoEditorResult) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val applyLabel = stringResource(R.string.editor_apply)

    var preview by remember(source) { mutableStateOf<Bitmap?>(null) }
    var sourceSize by remember(source) { mutableStateOf<IntSize?>(null) }
    var loading by remember(source) { mutableStateOf(true) }
    var decodeFailed by remember(source) { mutableStateOf(false) }
    var state by remember(source) { mutableStateOf(EditState()) }
    var aspect by remember(source) { mutableStateOf<Float?>(null) }
    var applying by remember(source) { mutableStateOf(false) }
    var applyFailed by remember(source) { mutableStateOf(false) }
    var confirmCancel by remember(source) { mutableStateOf(false) }
    var finished by remember(source) { mutableStateOf(false) }

    fun finish(result: PhotoEditorResult) {
        if (finished) return
        finished = true
        onResult(result)
    }

    fun cancel() {
        if (applying) return
        if (freshCapture) {
            confirmCancel = true
        } else {
            finish(PhotoEditorResult.Original)
        }
    }

    LaunchedEffect(source) {
        loading = true
        decodeFailed = false
        val bitmap = ImageEditor.preview(source)
        val size = ImageEditor.sourceSize(source)
        if (bitmap == null || size == null) {
            bitmap?.recycle()
            decodeFailed = true
        } else {
            preview = bitmap
            sourceSize = size
            state = EditState(crop = CropGeometry.aspectRect(null, size.width, size.height))
        }
        loading = false
    }

    // The screen owns the decoded preview; free the native pixels when it leaves.
    val previewBitmap = preview
    DisposableEffect(previewBitmap) {
        onDispose { previewBitmap?.recycle() }
    }

    BackHandler { cancel() }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize()) {
            ScreenHeader(
                title = stringResource(R.string.editor_title),
                onBack = { cancel() },
            )

            when {
                loading -> Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }

                decodeFailed -> Column(
                    modifier = Modifier.fillMaxWidth().weight(1f).padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = stringResource(R.string.editor_failed),
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center,
                    )
                    TextButton(
                        onClick = {
                            finish(
                                if (freshCapture) PhotoEditorResult.Deleted else PhotoEditorResult.Original,
                            )
                        },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(R.string.common_close))
                    }
                }

                else -> {
                    val bitmap = preview
                    val size = sourceSize
                    if (bitmap != null && size != null) {
                        CropCanvas(
                            bitmap = bitmap,
                            sourceSize = size,
                            state = state,
                            aspect = aspect,
                            onState = { state = it },
                            modifier = Modifier.fillMaxWidth().weight(1f).padding(8.dp),
                        )
                    }

                    if (applyFailed) {
                        Text(
                            text = stringResource(R.string.editor_failed),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        )
                    }

                    EditorToolbar(
                        aspect = aspect,
                        enabled = !applying,
                        onAspect = { preset ->
                            aspect = preset
                            val size = sourceSize
                            if (size != null) {
                                val rotated = CropGeometry.rotatedSize(
                                    size.width,
                                    size.height,
                                    state.rotation,
                                )
                                state = state.copy(
                                    crop = CropGeometry.aspectRect(preset, rotated.width, rotated.height),
                                )
                            }
                        },
                        onRotate = { delta ->
                            val next = CropGeometry.normalizeRotation(state.rotation + delta)
                            val size = sourceSize
                            val crop = if (size == null) {
                                state.crop
                            } else {
                                val rotated = CropGeometry.rotatedSize(size.width, size.height, next)
                                CropGeometry.aspectRect(aspect, rotated.width, rotated.height)
                            }
                            state = state.copy(rotation = next, crop = crop)
                        },
                        onFlipH = { state = state.copy(flipH = !state.flipH) },
                        onFlipV = { state = state.copy(flipV = !state.flipV) },
                        onReset = {
                            aspect = null
                            val size = sourceSize
                            val crop = if (size == null) {
                                BoxF(0f, 0f, 0f, 0f)
                            } else {
                                CropGeometry.aspectRect(null, size.width, size.height)
                            }
                            state = EditState(crop = crop)
                        },
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        OutlinedButton(
                            onClick = { cancel() },
                            enabled = !applying,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        ) {
                            Text(stringResource(R.string.editor_cancel))
                        }
                        Button(
                            onClick = {
                                if (applying) return@Button
                                applying = true
                                applyFailed = false
                                scope.launch {
                                    val destination = withContext(Dispatchers.IO) {
                                        runCatching {
                                            val dir = File(context.cacheDir, "camera").apply { mkdirs() }
                                            val extension = if (ImageEditor.isPng(source)) "png" else "jpg"
                                            // Same reason as the camera: the imported file keeps this name.
            File.createTempFile("photo-", ".$extension", dir)
                                        }.getOrNull()
                                    }
                                    if (destination == null) {
                                        applying = false
                                        applyFailed = true
                                        return@launch
                                    }
                                    val edited = ImageEditor.apply(source, state, destination)
                                    applying = false
                                    if (edited) {
                                        finish(PhotoEditorResult.Edited(destination))
                                    } else {
                                        destination.delete()
                                        applyFailed = true
                                    }
                                }
                            },
                            enabled = !applying && preview != null && sourceSize != null,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        ) {
                            if (applying) {
                                CircularProgressIndicator(
                                    modifier = Modifier
                                        .size(18.dp)
                                        .clearAndSetSemantics { contentDescription = applyLabel },
                                    strokeWidth = 2.dp,
                                )
                            } else {
                                Text(applyLabel)
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmCancel) {
        AlertDialog(
            onDismissRequest = { confirmCancel = false },
            title = { Text(stringResource(R.string.editor_cancel)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmCancel = false
                        finish(PhotoEditorResult.Original)
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.editor_use_original))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        confirmCancel = false
                        finish(PhotoEditorResult.Deleted)
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.editor_delete_shot))
                }
            },
        )
    }
}

private data class AspectPreset(val label: Int, val ratio: Float?)

private val AspectPresets = listOf(
    AspectPreset(R.string.editor_free, null),
    AspectPreset(R.string.editor_square, 1f),
    AspectPreset(R.string.editor_4_3, 4f / 3f),
    AspectPreset(R.string.editor_3_4, 3f / 4f),
    AspectPreset(R.string.editor_16_9, 16f / 9f),
    AspectPreset(R.string.editor_9_16, 9f / 16f),
)

@Composable
private fun EditorToolbar(
    aspect: Float?,
    enabled: Boolean,
    onAspect: (Float?) -> Unit,
    onRotate: (Int) -> Unit,
    onFlipH: () -> Unit,
    onFlipV: () -> Unit,
    onReset: () -> Unit,
) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AspectPresets.forEach { preset ->
                FilterChip(
                    selected = aspect == preset.ratio,
                    onClick = { onAspect(preset.ratio) },
                    enabled = enabled,
                    label = { Text(stringResource(preset.label)) },
                    modifier = Modifier.heightIn(min = 48.dp),
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GlyphButton("↺", stringResource(R.string.editor_rotate_left), enabled) { onRotate(-90) }
            GlyphButton("↻", stringResource(R.string.editor_rotate_right), enabled) { onRotate(90) }
            GlyphButton("⇄", stringResource(R.string.editor_flip_h), enabled, onFlipH)
            GlyphButton("⇅", stringResource(R.string.editor_flip_v), enabled, onFlipV)
            TextButton(
                onClick = onReset,
                enabled = enabled,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.editor_reset))
            }
        }
    }
}

@Composable
private fun GlyphButton(
    glyph: String,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(48.dp),
    ) {
        Text(
            text = glyph,
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.clearAndSetSemantics { contentDescription = description },
        )
    }
}

@Composable
private fun CropCanvas(
    bitmap: Bitmap,
    sourceSize: IntSize,
    state: EditState,
    aspect: Float?,
    onState: (EditState) -> Unit,
    modifier: Modifier = Modifier,
) {
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current
    val latestState = rememberUpdatedState(state)
    val latestAspect = rememberUpdatedState(aspect)
    val paint = remember { android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG) }

    Canvas(
        modifier = modifier
            .onSizeChanged { canvasSize = it }
            .pointerInput(sourceSize) {
                detectTransformGestures { centroid, pan, zoom, _ ->
                    val box = canvasSize
                    if (box.width <= 0 || box.height <= 0) return@detectTransformGestures
                    val current = latestState.value
                    val rotated = CropGeometry.rotatedSize(
                        sourceSize.width,
                        sourceSize.height,
                        current.rotation,
                    )
                    if (rotated.width <= 0 || rotated.height <= 0) return@detectTransformGestures
                    val fit = fitIn(box, rotated)
                    val minSide = with(density) { 48.dp.toPx() } / fit.scale
                    val anchorX = (centroid.x - fit.left) / fit.scale
                    val anchorY = (centroid.y - fit.top) / fit.scale
                    val crop = adjustedCrop(
                        crop = current.crop,
                        panX = pan.x / fit.scale,
                        panY = pan.y / fit.scale,
                        zoom = zoom,
                        anchorX = anchorX,
                        anchorY = anchorY,
                        boundsWidth = rotated.width.toFloat(),
                        boundsHeight = rotated.height.toFloat(),
                        aspect = latestAspect.value,
                        minSide = minSide,
                    )
                    onState(current.copy(crop = crop))
                }
            },
    ) {
        if (canvasSize.width <= 0 || canvasSize.height <= 0) return@Canvas
        val rotated = CropGeometry.rotatedSize(sourceSize.width, sourceSize.height, state.rotation)
        if (rotated.width <= 0 || rotated.height <= 0) return@Canvas
        val fit = fitIn(canvasSize, rotated)

        val displayedRotation = CropGeometry.normalizeRotation(state.rotation)
        val rotatedPreview = CropGeometry.rotatedSize(
            bitmap.width,
            bitmap.height,
            displayedRotation,
        )
        val matrix = android.graphics.Matrix()
        matrix.postTranslate(-bitmap.width / 2f, -bitmap.height / 2f)
        matrix.postRotate(displayedRotation.toFloat())
        matrix.postScale(if (state.flipH) -1f else 1f, if (state.flipV) -1f else 1f)
        matrix.postScale(
            rotated.width / rotatedPreview.width.toFloat(),
            rotated.height / rotatedPreview.height.toFloat(),
        )
        matrix.postTranslate(rotated.width / 2f, rotated.height / 2f)
        matrix.postScale(fit.scale, fit.scale)
        matrix.postTranslate(fit.left, fit.top)
        drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas
            val save = native.save()
            native.concat(matrix)
            native.drawBitmap(bitmap, 0f, 0f, paint)
            native.restoreToCount(save)
        }

        val crop = CropGeometry.clamp(state.crop, rotated.width, rotated.height)
        val left = fit.left + crop.left * fit.scale
        val top = fit.top + crop.top * fit.scale
        val right = fit.left + crop.right * fit.scale
        val bottom = fit.top + crop.bottom * fit.scale
        val scrim = Color.Black.copy(alpha = 0.55f)
        drawRect(scrim, Offset.Zero, Size(size.width, top.coerceAtLeast(0f)))
        drawRect(
            scrim,
            Offset(0f, bottom.coerceAtMost(size.height)),
            Size(size.width, (size.height - bottom).coerceAtLeast(0f)),
        )
        drawRect(
            scrim,
            Offset(0f, top),
            Size(left.coerceAtLeast(0f), (bottom - top).coerceAtLeast(0f)),
        )
        drawRect(
            scrim,
            Offset(right, top),
            Size((size.width - right).coerceAtLeast(0f), (bottom - top).coerceAtLeast(0f)),
        )

        val border = Color.White.copy(alpha = 0.92f)
        val borderWidth = 2.dp.toPx()
        drawRect(
            color = border,
            topLeft = Offset(left, top),
            size = Size((right - left).coerceAtLeast(0f), (bottom - top).coerceAtLeast(0f)),
            style = Stroke(borderWidth),
        )
        val grid = Color.White.copy(alpha = 0.35f)
        for (step in 1..2) {
            val gx = left + (right - left) * step / 3f
            val gy = top + (bottom - top) * step / 3f
            drawLine(grid, Offset(gx, top), Offset(gx, bottom), strokeWidth = 1.dp.toPx())
            drawLine(grid, Offset(left, gy), Offset(right, gy), strokeWidth = 1.dp.toPx())
        }

        val corner = 18.dp.toPx()
        val cornerWidth = 3.dp.toPx()
        drawLine(border, Offset(left, top), Offset(left + corner, top), cornerWidth)
        drawLine(border, Offset(left, top), Offset(left, top + corner), cornerWidth)
        drawLine(border, Offset(right, top), Offset(right - corner, top), cornerWidth)
        drawLine(border, Offset(right, top), Offset(right, top + corner), cornerWidth)
        drawLine(border, Offset(left, bottom), Offset(left + corner, bottom), cornerWidth)
        drawLine(border, Offset(left, bottom), Offset(left, bottom - corner), cornerWidth)
        drawLine(border, Offset(right, bottom), Offset(right - corner, bottom), cornerWidth)
        drawLine(border, Offset(right, bottom), Offset(right, bottom - corner), cornerWidth)
    }
}

private data class Fit(val scale: Float, val left: Float, val top: Float)

private fun fitIn(box: IntSize, rotated: IntSize): Fit {
    val scale = minOf(
        box.width / rotated.width.toFloat(),
        box.height / rotated.height.toFloat(),
    ).coerceAtLeast(0.0001f)
    return Fit(
        scale = scale,
        left = (box.width - rotated.width * scale) / 2f,
        top = (box.height - rotated.height * scale) / 2f,
    )
}

/**
 * Applies a pan/zoom gesture to the crop frame. A fixed aspect keeps its ratio; the result
 * is clamped, so the frame can never leave the image or collapse to nothing.
 */
private fun adjustedCrop(
    crop: BoxF,
    panX: Float,
    panY: Float,
    zoom: Float,
    anchorX: Float,
    anchorY: Float,
    boundsWidth: Float,
    boundsHeight: Float,
    aspect: Float?,
    minSide: Float,
): BoxF {
    if (boundsWidth <= 0f || boundsHeight <= 0f) return crop
    var left = crop.left
    var top = crop.top
    var right = crop.right
    var bottom = crop.bottom

    val safeZoom = if (zoom.isFinite() && zoom > 0f) zoom else 1f
    if (safeZoom != 1f) {
        left = anchorX - (anchorX - left) * safeZoom
        right = anchorX + (right - anchorX) * safeZoom
        top = anchorY - (anchorY - top) * safeZoom
        bottom = anchorY + (bottom - anchorY) * safeZoom
    }
    left += panX
    right += panX
    top += panY
    bottom += panY

    val minWidth = minSide.coerceIn(1f, boundsWidth)
    val minHeight = minSide.coerceIn(1f, boundsHeight)
    val width = (right - left).coerceAtLeast(1f)
    val height = (bottom - top).coerceAtLeast(1f)
    val centreX = (left + right) / 2f
    val centreY = (top + bottom) / 2f

    if (aspect == null) {
        val newWidth = width.coerceIn(minWidth, boundsWidth)
        val newHeight = height.coerceIn(minHeight, boundsHeight)
        left = centreX - newWidth / 2f
        right = centreX + newWidth / 2f
        top = centreY - newHeight / 2f
        bottom = centreY + newHeight / 2f
    } else {
        var newWidth = maxOf(width, height * aspect).coerceIn(1f, boundsWidth)
        var newHeight = newWidth / aspect
        if (newHeight > boundsHeight) {
            newHeight = boundsHeight
            newWidth = newHeight * aspect
        }
        newWidth = newWidth.coerceAtLeast(minWidth.coerceAtMost(boundsWidth))
        newHeight = newWidth / aspect
        if (newHeight > boundsHeight) {
            newHeight = boundsHeight
            newWidth = newHeight * aspect
        }
        left = centreX - newWidth / 2f
        right = centreX + newWidth / 2f
        top = centreY - newHeight / 2f
        bottom = centreY + newHeight / 2f
    }

    return CropGeometry.clamp(
        BoxF(left, top, right, bottom),
        boundsWidth.toInt().coerceAtLeast(1),
        boundsHeight.toInt().coerceAtLeast(1),
    )
}
