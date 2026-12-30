package com.example.ui.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apartment
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.DoorbellDto
import com.example.data.remote.ReverbConnectionState
import com.example.ui.components.AssetCategories
import com.example.ui.components.InfoBannerCard
import com.example.ui.components.ReverbStatusBadge
import com.example.ui.components.StatusPill
import com.example.ui.components.assetCategoryInfo
import com.example.ui.components.fetchCurrentForegroundLocation
import com.example.ui.viewmodel.DoorbellsUiState
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DoorbellsScreen(
    uiState: DoorbellsUiState,
    reverbState: ReverbConnectionState,
    onRefresh: () -> Unit,
    onSelectRoleFilter: (String?) -> Unit,
    onOpenDoorbell: (String) -> Unit,
    onCreateDoorbell: (
        name: String,
        type: String,
        assetCategory: String,
        geofenceEnabled: Boolean,
        lat: Double?,
        lng: Double?,
        radiusMeters: Int
    ) -> Unit,
    onResumeDoorbell: (String) -> Unit
) {
    var showCreateSheet by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        onRefresh()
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
            // Top Editorial Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 12.dp, top = 16.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Mis Timbres QR",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(4.dp))
                    ReverbStatusBadge(state = reverbState)
                }
                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier.testTag("doorbells_refresh_button")
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Actualizar timbres")
                }
            }

            if (uiState.isLoadingDoorbells) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            // Role Filters (?role=owner|member)
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    FilterChip(
                        selected = uiState.roleFilter == null,
                        onClick = { onSelectRoleFilter(null) },
                        label = { Text("Todos (${uiState.doorbells.size})") },
                        modifier = Modifier.testTag("filter_role_all")
                    )
                }
                item {
                    FilterChip(
                        selected = uiState.roleFilter == "owner",
                        onClick = { onSelectRoleFilter("owner") },
                        label = { Text("Propios") },
                        modifier = Modifier.testTag("filter_role_owner")
                    )
                }
                item {
                    FilterChip(
                        selected = uiState.roleFilter == "member",
                        onClick = { onSelectRoleFilter("member") },
                        label = { Text("Invitado") },
                        modifier = Modifier.testTag("filter_role_member")
                    )
                }
            }

            uiState.errorMessage?.let {
                InfoBannerCard(
                    text = it,
                    isError = true,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)
                )
            }
            uiState.feedbackMessage?.let {
                InfoBannerCard(
                    text = it,
                    isError = false,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)
                )
            }

            if (uiState.doorbells.isEmpty() && !uiState.isLoadingDoorbells) {
                EmptyDoorbellsState(
                    onCreateClick = { showCreateSheet = true },
                    modifier = Modifier
                        .weight(1f)
                        .padding(20.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    items(uiState.doorbells, key = { it.uuid }) { doorbell ->
                        DoorbellCard(
                            doorbell = doorbell,
                            onClick = { onOpenDoorbell(doorbell.uuid) },
                            onResume = { onResumeDoorbell(doorbell.uuid) }
                        )
                    }
                }
            }
        }

        ExtendedFloatingActionButton(
            onClick = { showCreateSheet = true },
            icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
            text = { Text("Nuevo timbre") },
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(20.dp)
                .testTag("create_doorbell_fab")
        )
    }

    if (showCreateSheet) {
        CreateDoorbellBottomSheet(
            isBusy = uiState.isBusy,
            onDismiss = { showCreateSheet = false },
            onSubmit = { name, type, category, geofence, lat, lng, radius ->
                onCreateDoorbell(name, type, category, geofence, lat, lng, radius)
                showCreateSheet = false
            }
        )
    }
}

