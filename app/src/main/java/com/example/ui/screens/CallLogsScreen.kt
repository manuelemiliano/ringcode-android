package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CallMissed
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.example.data.local.CallLogEntity
import com.example.ui.components.InfoBannerCard
import com.example.ui.components.StatusPill
import com.example.ui.components.formatCallDuration
import com.example.ui.viewmodel.DoorbellsUiState
import java.io.File

private enum class LogFilter(val label: String) {
    ALL("Todas"),
    ANSWERED("Atendidas"),
    MISSED("Perdidas"),
    RECORDED("Con grabación")
}

@Composable
fun CallLogsScreen(
    logs: List<CallLogEntity>,
    uiState: DoorbellsUiState,
    onSyncAll: () -> Unit,
    onDownloadSnapshot: (callUuid: String, remoteUrl: String) -> Unit,
    onDeleteLog: (callUuid: String) -> Unit,
    onBlockCaller: (callerId: String, label: String, doorbellName: String) -> Unit = { _, _, _ -> }
) {
    val context = LocalContext.current
    var filter by remember { mutableStateOf(LogFilter.ALL) }
    var previewSnapshotPath by remember { mutableStateOf<Any?>(null) }

    val filtered = remember(logs, filter) {
        when (filter) {
            LogFilter.ALL -> logs
            LogFilter.ANSWERED -> logs.filter { it.status == "answered" }
            LogFilter.MISSED -> logs.filter { it.status == "missed" || it.status == "rejected" || it.status == "cancelled" }
            LogFilter.RECORDED -> logs.filter { !it.localRecordingPath.isNullOrBlank() }
        }
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 12.dp, top = 16.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Bitácora Local",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Historial en SQLite/Room, fotos descargadas y grabaciones MP4.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onSyncAll,
                    modifier = Modifier.testTag("logs_sync_button")
                ) {
                    Icon(Icons.Rounded.Sync, contentDescription = "Sincronizar bitácora con servidor")
                }
            }

            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(LogFilter.entries) { item ->
                    FilterChip(
                        selected = filter == item,
                        onClick = { filter = item },
                        label = { Text(item.label) }
                    )
                }
            }

            uiState.errorMessage?.let {
                InfoBannerCard(text = it, isError = true, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
            }
            uiState.feedbackMessage?.let {
                InfoBannerCard(text = it, isError = false, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
            }

            if (filtered.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            Icons.Rounded.History,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(44.dp)
                        )
                        Text("Sin registros en esta vista", style = MaterialTheme.typography.titleLarge)
                        Text(
                            "Las llamadas recibidas, fotos de visitantes y grabaciones locales aparecerán almacenadas en este dispositivo.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(filtered, key = { it.callUuid }) { log ->
                        CallLogItemCard(
                            log = log,
                            onViewSnapshot = { previewSnapshotPath = it },
                            onDownloadSnapshot = { url -> onDownloadSnapshot(log.callUuid, url) },
                            onPlayRecording = { path ->
                                val file = File(path)
                                if (file.exists()) {
                                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                                    val playIntent = Intent(Intent.ACTION_VIEW).apply {
                                        setDataAndType(uri, "video/mp4")
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    runCatching { context.startActivity(Intent.createChooser(playIntent, "Reproducir grabación")) }
                                }
                            },
                            onShareRecording = { path ->
                                val file = File(path)
                                if (file.exists()) {
                                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "video/mp4"
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    runCatching { context.startActivity(Intent.createChooser(shareIntent, "Compartir grabación")) }
                                }
                            },
                            onDelete = { onDeleteLog(log.callUuid) },
                            onBlock = log.callerId?.let { cid ->
                                {
                                    onBlockCaller(
                                        cid,
                                        log.callerLabel ?: "Visitante",
                                        log.doorbellName
                                    )
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    previewSnapshotPath?.let { model ->
        AlertDialog(
            onDismissRequest = { previewSnapshotPath = null },
            title = { Text("Fotografía del visitante") },
            text = {
                AsyncImage(
                    model = model,
                    contentDescription = "Fotografía del visitante",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(4f / 4f)
                        .clip(MaterialTheme.shapes.medium)
                )
            },
            confirmButton = {
                TextButton(onClick = { previewSnapshotPath = null }) {
                    Text("Cerrar")
                }
            }
        )
    }
}

@Composable
private fun CallLogItemCard(
    log: CallLogEntity,
    onViewSnapshot: (Any) -> Unit,
    onDownloadSnapshot: (String) -> Unit,
    onPlayRecording: (String) -> Unit,
    onShareRecording: (String) -> Unit,
    onDelete: () -> Unit,
    onBlock: (() -> Unit)? = null
) {
    val localSnapFile = log.localSnapshotPath?.let { File(it) }?.takeIf { it.exists() }
    val snapModel: Any? = localSnapFile ?: log.remoteSnapshotUrl
    val hasRecording = log.localRecordingPath?.let { File(it).exists() } == true

    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("call_log_${log.callUuid}")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (snapModel != null) {
                    AsyncImage(
                        model = snapModel,
                        contentDescription = "Foto del visitante",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(62.dp)
                            .clip(MaterialTheme.shapes.medium)
                            .clickable { onViewSnapshot(snapModel) }
                    )
                } else {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.size(62.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (log.status == "answered") Icons.Rounded.Videocam else Icons.Rounded.CallMissed,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = log.doorbellName + (log.unitLabel?.let { " • $it" }.orEmpty()),
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = log.startedAt.replace("T", " "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        val (statusLabel, bg, fg) = when (log.status) {
                            "answered" -> Triple(
                                "Atendida (${formatCallDuration(log.durationSeconds)})",
                                MaterialTheme.colorScheme.primaryContainer,
                                MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            "rejected" -> Triple(
                                "Silenciada",
                                MaterialTheme.colorScheme.surfaceVariant,
                                MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            else -> Triple(
                                "Perdida",
                                MaterialTheme.colorScheme.errorContainer,
                                MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                        StatusPill(text = statusLabel, containerColor = bg, contentColor = fg)
                        if (hasRecording) {
                            StatusPill(
                                text = "MP4 Local",
                                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                    }
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        Icons.Rounded.Delete,
                        contentDescription = "Eliminar registro local",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            log.answeredByName?.let {
                Text(
                    text = "Atendida en exclusiva por: $it",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (localSnapFile == null && !log.remoteSnapshotUrl.isNullOrBlank()) {
                    OutlinedButton(
                        onClick = { onDownloadSnapshot(log.remoteSnapshotUrl) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Guardar foto")
                    }
                }
                if (hasRecording && log.localRecordingPath != null) {
                    FilledTonalButton(
                        onClick = { onPlayRecording(log.localRecordingPath) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Ver video")
                    }
                    OutlinedButton(
                        onClick = { onShareRecording(log.localRecordingPath) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Compartir")
                    }
                }
                if (onBlock != null) {
                    OutlinedButton(
                        onClick = onBlock,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Block, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Bloquear")
                    }
                }
            }
        }
    }
}
