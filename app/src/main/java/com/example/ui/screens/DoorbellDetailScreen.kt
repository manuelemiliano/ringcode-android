package com.example.ui.screens

import android.Manifest
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.PersonRemove
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.CondoUnitDto
import com.example.data.model.DoorbellDto
import com.example.data.model.InviteCodeResponse
import com.example.data.model.MemberDto
import com.example.data.model.QrStyleConfig
import com.example.ui.components.InfoBannerCard
import com.example.ui.components.StatusPill
import com.example.ui.components.fetchCurrentForegroundLocation
import com.example.ui.theme.MonoFontFamily
import com.example.ui.viewmodel.DoorbellsUiState
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

private enum class DetailTab(val label: String) {
    QR("Estudio QR"),
    PAUSE("Pausa"),
    GEOFENCE("Geovalla"),
    UNITS("Unidades"),
    MEMBERS("Miembros")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DoorbellDetailScreen(
    doorbellUuid: String,
    uiState: DoorbellsUiState,
    currentUserId: Long,
    onLoad: (String) -> Unit,
    onBack: () -> Unit,
    onSaveQrStyle: (DoorbellDto, QrStyleConfig) -> Unit,
    onSaveGeofence: (DoorbellDto, Boolean, Double?, Double?, Int) -> Unit,
    onPauseDoorbell: (String, String, String?, String) -> Unit,
    onResumeDoorbell: (String) -> Unit,
    onDeleteDoorbell: (String) -> Unit,
    onCreateUnit: (String, String, String) -> Unit,
    onDeleteUnit: (String, String) -> Unit,
    onInviteEmail: (String, String) -> Unit,
    onGenerateInviteCode: (String) -> Unit,
    onRemoveMember: (String, Long) -> Unit
) {
    BackHandler(onBack = onBack)

    LaunchedEffect(doorbellUuid) {
        onLoad(doorbellUuid)
    }

    val doorbell = uiState.selectedDoorbell
    val isOwner = doorbell?.role == "owner"
    val isCondo = doorbell?.type == "condominium"

    val availableTabs = remember(isCondo) {
        if (isCondo) {
            listOf(DetailTab.QR, DetailTab.PAUSE, DetailTab.GEOFENCE, DetailTab.UNITS, DetailTab.MEMBERS)
        } else {
            listOf(DetailTab.QR, DetailTab.PAUSE, DetailTab.GEOFENCE, DetailTab.MEMBERS)
        }
    }
    var selectedTab by remember(doorbellUuid) { mutableStateOf(DetailTab.QR) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = doorbell?.name ?: "Detalle del timbre",
                            style = MaterialTheme.typography.titleLarge
                        )
                        if (doorbell != null) {
                            Text(
                                text = if (isCondo) "Condominio • QR Maestro" else "Timbre Individual",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("doorbell_detail_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Volver")
                    }
                },
                actions = {
                    if (isOwner && doorbell != null) {
                        IconButton(
                            onClick = { showDeleteConfirm = true },
                            modifier = Modifier.testTag("doorbell_delete_button")
                        ) {
                            Icon(
                                Icons.Rounded.Delete,
                                contentDescription = "Eliminar timbre",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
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
                    .widthIn(max = 760.dp)
            ) {
                if (uiState.isBusy) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }

                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(availableTabs) { tab ->
                        FilterChip(
                            selected = selectedTab == tab,
                            onClick = { selectedTab = tab },
                            label = { Text(tab.label) },
                            modifier = Modifier.testTag("detail_tab_${tab.name.lowercase()}")
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    uiState.errorMessage?.let { InfoBannerCard(text = it, isError = true) }
                    uiState.feedbackMessage?.let { InfoBannerCard(text = it, isError = false) }

                    if (doorbell != null) {
                        when (selectedTab) {
                            DetailTab.QR -> QrStudioTab(
                                doorbell = doorbell,
                                isOwner = isOwner,
                                isBusy = uiState.isBusy,
                                onSaveStyleToServer = { newStyle -> onSaveQrStyle(doorbell, newStyle) }
                            )
                            DetailTab.PAUSE -> PauseControlTab(
                                doorbell = doorbell,
                                isOwner = isOwner,
                                isBusy = uiState.isBusy,
                                onPause = { preset, customUntil, msg ->
                                    onPauseDoorbell(doorbell.uuid, preset, customUntil, msg)
                                },
                                onResume = { onResumeDoorbell(doorbell.uuid) }
                            )
                            DetailTab.GEOFENCE -> GeofenceControlTab(
                                doorbell = doorbell,
                                isOwner = isOwner,
                                isBusy = uiState.isBusy,
                                onSave = { enabled, lat, lng, radius ->
                                    onSaveGeofence(doorbell, enabled, lat, lng, radius)
                                }
                            )
                            DetailTab.UNITS -> CondoUnitsTab(
                                units = uiState.units,
                                isOwner = isOwner,
                                isBusy = uiState.isBusy,
                                onCreateUnit = { label, email -> onCreateUnit(doorbell.uuid, label, email) },
                                onDeleteUnit = { unitUuid -> onDeleteUnit(doorbell.uuid, unitUuid) }
                            )
                            DetailTab.MEMBERS -> MembersTab(
                                members = uiState.members,
                                generatedCode = uiState.generatedInviteCode,
                                isOwner = isOwner,
                                currentUserId = currentUserId,
                                isBusy = uiState.isBusy,
                                onInviteEmail = { email -> onInviteEmail(doorbell.uuid, email) },
                                onGenerateCode = { onGenerateInviteCode(doorbell.uuid) },
                                onRemoveMember = { userId -> onRemoveMember(doorbell.uuid, userId) }
                            )
                        }
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }

    if (showDeleteConfirm && doorbell != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("¿Eliminar timbre y revocar QR?") },
            text = {
                Text("Se eliminará «${doorbell.name}» permanentemente y su código QR dejará de funcionar.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        onDeleteDoorbell(doorbell.uuid)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Eliminar")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("Cancelar")
                }
            }
        )
    }
}

@Composable
private fun PauseControlTab(
    doorbell: DoorbellDto,
    isOwner: Boolean,
    isBusy: Boolean,
    onPause: (preset: String, pausedUntil: String?, message: String) -> Unit,
    onResume: () -> Unit
) {
    val presets = listOf(
        "2h" to "2 horas",
        "8h" to "8 horas",
        "1w" to "1 semana",
        "indefinite" to "Indefinido",
        "custom" to "Personalizado"
    )
    val context = LocalContext.current
    var selectedPreset by remember { mutableStateOf("2h") }
    var customIsoDate by remember { mutableStateOf("") }
    var customDisplayDate by remember { mutableStateOf("") }
    var pauseMessage by remember(doorbell.pauseMessage) {
        mutableStateOf(doorbell.pauseMessage ?: "No estamos disponibles en este momento. Por favor deja el paquete en caseta.")
    }

    val openDateTimePicker = {
        val initialCal = Calendar.getInstance().apply {
            add(Calendar.HOUR_OF_DAY, 2)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        DatePickerDialog(
            context,
            { _, year, month, dayOfMonth ->
                TimePickerDialog(
                    context,
                    { _, hourOfDay, minute ->
                        val pickedCal = Calendar.getInstance().apply {
                            set(Calendar.YEAR, year)
                            set(Calendar.MONTH, month)
                            set(Calendar.DAY_OF_MONTH, dayOfMonth)
                            set(Calendar.HOUR_OF_DAY, hourOfDay)
                            set(Calendar.MINUTE, minute)
                            set(Calendar.SECOND, 0)
                            set(Calendar.MILLISECOND, 0)
                        }
                        val isoFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
                            timeZone = TimeZone.getTimeZone("UTC")
                        }
                        customIsoDate = isoFormat.format(pickedCal.time)
                        customDisplayDate = formatIsoDateHuman(customIsoDate)
                    },
                    initialCal.get(Calendar.HOUR_OF_DAY),
                    initialCal.get(Calendar.MINUTE),
                    DateFormat.is24HourFormat(context)
                ).show()
            },
            initialCal.get(Calendar.YEAR),
            initialCal.get(Calendar.MONTH),
            initialCal.get(Calendar.DAY_OF_MONTH)
        ).apply {
            datePicker.minDate = System.currentTimeMillis() - 1000L
        }.show()
    }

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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Modo Pausa (RF-12)", style = MaterialTheme.typography.titleMedium)
                StatusPill(
                    text = if (doorbell.isPaused) "Pausado" else "Activo",
                    containerColor = if (doorbell.isPaused) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.primaryContainer,
                    contentColor = if (doorbell.isPaused) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onPrimaryContainer
                )
            }

            if (doorbell.isPaused) {
                Text(
                    text = "Mensaje visible al visitante: «${doorbell.pauseMessage ?: "No disponible"}»",
                    style = MaterialTheme.typography.bodyMedium
                )
                doorbell.pausedUntil?.let {
                    Text(
                        text = "Hasta: ${formatIsoDateHuman(it)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (isOwner) {
                    Button(
                        onClick = onResume,
                        enabled = !isBusy && (selectedPreset != "custom" || customIsoDate.isNotBlank()),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("resume_doorbell_button")
                    ) {
                        Icon(Icons.Rounded.PlayCircle, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Reactivar timbre ahora")
                    }
                }
            }

            Text("Duración de pausa", style = MaterialTheme.typography.labelLarge)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(presets) { (key, label) ->
                    FilterChip(
                        selected = selectedPreset == key,
                        onClick = {
                            selectedPreset = key
                            if (key == "custom" && customIsoDate.isBlank()) {
                                openDateTimePicker()
                            }
                        },
                        label = { Text(label) }
                    )
                }
            }

            if (selectedPreset == "custom") {
                Box(modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = customDisplayDate,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Fecha y hora límite") },
                        placeholder = { Text("Toca para seleccionar fecha y hora") },
                        trailingIcon = {
                            Icon(
                                Icons.Rounded.CalendarMonth,
                                contentDescription = "Seleccionar fecha y hora"
                            )
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .clickable(onClick = openDateTimePicker)
                    )
                }
            }

            OutlinedTextField(
                value = pauseMessage,
                onValueChange = { pauseMessage = it },
                label = { Text("Mensaje visible al visitante al escanear el QR") },
                minLines = 2,
                maxLines = 4,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pause_message_input")
            )

            if (isOwner) {
                FilledTonalButton(
                    onClick = {
                        onPause(
                            selectedPreset,
                            if (selectedPreset == "custom") customIsoDate.trim().ifBlank { null } else null,
                            pauseMessage
                        )
                    },
                    enabled = !isBusy && (selectedPreset != "custom" || customIsoDate.isNotBlank()),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("activate_pause_button")
                ) {
                    Icon(Icons.Rounded.PauseCircle, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Activar Modo Pausa")
                }
            }
        }
    }
}

@Composable
private fun GeofenceControlTab(
    doorbell: DoorbellDto,
    isOwner: Boolean,
    isBusy: Boolean,
    onSave: (Boolean, Double?, Double?, Int) -> Unit
) {
    val context = LocalContext.current
    var enabled by remember(doorbell.uuid, doorbell.geofenceEnabled) { mutableStateOf(doorbell.geofenceEnabled) }
    var lat by remember(doorbell.uuid, doorbell.lat) { mutableStateOf(doorbell.lat) }
    var lng by remember(doorbell.uuid, doorbell.lng) { mutableStateOf(doorbell.lng) }
    var radius by remember(doorbell.uuid, doorbell.radiusMeters) { mutableFloatStateOf(doorbell.radiusMeters.coerceIn(50, 500).toFloat()) }
    var gpsMsg by remember { mutableStateOf<String?>(null) }

    val locLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        if (perms[Manifest.permission.ACCESS_FINE_LOCATION] == true || perms[Manifest.permission.ACCESS_COARSE_LOCATION] == true) {
            gpsMsg = "Buscando señal GPS..."
            fetchCurrentForegroundLocation(
                context = context,
                onResult = { la, lo ->
                    lat = la
                    lng = lo
                    gpsMsg = "Coordenadas actualizadas correctamente."
                },
                onError = { gpsMsg = it }
            )
        } else {
            gpsMsg = "Permiso de ubicación necesario para capturar la geovalla."
        }
    }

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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Geovalla física (RF-05)", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Valida que el visitante esté físicamente frente al timbre.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = enabled,
                    onCheckedChange = { if (isOwner) enabled = it },
                    enabled = isOwner
                )
            }

            Text(
                text = "Radio de tolerancia: ${radius.roundToInt()} metros (mínimo recomendado 50–100 m)",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
            )
            Slider(
                value = radius,
                onValueChange = { if (isOwner) radius = it },
                valueRange = 50f..500f,
                steps = 17,
                enabled = isOwner && enabled
            )

            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text("Coordenadas registradas", style = MaterialTheme.typography.labelMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (lat != null && lng != null) {
                            "Lat: ${String.format("%.6f", lat)}   Lng: ${String.format("%.6f", lng)}"
                        } else {
                            "Sin coordenadas asignadas aún"
                        },
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily)
                    )
                }
            }

            gpsMsg?.let { InfoBannerCard(text = it, isError = false) }

            if (isOwner) {
                OutlinedButton(
                    onClick = {
                        locLauncher.launch(
                            arrayOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION
                            )
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Icon(Icons.Rounded.MyLocation, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Usar mi ubicación GPS actual")
                }

                Button(
                    onClick = { onSave(enabled, lat, lng, radius.roundToInt()) },
                    enabled = !isBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("save_geofence_button")
                ) {
                    Text("Guardar geovalla")
                }
            }
        }
    }
}

