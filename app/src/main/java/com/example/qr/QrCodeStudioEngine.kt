package com.example.qr

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.example.data.model.QrStyleConfig
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

object QrCodeStudioEngine {

    fun parseColorSafe(hex: String, fallback: Int): Int =
        runCatching { Color.parseColor(hex) }.getOrElse { fallback }

    fun renderStyledQrCard(
        qrContent: String,
        doorbellName: String,
        style: QrStyleConfig,
        widthPx: Int = 900,
        heightPx: Int = 1140
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val bgColor = parseColorSafe(style.bgColor, Color.WHITE)
        val fgColor = parseColorSafe(style.fgColor, Color.parseColor("#0F172A"))
        val accentColor = parseColorSafe(style.accentColor, Color.parseColor("#0D9488"))

        val cardBg = when (style.frameStyle) {
            "brass" -> Color.parseColor("#18181B")
            "architectural" -> Color.parseColor("#0F172A")
            "condominium" -> Color.parseColor("#0F292E")
            else -> bgColor
        }
        val headerTextColor = if (style.frameStyle == "minimal") fgColor else Color.WHITE
        val borderColor = when (style.frameStyle) {
            "brass" -> Color.parseColor("#D97706")
            else -> accentColor
        }

        // Outer background
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cardBg }
        canvas.drawRoundRect(RectF(0f, 0f, widthPx.toFloat(), heightPx.toFloat()), 56f, 56f, bgPaint)

