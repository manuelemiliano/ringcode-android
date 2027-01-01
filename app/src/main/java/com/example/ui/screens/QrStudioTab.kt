package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.model.DoorbellDto
import com.example.data.model.QrStyleConfig
import com.example.qr.QrCodeStudioEngine
import com.example.ui.components.InfoBannerCard
import kotlinx.coroutines.launch

private data class AccentSwatch(val hex: String, val label: String, val color: Color)

private val AccentSwatches = listOf(
    AccentSwatch("#0D9488", "Esmeralda", Color(0xFF0D9488)),
    AccentSwatch("#D97706", "Latón", Color(0xFFD97706)),
    AccentSwatch("#2563EB", "Cobalto", Color(0xFF2563EB)),
    AccentSwatch("#0F172A", "Obsidiana", Color(0xFF0F172A)),
    AccentSwatch("#DC2626", "Carmesí", Color(0xFFDC2626)),
)

private val FrameStyles = listOf(
    "architectural" to "Arquitectónico",
    "brass" to "Placa Latón",
    "condominium" to "Condominio",
    "minimal" to "Minimalista",
)

private val DotStyles = listOf(
    "rounded" to "Redondeado",
    "square" to "Clásico",
    "dots" to "Puntos",
)

@Composable
fun QrStudioTab(
    doorbell: DoorbellDto,
    isOwner: Boolean,
    isBusy: Boolean,
    onSaveStyleToServer: (QrStyleConfig) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val initialStyle = doorbell.qrStyleConfig ?: QrStyleConfig()
    var style by remember(doorbell.uuid, initialStyle) { mutableStateOf(initialStyle) }
    var localStatus by remember { mutableStateOf<String?>(null) }

    val qrPayload = doorbell.qrUrl.ifBlank { "timbreqr://qr/${doorbell.qrHash.ifBlank { doorbell.uuid }}" }

    val renderedBitmap: Bitmap = remember(qrPayload, doorbell.name, style) {
        QrCodeStudioEngine.renderStyledQrCard(
            qrContent = qrPayload,
            doorbellName = doorbell.name,
            style = style
        )
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Live QR Plaque Preview
        Surface(
            shape = MaterialTheme.shapes.large,
            tonalElevation = 4.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Image(
                    bitmap = renderedBitmap.asImageBitmap(),
                    contentDescription = "Vista previa de código QR personalizado",
                    modifier = Modifier
                        .fillMaxWidth(0.76f)
                        .aspectRatio(900f / 1140f)
                        .clip(MaterialTheme.shapes.medium)
                )
                Text(
                    text = qrPayload,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        localStatus?.let { InfoBannerCard(text = it, isError = false) }

        // Export & Share Action Grid (RF-04)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            FilledTonalButton(
                onClick = {
                    scope.launch {
                        QrCodeStudioEngine.saveQrPngLocally(context, doorbell.uuid, doorbell.name, renderedBitmap).fold(
                            onSuccess = { localStatus = "PNG guardado en galería e interno: ${it.name}" },
                            onFailure = { localStatus = "No se pudo guardar el PNG." }
                        )
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("qr_save_png_button")
            ) {
                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("PNG")
            }

            FilledTonalButton(
                onClick = {
                    scope.launch {
                        val svg = QrCodeStudioEngine.generateQrSvg(qrPayload, doorbell.name, style)
                        QrCodeStudioEngine.saveQrSvgLocally(context, doorbell.uuid, doorbell.name, svg).fold(
                            onSuccess = { localStatus = "SVG guardado en Descargas/TimbreQR: ${it.name}" },
                            onFailure = { localStatus = "No se pudo guardar el SVG." }
                        )
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("qr_save_svg_button")
            ) {
                Icon(Icons.Rounded.Code, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("SVG")
            }

            FilledTonalButton(
                onClick = {
                    scope.launch {
                        QrCodeStudioEngine.exportPrintablePdf(context, doorbell.uuid, doorbell.name, renderedBitmap).fold(
                            onSuccess = { pdfFile ->
                                localStatus = "PDF imprimible listo: ${pdfFile.name}"
                                val shareIntent = QrCodeStudioEngine.buildShareIntent(
                                    context,
                                    pdfFile,
                                    "application/pdf",
                                    "Placa imprimible TimbreQR - ${doorbell.name}"
                                )
                                runCatching {
                                    context.startActivity(Intent.createChooser(shareIntent, "Imprimir o compartir PDF"))
                                }
                            },
                            onFailure = { localStatus = "No se pudo generar el PDF imprimible." }
                        )
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("qr_export_pdf_button")
            ) {
                Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("PDF")
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    clipboard?.setPrimaryClip(ClipData.newPlainText("URL del timbre QR", qrPayload))
                    localStatus = "URL copiada al portapapeles."
                },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("qr_copy_url_button")
            ) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Copiar URL")
            }

            OutlinedButton(
                onClick = {
                    scope.launch {
                        QrCodeStudioEngine.saveQrPngLocally(context, doorbell.uuid, doorbell.name, renderedBitmap).fold(
                            onSuccess = { pngFile ->
                                val shareIntent = QrCodeStudioEngine.buildShareIntent(
                                    context,
                                    pngFile,
                                    "image/png",
                                    "Código QR TimbreQR - ${doorbell.name}"
                                )
                                runCatching {
                                    context.startActivity(Intent.createChooser(shareIntent, "Compartir QR"))
                                }
                            },
                            onFailure = { localStatus = "Error al preparar archivo para compartir." }
                        )
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("qr_share_button")
            ) {
                Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Enviar")
            }
        }

        // Visual Customization Controls
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text("Personalización visual", style = MaterialTheme.typography.titleMedium)

                Text("Estilo de placa", style = MaterialTheme.typography.labelLarge)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(FrameStyles) { (key, label) ->
                        FilterChip(
                            selected = style.frameStyle == key,
                            onClick = { style = style.copy(frameStyle = key) },
                            label = { Text(label) }
                        )
                    }
                }

                Text("Módulos QR", style = MaterialTheme.typography.labelLarge)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(DotStyles) { (key, label) ->
                        FilterChip(
                            selected = style.dotStyle == key,
                            onClick = { style = style.copy(dotStyle = key) },
                            label = { Text(label) }
                        )
                    }
                }

                Text("Color de acento", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    AccentSwatches.forEach { swatch ->
                        val selected = style.accentColor.equals(swatch.hex, ignoreCase = true)
                        Surface(
                            shape = CircleShape,
                            border = BorderStroke(
                                width = if (selected) 3.dp else 1.dp,
                                color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline
                            ),
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable { style = style.copy(accentColor = swatch.hex) }
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .background(swatch.color)
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = style.headerText,
                    onValueChange = { style = style.copy(headerText = it) },
                    label = { Text("Encabezado de la placa") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = style.footerText,
                    onValueChange = { style = style.copy(footerText = it) },
                    label = { Text("Instrucción para visitante") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (isOwner) {
                    Button(
                        onClick = { onSaveStyleToServer(style) },
                        enabled = !isBusy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("qr_save_style_server_button")
                    ) {
                        Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Guardar diseño en servidor")
                    }
                }
            }
        }
    }
}
