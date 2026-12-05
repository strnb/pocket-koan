package app.pocketkoan.ui.photos

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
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
import kotlinx.coroutines.withContext

/**
 * Telegram-style gallery picker: a three-column grid of the newest photos, tap to select
 * and a numbered badge per pick.
 */
@Composable
fun PhotoPickerScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onPicked: (List<PhotoItem>) -> Unit,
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

        Button(
            onClick = { onPicked(selection.selected.value) },
            enabled = selected.isNotEmpty(),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Text(stringResource(R.string.photos_done, selected.size))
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
    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        items(items, key = { it.id }) { item ->
            val number = selected.indexOfFirst { it.uri == item.uri }
                .takeIf { it >= 0 }
                ?.plus(1)
            PhotoCell(
                item = item,
                number = number,
                thumbPx = thumbPx,
                library = library,
                onToggle = { selection.toggle(item) },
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
        modifier = Modifier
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
