package app.pocketkoan.ui.photos

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.pocketkoan.AppContainer
import app.pocketkoan.R
import app.pocketkoan.files.PhotoItem
import app.pocketkoan.files.PhotoLibrary
import app.pocketkoan.files.PhotosResult
import app.pocketkoan.ui.components.ScreenHeader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Telegram-style gallery picker: a three-column grid of the newest photos, tap to select
 * and a numbered badge per pick.
 */
@Composable
fun PhotoPickerScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onPicked: (List<PhotoItem>) -> Unit,
    /** Called when the user asks to read text from the single selected photo. */
    onRecognize: ((PhotoItem) -> Unit)? = null,
) {
    val access = rememberPhotoAccess()
    val selection = remember { PhotoSelection() }
    val selected by selection.selected
    val library = remember(container) { PhotoLibrary(container.context) }
    val thumbPx = with(LocalDensity.current) { THUMB_SIZE.roundToPx() }
    var result by remember { mutableStateOf<PhotosResult?>(null) }
    var reload by remember { mutableStateOf(0) }

    LaunchedEffect(access.allowed.value, reload) {
        if (!access.allowed.value) {
            result = null
            return@LaunchedEffect
        }
        result = withContext(Dispatchers.IO) { library.load() }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding(),
    ) {
        ScreenHeader(
            title = stringResource(R.string.photos_title),
            onBack = onBack,
            subtitle = if (selected.isEmpty()) {
                null
            } else {
                stringResource(R.string.photos_selected, selected.size)
            },
        )

        val loaded = result
        when {
            !access.allowed.value || loaded is PhotosResult.PermissionDenied -> CenteredMessage(
                Modifier.weight(1f),
            ) {
                Text(
                    text = stringResource(R.string.photos_permission),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(
                    onClick = {
                        access.request()
                        reload++
                    },
                    modifier = Modifier.padding(top = 12.dp),
                ) {
                    Text(stringResource(R.string.photos_grant))
                }
            }

            loaded == null -> CenteredMessage(Modifier.weight(1f)) {
                CircularProgressIndicator(strokeWidth = 2.dp)
            }

            loaded is PhotosResult.Empty -> CenteredMessage(Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.photos_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            loaded is PhotosResult.Failed -> CenteredMessage(Modifier.weight(1f)) {
                Text(
                    text = loaded.reason,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            loaded is PhotosResult.Ok -> {
                if (access.partial.value) {
                    Text(
                        text = stringResource(R.string.photos_partial_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                    )
                }
                PhotoGrid(
                    items = loaded.items,
                    selection = selection,
                    thumbPx = thumbPx,
                    library = library,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
            Button(
                onClick = { onPicked(selection.selected.value) },
                enabled = selected.isNotEmpty(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.photos_done, selected.size))
            }
            // OCR is an explicit action, not something every single-photo attach triggers.
            if (selected.size == 1 && onRecognize != null) {
                TextButton(
                    onClick = { onRecognize(selection.selected.value.first()) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.ocr_action))
                }
            }
        }
    }
}

@Composable
private fun PhotoGrid(
    items: List<PhotoItem>,
    selection: PhotoSelection,
    thumbPx: Int,
    library: PhotoLibrary,
    modifier: Modifier = Modifier,
) {
    val selected = selection.selected.value
    val gridState = rememberLazyGridState()
    val cellBounds = remember { mutableStateMapOf<Int, Rect>() }
    // A plain scope for the auto-scroll job: `awaitEachGesture` runs in a restricted
    // pointer scope where general suspending calls are not allowed.
    val autoScroll = rememberCoroutineScope()
    // Pointer positions are grid-local while cell bounds are root-local; remember the
    // grid's own root offset so both live in the same coordinate space.
    var gridOrigin by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    fun cellAtPointer(position: androidx.compose.ui.geometry.Offset): Int? =
        cellAt(cellBounds, position + gridOrigin)
    var dragPoint by remember { mutableStateOf(Offset.Zero) }

    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        state = gridState,
        modifier = modifier
            .fillMaxWidth()
            .onGloballyPositioned { gridOrigin = it.boundsInRoot().topLeft }
            .pointerInput(items, selection) {
                val edgeZone = EDGE_SCROLL_ZONE.toPx()
                val edgeStep = EDGE_SCROLL_STEP.toPx()
                awaitEachGesture {
                    // The cell's selectable consumes the down; this gesture still needs it.
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var pointer = down.position
                    val longPressed = withTimeoutOrNull(
                        viewConfiguration.longPressTimeoutMillis,
                    ) {
                        var moved = false
                        while (!moved) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                                ?: return@withTimeoutOrNull false
                            pointer = change.position
                            if (!change.pressed) return@withTimeoutOrNull false
                            moved = (change.position - down.position).getDistance() >
                                viewConfiguration.touchSlop
                        }
                        false
                    } == null
                    if (!longPressed) return@awaitEachGesture

                    val startIndex = cellAtPointer(pointer) ?: return@awaitEachGesture
                    val startItem = items.getOrNull(startIndex) ?: return@awaitEachGesture
                    // True adds every cell the finger passes, false removes them.
                    val dragSelection = selection.shouldAdd(selection.contains(startItem.uri))
                    selection.setSelected(startItem, dragSelection)
                    dragPoint = pointer

                    val viewportHeight = size.height.toFloat()
                    val scroller = autoScroll.launch {
                        while (true) {
                            withFrameNanos { }
                            val step = when {
                                dragPoint.y < edgeZone -> -edgeStep
                                dragPoint.y > viewportHeight - edgeZone -> edgeStep
                                else -> 0f
                            }
                            if (step == 0f) continue
                            gridState.scrollBy(step)
                            val index = cellAtPointer(dragPoint)
                            if (index != null) {
                                items.getOrNull(index)?.let {
                                    selection.setSelected(it, dragSelection)
                                }
                            }
                        }
                    }
                    try {
                        while (true) {
                            // Consuming in Initial keeps the cell click and grid scroll from reacting.
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            event.changes.forEach { it.consume() }
                            val change = event.changes.firstOrNull { it.id == down.id }
                                ?: break
                            if (!change.pressed) break
                            pointer = change.position
                            dragPoint = pointer
                            val index = cellAtPointer(pointer) ?: continue
                            items.getOrNull(index)?.let {
                                selection.setSelected(it, dragSelection)
                            }
                        }
                    } finally {
                        scroller.cancel()
                    }
                }
            },
        contentPadding = PaddingValues(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        itemsIndexed(items, key = { _, item -> item.id }) { index, item ->
            val number = selected.indexOfFirst { it.uri == item.uri }
                .takeIf { it >= 0 }
                ?.plus(1)
            PhotoCell(
                item = item,
                number = number,
                thumbPx = thumbPx,
                library = library,
                onToggle = { selection.toggle(item) },
                modifier = Modifier.onGloballyPositioned {
                    cellBounds[index] = it.boundsInRoot()
                },
            )
        }
    }
}

@Composable
private fun PhotoCell(
    item: PhotoItem,
    number: Int?,
    thumbPx: Int,
    library: PhotoLibrary,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var bitmap by remember(item.uri, thumbPx) {
        mutableStateOf(ThumbnailCache.get(item.uri, thumbPx))
    }
    LaunchedEffect(item.uri, thumbPx) {
        if (bitmap == null) {
            val loaded = withContext(Dispatchers.IO) { library.thumbnail(item.uri, thumbPx) }
            if (loaded != null) {
                ThumbnailCache.put(item.uri, thumbPx, loaded)
                bitmap = loaded
            }
        }
    }

    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(6.dp))
            .selectable(
                selected = number != null,
                role = Role.Checkbox,
                onClick = onToggle,
            ),
    ) {
        val image = bitmap
        if (image != null) {
            Image(
                bitmap = image.asImageBitmap(),
                contentDescription = item.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            )
        }
        if (number != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.35f)),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(24.dp)
                    .background(MaterialTheme.colorScheme.primary, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = number.toString(),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimary,
                )
            }
        }
    }
}

@Composable
private fun CenteredMessage(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        content()
    }
}

/** Index of the last laid-out cell whose bounds contain [position], if any. */
private fun cellAt(bounds: Map<Int, Rect>, position: Offset): Int? =
    bounds.entries.firstOrNull { it.value.contains(position) }?.key

/** Bitmaps survive scrolling; [LruCache] treats the limit as an entry count. */
private object ThumbnailCache {
    private const val MAX_ENTRIES = 120
    private val cache = LruCache<String, Bitmap>(MAX_ENTRIES)

    fun get(uri: String, sizePx: Int): Bitmap? = cache.get("$uri|$sizePx")

    fun put(uri: String, sizePx: Int, bitmap: Bitmap) {
        cache.put("$uri|$sizePx", bitmap)
    }
}

private val THUMB_SIZE = 128.dp
private val EDGE_SCROLL_ZONE = 80.dp
private val EDGE_SCROLL_STEP = 8.dp
