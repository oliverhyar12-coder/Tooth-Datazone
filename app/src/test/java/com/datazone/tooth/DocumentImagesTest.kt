package com.datazone.tooth

import android.app.Application
import android.graphics.Bitmap
import com.datazone.tooth.core.util.*
import java.io.ByteArrayOutputStream
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DocumentImagesTest {
    @Test fun boundedReadRejectsEmptyAndOverLimitStreamsWithoutPartialOutput() {
        val contents = ByteArray(32769) { it.toByte() }
        assertArrayEquals(contents, contents.inputStream().readBounded(contents.size))
        assertTrue(runCatching { contents.inputStream().readBounded(contents.size - 1) }.isFailure)
        assertTrue(runCatching { byteArrayOf().inputStream().readBounded(100) }.isFailure)
        val malformed = "unrecognized".toByteArray()
        assertTrue(runCatching { decodePreview(malformed, 1500) }.isFailure)
        assertTrue(malformed.all { it == 0.toByte() })
    }

    @Test fun wideImagesAreSampledForBothReceiptAndClinicalPreview() {
        val original = Bitmap.createBitmap(3001, 128, Bitmap.Config.ARGB_8888)
        original.eraseColor(android.graphics.Color.BLUE)
        val image = ByteArrayOutputStream().also { assertTrue(original.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            .toByteArray()
        original.recycle()
        assertEquals("image/png", clinicalMime(image))
        assertEquals("application/pdf", clinicalMime("%PDF-1.5".toByteArray()))
        val receipt = receiptImage(image.inputStream())
        assertEquals("image/jpeg", clinicalMime(receipt))
        assertTrue(receipt.size in 1..700_000)
        // Inspect the saved JPEG at its actual size, independent of preview sampling.
        val jpeg = android.graphics.BitmapFactory.decodeByteArray(receipt, 0, receipt.size)!!
        assertTrue(jpeg.width in 1..1500)
        jpeg.recycle()
        val preview = decodePreview(image, 2048)
        assertTrue(preview.width in 1..2048)
        assertTrue(image.all { it == 0.toByte() })
        preview.recycle()
    }
}
