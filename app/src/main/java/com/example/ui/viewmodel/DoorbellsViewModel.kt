package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.BlockedCallerEntity
import com.example.data.local.CallLogEntity
import com.example.data.model.CondoUnitDto
import com.example.data.model.CreateDoorbellRequest
import com.example.data.model.DoorbellDto
import com.example.data.model.InvitationDto
import com.example.data.model.InviteCodeResponse
import com.example.data.model.MemberDto
import com.example.data.model.PauseDoorbellRequest
import com.example.data.model.QrStyleConfig
import com.example.data.repository.ApiResult
import com.example.data.repository.TimbreRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DoorbellsUiState(
    val roleFilter: String? = null, // null | owner | member
    val doorbells: List<DoorbellDto> = emptyList(),
    val isLoadingDoorbells: Boolean = false,
    val selectedDoorbell: DoorbellDto? = null,
    val units: List<CondoUnitDto> = emptyList(),
    val members: List<MemberDto> = emptyList(),
    val generatedInviteCode: InviteCodeResponse? = null,
    val invitations: List<InvitationDto> = emptyList(),
    val isLoadingInvitations: Boolean = false,
    val isBusy: Boolean = false,
    val feedbackMessage: String? = null,
    val errorMessage: String? = null
)

class DoorbellsViewModel(
    private val repository: TimbreRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(DoorbellsUiState())
    val uiState: StateFlow<DoorbellsUiState> = _uiState.asStateFlow()

    val cachedDoorbells: StateFlow<List<DoorbellDto>> = repository.cachedDoorbellsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val callLogs: StateFlow<List<CallLogEntity>> = repository.localCallLogsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val blockedCallers: StateFlow<List<BlockedCallerEntity>> = repository.blockedCallersFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    fun blockCaller(callerId: String, label: String, doorbellName: String) {
        viewModelScope.launch {
            repository.blockCaller(callerId, label, doorbellName)
            _uiState.update { it.copy(feedbackMessage = "Visitante bloqueado en este dispositivo.") }
        }
    }

    fun unblockCaller(callerId: String) {
        viewModelScope.launch {
            repository.unblockCaller(callerId)
            _uiState.update { it.copy(feedbackMessage = "Visitante desbloqueado.") }
        }
    }

    fun clearFeedback() {
        _uiState.update { it.copy(feedbackMessage = null, errorMessage = null) }
    }

    fun setRoleFilter(role: String?) {
        _uiState.update { it.copy(roleFilter = role) }
        refreshDoorbells(role)
    }

    fun refreshDoorbells(roleOverride: String? = _uiState.value.roleFilter) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingDoorbells = true, errorMessage = null) }
            when (val res = repository.fetchDoorbells(roleOverride)) {
                is ApiResult.Success -> {
                    _uiState.update { it.copy(isLoadingDoorbells = false, doorbells = res.data) }
                }
                is ApiResult.Error -> {
                    val fallback = cachedDoorbells.value.let { list ->
                        if (roleOverride == null) list else list.filter { it.role == roleOverride }
                    }
                    _uiState.update {
                        it.copy(
                            isLoadingDoorbells = false,
                            doorbells = fallback,
                            errorMessage = res.message
                        )
                    }
                }
            }
        }
    }

    fun loadDoorbellDetail(uuid: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, generatedInviteCode = null, errorMessage = null) }
            val cached = repository.getCachedDoorbell(uuid)
            if (cached != null) {
                _uiState.update { it.copy(selectedDoorbell = cached) }
            }
            when (val res = repository.fetchDoorbellDetail(uuid)) {
                is ApiResult.Success -> {
                    _uiState.update { it.copy(selectedDoorbell = res.data, isBusy = false) }
                    refreshMembers(uuid)
                    if (res.data.type == "condominium") {
                        refreshUnits(uuid)
                    }
                    syncLogsForDoorbell(uuid, res.data.name)
                }
                is ApiResult.Error -> {
                    _uiState.update { it.copy(isBusy = false, errorMessage = res.message) }
                }
            }
        }
    }

    fun createDoorbell(
        name: String,
        type: String,
        assetCategory: String,
        geofenceEnabled: Boolean,
        lat: Double?,
        lng: Double?,
        radiusMeters: Int,
        onCreated: (DoorbellDto) -> Unit = {}
    ) {
        if (name.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Ingresa un nombre para el timbre.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null) }
            val req = CreateDoorbellRequest(
                name = name.trim(),
                type = type,
                assetCategory = assetCategory,
                geofenceEnabled = geofenceEnabled,
                lat = if (geofenceEnabled) lat else null,
                lng = if (geofenceEnabled) lng else null,
                radiusMeters = radiusMeters.coerceIn(50, 500),
                qrStyleConfig = QrStyleConfig(
                    frameStyle = if (type == "condominium") "condominium" else "architectural",
                    headerText = if (type == "condominium") "DIRECTORIO CONDOMINIO" else "TIMBRE DIGITAL"
                )
            )
            when (val res = repository.createDoorbell(req)) {
                is ApiResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            selectedDoorbell = res.data,
                            feedbackMessage = "Timbre «${res.data.name}» creado con código QR."
                        )
                    }
                    refreshDoorbells()
                    onCreated(res.data)
                }
                is ApiResult.Error -> {
                    _uiState.update { it.copy(isBusy = false, errorMessage = res.message) }
                }
            }
        }
    }

    fun updateDoorbellConfig(
        doorbell: DoorbellDto,
        name: String = doorbell.name,
        assetCategory: String = doorbell.assetCategory,
        geofenceEnabled: Boolean = doorbell.geofenceEnabled,
        lat: Double? = doorbell.lat,
        lng: Double? = doorbell.lng,
        radiusMeters: Int = doorbell.radiusMeters,
        qrStyle: QrStyleConfig = doorbell.qrStyleConfig ?: QrStyleConfig()
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null) }
            val req = CreateDoorbellRequest(
                name = name.trim(),
                type = doorbell.type,
                assetCategory = assetCategory,
                geofenceEnabled = geofenceEnabled,
                lat = if (geofenceEnabled) lat else null,
                lng = if (geofenceEnabled) lng else null,
                radiusMeters = radiusMeters.coerceIn(50, 500),
                qrStyleConfig = qrStyle
            )
            when (val res = repository.updateDoorbell(doorbell.uuid, req)) {
                is ApiResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            selectedDoorbell = res.data,
                            feedbackMessage = "Configuración guardada correctamente."
                        )
                    }
                    refreshDoorbells()
                }
                is ApiResult.Error -> _uiState.update { it.copy(isBusy = false, errorMessage = res.message) }
            }
        }
    }

    fun deleteDoorbell(uuid: String, onDeleted: () -> Unit) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null) }
            when (val res = repository.deleteDoorbell(uuid)) {
                is ApiResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            selectedDoorbell = null,
                            feedbackMessage = "Timbre eliminado y QR revocado."
                        )
                    }
                    refreshDoorbells()
                    onDeleted()
                }
                is ApiResult.Error -> _uiState.update { it.copy(isBusy = false, errorMessage = res.message) }
            }
        }
    }

    // --- RF-12 Modo Pausa ---

    fun pauseDoorbell(uuid: String, preset: String, pausedUntil: String?, message: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null) }
            val req = PauseDoorbellRequest(
                durationPreset = preset,
                pausedUntil = pausedUntil,
                pauseMessage = message.trim().ifBlank { "No disponible en este momento." }
            )
            when (val res = repository.pauseDoorbell(uuid, req)) {
                is ApiResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            selectedDoorbell = res.data,
                            feedbackMessage = "Modo Pausa activado."
                        )
                    }
                    refreshDoorbells()
                }
                is ApiResult.Error -> _uiState.update { it.copy(isBusy = false, errorMessage = res.message) }
            }
        }
    }

    fun resumeDoorbell(uuid: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null) }
            when (val res = repository.resumeDoorbell(uuid)) {
                is ApiResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            selectedDoorbell = res.data,
                            feedbackMessage = "Timbre reactivado."
                        )
                    }
                    refreshDoorbells()
                }
                is ApiResult.Error -> _uiState.update { it.copy(isBusy = false, errorMessage = res.message) }
            }
        }
    }

    // --- RF-03 Unidades de Condominio ---

    fun refreshUnits(doorbellUuid: String) {
        viewModelScope.launch {
            when (val res = repository.fetchUnits(doorbellUuid)) {
                is ApiResult.Success -> _uiState.update { it.copy(units = res.data) }
                is ApiResult.Error -> _uiState.update { it.copy(errorMessage = res.message) }
            }
        }
    }

    fun createUnit(doorbellUuid: String, label: String, ownerEmail: String) {
        if (label.isBlank() || !ownerEmail.contains("@")) {
            _uiState.update { it.copy(errorMessage = "Ingresa la etiqueta interior y el correo de la cuenta.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null) }
            when (val res = repository.createUnit(doorbellUuid, label, ownerEmail)) {
                is ApiResult.Success -> {
                    _uiState.update { it.copy(isBusy = false, feedbackMessage = "Unidad «${res.data.unitLabel}» vinculada.") }
                    refreshUnits(doorbellUuid)
                }
                is ApiResult.Error -> _uiState.update { it.copy(isBusy = false, errorMessage = res.message) }
            }
        }
    }

    fun deleteUnit(doorbellUuid: String, unitUuid: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null) }
            when (val res = repository.deleteUnit(doorbellUuid, unitUuid)) {
                is ApiResult.Success -> {
                    _uiState.update { it.copy(isBusy = false, feedbackMessage = "Unidad desvinculada.") }
                    refreshUnits(doorbellUuid)
                }
                is ApiResult.Error -> _uiState.update { it.copy(isBusy = false, errorMessage = res.message) }
            }
        }
    }

    // --- RF-06 y RF-07 Miembros e Invitaciones ---

    fun refreshMembers(doorbellUuid: String) {
        viewModelScope.launch {
            when (val res = repository.fetchMembers(doorbellUuid)) {
                is ApiResult.Success -> _uiState.update { it.copy(members = res.data) }
                is ApiResult.Error -> _uiState.update { it.copy(errorMessage = res.message) }
            }
        }
    }

    fun inviteMemberByEmail(doorbellUuid: String, email: String) {
        if (!email.contains("@")) {
            _uiState.update { it.copy(errorMessage = "Ingresa el correo electrónico de un usuario registrado.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null) }
            when (val res = repository.inviteMemberByEmail(doorbellUuid, email)) {
                is ApiResult.Success -> _uiState.update { it.copy(isBusy = false, feedbackMessage = res.data) }
                is ApiResult.Error -> _uiState.update { it.copy(isBusy = false, errorMessage = res.message) }
            }
        }
    }

    fun generateInviteCode(doorbellUuid: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null) }
            when (val res = repository.generateInviteCode(doorbellUuid)) {
                is ApiResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            generatedInviteCode = res.data,
                            feedbackMessage = "Código temporal de 8 dígitos generado."
                        )
                    }
                }
                is ApiResult.Error -> _uiState.update { it.copy(isBusy = false, errorMessage = res.message) }
            }
        }
    }

    fun removeMember(doorbellUuid: String, userId: Long) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null) }
            when (val res = repository.removeMember(doorbellUuid, userId)) {
                is ApiResult.Success -> {
                    _uiState.update { it.copy(isBusy = false, feedbackMessage = "Acceso actualizado.") }
                    refreshMembers(doorbellUuid)
                    refreshDoorbells()
                }
                is ApiResult.Error -> _uiState.update { it.copy(isBusy = false, errorMessage = res.message) }
            }
        }
    }

    fun refreshInvitations() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingInvitations = true, errorMessage = null) }
            when (val res = repository.fetchInvitations()) {
                is ApiResult.Success -> _uiState.update { it.copy(isLoadingInvitations = false, invitations = res.data) }
                is ApiResult.Error -> _uiState.update { it.copy(isLoadingInvitations = false, errorMessage = res.message) }
            }
        }
    }

    fun redeemInviteCode(code: String) {
        val clean = code.trim().uppercase()
        if (clean.length != 8) {
            _uiState.update { it.copy(errorMessage = "El código temporal debe tener exactamente 8 caracteres.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null) }
            when (val res = repository.redeemInviteCode(clean)) {
                is ApiResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            feedbackMessage = "Te vinculaste al timbre «${res.data.name}»."
                        )
                    }
                    refreshDoorbells()
                }
                is ApiResult.Error -> _uiState.update { it.copy(isBusy = false, errorMessage = res.message) }
            }
        }
    }

    fun acceptInvitation(invitationId: Long) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null) }
            when (val res = repository.acceptInvitation(invitationId)) {
                is ApiResult.Success -> {
                    _uiState.update { it.copy(isBusy = false, feedbackMessage = res.data) }
                    refreshInvitations()
                    refreshDoorbells()
                }
                is ApiResult.Error -> _uiState.update { it.copy(isBusy = false, errorMessage = res.message) }
            }
        }
    }

    fun rejectInvitation(invitationId: Long) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null) }
            when (val res = repository.rejectInvitation(invitationId)) {
                is ApiResult.Success -> {
                    _uiState.update { it.copy(isBusy = false, feedbackMessage = "Invitación rechazada.") }
                    refreshInvitations()
                }
                is ApiResult.Error -> _uiState.update { it.copy(isBusy = false, errorMessage = res.message) }
            }
        }
    }

    // --- RF-11 Bitácora Local ---

    fun syncAllLogs() {
        viewModelScope.launch {
            val currentList = _uiState.value.doorbells.ifEmpty { cachedDoorbells.value }
            currentList.forEach { doorbell ->
                repository.syncDoorbellLogs(doorbell.uuid, doorbell.name)
            }
        }
    }

    fun syncLogsForDoorbell(doorbellUuid: String, doorbellName: String) {
        viewModelScope.launch {
            repository.syncDoorbellLogs(doorbellUuid, doorbellName)
        }
    }

    fun downloadSnapshot(callUuid: String, remoteUrl: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null) }
            when (val res = repository.downloadSnapshotLocally(callUuid, remoteUrl)) {
                is ApiResult.Success -> _uiState.update {
                    it.copy(isBusy = false, feedbackMessage = "Fotografía guardada localmente.")
                }
                is ApiResult.Error -> _uiState.update { it.copy(isBusy = false, errorMessage = res.message) }
            }
        }
    }

    fun deleteLocalLog(callUuid: String) {
        viewModelScope.launch {
            repository.deleteLocalLog(callUuid)
            _uiState.update { it.copy(feedbackMessage = "Registro local eliminado.") }
        }
    }

    // --- Settings / FCM / Profile ---

    fun syncFcmToken(fcmToken: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null) }
            when (val res = repository.updateFcmToken(fcmToken)) {
                is ApiResult.Success -> _uiState.update { it.copy(isBusy = false, feedbackMessage = res.data) }
                is ApiResult.Error -> _uiState.update { it.copy(isBusy = false, errorMessage = res.message) }
            }
        }
    }

    fun saveRingtone(uri: String?, title: String) {
        viewModelScope.launch {
            repository.sessionStore.saveRingtone(uri, title)
            _uiState.update { it.copy(feedbackMessage = "Tono actualizado: $title") }
        }
    }

    fun saveAlertPrefs(vibrate: Boolean, autoDownload: Boolean) {
        viewModelScope.launch {
            repository.sessionStore.saveAlertPreferences(vibrate, autoDownload)
        }
    }

    fun saveServerConfig(apiBaseUrl: String, reverbWsUrl: String) {
        viewModelScope.launch {
            repository.sessionStore.saveServerConfig(apiBaseUrl, reverbWsUrl).fold(
                onSuccess = { _uiState.update { it.copy(feedbackMessage = "Configuración de servidor guardada.") } },
                onFailure = { e -> _uiState.update { it.copy(errorMessage = e.message ?: "URL inválida.") } }
            )
        }
    }

    companion object {
        fun factory(repository: TimbreRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T = DoorbellsViewModel(repository) as T
            }
    }
}