@Composable
private fun DoorbellCard(
    doorbell: DoorbellDto,
    onClick: () -> Unit,
    onResume: () -> Unit
) {
    val category = assetCategoryInfo(doorbell.assetCategory)
    val isCondo = doorbell.type == "condominium"

    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp,
        border = BorderStroke(
            width = 1.dp,
            color = if (doorbell.isPaused) MaterialTheme.colorScheme.tertiary.copy(alpha = 0.5f)
            else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .clickable(onClick = onClick)
            .testTag("doorbell_card_${doorbell.uuid}")
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = if (isCondo) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(48.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = category.icon,
                            contentDescription = category.label,
                            tint = if (isCondo) MaterialTheme.colorScheme.onSecondary else MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = doorbell.name,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${category.label} • ${if (isCondo) "Condominio" else "Individual"} • ${if (doorbell.role == "owner") "Propietario" else "Miembro"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.QrCode2,
                    contentDescription = "Abrir QR",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(26.dp)
                )
            }

            // Status badges row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (doorbell.isPaused) {
                    StatusPill(
                        text = "En Pausa",
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                        leadingDotColor = MaterialTheme.colorScheme.tertiary
                    )
                } else {
                    StatusPill(
                        text = "Activo",
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        leadingDotColor = MaterialTheme.colorScheme.primary
                    )
                }
                if (doorbell.geofenceEnabled) {
                    StatusPill(
                        text = "Geovalla ${doorbell.radiusMeters}m",
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                StatusPill(
                    text = if (isCondo) "${doorbell.unitsCount} unidades" else "${doorbell.membersCount} miembros",
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (doorbell.isPaused) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.6f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Rounded.PauseCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = doorbell.pauseMessage ?: "Timbre pausado temporalmente",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (doorbell.role == "owner") {
                            IconButton(onClick = onResume) {
                                Icon(
                                    Icons.Rounded.PlayCircle,
                                    contentDescription = "Reactivar timbre",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyDoorbellsState(
    onCreateClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_empty_doorbells_1798600139423)
    } else null

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        AsyncImage(
            model = R.drawable.img_empty_doorbells_1798600139423,
            contentDescription = "Sin timbres registrados",
            placeholder = previewPainter,
            error = previewPainter,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth(0.8f)
                .aspectRatio(4f / 3f)
                .clip(MaterialTheme.shapes.large)
        )
        Spacer(Modifier.height(20.dp))
        Text(
            text = "Crea tu primer timbre QR",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Registra activos ilimitados para casa, departamento, oficina, condominio, vehículo u objetos.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(18.dp))
        Button(
            onClick = onCreateClick,
            modifier = Modifier.height(48.dp)
        ) {
            Icon(Icons.Rounded.Add, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Crear timbre ahora")
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CreateDoorbellBottomSheet(
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (
        name: String,
        type: String,
        assetCategory: String,
        geofenceEnabled: Boolean,
        lat: Double?,
        lng: Double?,
        radiusMeters: Int
    ) -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var name by remember { mutableStateOf("") }
    var type by remember { mutableStateOf("individual") }
    var category by remember { mutableStateOf("house") }
    var geofenceEnabled by remember { mutableStateOf(true) }
    var lat by remember { mutableStateOf<Double?>(null) }
    var lng by remember { mutableStateOf<Double?>(null) }
    var radius by remember { mutableFloatStateOf(80f) }
    var locationStatus by remember { mutableStateOf<String?>(null) }

    val locationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        val granted = perms[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            perms[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            locationStatus = "Obteniendo coordenadas GPS..."
            fetchCurrentForegroundLocation(
                context = context,
                onResult = { la, lo ->
                    lat = la
                    lng = lo
                    locationStatus = "GPS capturado: ${String.format("%.5f, %.5f", la, lo)}"
                },
                onError = { err -> locationStatus = err }
            )
        } else {
            locationStatus = "Permiso de ubicación denegado."
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "Nuevo Timbre Digital",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Nombre del activo o puerta") },
                placeholder = { Text("Ej. Puerta Principal, Torre Norte, Auto Rojo") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("new_doorbell_name_input")
            )

            // Type Selector: Individual vs Condominio (RF-03)
            Text("Tipo de timbre", style = MaterialTheme.typography.titleSmall)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TypeOptionCard(
                    title = "Individual",
                    subtitle = "1 propietario y miembros",
                    icon = Icons.Rounded.Person,
                    selected = type == "individual",
                    onClick = { type = "individual" },
                    modifier = Modifier.weight(1f)
                )
                TypeOptionCard(
                    title = "Condominio",
                    subtitle = "QR maestro + interiores",
                    icon = Icons.Rounded.Apartment,
                    selected = type == "condominium",
                    onClick = { type = "condominium" },
                    modifier = Modifier.weight(1f)
                )
            }

            // Asset category chips (RF-02)
            Text("Categoría del activo", style = MaterialTheme.typography.titleSmall)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(AssetCategories) { item ->
                    FilterChip(
                        selected = category == item.key,
                        onClick = { category = item.key },
                        label = { Text(item.label) },
                        leadingIcon = {
                            Icon(item.icon, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                    )
                }
            }

            // Geofencing section (RF-05)
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Geovalla (Presencia física)", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Exige al visitante estar cerca del QR.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = geofenceEnabled,
                            onCheckedChange = { geofenceEnabled = it }
                        )
                    }

                    if (geofenceEnabled) {
                        Text(
                            text = "Radio de tolerancia: ${radius.roundToInt()} m (recomendado 50–100 m)",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Slider(
                            value = radius,
                            onValueChange = { radius = it },
                            valueRange = 50f..500f,
                            steps = 17
                        )
                        OutlinedButton(
                            onClick = {
                                locationLauncher.launch(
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
                            Text(
                                if (lat != null) "Actualizar ubicación GPS actual"
                                else "Capturar coordenadas GPS actuales"
                            )
                        }
                        locationStatus?.let {
                            Text(
                                text = it,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            Button(
                onClick = {
                    onSubmit(name, type, category, geofenceEnabled, lat, lng, radius.roundToInt())
                },
                enabled = !isBusy && name.isNotBlank(),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("confirm_create_doorbell_button")
            ) {
                Icon(Icons.Rounded.NotificationsActive, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("Crear timbre y generar QR")
            }
        }
    }
}

@Composable
private fun TypeOptionCard(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
