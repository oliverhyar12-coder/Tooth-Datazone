package com.datazone.tooth.core.util

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream
import java.io.InputStream

internal const val MAX_RECEIPT_INPUT = 16 * 1024 * 1024

/** Read one immutable snapshot. Never re-open a provider after checking image bounds. */
internal fun InputStream.readBounded(limit: Int): ByteArray {
    require(limit > 0)
    val buffer = ByteArray(16 * 1024)
    val result = object : ByteArrayOutputStream(buffer.size) {
        fun clear() = buf.fill(0)
    }
    return try {
        while (true) {
            val count = read(buffer)
            if (count == -1) break
            require(count in 1..(limit - result.size()))
            result.write(buffer, 0, count)
        }
        check(result.size() > 0)
        result.toByteArray()
    } finally {
        result.clear()
        buffer.fill(0)
    }
}

private fun imageBounds(bytes: ByteArray): BitmapFactory.Options {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    check(options.outWidth in 1..32768 && options.outHeight in 1..32768)
    return options
}

internal fun clinicalMime(bytes: ByteArray): String {
    if (bytes.take(5).toByteArray().decodeToString() == "%PDF-") return "application/pdf"
    val type = imageBounds(bytes).outMimeType
    check(type == "image/jpeg" || type == "image/png")
    return type
}

/** Consumes the encoded bytes. The caller owns the bitmap until it is handed to Compose. */
internal fun decodePreview(bytes: ByteArray, maxEdge: Int): Bitmap = try {
    require(maxEdge in 1..2048)
    val options = imageBounds(bytes)
    options.inSampleSize = 1
    while (maxOf(options.outWidth, options.outHeight) > maxEdge * options.inSampleSize) {
        options.inSampleSize *= 2
    }
    options.inJustDecodeBounds = false
    checkNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options))
} finally {
    bytes.fill(0)
}

internal fun receiptImage(input: InputStream): ByteArray {
    val bitmap = decodePreview(input.readBounded(MAX_RECEIPT_INPUT), 1500)
    return try {
        val result = ByteArrayOutputStream()
        for (quality in listOf(86, 72, 55)) {
            result.reset()
            check(bitmap.compress(Bitmap.CompressFormat.JPEG, quality, result))
            if (result.size() <= 700_000) break
        }
        check(result.size() in 1..700_000)
        result.toByteArray()
    } finally {
        bitmap.recycle()
    }
}

// Normalize orientation and discard EXIF locations before storing an annotated clinical copy.
internal fun clinicalJpeg(bytes: ByteArray): ByteArray {
    val orientation = androidx.exifinterface.media.ExifInterface(bytes.inputStream())
        .getAttributeInt(androidx.exifinterface.media.ExifInterface.TAG_ORIENTATION, 1)
    check(clinicalMime(bytes).startsWith("image/"))
    val source = decodePreview(bytes, 2048)
    val transform = android.graphics.Matrix().apply {
        when (orientation) {
            2 -> setScale(-1f, 1f)
            3 -> setRotate(180f)
            4 -> setScale(1f, -1f)
            5 -> { setRotate(90f); postScale(-1f, 1f) }
            6 -> setRotate(90f)
            7 -> { setRotate(-90f); postScale(-1f, 1f) }
            8 -> setRotate(-90f)
        }
    }
    val rotated = Bitmap.createBitmap(source, 0, 0, source.width, source.height, transform, true)
    if (rotated !== source) source.recycle()
    return try {
        val out = ByteArrayOutputStream()
        check(rotated.compress(Bitmap.CompressFormat.JPEG, 94, out))
        out.toByteArray()
    } finally {
        rotated.recycle()
    }
}
