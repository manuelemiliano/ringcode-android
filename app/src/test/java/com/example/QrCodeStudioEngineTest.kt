package com.example

import android.graphics.Bitmap
import com.example.data.model.QrStyleConfig
import com.example.qr.QrCodeStudioEngine
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class QrCodeStudioEngineTest {

    private fun decodeQrBitmap(bitmap: Bitmap): String {
        val cropped = Bitmap.createBitmap(bitmap, 126, 240, 648, 648)
        val width = cropped.width
        val height = cropped.height
        val pixels = IntArray(width * height)
        cropped.getPixels(pixels, 0, width, 0, 0, width, height)
        val nonWhite = pixels.count { it != android.graphics.Color.WHITE }
        require(nonWhite > 1000) { "Cropped bitmap has too few non-white pixels: $nonWhite" }
        val topLeftPixel = Integer.toHexString(pixels[0])
        val centerPixel = Integer.toHexString(pixels[width * (height / 2) + (width / 2)])
        val source = RGBLuminanceSource(width, height, pixels)
        val hints = mapOf(DecodeHintType.TRY_HARDER to true)
        val binary = BinaryBitmap(HybridBinarizer(source))
        return runCatching {
            QRCodeReader().decode(binary, hints).text
        }.getOrElse { ex ->
            throw AssertionError("QR decode failed (${ex.javaClass.simpleName}). topLeft=$topLeftPixel center=$centerPixel nonWhite=$nonWhite", ex)
        }
    }

    @Test
    fun diagnosticDirectZxingBitmap() {
        val payload = "https://ringcode.ulew.mx/qr/test-doorbell-001"
        val matrix = com.google.zxing.qrcode.QRCodeWriter().encode(
            payload,
            com.google.zxing.BarcodeFormat.QR_CODE,
            400,
            400
        )
        val pixels = IntArray(400 * 400) { idx ->
            val x = idx % 400
            val y = idx / 400
            if (matrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE
        }
        val source = RGBLuminanceSource(400, 400, pixels)
        val decoded = QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source))).text
        assertEquals(payload, decoded)
    }

    @Test
    fun squareQrStyleDecodesCorrectly() {
        val payload = "https://ringcode.ulew.mx/qr/test-doorbell-001"
        val bitmap = QrCodeStudioEngine.renderStyledQrCard(
            qrContent = payload,
            doorbellName = "Casa Principal",
            style = QrStyleConfig(dotStyle = "square")
        )
        assertEquals(payload, decodeQrBitmap(bitmap))
    }

    @Test
    fun roundedQrStyleDecodesCorrectly() {
        val payload = "https://ringcode.ulew.mx/qr/test-doorbell-001"
        val bitmap = QrCodeStudioEngine.renderStyledQrCard(
            qrContent = payload,
            doorbellName = "Casa Principal",
            style = QrStyleConfig(dotStyle = "rounded")
        )
        assertEquals(payload, decodeQrBitmap(bitmap))
    }

    @Test
    fun dotsQrStyleDecodesCorrectly() {
        val payload = "https://ringcode.ulew.mx/qr/test-doorbell-001"
        val bitmap = QrCodeStudioEngine.renderStyledQrCard(
            qrContent = payload,
            doorbellName = "Casa Principal",
            style = QrStyleConfig(dotStyle = "dots")
        )
        assertEquals(payload, decodeQrBitmap(bitmap))
    }

    @Test
    fun svgGenerationProducesValidSvgForAllStyles() {
        val payload = "https://ringcode.ulew.mx/qr/test-doorbell-001"
        for (dotStyle in listOf("square", "rounded", "dots")) {
            val svg = QrCodeStudioEngine.generateQrSvg(
                qrContent = payload,
                doorbellName = "Casa & Jardín",
                style = QrStyleConfig(dotStyle = dotStyle)
            )
            assertTrue(svg.startsWith("<?xml version=\"1.0\""))
            assertTrue(svg.contains("<svg xmlns=\"http://www.w3.org/2000/svg\""))
            assertTrue(svg.contains("Casa &amp; Jardín"))
            assertTrue(svg.contains("</svg>"))
        }
    }

    @Test
    fun defaultUrlsMatchConfiguredProductionEndpoints() {
        assertEquals("https://ringcode.ulew.mx/api/v1/", BuildConfig.DEFAULT_API_BASE_URL)
        assertEquals(
            "wss://ringcode.ulew.mx/app/MYjq0crgbtUp0uTSAkkt?protocol=7&client=android&version=1.0",
            BuildConfig.DEFAULT_REVERB_WS_URL
        )
    }
}
