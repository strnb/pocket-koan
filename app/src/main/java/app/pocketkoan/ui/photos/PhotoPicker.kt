package app.pocketkoan.ui.photos

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import app.pocketkoan.files.PhotoItem
import app.pocketkoan.files.PhotoLibrary

/**
 * Current gallery access, kept up to date after permission results.
 */
class PhotoAccess internal constructor(
    /** True when at least one required read permission is granted. */
    val allowed: State<Boolean>,
    /** True when Android 14+ granted access only to user-picked photos. */
    val partial: State<Boolean>,
    private val onRequest: () -> Unit,
) {
    /** Asks for every permission this Android version needs. */
    fun request() {
        onRequest()
    }
}

/** Remembers the gallery permission state and offers a launcher for requesting it. */
@Composable
fun rememberPhotoAccess(): PhotoAccess {
    val context = LocalContext.current
    val allowed = remember { mutableStateOf(hasAnyAccess(context)) }
    val partial = remember { mutableStateOf(hasPartialAccess(context)) }
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        allowed.value = hasAnyAccess(context)
        partial.value = hasPartialAccess(context)
    }
    return remember(allowed, partial) {
        PhotoAccess(allowed, partial) {
            launcher.launch(
                PhotoLibrary.requiredPermissions(Build.VERSION.SDK_INT).toTypedArray(),
            )
        }
    }
}

/**
 * Photos picked on this screen, in selection order and capped at [max].
 */
class PhotoSelection(max: Int = 10) {
    private val limit = max.coerceAtLeast(0)
    private val items = mutableStateOf<List<PhotoItem>>(emptyList())

    /** Selected photos in the order the user tapped them, so badge numbers stay stable. */
    val selected: State<List<PhotoItem>> = items

    /** True once no further photo can be added. */
    val isFull: Boolean get() = items.value.size >= limit

    /** True when [uri] is part of the current selection. */
    fun contains(uri: String): Boolean = items.value.any { it.uri == uri }

    /**
     * Adds [item] when [selected] is true, or removes it otherwise. Repeating the same state
     * changes nothing, and adding beyond [max] is ignored.
     */
    fun setSelected(item: PhotoItem, selected: Boolean) {
        val current = items.value
        val alreadyPicked = current.any { it.uri == item.uri }
        items.value = when {
            selected && !alreadyPicked && current.size < limit -> current + item
            !selected && alreadyPicked -> current.filterNot { it.uri == item.uri }
            else -> current
        }
    }

    /**
     * Intent of a drag that starts on a photo with the given [alreadySelected] state: an
     * unselected photo starts an adding drag, a selected one starts a removing drag.
     */
    fun shouldAdd(alreadySelected: Boolean): Boolean = !alreadySelected

    /** Adds [item], or removes it when it is already selected. */
    fun toggle(item: PhotoItem) {
        setSelected(item, selected = !contains(item.uri))
    }

    /** Drops every selected photo. */
    fun clear() {
        items.value = emptyList()
    }
}

private fun hasAnyAccess(context: Context): Boolean =
    PhotoLibrary.requiredPermissions(Build.VERSION.SDK_INT).any { isGranted(context, it) }

private fun hasPartialAccess(context: Context): Boolean {
    val sdk = Build.VERSION.SDK_INT
    val granted = PhotoLibrary.requiredPermissions(sdk)
        .filter { isGranted(context, it) }
        .toSet()
    return PhotoLibrary.hasPartialAccess(sdk, granted)
}

private fun isGranted(context: Context, permission: String): Boolean =
    ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
