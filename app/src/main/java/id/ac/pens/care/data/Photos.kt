package id.ac.pens.care.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

object Photos {
    private fun directory(context: Context, name: String) = File(context.cacheDir, name).apply { mkdirs() }

    fun newCapture(context: Context): File = File.createTempFile("capture-", ".jpg", directory(context, "capture"))

    fun capturedFile(context: Context, name: String): File = File(directory(context, "capture"), name)

    fun draftFile(context: Context, name: String): File = File(directory(context, "draft-photos"), name)

    fun thumbnail(bytes: ByteArray): Bitmap? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        if (options.outWidth <= 0 || options.outHeight <= 0) return null
        options.inSampleSize = 1
        while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize > 320) {
            options.inSampleSize *= 2
        }
        options.inJustDecodeBounds = false
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    }

    fun import(context: Context, uri: Uri): String {
        val resolver = context.contentResolver
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
        require(options.outWidth > 0 && options.outHeight > 0) { "Format foto tidak dapat dibaca." }
        options.inSampleSize = 1
        while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize > 1600) {
            options.inSampleSize *= 2
        }
        options.inJustDecodeBounds = false
        val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            ?: error("Foto tidak dapat dibuka.")
        val exif = resolver.openInputStream(uri)?.use {
            runCatching { ExifInterface(it) }.getOrNull()
        }
        val rotation = Matrix().apply {
            if (exif?.isFlipped == true) postScale(-1f, 1f)
            postRotate((exif?.rotationDegrees ?: 0).toFloat())
        }
        val bitmap = if (rotation.isIdentity) decoded else
            Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, rotation, true)
        try {
            val output = ByteArrayOutputStream()
            for (quality in listOf(85, 70, 50, 30)) {
                output.reset()
                check(bitmap.compress(Bitmap.CompressFormat.JPEG, quality, output)) { "Foto gagal disiapkan." }
                if (output.size() <= CareStore.MAX_PHOTO_BYTES) {
                    val name = "${UUID.randomUUID()}.jpg"
                    draftFile(context, name).writeBytes(output.toByteArray())
                    return name
                }
            }
            error("Ukuran foto terlalu besar.")
        } finally {
            if (bitmap !== decoded) bitmap.recycle()
            decoded.recycle()
        }
    }
}
