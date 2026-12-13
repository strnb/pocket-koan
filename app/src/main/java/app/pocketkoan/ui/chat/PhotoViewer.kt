package app.pocketkoan.ui.chat

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.pocketkoan.R
import java.io.File

private const val FULL_SIDE_PX = 1_536
private const val MIN_ZOOM = 1f
private const val MAX_ZOOM = 5f
private const val DOUBLE_TAP_ZOOM = 2.5f

/** Full-screen, swipeable photo viewer with pinch zoom, pan and double-tap zoom. */
@Composable
fun PhotoViewer(
    files: List<File>,
    names: List<String>,
    initialIndex: Int,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = Color.Black) {
            Box(Modifier.fillMaxSize()) {
                if (files.isNotEmpty()) {
                    val pagerState = rememberPagerState(
                        initialPage = initialIndex.coerceIn(0, files.lastIndex),
                        pageCount = { files.size },
                    )
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier.fillMaxSize(),
                    ) { page ->
                        val name = names.getOrNull(page)?.takeIf { it.isNotBlank() }
                            ?: stringResource(R.string.attachment_image_generic)
                        ZoomablePhoto(file = files[page], name = name)
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = onDismiss) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = stringResource(R.string.viewer_close),
                                tint = Color.White,
                            )
                        }
                        Text(
                            text = stringResource(
                                R.string.viewer_counter,
                                pagerState.currentPage + 1,
                                files.size,
                            ),
                            modifier = Modifier.weight(1f),
                            textAlign = TextAlign.Center,
                            color = Color.White,
                            style = MaterialTheme.typography.titleMedium,
                        )
                        // Balances the close button so the counter stays centred.
                        Spacer(Modifier.size(48.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun ZoomablePhoto(file: File, name: String) {
    val bitmap by produceState<Bitmap?>(
        initialValue = Thumbnails.cached(file, FULL_SIDE_PX),
        file,
    ) {
        value = Thumbnails.cached(file, FULL_SIDE_PX) ?: Thumbnails.load(file, FULL_SIDE_PX)
    }
    var scale by remember(file) { mutableFloatStateOf(MIN_ZOOM) }
    var offset by remember(file) { mutableStateOf(Offset.Zero) }

    // transformable, not detectTransformGestures: its canPan gate lets a one-finger drag
    // reach the pager at 1x, while a pinch always zooms.
    val transform = rememberTransformableState { zoomChange, panChange, _ ->
        val next = (scale * zoomChange).coerceIn(MIN_ZOOM, MAX_ZOOM)
        scale = next
        offset = if (next == MIN_ZOOM) Offset.Zero else offset + panChange
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .transformable(state = transform, canPan = { scale > MIN_ZOOM })
            .pointerInput(file) {
                detectTapGestures(
                    onDoubleTap = {
                        if (scale > MIN_ZOOM) {
                            scale = MIN_ZOOM
                            offset = Offset.Zero
                        } else {
                            scale = DOUBLE_TAP_ZOOM
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        val image = bitmap
        if (image == null) {
            CircularProgressIndicator(color = Color.White)
        } else {
            Image(
                bitmap = image.asImageBitmap(),
                contentDescription = name,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        // Keep the picture on screen: never pan past its edge.
                        val maxX = (size.width * (scale - MIN_ZOOM)) / 2f
                        val maxY = (size.height * (scale - MIN_ZOOM)) / 2f
                        translationX = offset.x.coerceIn(-maxX, maxX)
                        translationY = offset.y.coerceIn(-maxY, maxY)
                    },
            )
        }
    }
}
