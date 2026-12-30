package com.example.ui.components

import android.annotation.SuppressLint
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apartment
import androidx.compose.material.icons.rounded.Business
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.remote.ReverbConnectionState
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource

data class AssetCategoryOption(
    val key: String,
    val label: String,
    val icon: ImageVector
)

val AssetCategories = listOf(
    AssetCategoryOption("house", "Casa", Icons.Rounded.Home),
    AssetCategoryOption("apartment", "Depto", Icons.Rounded.Apartment),
    AssetCategoryOption("office", "Oficina", Icons.Rounded.Business),
    AssetCategoryOption("vehicle", "Vehículo", Icons.Rounded.DirectionsCar),
    AssetCategoryOption("object", "Objeto", Icons.Rounded.Inventory2),
    AssetCategoryOption("flyer", "Volante", Icons.Rounded.Campaign),
)

fun assetCategoryInfo(key: String): AssetCategoryOption =
    AssetCategories.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: AssetCategories.first()

@Composable
fun StatusPill(
    text: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    leadingDotColor: Color? = null
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = containerColor
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (leadingDotColor != null) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(leadingDotColor)
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                color = contentColor,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
fun ReverbStatusBadge(state: ReverbConnectionState, modifier: Modifier = Modifier) {
    val (label, bg, fg, dot) = when (state) {
        ReverbConnectionState.CONNECTED -> Quad(
            "Reverb en línea",
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer,
            MaterialTheme.colorScheme.primary
        )
        ReverbConnectionState.CONNECTING -> Quad(
            "Conectando WS...",
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer,
            MaterialTheme.colorScheme.tertiary
        )
        ReverbConnectionState.ERROR -> Quad(
            "WS desconectado",
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer,
            MaterialTheme.colorScheme.error
        )
        ReverbConnectionState.DISCONNECTED -> Quad(
            "Sin conexión WS",
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.onSurfaceVariant,
            MaterialTheme.colorScheme.outline
        )
    }
    StatusPill(
        text = label,
        containerColor = bg,
        contentColor = fg,
        leadingDotColor = dot,
        modifier = modifier
    )
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

@Composable
fun SectionHeader(title: String, subtitle: String? = null, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground
        )
        if (!subtitle.isNullOrBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun ServerConfigDialog(
    initialApiUrl: String,
    initialReverbUrl: String,
    onDismiss: () -> Unit,
    onSave: (apiUrl: String, reverbUrl: String) -> Unit
) {
    var apiUrl by remember(initialApiUrl) { mutableStateOf(initialApiUrl) }
    var reverbUrl by remember(initialReverbUrl) { mutableStateOf(initialReverbUrl) }
    var validationError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Servidor Laravel API y Reverb",
                style = MaterialTheme.typography.headlineSmall
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Configura la URL base del backend REST (/api/v1/) y el endpoint WebSocket de Laravel Reverb.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = apiUrl,
                    onValueChange = {
                        apiUrl = it
                        validationError = null
                    },
                    label = { Text("URL Base API REST") },
                    placeholder = { Text("http://192.168.16.197/api/v1/") },
                    singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        keyboardType = androidx.compose.ui.text.input.KeyboardType.Uri,
                        autoCorrectEnabled = false
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("server_api_url_input")
                )
                OutlinedTextField(
                    value = reverbUrl,
                    onValueChange = {
                        reverbUrl = it
                        validationError = null
                    },
                    label = { Text("URL WebSocket Reverb") },
                    placeholder = { Text("ws://192.168.16.197:8080/app/clave") },
                    singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        keyboardType = androidx.compose.ui.text.input.KeyboardType.Uri,
                        autoCorrectEnabled = false
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("server_reverb_url_input")
                )
                validationError?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val validApi = com.example.data.local.SessionStore.normalizeHttpUrl(apiUrl)
                    val validWs = com.example.data.local.SessionStore.normalizeWsUrl(reverbUrl)
                    when {
                        validApi == null -> validationError = "URL de API inválida. Usa http:// o https:// (ej. http://192.168.16.197/api/v1)"
                        validWs == null -> validationError = "URL de Reverb inválida. Usa ws:// o wss://"
                        else -> onSave(validApi, validWs)
                    }
                },
                modifier = Modifier.testTag("server_config_save_button")
            ) {
                Text("Guardar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar")
            }
        }
    )
}

@Composable
fun InfoBannerCard(
    text: String,
    isError: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = if (isError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer,
        border = BorderStroke(
            1.dp,
            if (isError) MaterialTheme.colorScheme.error.copy(alpha = 0.35f)
            else MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
        )
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = if (isError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
        )
    }
}

@SuppressLint("MissingPermission")
fun fetchCurrentForegroundLocation(
    context: Context,
    onResult: (lat: Double, lng: Double) -> Unit,
    onError: (String) -> Unit
) {
    val client = LocationServices.getFusedLocationProviderClient(context)
    val tokenSource = CancellationTokenSource()
    client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, tokenSource.token)
        .addOnSuccessListener { location ->
            if (location != null) {
                onResult(location.latitude, location.longitude)
            } else {
                client.lastLocation
                    .addOnSuccessListener { last ->
                        if (last != null) {
                            onResult(last.latitude, last.longitude)
                        } else {
                            onError("No se pudo obtener ubicación GPS. Verifica que el GPS esté encendido.")
                        }
                    }
                    .addOnFailureListener {
                        onError("Error al obtener ubicación GPS.")
                    }
            }
        }
        .addOnFailureListener {
            onError("No se pudo consultar el GPS del dispositivo.")
        }
}

fun formatCallDuration(seconds: Int): String {
    val mins = seconds / 60
    val secs = seconds % 60
    return String.format("%02d:%02d", mins, secs)
}
