package jp.hazuki.yuzubrowser.legacy.speeddial

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.webkit.WebResourceResponse
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/**
 * Custom home (speed dial) background image, stored in internal storage
 * so it survives without any storage permission or persisted URI grant.
 */
object HomeBackground {

    private const val FILE_NAME = "home_background.jpg"
    private const val MAX_SIZE = 1600

    fun file(context: Context): File = File(context.filesDir, FILE_NAME)

    fun exists(context: Context): Boolean = file(context).let { it.isFile && it.length() > 0 }

    fun lastModified(context: Context): Long = file(context).lastModified()

    fun clear(context: Context): Boolean {
        val file = file(context)
        return !file.exists() || file.delete()
    }

    fun response(context: Context): WebResourceResponse? {
        val file = file(context)
        if (!file.isFile || file.length() == 0L) return null
        return WebResourceResponse("image/jpeg", null, FileInputStream(file))
    }

    /** Decode, downscale, apply EXIF rotation and save as JPEG. Returns success. */
    fun save(context: Context, uri: Uri): Boolean {
        var bitmap: Bitmap? = null
        return try {
            bitmap = decode(context, uri) ?: return false
            bitmap = scaleDown(bitmap)

            val target = file(context)
            val temp = File(context.filesDir, "$FILE_NAME.tmp")
            val written = FileOutputStream(temp).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
            }
            if (!written) {
                temp.delete()
                return false
            }
            if (target.exists()) target.delete()
            if (!temp.renameTo(target)) {
                temp.delete()
                return false
            }
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        } catch (e: OutOfMemoryError) {
            e.printStackTrace()
            false
        } finally {
            bitmap?.recycle()
        }
    }

    private fun decode(context: Context, uri: Uri): Bitmap? {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        // decodeStream with inJustDecodeBounds returns null by design and
        // only fills bounds; do not treat that null as a failure. (This
        // was the bug: every picked image reported "load failed".)
        val boundsStream = resolver.openInputStream(uri) ?: return null
        boundsStream.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sample = 1
        while (bounds.outWidth / (sample * 2) >= MAX_SIZE ||
            bounds.outHeight / (sample * 2) >= MAX_SIZE
        ) {
            sample *= 2
        }
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val bitmap = resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, options)
        } ?: return null
        return rotateIfNeeded(context, uri, bitmap)
    }

    private fun scaleDown(bitmap: Bitmap): Bitmap {
        val max = maxOf(bitmap.width, bitmap.height)
        if (max <= MAX_SIZE) return bitmap
        val ratio = MAX_SIZE.toFloat() / max
        val scaled = Bitmap.createScaledBitmap(
            bitmap,
            (bitmap.width * ratio).toInt().coerceAtLeast(1),
            (bitmap.height * ratio).toInt().coerceAtLeast(1),
            true
        )
        if (scaled !== bitmap) bitmap.recycle()
        return scaled
    }

    private fun rotateIfNeeded(context: Context, uri: Uri, bitmap: Bitmap): Bitmap {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return bitmap
        val orientation = try {
            context.contentResolver.openInputStream(uri)?.use {
                ExifInterface(it).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        } catch (e: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            else -> return bitmap
        }
        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (rotated !== bitmap) bitmap.recycle()
        return rotated
    }
}
