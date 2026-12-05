package app.pocketkoan.files

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * One image from the system gallery.
 *
 * @property id MediaStore row id.
 * @property uri content uri as a string, ready for a ContentResolver or an Intent.
 * @property name display name shown to the user.
 * @property takenAt capture time in milliseconds, falling back to the time the image was added.
 * @property size file size in bytes, 0 when unknown.
 */
data class PhotoItem(
    val id: Long,
    val uri: String,
    val name: String,
    val takenAt: Long,
    val size: Long,
)

/** Outcome of a gallery query. */
sealed interface PhotosResult {
    /** Images, already sorted newest first. */
    data class Ok(val items: List<PhotoItem>) : PhotosResult

    /** The app is not allowed to read images. */
    data object PermissionDenied : PhotosResult

    /** The device gallery has no readable images. */
    data object Empty : PhotosResult

    /** The query failed for another reason; [reason] is for display. */
    data class Failed(val reason: String) : PhotosResult
}

/**
 * Reads images and thumbnails from the shared MediaStore.
 *
 * Gallery queries and bitmap decodes switch to an IO thread and never throw; platform
 * failures come back as a value instead.
 */
class PhotoLibrary(private val context: Context) {

    /**
     * Loads images from the system gallery, newest first.
     *
     * @param limit maximum number of items to return.
     */
    suspend fun load(limit: Int = 500): PhotosResult = withContext(Dispatchers.IO) {
        if (limit <= 0) return@withContext PhotosResult.Empty
        try {
            val cursor = context.contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                PROJECTION,
                null,
                null,
                "${MediaStore.Images.Media.DATE_TAKEN} DESC",
            ) ?: return@withContext PhotosResult.Empty

            cursor.use { rows ->
                val idColumn = rows.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                val nameColumn = rows.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
                val takenColumn = rows.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_TAKEN)
                val addedColumn = rows.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
                val sizeColumn = rows.getColumnIndexOrThrow(MediaStore.Images.Media.SIZE)

                val count = minOf(limit, rows.count)
                val items = ArrayList<PhotoItem>(count)
                var read = 0
                while (read < count && rows.moveToNext()) {
                    val id = rows.getLong(idColumn)
                    val taken = rows.getLong(takenColumn)
                    val added = rows.getLong(addedColumn)
                    items += PhotoItem(
                        id = id,
                        uri = ContentUris.withAppendedId(
                            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                            id,
                        ).toString(),
                        name = rows.getString(nameColumn) ?: id.toString(),
                        // DATE_ADDED is in seconds; takenAt stays in milliseconds.
                        takenAt = if (taken > 0L) taken else added * 1000L,
                        size = rows.getLong(sizeColumn),
                    )
                    read++
                }
                if (items.isEmpty()) PhotosResult.Empty else PhotosResult.Ok(items)
            }
        } catch (e: SecurityException) {
            PhotosResult.PermissionDenied
        } catch (e: Exception) {
            PhotosResult.Failed(e.message ?: e.javaClass.simpleName)
        }
    }

    /**
     * Loads a small bitmap for the grid, or null when the row is gone or unreadable.
     *
     * @param sizePx requested width and height in pixels.
     */
    suspend fun thumbnail(uri: String, sizePx: Int): Bitmap? = withContext(Dispatchers.IO) {
        if (sizePx <= 0) return@withContext null
        runCatching {
            val parsed = Uri.parse(uri)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                context.contentResolver.loadThumbnail(parsed, Size(sizePx, sizePx), null)
            } else {
                decodeSampled(parsed, sizePx)
            }
        }.getOrNull()
    }

    /**
     * Loads the full image, downsampled so its longest side stays at or below [maxSide].
     */
    suspend fun fullImage(uri: String, maxSide: Int = 2048): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            decodeSampled(Uri.parse(uri), maxSide.coerceAtLeast(1))
        }.getOrNull()
    }

    private fun decodeSampled(uri: Uri, maxSide: Int): Bitmap? {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { input ->
            BitmapFactory.decodeStream(input, null, bounds)
        } ?: return null
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, maxSide)
        }
        return resolver.openInputStream(uri)?.use { input ->
            BitmapFactory.decodeStream(input, null, options)
        }
    }

    private fun sampleSize(width: Int, height: Int, maxSide: Int): Int {
        val longest = maxOf(width, height)
        var sample = 1
        while (longest / sample > maxSide) sample *= 2
        return sample
    }

    companion object {
        private const val READ_EXTERNAL_STORAGE = "android.permission.READ_EXTERNAL_STORAGE"
        private const val READ_MEDIA_IMAGES = "android.permission.READ_MEDIA_IMAGES"
        private const val READ_MEDIA_VISUAL_USER_SELECTED =
            "android.permission.READ_MEDIA_VISUAL_USER_SELECTED"

        // Literal levels keep [requiredPermissions] free of the Android runtime.
        private const val API_TIRAMISU = 33
        private const val API_UPSIDE_DOWN_CAKE = 34

        // Lazy so touching the companion in a JVM test does not load MediaStore.
        private val PROJECTION by lazy {
            arrayOf(
                MediaStore.Images.Media._ID,
                MediaStore.Images.Media.DISPLAY_NAME,
                MediaStore.Images.Media.DATE_TAKEN,
                MediaStore.Images.Media.DATE_ADDED,
                MediaStore.Images.Media.SIZE,
            )
        }

        /** Which permissions to request on this Android version, in request order. */
        fun requiredPermissions(sdkInt: Int): List<String> = when {
            sdkInt >= API_UPSIDE_DOWN_CAKE ->
                listOf(READ_MEDIA_IMAGES, READ_MEDIA_VISUAL_USER_SELECTED)
            sdkInt >= API_TIRAMISU -> listOf(READ_MEDIA_IMAGES)
            else -> listOf(READ_EXTERNAL_STORAGE)
        }

        /** True when Android 14+ has granted access only to the photos the user picked. */
        fun hasPartialAccess(sdkInt: Int, granted: Set<String>): Boolean =
            sdkInt >= API_UPSIDE_DOWN_CAKE &&
                READ_MEDIA_IMAGES !in granted &&
                READ_MEDIA_VISUAL_USER_SELECTED in granted
    }
}
