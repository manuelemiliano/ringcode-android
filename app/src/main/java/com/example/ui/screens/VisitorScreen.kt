package com.example.ui.screens

import android.Manifest
import android.content.Context
import android.graphics.ImageFormat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Apartment
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.example.ui.components.InfoBannerCard
import com.example.ui.components.StatusPill
import com.example.ui.components.fetchCurrentForegroundLocation
import com.example.ui.theme.CrimsonAlert
import com.example.ui.viewmodel.VisitorUiState
import com.google.zxing.BinaryBitmap
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import java.io.File
import java.util.concurrent.Executors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VisitorScreen(
    visitorState: VisitorUiState,
    onBack: () -> Unit,
    onResolveQr: (String) -> Unit,
    onSelectUnit: (String, String) -> Unit,
    onUpdateLocation: (Double, Double) -> Unit,
    onSetSnapshot: (String) -> Unit,
    onInitiateCall: () -> Unit,
    onCancelRing: () -> Unit,
    onReset: () -> Unit
) {
    BackHandler {
        onCancelRing()
        onBack()
    }

    val context = LocalContext.current
    var manualQrInput by remember { mutableStateOf(visitorState.qrHash) }
    var scannerActive by remember { mutableStateOf(false) }
    var snapshotCameraActive by remember { mutableStateOf(false) }
    var localHint by remember { mutableStateOf<String?>(null) }

    val cameraPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            if (visitorState.qrDetails == null) scannerActive = true else snapshotCameraActive = true
        } else {
            localHint = "Se requiere permiso de cámara para escanear QR o tomar foto del visitante."
        }
    }

    val locationPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        if (perms[Manifest.permission.ACCESS_FINE_LOCATION] == true || perms[Manifest.permission.ACCESS_COARSE_LOCATION] == true) {
            fetchCurrentForegroundLocation(
                context = context,
                onResult = { la, lo ->
                    onUpdateLocation(la, lo)
                    localHint = "Ubicación verificada para geovalla."
                },
                onError = { localHint = it }
            )
        } else {
            localHint = "Permiso de ubicación necesario para validar la geovalla."
        }
    }

    val callAudioCameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        onInitiateCall()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Modo Visitante (QR)") },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            onCancelRing()
                            onBack()
                        },
                        modifier = Modifier.testTag("visitor_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Volver")
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 640.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                visitorState.errorMessage?.let { InfoBannerCard(text = it, isError = true) }
                localHint?.let { InfoBannerCard(text = it, isError = false) }

                if (visitorState.isRingingResident) {
                    // Ringing resident overlay card
                    Surface(
                        shape = MaterialTheme.shapes.extraLarge,
                        color = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                            Text(
                                text = "Timbrando a ${visitorState.qrDetails?.name ?: "residente"}...",
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onSecondary
                            )
                            visitorState.selectedUnitLabel?.let {
                                Text(
                                    text = "Unidad: $it",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSecondary.copy(alpha = 0.85f)
                                )
                            }
                            Text(
                                text = "Todos los dispositivos vinculados están sonando. En cuanto contesten iniciará la videollamada.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondary.copy(alpha = 0.75f)
                            )
                            Button(
                                onClick = onCancelRing,
                                colors = ButtonDefaults.buttonColors(containerColor = CrimsonAlert),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                                    .testTag("visitor_cancel_call_button")
                            ) {
                                Icon(Icons.Rounded.CallEnd, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Cancelar timbrado")
                            }
                        }
                    }
                } else if (visitorState.qrDetails == null) {
                    // Step 1: Scan QR or enter hash/URL manually
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 2.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Text("Escanea el código QR del timbre", style = MaterialTheme.typography.titleLarge)
                            Text(
                                "Apunta tu cámara al QR en la puerta o ingresa el código/enlace del timbre.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            if (scannerActive) {
                                CameraQrScannerView(
                                    onQrDetected = { decoded ->
                                        scannerActive = false
                                        manualQrInput = decoded
                                        onResolveQr(decoded)
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(1f)
                                        .clip(MaterialTheme.shapes.medium)
                                )
                                OutlinedButton(
                                    onClick = { scannerActive = false },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Cerrar cámara")
                                }
                            } else {
                                FilledTonalButton(
                                    onClick = { cameraPermLauncher.launch(Manifest.permission.CAMERA) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(52.dp)
                                        .testTag("visitor_open_scanner_button")
                                ) {
                                    Icon(Icons.Rounded.QrCodeScanner, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Abrir escáner de cámara QR")
                                }
                            }

                            OutlinedTextField(
                                value = manualQrInput,
                                onValueChange = { manualQrInput = it },
                                label = { Text("Hash o URL del QR") },
                                placeholder = { Text("Ej. qr_casa_norte o https://.../qr/abc123") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("visitor_qr_hash_input")
                            )

                            Button(
                                onClick = { onResolveQr(manualQrInput) },
                                enabled = !visitorState.isResolvingQr && manualQrInput.isNotBlank(),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("visitor_resolve_qr_button")
                            ) {
                                if (visitorState.isResolvingQr) {
                                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(Icons.Rounded.Search, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Consultar timbre")
                                }
                            }
                        }
                    }
                } else {
                    // Step 2: Resolved QR Info -> Pause / Condo directory / Geofence / Snapshot / Call
                    val qr = visitorState.qrDetails
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 2.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(qr.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                                    Text(
                                        if (qr.type == "condominium") "Condominio • Directorio de unidades" else "Timbre Individual",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                OutlinedButton(onClick = onReset) {
                                    Text("Otro QR")
                                }
                            }

                            if (qr.isPaused) {
                                Surface(
                                    shape = MaterialTheme.shapes.medium,
                                    color = MaterialTheme.colorScheme.tertiaryContainer,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(16.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.PauseCircle,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.tertiary,
                                            modifier = Modifier.size(32.dp)
                                        )
                                        Column {
                                            Text(
                                                "Timbre en Modo Pausa",
                                                style = MaterialTheme.typography.titleMedium,
                                                color = MaterialTheme.colorScheme.onTertiaryContainer
                                            )
                                            Text(
                                                qr.pauseMessage ?: "No disponible temporalmente.",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onTertiaryContainer
                                            )
                                        }
                                    }
                                }
                            } else {
                                // Condo unit selection (RF-03: unit labels only, zero personal data!)
                                if (qr.type == "condominium") {
                                    Text("Selecciona el número interior:", style = MaterialTheme.typography.titleSmall)
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        qr.units.forEach { unit ->
                                            val selected = visitorState.selectedUnitUuid == unit.unitUuid
                                            Surface(
                                                shape = MaterialTheme.shapes.medium,
                                                color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                                border = BorderStroke(
                                                    width = if (selected) 2.dp else 1.dp,
                                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                                ),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(MaterialTheme.shapes.medium)
                                                    .clickable { onSelectUnit(unit.unitUuid, unit.unitLabel) }
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                                        Icon(Icons.Rounded.Apartment, contentDescription = null)
                                                        Spacer(Modifier.width(10.dp))
                                                        Text(unit.unitLabel, style = MaterialTheme.typography.titleMedium)
                                                    }
                                                    if (selected) {
                                                        Icon(
                                                            Icons.Rounded.CheckCircle,
                                                            contentDescription = "Seleccionado",
                                                            tint = MaterialTheme.colorScheme.primary
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                // Geofence verification (RF-05)
                                if (qr.geofenceEnabled) {
                                    val within = visitorState.computedDistanceMeters?.let { it <= qr.radiusMeters }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("Geovalla (${qr.radiusMeters} m)", style = MaterialTheme.typography.titleSmall)
                                        if (within != null) {
                                            StatusPill(
                                                text = if (within) "Dentro (${visitorState.computedDistanceMeters}m)" else "Fuera (${visitorState.computedDistanceMeters}m)",
                                                containerColor = if (within) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.errorContainer,
                                                contentColor = if (within) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onErrorContainer
                                            )
                                        }
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            locationPermLauncher.launch(
                                                arrayOf(
                                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                                    Manifest.permission.ACCESS_COARSE_LOCATION
                                                )
                                            )
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(Icons.Rounded.MyLocation, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text("Verificar mi ubicación GPS")
                                    }
                                }

                                // Visitor Snapshot Capture (RF-08)
                                Text("Foto de identificación para el residente", style = MaterialTheme.typography.titleSmall)
                                if (snapshotCameraActive) {
                                    VisitorSnapshotCamera(
                                        onCaptured = { file ->
                                            snapshotCameraActive = false
                                            onSetSnapshot(file.absolutePath)
                                        },
                                        onCancel = { snapshotCameraActive = false }
                                    )
                                } else {
                                    visitorState.capturedSnapshotPath?.let { path ->
                                        AsyncImage(
                                            model = File(path),
                                            contentDescription = "Foto del visitante capturada",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(180.dp)
                                                .clip(MaterialTheme.shapes.medium)
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = { cameraPermLauncher.launch(Manifest.permission.CAMERA) },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                    ) {
                                        Icon(Icons.Rounded.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            if (visitorState.capturedSnapshotPath != null) "Tomar foto nuevamente"
                                            else "Tomar foto previa (RF-08)"
                                        )
                                    }
                                }

                                Button(
                                    onClick = {
                                        callAudioCameraLauncher.launch(
                                            arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
                                        )
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(54.dp)
                                        .testTag("visitor_ring_doorbell_button")
                                ) {
                                    Icon(Icons.Rounded.NotificationsActive, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Tocar timbre (Videollamada)", style = MaterialTheme.typography.titleMedium)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CameraQrScannerView(
    onQrDetected: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val executor = remember { Executors.newSingleThreadExecutor() }
    val reader = remember { MultiFormatReader() }
    var delivered by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose { executor.shutdown() }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            val previewView = PreviewView(ctx)
            val providerFuture = ProcessCameraProvider.getInstance(ctx)
            providerFuture.addListener({
                val provider = providerFuture.get()
                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                analysis.setAnalyzer(executor) { image ->
                    try {
                        if (!delivered && image.format == ImageFormat.YUV_420_888) {
                            val buffer = image.planes[0].buffer
                            val bytes = ByteArray(buffer.remaining())
                            buffer.get(bytes)
                            val source = PlanarYUVLuminanceSource(
                                bytes, image.width, image.height, 0, 0, image.width, image.height, false
                            )
                            val bitmap = BinaryBitmap(HybridBinarizer(source))
                            val result = runCatching { reader.decodeWithState(bitmap) }.getOrNull()
                            if (result != null && !result.text.isNullOrBlank()) {
                                delivered = true
                                ContextCompat.getMainExecutor(ctx).execute {
                                    onQrDetected(result.text)
                                }
                            }
                        }
                    } finally {
                        reader.reset()
                        image.close()
                    }
                }
                runCatching {
                    provider.unbindAll()
                    provider.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        analysis
                    )
                }
            }, ContextCompat.getMainExecutor(ctx))
            previewView
        }
    )
}

@Composable
private fun VisitorSnapshotCamera(
    onCaptured: (File) -> Unit,
    onCancel: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val imageCapture = remember { ImageCapture.Builder().build() }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        AndroidView(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(4f / 3f)
                .clip(MaterialTheme.shapes.medium),
            factory = { ctx ->
                val previewView = PreviewView(ctx)
                val providerFuture = ProcessCameraProvider.getInstance(ctx)
                providerFuture.addListener({
                    val provider = providerFuture.get()
                    val preview = Preview.Builder().build().also {
                        it.surfaceProvider = previewView.surfaceProvider
                    }
                    val selector = if (provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)) {
                        CameraSelector.DEFAULT_FRONT_CAMERA
                    } else {
                        CameraSelector.DEFAULT_BACK_CAMERA
                    }
                    runCatching {
                        provider.unbindAll()
                        provider.bindToLifecycle(lifecycleOwner, selector, preview, imageCapture)
                    }
                }, ContextCompat.getMainExecutor(ctx))
                previewView
            }
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f)) {
                Text("Cancelar")
            }
            Button(
                onClick = {
                    val outFile = createTempVisitorSnapshotFile(context)
                    val options = ImageCapture.OutputFileOptions.Builder(outFile).build()
                    imageCapture.takePicture(
                        options,
                        ContextCompat.getMainExecutor(context),
                        object : ImageCapture.OnImageSavedCallback {
                            override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                                onCaptured(outFile)
                            }
                            override fun onError(exception: ImageCaptureException) {
                                onCancel()
                            }
                        }
                    )
                },
                modifier = Modifier.weight(1f)
            ) {
                Text("Capturar foto")
            }
        }
    }
}

private fun createTempVisitorSnapshotFile(context: Context): File {
    val dir = File(context.cacheDir, "visitor_snaps").apply { mkdirs() }
    return File(dir, "snap_${System.currentTimeMillis()}.jpg")
}
