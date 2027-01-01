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

        // Generate ZXing BitMatrix at exact 1:1 module resolution
        val hints = mapOf(
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.H,
            EncodeHintType.MARGIN to 2,
            EncodeHintType.CHARACTER_SET to "UTF-8"
        )
        val safeContent = qrContent.ifBlank { "timbreqr://qr/demo" }
        val matrix = QRCodeWriter().encode(safeContent, BarcodeFormat.QR_CODE, 0, 0, hints)
        val modules = matrix.width
        val cellSize = qrBoxSize / modules

        var minX = modules
        var minY = modules
        var maxX = -1
        var maxY = -1
        for (y in 0 until matrix.height) {
            for (x in 0 until matrix.width) {
                if (matrix[x, y]) {
                    if (x < minX) minX = x
                    if (y < minY) minY = y
                    if (x > maxX) maxX = x
                    if (y > maxY) maxY = y
                }
            }
        }

        fun isFinderModule(x: Int, y: Int): Boolean {
            if (maxX < 0) return false
            val inTopLeft = x in minX..(minX + 6) && y in minY..(minY + 6)
            val inTopRight = x in (maxX - 6)..maxX && y in minY..(minY + 6)
            val inBottomLeft = x in minX..(minX + 6) && y in (maxY - 6)..maxY
            return inTopLeft || inTopRight || inBottomLeft
        }

        val modulePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fgColor }
        val finderStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentColor
            this.style = Paint.Style.STROKE
            strokeWidth = cellSize
        }
        val finderFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentColor
            this.style = Paint.Style.FILL
        }

        // Draw the three 7x7 finder patterns as continuous shapes so all styles scan reliably
        if (maxX >= 6 && maxY >= 6) {
            val finderOrigins = listOf(
                minX to minY,
                (maxX - 6) to minY,
                minX to (maxY - 6)
            )
            val outerCorner = if (style.dotStyle == "square") 0f else cellSize * 1.15f
            val innerCorner = if (style.dotStyle == "square") 0f else cellSize * 0.65f
            for ((fx, fy) in finderOrigins) {
                val left = qrLeft + fx * cellSize
                val top = qrTop + fy * cellSize
                val ringRect = RectF(
                    left + cellSize * 0.5f,
                    top + cellSize * 0.5f,
                    left + cellSize * 6.5f,
                    top + cellSize * 6.5f
                )
                val innerRect = RectF(
                    left + cellSize * 2f,
                    top + cellSize * 2f,
                    left + cellSize * 5f,
                    top + cellSize * 5f
                )
                if (style.dotStyle == "square") {
                    canvas.drawRect(ringRect, finderStrokePaint)
                    canvas.drawRect(innerRect, finderFillPaint)
                } else {
                    canvas.drawRoundRect(ringRect, outerCorner, outerCorner, finderStrokePaint)
                    canvas.drawRoundRect(innerRect, innerCorner, innerCorner, finderFillPaint)
                }
            }
        }

        for (y in 0 until matrix.height) {
            for (x in 0 until matrix.width) {
                if (!matrix[x, y] || isFinderModule(x, y)) continue
                val cx = qrLeft + x * cellSize
                val cy = qrTop + y * cellSize
                when (style.dotStyle) {
                    "dots" -> {
                        canvas.drawCircle(
                            cx + cellSize / 2f,
                            cy + cellSize / 2f,
                            cellSize * 0.44f,
                            modulePaint
                        )
                    }
                    "rounded" -> {
                        canvas.drawRoundRect(
                            RectF(cx, cy, cx + cellSize, cy + cellSize),
                            cellSize * 0.28f,
                            cellSize * 0.28f,
                            modulePaint
                        )
                    }
                    else -> {
                        canvas.drawRect(cx, cy, cx + cellSize + 0.4f, cy + cellSize + 0.4f, modulePaint)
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

    fun generateQrSvg(
        qrContent: String,
        doorbellName: String,
        style: QrStyleConfig,
        widthPx: Int = 900,
        heightPx: Int = 1140
    ): String {
        fun escapeXml(text: String): String = text
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")

        fun colorToHex(colorInt: Int): String =
            String.format("#%06X", 0xFFFFFF and colorInt)

        val bgColor = colorToHex(parseColorSafe(style.bgColor, Color.WHITE))
        val fgColor = colorToHex(parseColorSafe(style.fgColor, Color.parseColor("#0F172A")))
        val accentColor = colorToHex(parseColorSafe(style.accentColor, Color.parseColor("#0D9488")))

        val cardBg = when (style.frameStyle) {
            "brass" -> "#18181B"
            "architectural" -> "#0F172A"
            "condominium" -> "#0F292E"
            else -> bgColor
        }
        val headerTextColor = if (style.frameStyle == "minimal") fgColor else "#FFFFFF"
        val borderColor = if (style.frameStyle == "brass") "#D97706" else accentColor

        val qrBoxSize = widthPx * 0.72f
        val qrLeft = (widthPx - qrBoxSize) / 2f
        val qrTop = 240f

        val hints = mapOf(
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.H,
            EncodeHintType.MARGIN to 2,
            EncodeHintType.CHARACTER_SET to "UTF-8"
        )
        val safeContent = qrContent.ifBlank { "timbreqr://qr/demo" }
        val matrix = QRCodeWriter().encode(safeContent, BarcodeFormat.QR_CODE, 0, 0, hints)
        val modules = matrix.width
        val cellSize = qrBoxSize / modules

        var minX = modules
        var minY = modules
        var maxX = -1
        var maxY = -1
        for (y in 0 until matrix.height) {
            for (x in 0 until matrix.width) {
                if (matrix[x, y]) {
                    if (x < minX) minX = x
                    if (y < minY) minY = y
                    if (x > maxX) maxX = x
                    if (y > maxY) maxY = y
                }
            }
        }

        fun isFinderModule(x: Int, y: Int): Boolean {
            if (maxX < 0) return false
            val inTopLeft = x in minX..(minX + 6) && y in minY..(minY + 6)
            val inTopRight = x in (maxX - 6)..maxX && y in minY..(minY + 6)
            val inBottomLeft = x in minX..(minX + 6) && y in (maxY - 6)..maxY
            return inTopLeft || inTopRight || inBottomLeft
        }

        val sb = StringBuilder()
        sb.appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
        sb.appendLine("""<svg xmlns="http://www.w3.org/2000/svg" width="$widthPx" height="$heightPx" viewBox="0 0 $widthPx $heightPx">""")
        sb.appendLine("""  <rect x="0" y="0" width="$widthPx" height="$heightPx" rx="56" ry="56" fill="$cardBg"/>""")
        sb.appendLine("""  <rect x="24" y="24" width="${widthPx - 48}" height="${heightPx - 48}" rx="42" ry="42" fill="none" stroke="$borderColor" stroke-width="10"/>""")
        sb.appendLine("""  <rect x="${widthPx * 0.2f}" y="64" width="${widthPx * 0.6f}" height="62" rx="31" ry="31" fill="$borderColor"/>""")
        sb.appendLine("""  <text x="${widthPx / 2f}" y="106" fill="#FFFFFF" font-family="sans-serif" font-size="30" font-weight="bold" text-anchor="middle" letter-spacing="4">${escapeXml(style.headerText.uppercase().take(24))}</text>""")
        sb.appendLine("""  <text x="${widthPx / 2f}" y="198" fill="$headerTextColor" font-family="sans-serif" font-size="48" font-weight="bold" text-anchor="middle">${escapeXml(doorbellName.take(26))}</text>""")
        sb.appendLine("""  <rect x="${qrLeft - 26f}" y="${qrTop - 26f}" width="${qrBoxSize + 52f}" height="${qrBoxSize + 52f}" rx="36" ry="36" fill="$bgColor"/>""")

        if (maxX >= 6 && maxY >= 6) {
            val finderOrigins = listOf(minX to minY, (maxX - 6) to minY, minX to (maxY - 6))
            val outerCorner = if (style.dotStyle == "square") 0f else cellSize * 1.15f
            val innerCorner = if (style.dotStyle == "square") 0f else cellSize * 0.65f
            for ((fx, fy) in finderOrigins) {
                val left = qrLeft + fx * cellSize
                val top = qrTop + fy * cellSize
                sb.appendLine("""  <rect x="${left + cellSize * 0.5f}" y="${top + cellSize * 0.5f}" width="${cellSize * 6f}" height="${cellSize * 6f}" rx="$outerCorner" ry="$outerCorner" fill="none" stroke="$accentColor" stroke-width="$cellSize"/>""")
                sb.appendLine("""  <rect x="${left + cellSize * 2f}" y="${top + cellSize * 2f}" width="${cellSize * 3f}" height="${cellSize * 3f}" rx="$innerCorner" ry="$innerCorner" fill="$accentColor"/>""")
            }
        }

        for (y in 0 until matrix.height) {
            for (x in 0 until matrix.width) {
                if (!matrix[x, y] || isFinderModule(x, y)) continue
                val cx = qrLeft + x * cellSize
                val cy = qrTop + y * cellSize
                when (style.dotStyle) {
                    "dots" -> sb.appendLine("""  <circle cx="${cx + cellSize / 2f}" cy="${cy + cellSize / 2f}" r="${cellSize * 0.44f}" fill="$fgColor"/>""")
                    "rounded" -> {
                        val r = cellSize * 0.28f
                        sb.appendLine("""  <rect x="$cx" y="$cy" width="$cellSize" height="$cellSize" rx="$r" ry="$r" fill="$fgColor"/>""")
                    }
                    else -> sb.appendLine("""  <rect x="$cx" y="$cy" width="${cellSize + 0.4f}" height="${cellSize + 0.4f}" fill="$fgColor"/>""")
                }
            }
        }

        sb.appendLine("""  <text x="${widthPx / 2f}" y="${qrTop + qrBoxSize + 104f}" fill="$headerTextColor" font-family="sans-serif" font-size="36" font-weight="bold" text-anchor="middle">${escapeXml(style.footerText.take(36))}</text>""")
        sb.appendLine("""  <text x="${widthPx / 2f}" y="${heightPx - 64f}" fill="$borderColor" font-family="monospace" font-size="24" font-weight="bold" text-anchor="middle">TIMBREQR • VIDEOLLAMADA INSTANTÁNEA</text>""")
        sb.appendLine("""</svg>""")
        return sb.toString()
    }

    suspend fun saveQrSvgLocally(
        context: Context,
        doorbellUuid: String,
        doorbellName: String,
        svgContent: String
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val safeId = doorbellUuid.replace(Regex("[^a-zA-Z0-9_-]"), "_")
            val baseDir = File(context.filesDir, "qr_exports").apply { mkdirs() }
            val outFile = File(baseDir, "qr_${safeId}.svg")
            require(outFile.canonicalPath.startsWith(baseDir.canonicalPath + File.separator))
            outFile.writeText(svgContent, Charsets.UTF_8)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, "TimbreQR_${doorbellName.take(20)}_$safeId.svg")
                    put(MediaStore.Downloads.MIME_TYPE, "image/svg+xml")
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/TimbreQR")
                }
                context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)?.let { uri ->
                    context.contentResolver.openOutputStream(uri)?.use { stream ->
                        stream.write(svgContent.toByteArray(Charsets.UTF_8))
                    }
                }
            }
            outFile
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