        // Frame border
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = borderColor
            this.style = Paint.Style.STROKE
            strokeWidth = 10f
        }
        canvas.drawRoundRect(RectF(24f, 24f, widthPx - 24f, heightPx - 24f), 42f, 42f, borderPaint)

        // Header badge pill
        val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = borderColor }
        canvas.drawRoundRect(RectF(widthPx * 0.2f, 64f, widthPx * 0.8f, 126f), 31f, 31f, pillPaint)

        val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 30f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            letterSpacing = 0.14f
        }
        canvas.drawText(style.headerText.uppercase().take(24), widthPx / 2f, 106f, badgeTextPaint)

        // Doorbell title
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = headerTextColor
            textSize = 48f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(doorbellName.take(26), widthPx / 2f, 198f, titlePaint)

        // Inner white QR container
        val qrBoxSize = (widthPx * 0.72f)
        val qrLeft = (widthPx - qrBoxSize) / 2f
        val qrTop = 240f
        val qrPlatePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bgColor }
        canvas.drawRoundRect(
            RectF(qrLeft - 26f, qrTop - 26f, qrLeft + qrBoxSize + 26f, qrTop + qrBoxSize + 26f),
            36f,
            36f,
            qrPlatePaint
        )

        // Generate ZXing BitMatrix
        val hints = mapOf(
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.H,
            EncodeHintType.MARGIN to 1,
            EncodeHintType.CHARACTER_SET to "UTF-8"
        )
        val safeContent = qrContent.ifBlank { "timbreqr://qr/demo" }
        val matrix = QRCodeWriter().encode(safeContent, BarcodeFormat.QR_CODE, 45, 45, hints)
        val modules = matrix.width
        val cellSize = qrBoxSize / modules

        val modulePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fgColor }
        val finderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accentColor }

        for (y in 0 until modules) {
            for (x in 0 until modules) {
                if (!matrix[x, y]) continue
                val isFinder = (x < 8 && y < 8) || (x >= modules - 8 && y < 8) || (x < 8 && y >= modules - 8)
                val paint = if (isFinder) finderPaint else modulePaint
                val cx = qrLeft + x * cellSize
                val cy = qrTop + y * cellSize
                when (style.dotStyle) {
                    "dots" -> {
                        canvas.drawCircle(
                            cx + cellSize / 2f,
                            cy + cellSize / 2f,
                            cellSize * 0.44f,
                            paint
                        )
                    }
                    "rounded" -> {
                        canvas.drawRoundRect(
                            RectF(cx + 0.5f, cy + 0.5f, cx + cellSize - 0.5f, cy + cellSize - 0.5f),
                            cellSize * 0.32f,
                            cellSize * 0.32f,
                            paint
                        )
                    }
                    else -> {
                        canvas.drawRect(cx, cy, cx + cellSize + 0.4f, cy + cellSize + 0.4f, paint)
                    }
                }
            }
        }

        // Footer call to action
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = headerTextColor
            textSize = 36f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(style.footerText.take(36), widthPx / 2f, qrTop + qrBoxSize + 104f, footerPaint)

        val brandSubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = borderColor
            textSize = 24f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("TIMBREQR • VIDEOLLAMADA INSTANTÁNEA", widthPx / 2f, heightPx - 64f, brandSubPaint)

        return bitmap
    }

    suspend fun saveQrPngLocally(
        context: Context,
        doorbellUuid: String,
        doorbellName: String,
        bitmap: Bitmap
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val safeId = doorbellUuid.replace(Regex("[^a-zA-Z0-9_-]"), "_")
            val baseDir = File(context.filesDir, "qr_exports").apply { mkdirs() }
            val outFile = File(baseDir, "qr_${safeId}.png")
            require(outFile.canonicalPath.startsWith(baseDir.canonicalPath + File.separator))
            FileOutputStream(outFile).use { fos ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
            }

            // Also publish to Pictures/TimbreQR via zero-permission MediaStore on Android 10+
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, "TimbreQR_${doorbellName.take(20)}_$safeId.png")
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/TimbreQR")
                }
                context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)?.let { uri ->
                    context.contentResolver.openOutputStream(uri)?.use { stream ->
                        bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
                    }
                }
            }
            outFile
        }
    }

    suspend fun exportPrintablePdf(
        context: Context,
        doorbellUuid: String,
        doorbellName: String,
        bitmap: Bitmap
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val safeId = doorbellUuid.replace(Regex("[^a-zA-Z0-9_-]"), "_")
            val baseDir = File(context.filesDir, "qr_exports").apply { mkdirs() }
            val pdfFile = File(baseDir, "placa_imprimible_${safeId}.pdf")
            require(pdfFile.canonicalPath.startsWith(baseDir.canonicalPath + File.separator))

            val document = PdfDocument()
            // A4 portrait at 72 DPI: 595 x 842 pt
            val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create()
            val page = document.startPage(pageInfo)
            val canvas = page.canvas

            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#0F172A")
                textSize = 18f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            canvas.drawText("Placa Imprimible TimbreQR — $doorbellName", 297.5f, 52f, titlePaint)

            // Draw scaled QR plaque centered on the page with crop guide marks
            val targetWidth = 360f
            val targetHeight = targetWidth * (bitmap.height.toFloat() / bitmap.width.toFloat())
            val left = (595f - targetWidth) / 2f
            val top = 92f
            val destRect = RectF(left, top, left + targetWidth, top + targetHeight)
            canvas.drawBitmap(bitmap, null, destRect, Paint(Paint.FILTER_BITMAP_FLAG))

            val cropPaint = Paint().apply {
                color = Color.GRAY
                strokeWidth = 1f
            }
            // Corner crop guides
            val m = 14f
            canvas.drawLine(left - m, top, left - 4f, top, cropPaint)
            canvas.drawLine(left, top - m, left, top - 4f, cropPaint)
            canvas.drawLine(left + targetWidth + 4f, top, left + targetWidth + m, top, cropPaint)
            canvas.drawLine(left + targetWidth, top - m, left + targetWidth, top - 4f, cropPaint)
            canvas.drawLine(left - m, top + targetHeight, left - 4f, top + targetHeight, cropPaint)
            canvas.drawLine(left, top + targetHeight + 4f, left, top + targetHeight + m, cropPaint)
            canvas.drawLine(left + targetWidth + 4f, top + targetHeight, left + targetWidth + m, top + targetHeight, cropPaint)
            canvas.drawLine(left + targetWidth, top + targetHeight + 4f, left + targetWidth, top + targetHeight + m, cropPaint)

            val notePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.DKGRAY
                textSize = 11f
                textAlign = Paint.Align.CENTER
            }
            canvas.drawText(
                "Recorta por las guías e instala en un lugar visible y protegido de reflejos directos.",
                297.5f,
                top + targetHeight + 42f,
                notePaint
            )

            document.finishPage(page)
            FileOutputStream(pdfFile).use { fos -> document.writeTo(fos) }
            document.close()
            pdfFile
        }
    }

    fun buildShareIntent(context: Context, file: File, mimeType: String, subject: String): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        return Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, subject)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
}
