package app.pocketkoan.files

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.compose.ui.unit.IntSize
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.FileOutputStream
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Crop rectangle in the rotated image's pixel space. Pure data, so the geometry tests run on the JVM. */
data class BoxF(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
}

/** Crop rectangle in source pixels, and a rotation/flip to apply before cropping. */
data class EditState(
    val rotation: Int = 0, // 0, 90, 180, 270 clockwise
    val flipH: Boolean = false,
    val flipV: Boolean = false,
    val crop: BoxF = BoxF(0f, 0f, 0f, 0f), // in the ROTATED image's pixel space
)

/** Geometry of the editor; no Android classes, so it unit-tests on the JVM. */
object CropGeometry {

    /** Size after rotation, before crop. */
    fun rotatedSize(width: Int, height: Int, rotation: Int): IntSize {
        val normalized = normalizeRotation(rotation)
        return if (normalized == 90 || normalized == 270) {
            IntSize(height, width)
        } else {
            IntSize(width, height)
        }
    }

    /** Snaps any angle to the closest quarter turn, so 360 and -90 behave as 0 and 270. */
    fun normalizeRotation(rotation: Int): Int {
        val wrapped = ((rotation % 360) + 360) % 360
        return when {
            wrapped < 45 -> 0
            wrapped < 135 -> 90
            wrapped < 225 -> 180
            wrapped < 315 -> 270
            else -> 0
        }
    }

    /**
     * Keeps [crop] inside [width] x [height]. A rect that is too large becomes the full
     * image, and a rect outside the bounds is slid back in, keeping its size. Never
     * returns an empty rect: a zero or unusable crop means "the whole image".
     */
    fun clamp(crop: BoxF, width: Int, height: Int): BoxF {
        val w = width.coerceAtLeast(1).toFloat()
        val h = height.coerceAtLeast(1).toFloat()
        val usable = crop.left.isFinite() && crop.top.isFinite() &&
            crop.right.isFinite() && crop.bottom.isFinite() &&
            crop.width > 0f && crop.height > 0f
        if (!usable) return BoxF(0f, 0f, w, h)

        val cropW = crop.width.coerceAtMost(w)
        val cropH = crop.height.coerceAtMost(h)
        val left = if (crop.width >= w) 0f else crop.left.coerceIn(0f, w - cropW)
        val top = if (crop.height >= h) 0f else crop.top.coerceIn(0f, h - cropH)
        return BoxF(left, top, left + cropW, top + cropH)
    }

    /**
     * Largest centred rect with [aspect] inside the image. A null or invalid aspect
     * gives the whole image, which is what the Free preset wants.
     */
    fun aspectRect(aspect: Float?, width: Int, height: Int): BoxF {
        val w = width.coerceAtLeast(1).toFloat()
        val h = height.coerceAtLeast(1).toFloat()
        if (aspect == null || !aspect.isFinite() || aspect <= 0f) return BoxF(0f, 0f, w, h)

        var rectW = w
        var rectH = w / aspect
        if (rectH > h) {
            rectH = h
            rectW = h * aspect
        }
        if (rectW > w) {
            rectW = w
            rectH = w / aspect
        }
        rectW = rectW.coerceIn(1f, w)
        rectH = rectH.coerceIn(1f, h)
        val left = ((w - rectW) / 2f).coerceAtLeast(0f)
        val top = ((h - rectH) / 2f).coerceAtLeast(0f)
        return BoxF(left, top, left + rectW, top + rectH)
    }
}

/**
 * Applies rotation, flips and crop to a decoded bitmap on the IO dispatcher. The source
 * file is only read; [apply] always writes a fresh, metadata-free file.
 */
object ImageEditor {

    /**
     * Applies [state] to [source], writing the result to [destination]. Returns false when
     * the source cannot be decoded or the output cannot be written. The source is never
     * modified, and PNG transparency is preserved for PNG sources.
     */
    suspend fun apply(
        source: File,
        state: EditState,
        destination: File,
        quality: Int = 90,
    ): Boolean = withContext(Dispatchers.IO) {
        if (!source.isFile || source.absoluteFile == destination.absoluteFile) return@withContext false
        runCatching { applyBlocking(source, state, destination, quality) }.getOrDefault(false)
    }