@Composable
private fun CondoUnitsTab(
    units: List<CondoUnitDto>,
    isOwner: Boolean,
    isBusy: Boolean,
    onCreateUnit: (label: String, email: String) -> Unit,
    onDeleteUnit: (unitUuid: String) -> Unit
) {
    var unitLabel by remember { mutableStateOf("") }
    var ownerEmail by remember { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        InfoBannerCard(
            text = "Privacidad de condominio: El directorio público solo muestra etiquetas de número interior, nunca nombres ni correos.",
            isError = false
        )

        if (isOwner) {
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
                    Text("Vincular nuevo número interior", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        value = unitLabel,
                        onValueChange = { unitLabel = it },
                        label = { Text("Etiqueta de unidad (Ej. Depto 4B, Int. 102)") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("condo_unit_label_input")
                    )
                    OutlinedTextField(
                        value = ownerEmail,
                        onValueChange = { ownerEmail = it },
                        label = { Text("Correo de la cuenta residente") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("condo_unit_email_input")
                    )
                    Button(
                        onClick = {
                            onCreateUnit(unitLabel, ownerEmail)
                            unitLabel = ""
                            ownerEmail = ""
                        },
                        enabled = !isBusy && unitLabel.isNotBlank() && ownerEmail.contains("@"),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("condo_add_unit_button")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Agregar unidad al directorio")
                    }
                }
            }
        }

        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Directorio vinculado (${units.size})", style = MaterialTheme.typography.titleMedium)
                if (units.isEmpty()) {
                    Text(
                        "Aún no hay unidades interiores vinculadas a este QR maestro.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    units.forEach { unit ->
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(unit.unitLabel, style = MaterialTheme.typography.titleSmall)
                                    unit.ownerEmail?.let {
                                        Text(
                                            it,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                if (isOwner) {
                                    IconButton(onClick = { onDeleteUnit(unit.unitUuid) }) {
                                        Icon(
                                            Icons.Rounded.Delete,
                                            contentDescription = "Desvincular unidad",
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    }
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
private fun MembersTab(
    members: List<MemberDto>,
    generatedCode: InviteCodeResponse?,
    isOwner: Boolean,
    currentUserId: Long,
    isBusy: Boolean,
    onInviteEmail: (String) -> Unit,
    onGenerateCode: () -> Unit,
    onRemoveMember: (Long) -> Unit
) {
    val context = LocalContext.current
    var email by remember { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (isOwner) {
            // Invite by registered email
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
                    Text("Invitar por correo electrónico", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "El invitado debe tener una cuenta registrada en TimbreQR.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = email,
                        onValueChange = { email = it },
                        label = { Text("Correo del miembro") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("invite_member_email_input")
                    )
                    Button(
                        onClick = {
                            onInviteEmail(email)
                            email = ""
                        },
                        enabled = !isBusy && email.contains("@"),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("invite_member_email_button")
                    ) {
                        Icon(Icons.Rounded.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Enviar invitación")
                    }
                }
            }

            // Generate temporary 8-digit one-time code (RF-06)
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
                    Text("Código temporal de 8 dígitos", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "De un solo uso y con expiración automática para vincular otro dispositivo rápidamente.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (generatedCode != null) {
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text(
                                        text = generatedCode.code,
                                        style = MaterialTheme.typography.headlineSmall.copy(fontFamily = MonoFontFamily),
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "Expira: ${formatIsoDateHuman(generatedCode.expiresAt)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        cm.setPrimaryClip(ClipData.newPlainText("Código TimbreQR", generatedCode.code))
                                    }
                                ) {
                                    Icon(
                                        Icons.Rounded.ContentCopy,
                                        contentDescription = "Copiar código",
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                        }
                    }
                    FilledTonalButton(
                        onClick = onGenerateCode,
                        enabled = !isBusy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("generate_invite_code_button")
                    ) {
                        Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Generar código de 8 dígitos")
                    }
                }
            }
        }

        // Members list
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Miembros con acceso (${members.size})", style = MaterialTheme.typography.titleMedium)
                if (members.isEmpty()) {
                    Text(
                        "Sin miembros adicionales vinculados.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    members.forEach { member ->
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(member.name, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "${member.email} • ${if (member.role == "owner") "Propietario" else "Miembro"}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if ((isOwner && member.role != "owner") || (!isOwner && member.userId == currentUserId)) {
                                    IconButton(onClick = { onRemoveMember(member.userId) }) {
                                        Icon(
                                            Icons.Rounded.PersonRemove,
                                            contentDescription = if (isOwner) "Expulsar miembro" else "Abandonar timbre",
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatIsoDateHuman(isoString: String): String {
    val raw = isoString.trim()
    if (raw.isEmpty()) return raw

    val normalized = raw
        .replace(Regex("\\.\\d+"), "")
        .replace(Regex("([+-]\\d{2}):(\\d{2})$"), "$1$2")
        .replace(Regex("Z$"), "+0000")

    val patterns = listOf(
        "yyyy-MM-dd'T'HH:mm:ssZ",
        "yyyy-MM-dd'T'HH:mm:ss",
        "yyyy-MM-dd HH:mm:ss"
    )

    var parsedDate: Date? = null
    for (pattern in patterns) {
        val sdf = SimpleDateFormat(pattern, Locale.US).apply {
            isLenient = false
            if (!pattern.endsWith("Z")) {
                timeZone = TimeZone.getDefault()
            }
        }
        parsedDate = runCatching { sdf.parse(normalized) }.getOrNull()
        if (parsedDate != null) break
    }
    val date = parsedDate ?: return isoString

    val esLocale = Locale("es", "MX")
    val targetCal = Calendar.getInstance().apply { time = date }
    val todayCal = Calendar.getInstance()
    val tomorrowCal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, 1) }

    val timeStr = SimpleDateFormat("h:mm a", esLocale).format(date)

    fun isSameDay(a: Calendar, b: Calendar): Boolean =
        a.get(Calendar.YEAR) == b.get(Calendar.YEAR) &&
            a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)

    return when {
        isSameDay(targetCal, todayCal) -> "Hoy a las $timeStr"
        isSameDay(targetCal, tomorrowCal) -> "Mañana a las $timeStr"
        targetCal.get(Calendar.YEAR) == todayCal.get(Calendar.YEAR) -> {
            val dateStr = SimpleDateFormat("d 'de' MMM", esLocale).format(date)
            "$dateStr, $timeStr"
        }
        else -> {
            val dateStr = SimpleDateFormat("d 'de' MMM 'de' yyyy", esLocale).format(date)
            "$dateStr, $timeStr"
        }
    }
}