    /**
     * EXIF-upright pixel size of the source, without decoding the pixels. The editor needs
     * it to keep its crop rect in full-resolution coordinates while showing a preview.
     */
    suspend fun sourceSize(source: File): IntSize? = withContext(Dispatchers.IO) {
        runCatching {
            if (!source.isFile) return@runCatching null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(source.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
            if (exifSwapsAxes(orientationOf(source))) {
                IntSize(bounds.outHeight, bounds.outWidth)
            } else {
                IntSize(bounds.outWidth, bounds.outHeight)
            }
        }.getOrNull()
    }

    /**
     * Decodes a downsampled, EXIF-upright preview for the editor. The caller owns the
     * returned bitmap and must recycle it.
     */
    suspend fun preview(source: File, maxSide: Int = 2048): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            if (!source.isFile || maxSide < 1) return@runCatching null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(source.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null

            var sample = 1
            val longest = maxOf(bounds.outWidth, bounds.outHeight)
            while (longest / (sample * 2) >= maxSide) sample *= 2

            var bitmap = BitmapFactory.decodeFile(
                source.absolutePath,
                BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                },
            ) ?: return@runCatching null

            val upright = upright(bitmap, orientationOf(source))
            if (upright !== bitmap) {
                bitmap.recycle()
                bitmap = upright
            }
            val previewLongest = maxOf(bitmap.width, bitmap.height)
            if (previewLongest > maxSide) {
                val scale = maxSide / previewLongest.toFloat()
                val scaled = Bitmap.createScaledBitmap(
                    bitmap,
                    (bitmap.width * scale).roundToInt().coerceAtLeast(1),
                    (bitmap.height * scale).roundToInt().coerceAtLeast(1),
                    true,
                )
                if (scaled !== bitmap) bitmap.recycle()
                bitmap = scaled
            }
            bitmap
        }.getOrNull()
    }

    private fun applyBlocking(
        source: File,
        state: EditState,
        destination: File,
        quality: Int,
    ): Boolean {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(source.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return false

        val orientation = orientationOf(source)
        val uprightWidth = if (exifSwapsAxes(orientation)) bounds.outHeight else bounds.outWidth
        val uprightHeight = if (exifSwapsAxes(orientation)) bounds.outWidth else bounds.outHeight
        val rotated = CropGeometry.rotatedSize(uprightWidth, uprightHeight, state.rotation)
        val requestedCrop = CropGeometry.clamp(state.crop, rotated.width, rotated.height)
        val sample = sampleFor(uprightWidth, uprightHeight)

        val decoded = BitmapFactory.decodeFile(
            source.absolutePath,
            BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            },
        ) ?: return false

        var current = decoded
        try {
            val upright = upright(current, orientation)
            if (upright !== current) {
                current.recycle()
                current = upright
            }

            val transformed = transform(current, state.rotation, state.flipH, state.flipV)
            if (transformed !== current) {
                current.recycle()
                current = transformed
            }

            // The preview works in full-resolution coordinates; a memory-sampled decode
            // has smaller pixels, so map the crop before clamping it to the bitmap.
            val scaleX = current.width.toFloat() / rotated.width
            val scaleY = current.height.toFloat() / rotated.height
            val scaledCrop = BoxF(
                requestedCrop.left * scaleX,
                requestedCrop.top * scaleY,
                requestedCrop.right * scaleX,
                requestedCrop.bottom * scaleY,
            )
            val crop = CropGeometry.clamp(scaledCrop, current.width, current.height)
            val left = floor(crop.left).toInt().coerceIn(0, current.width - 1)
            val top = floor(crop.top).toInt().coerceIn(0, current.height - 1)
            val right = ceil(crop.right).toInt().coerceIn(left + 1, current.width)
            val bottom = ceil(crop.bottom).toInt().coerceIn(top + 1, current.height)

            val cropped = Bitmap.createBitmap(current, left, top, right - left, bottom - top)
            if (cropped !== current) {
                current.recycle()
                current = cropped
            }

            return write(cropped, destination, isPng(source), quality)
        } finally {
            if (!current.isRecycled) current.recycle()
        }
    }

    /** Rotate then flip in the rotated space, matching what the editor shows. */
    private fun transform(bitmap: Bitmap, rotation: Int, flipH: Boolean, flipV: Boolean): Bitmap {
        val normalized = CropGeometry.normalizeRotation(rotation)
        if (normalized == 0 && !flipH && !flipV) return bitmap
        val matrix = Matrix()
        if (normalized != 0) matrix.setRotate(normalized.toFloat())
        if (flipH || flipV) {
            matrix.postScale(if (flipH) -1f else 1f, if (flipV) -1f else 1f)
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    /** Bakes the EXIF orientation into pixels, so edits and previews share one frame. */
    private fun upright(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.setRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.setRotate(90f)
                matrix.postScale(1f, -1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(270f)
            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    /**
     * Keeps bitmap memory bounded for very large photos. Ordinary 12 MP shots decode at
     * full resolution; a crop is later mapped into this sampled space, never upscaled.
     */
    private fun sampleFor(uprightWidth: Int, uprightHeight: Int): Int {
        var sample = 1
        while (sample < 32) {
            val width = uprightWidth / sample
            val height = uprightHeight / sample
            if (width.toLong() * height <= MAX_DECODE_PIXELS) break
            sample *= 2
        }
        return sample
    }

    private fun write(
        bitmap: Bitmap,
        destination: File,
        png: Boolean,
        quality: Int,
    ): Boolean {
        destination.parentFile?.mkdirs()
        val written = runCatching {
            FileOutputStream(destination).use { output ->
                val format = if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
                val level = if (png) 100 else quality.coerceIn(0, 100)
                bitmap.compress(format, level, output)
            }
        }.getOrDefault(false)
        if (!written) runCatching { destination.delete() }
        return written
    }

    private fun orientationOf(source: File): Int = runCatching {
        ExifInterface(source.absolutePath).getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL,
        )
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

    private fun exifSwapsAxes(orientation: Int): Boolean = when (orientation) {
        ExifInterface.ORIENTATION_TRANSPOSE,
        ExifInterface.ORIENTATION_ROTATE_90,
        ExifInterface.ORIENTATION_TRANSVERSE,
        ExifInterface.ORIENTATION_ROTATE_270,
        -> true
        else -> false
    }

    /** Reads the magic bytes rather than trusting the extension. */
    fun isPng(source: File): Boolean = runCatching {
        source.inputStream().use { input ->
            val header = ByteArray(PNG_SIGNATURE.size)
            var offset = 0
            while (offset < header.size) {
                val read = input.read(header, offset, header.size - offset)
                if (read <= 0) return@use false
                offset += read
            }
            header.contentEquals(PNG_SIGNATURE)
        }
    }.getOrDefault(false)

    private val PNG_SIGNATURE = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
    )

    // 24 MP leaves room for the transform and crop copies on a low-end phone.
    private const val MAX_DECODE_PIXELS = 24_000_000L
}
