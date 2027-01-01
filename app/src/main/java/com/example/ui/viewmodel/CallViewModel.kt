package com.example.ui.viewmodel

import android.content.Context
import android.telecom.DisconnectCause
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.model.IncomingCallPayload
import com.example.data.model.PublicQrResponse
import com.example.data.repository.ApiResult
import com.example.data.repository.TimbreRepository
import com.example.telecom.CallForegroundService
import com.example.telecom.TelecomCallAction
import com.example.telecom.TimbreConnectionService
import com.example.telecom.TimbreTelecomManager
import com.example.data.remote.ReverbConnectionState
import com.example.data.remote.ReverbEvent
import com.example.data.remote.ReverbWebSocketClient
import com.example.fcm.FcmEvent
import com.example.fcm.FcmEventBus
import com.example.webrtc.WebRtcCallManager
import com.example.webrtc.WebRtcSessionState
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

enum class CallRole {
    RESIDENT,
    VISITOR
}

data class ActiveCallContext(
    val callUuid: String,
    val doorbellUuid: String,
    val doorbellName: String,
    val unitLabel: String? = null,
    val role: CallRole,
    val visitorToken: String? = null,
    val elapsedSeconds: Int = 0
)

data class VisitorUiState(
    val qrHash: String = "",
    val qrDetails: PublicQrResponse? = null,
    val selectedUnitUuid: String? = null,
    val selectedUnitLabel: String? = null,
    val visitorLat: Double? = null,
    val visitorLng: Double? = null,
    val computedDistanceMeters: Int? = null,
    val capturedSnapshotPath: String? = null,
    val isResolvingQr: Boolean = false,
    val isRingingResident: Boolean = false,
    val pendingCallUuid: String? = null,
    val visitorToken: String? = null,
    val errorMessage: String? = null
)

data class CallCoordinatorState(
    val incomingCall: IncomingCallPayload? = null,
    val activeCall: ActiveCallContext? = null,
    val visitor: VisitorUiState = VisitorUiState(),
    val statusBanner: String? = null
)

class CallViewModel(
    private val appContext: Context,
    private val repository: TimbreRepository,
    private val reverbClient: ReverbWebSocketClient,
    private val telecomManager: TimbreTelecomManager,
    val webRtcManager: WebRtcCallManager
) : ViewModel() {

    private val _state = MutableStateFlow(CallCoordinatorState())
    val state: StateFlow<CallCoordinatorState> = _state.asStateFlow()

    val reverbState: StateFlow<ReverbConnectionState> = reverbClient.connectionState
    val webRtcState: StateFlow<WebRtcSessionState> = webRtcManager.state

    private var timerJob: Job? = null

    init {
        observeReverbEvents()
        observeFcmEvents()
        observeTelecomActions()
        restorePendingFcmIncomingCall()
    }

    fun connectReverbForAuthenticatedUser() {
        viewModelScope.launch {
            val session = repository.sessionFlow.first()
            if (session.isAuthenticated && session.userId > 0L) {
                reverbClient.connect(session.reverbWsUrl, session.apiBaseUrl, session.userId)
            }
        }
    }

    fun disconnectReverb() {
        reverbClient.disconnect()
    }

    fun clearBanner() {
        _state.update { it.copy(statusBanner = null) }
    }

    private fun observeReverbEvents() {
        viewModelScope.launch {
            reverbClient.events.collect { event ->
                when (event) {
                    is ReverbEvent.IncomingCall -> handleIncomingCall(event.payload)
                    is ReverbEvent.CallAnswered -> handleRemoteCallAnswered(event)
                    is ReverbEvent.CallCancelled -> handleCallCancelled(event.callUuid)
                    is ReverbEvent.CallEnded -> handleRemoteCallEnded(event.callUuid)
                    is ReverbEvent.WebRtcSignal -> handleWebRtcSignal(event)
                }
            }
        }
    }

    private fun observeFcmEvents() {
        viewModelScope.launch {
            FcmEventBus.events.collect { event ->
                when (event) {
                    is FcmEvent.IncomingCall -> handleIncomingCall(event.payload)
                    is FcmEvent.CallCancelled -> handleCallCancelled(event.callUuid)
                    is FcmEvent.CallEnded -> handleRemoteCallEnded(event.callUuid)
                    is FcmEvent.CallAnsweredElsewhere -> handleRemoteCallAnswered(
                        ReverbEvent.CallAnswered(
                            callUuid = event.callUuid,
                            answeredByUserId = event.answeredByUserId,
                            answeredByName = event.answeredByName
                        )
                    )
                }
            }
        }
    }

    private fun restorePendingFcmIncomingCall() {
        val pending = FcmEventBus.consumePendingIncomingCall() ?: return
        viewModelScope.launch {
            if (repository.isCallerBlocked(pending.callerId)) {
                telecomManager.stopRinging(pending.callUuid, DisconnectCause.REJECTED)
                repository.rejectCall(pending.callUuid)
                return@launch
            }
            _state.update { it.copy(incomingCall = pending) }
            reverbClient.subscribeCallChannel(pending.callUuid, isPrivate = true)
            val session = repository.sessionFlow.first()
            if (session.autoDownloadSnapshots && !pending.snapshotUrl.isNullOrBlank()) {
                val dl = repository.downloadSnapshotLocally(pending.callUuid, pending.snapshotUrl)
                if (dl is ApiResult.Success) {
                    val localPath = dl.data.absolutePath
                    _state.update { current ->
                        val inc = current.incomingCall
                        if (inc != null && inc.callUuid == pending.callUuid) {
                            current.copy(incomingCall = inc.copy(localSnapshotPath = localPath))
                        } else current
                    }
                }
            }
        }
    }

    private fun observeTelecomActions() {
        viewModelScope.launch {
            TimbreConnectionService.actions.collect { action ->
                when (action) {
                    is TelecomCallAction.Answer -> answerIncomingCall()
                    is TelecomCallAction.Reject -> rejectIncomingCall()
                    is TelecomCallAction.Disconnect -> endActiveCall()
                }
            }
        }
    }

    private val pendingSignals = mutableMapOf<String, MutableList<ReverbEvent.WebRtcSignal>>()

    private suspend fun handleIncomingCall(payload: IncomingCallPayload) {
        val currentState = _state.value
        if (currentState.incomingCall?.callUuid == payload.callUuid ||
            currentState.activeCall?.callUuid == payload.callUuid
        ) {
            return
        }
        if (repository.isCallerBlocked(payload.callerId)) {
            telecomManager.stopRinging(payload.callUuid, DisconnectCause.REJECTED)
            repository.rejectCall(payload.callUuid)
            return
        }
        val session = repository.sessionFlow.first()

        // Immediately show incoming call screen and start local ringtone/vibration + TelecomManager
        _state.update { it.copy(incomingCall = payload) }
        telecomManager.reportIncomingCall(
            payload = payload,
            ringtoneUriString = session.ringtoneUri,
            vibrate = session.vibrateOnCall
        )
        reverbClient.subscribeCallChannel(payload.callUuid, isPrivate = true)

        repository.recordIncomingOrActiveLog(
            callUuid = payload.callUuid,
            doorbellUuid = payload.doorbellUuid,
            doorbellName = payload.doorbellName,
            unitLabel = payload.unitLabel,
            status = "missed",
            remoteSnapshotUrl = payload.snapshotUrl,
            localSnapshotPath = payload.localSnapshotPath,
            callerId = payload.callerId,
            callerLabel = payload.callerLabel
        )

        // RF-11: Download visitor snapshot in parallel so ringing is never delayed
        if (session.autoDownloadSnapshots && !payload.snapshotUrl.isNullOrBlank()) {
            viewModelScope.launch {
                val dl = repository.downloadSnapshotLocally(payload.callUuid, payload.snapshotUrl)
                if (dl is ApiResult.Success) {
                    val localPath = dl.data.absolutePath
                    _state.update { current ->
                        val inc = current.incomingCall
                        if (inc != null && inc.callUuid == payload.callUuid) {
                            current.copy(incomingCall = inc.copy(localSnapshotPath = localPath))
                        } else current
                    }
                }
            }
        }
    }

    private suspend fun handleRemoteCallAnswered(event: ReverbEvent.CallAnswered) {
        val currentSession = repository.sessionFlow.first()
        val incoming = _state.value.incomingCall
        // RF-09: Exclusive 1-to-1 -> stop ringing immediately on all other devices!
        if (incoming != null && incoming.callUuid == event.callUuid && event.answeredByUserId != currentSession.userId) {
            telecomManager.stopRinging(incoming.callUuid, DisconnectCause.ANSWERED_ELSEWHERE)
            reverbClient.unsubscribeCallChannel(incoming.callUuid, isPrivate = true)
            pendingSignals.remove(incoming.callUuid)
            repository.recordIncomingOrActiveLog(
                callUuid = incoming.callUuid,
                doorbellUuid = incoming.doorbellUuid,
                doorbellName = incoming.doorbellName,
                unitLabel = incoming.unitLabel,
                status = "answered",
                answeredByName = event.answeredByName ?: "Otro miembro"
            )
            _state.update {
                it.copy(
                    incomingCall = null,
                    statusBanner = "Llamada atendida en exclusiva por ${event.answeredByName ?: "otro miembro"}."
                )
            }
        }
        // If visitor is waiting and resident answered, transition into active call!
        val visitor = _state.value.visitor
        if (visitor.isRingingResident && visitor.pendingCallUuid == event.callUuid) {
            val visitorContext = ActiveCallContext(
                callUuid = event.callUuid,
                doorbellUuid = visitor.qrHash,
                doorbellName = visitor.qrDetails?.name ?: "Timbre QR",
                unitLabel = visitor.selectedUnitLabel,
                role = CallRole.VISITOR,
                visitorToken = visitor.visitorToken
            )
            _state.update {
                it.copy(
                    visitor = it.visitor.copy(isRingingResident = false),
                    activeCall = visitorContext
                )
            }
            pendingSignals.remove(event.callUuid)
                ?.sortedBy { if (it.type.equals("answer", ignoreCase = true)) 0 else 1 }
                ?.forEach { buffered -> applyWebRtcSignal(visitorContext, buffered) }
            startCallTimer()
        }
    }

    private fun handleCallCancelled(callUuid: String) {
        val incoming = _state.value.incomingCall
        if (incoming?.callUuid == callUuid) {
            telecomManager.stopRinging(callUuid, DisconnectCause.CANCELED)
            reverbClient.unsubscribeCallChannel(callUuid, isPrivate = true)
            pendingSignals.remove(callUuid)
            _state.update {
                it.copy(
                    incomingCall = null,
                    statusBanner = "El visitante canceló el timbrado."
                )
            }
        }
    }

    private fun handleRemoteCallEnded(callUuid: String) {
        val active = _state.value.activeCall
        if (active?.callUuid == callUuid) {
            teardownActiveCall(sendEndRequest = false)
            _state.update { it.copy(statusBanner = "La videollamada finalizó.") }
        }
    }

    private fun handleWebRtcSignal(event: ReverbEvent.WebRtcSignal) {
        android.util.Log.d(
            "TimbreCall",
            "RX WebRtcSignal type=${event.type} call=${event.callUuid} sender=${event.sender}"
        )
        val active = _state.value.activeCall
        if (active == null || active.callUuid != event.callUuid || !webRtcManager.isSessionActive()) {
            // Buffer early offers/ICE candidates arriving while resident is still answering
            android.util.Log.d("TimbreCall", "Buffering signal ${event.type} for call=${event.callUuid}")
            pendingSignals.getOrPut(event.callUuid) { mutableListOf() }.add(event)
            return
        }
        applyWebRtcSignal(active, event)
    }

    private fun applyWebRtcSignal(active: ActiveCallContext, event: ReverbEvent.WebRtcSignal) {
        // Ignore self-echoed signals broadcast back on the shared call channel
        if (active.role == CallRole.RESIDENT && event.sender.equals("resident", ignoreCase = true)) {
            return
        }
        if (active.role == CallRole.VISITOR && event.sender.equals("visitor", ignoreCase = true)) {
            return
        }
        android.util.Log.d(
            "TimbreCall",
            "Applying WebRtcSignal type=${event.type} sender=${event.sender} role=${active.role}"
        )
        webRtcManager.handleRemoteSignal(
            type = event.type,
            payloadJson = event.payloadJson,
            onAnswerCreated = { answerPayload ->
                viewModelScope.launch {
                    if (active.role == CallRole.RESIDENT) {
                        android.util.Log.d("TimbreCall", "TX POST /calls/${active.callUuid}/signal type=answer")
                        when (val res = repository.sendResidentSignal(active.callUuid, "answer", answerPayload)) {
                            is ApiResult.Success -> {
                                webRtcManager.updateDiagnostic("Answer enviado (${res.httpCode}) • Esperando ICE...")
                            }
                            is ApiResult.Error -> {
                                android.util.Log.e("TimbreCall", "Failed to send SDP answer: ${res.message}")
                                webRtcManager.updateDiagnostic("Error POST /signal answer: ${res.message}")
                            }
                        }
                    }
                }
            }
        )
    }

    // --- Resident Call Actions (RF-08, RF-09, RF-10) ---

    fun answerIncomingCall() {
        val incoming = _state.value.incomingCall ?: return
        viewModelScope.launch {
            telecomManager.markCallAnswered(incoming.callUuid)
            when (val res = repository.answerCall(incoming.callUuid)) {
                is ApiResult.Success -> {
                    reverbClient.subscribeCallChannel(incoming.callUuid, isPrivate = true)

                    val iceResult = repository.fetchIceServers()
                    val iceServers = (iceResult as? ApiResult.Success)?.data ?: emptyList()

                    CallForegroundService.start(
                        appContext,
                        title = "En llamada: ${incoming.doorbellName}",
                        subtitle = incoming.unitLabel?.let { "Unidad $it • Audio y video activos" }
                            ?: "Videollamada 1 a 1 activa"
                    )

                    val userName = repository.sessionFlow.first().userName.ifBlank { "Tú" }
                    repository.recordIncomingOrActiveLog(
                        callUuid = incoming.callUuid,
                        doorbellUuid = incoming.doorbellUuid,
                        doorbellName = incoming.doorbellName,
                        unitLabel = incoming.unitLabel,
                        status = "answered",
                        answeredByName = userName
                    )

                    val activeContext = ActiveCallContext(
                        callUuid = incoming.callUuid,
                        doorbellUuid = incoming.doorbellUuid,
                        doorbellName = incoming.doorbellName,
                        unitLabel = incoming.unitLabel,
                        role = CallRole.RESIDENT
                    )

                    // Initialize PeerConnection BEFORE activating call & replaying buffered SDP offers
                    webRtcManager.startSession(
                        iceServers = iceServers,
                        isOfferer = false,
                        onLocalSdpReady = { type, payload ->
                            viewModelScope.launch {
                                android.util.Log.d("TimbreCall", "TX POST /calls/${incoming.callUuid}/signal type=$type")
                                val sendRes = repository.sendResidentSignal(incoming.callUuid, type, payload)
                                if (sendRes is ApiResult.Error) {
                                    android.util.Log.e("TimbreCall", "Failed to send $type: ${sendRes.message}")
                                    webRtcManager.updateDiagnostic("Error POST /signal $type: ${sendRes.message}")
                                }
                            }
                        },
                        onIceCandidateReady = { payload ->
                            viewModelScope.launch {
                                android.util.Log.d("TimbreCall", "TX POST /calls/${incoming.callUuid}/signal type=ice-candidate")
                                val sendRes = repository.sendResidentSignal(incoming.callUuid, "ice-candidate", payload)
                                if (sendRes is ApiResult.Error) {
                                    android.util.Log.e("TimbreCall", "Failed to send ice-candidate: ${sendRes.message}")
                                }
                            }
                        }
                    )

                    _state.update {
                        it.copy(
                            incomingCall = null,
                            activeCall = activeContext
                        )
                    }

                    // Replay any SDP Offer / ICE candidates that arrived before PeerConnection was ready
                    pendingSignals.remove(incoming.callUuid)
                        ?.sortedBy { if (it.type.equals("offer", ignoreCase = true)) 0 else 1 }
                        ?.forEach { buffered ->
                            applyWebRtcSignal(activeContext, buffered)
                        }
                    startCallTimer()
                }
                is ApiResult.Error -> {
                    telecomManager.stopRinging(incoming.callUuid, DisconnectCause.ANSWERED_ELSEWHERE)
                    reverbClient.unsubscribeCallChannel(incoming.callUuid, isPrivate = true)
                    pendingSignals.remove(incoming.callUuid)
                    _state.update {
                        it.copy(
                            incomingCall = null,
                            statusBanner = res.message
                        )
                    }
                }
            }
        }
    }

    fun rejectIncomingCall() {
        val incoming = _state.value.incomingCall ?: return
        telecomManager.stopRinging(incoming.callUuid, DisconnectCause.REJECTED)
        reverbClient.unsubscribeCallChannel(incoming.callUuid, isPrivate = true)
        pendingSignals.remove(incoming.callUuid)
        _state.update { it.copy(incomingCall = null) }
        viewModelScope.launch {
            repository.rejectCall(incoming.callUuid)
            repository.recordIncomingOrActiveLog(
                callUuid = incoming.callUuid,
                doorbellUuid = incoming.doorbellUuid,
                doorbellName = incoming.doorbellName,
                unitLabel = incoming.unitLabel,
                status = "rejected"
            )
        }
    }

    fun blockIncomingCaller() {
        val incoming = _state.value.incomingCall ?: return
        val callerId = incoming.callerId
        if (callerId.isNullOrBlank()) {
            _state.update {
                it.copy(
                    statusBanner = "El servidor aún no envía un identificador del visitante para bloquearlo."
                )
            }
            return
        }
        telecomManager.stopRinging(incoming.callUuid, DisconnectCause.REJECTED)
        reverbClient.unsubscribeCallChannel(incoming.callUuid, isPrivate = true)
        pendingSignals.remove(incoming.callUuid)
        _state.update {
            it.copy(
                incomingCall = null,
                statusBanner = "Visitante bloqueado en este dispositivo."
            )
        }
        viewModelScope.launch {
            repository.blockCaller(
                callerId = callerId,
                label = incoming.callerLabel ?: "Visitante",
                doorbellName = incoming.doorbellName
            )
            repository.rejectCall(incoming.callUuid)
            repository.recordIncomingOrActiveLog(
                callUuid = incoming.callUuid,
                doorbellUuid = incoming.doorbellUuid,
                doorbellName = incoming.doorbellName,
                unitLabel = incoming.unitLabel,
                status = "rejected",
                callerId = callerId,
                callerLabel = incoming.callerLabel
            )
        }
    }

    fun toggleRecording() {
        val active = _state.value.activeCall ?: return
        if (webRtcState.value.isRecording) {
            val savedFile = webRtcManager.stopLocalStreamRecording()
            if (savedFile != null) {
                viewModelScope.launch {
                    repository.attachLocalRecording(active.callUuid, savedFile, active.elapsedSeconds)
                }
                _state.update { it.copy(statusBanner = "Grabación guardada localmente en Bitácora.") }
            }
        } else {
            val res = webRtcManager.startLocalStreamRecording(active.callUuid)
            res.fold(
                onSuccess = { _state.update { it.copy(statusBanner = "Grabando videollamada localmente (MP4)...") } },
                onFailure = { e -> _state.update { it.copy(statusBanner = e.message ?: "No se pudo iniciar la grabación.") } }
            )
        }
    }

    fun endActiveCall() {
        teardownActiveCall(sendEndRequest = true)
    }

    private fun teardownActiveCall(sendEndRequest: Boolean) {
        val active = _state.value.activeCall ?: return
        timerJob?.cancel()
        val savedRec = webRtcManager.stopLocalStreamRecording()
        webRtcManager.endSession()
        CallForegroundService.stop(appContext)
        TimbreConnectionService.dismissCall(active.callUuid, DisconnectCause.LOCAL)
        reverbClient.unsubscribeCallChannel(active.callUuid, isPrivate = active.role == CallRole.RESIDENT)
        _state.update { it.copy(activeCall = null) }

        viewModelScope.launch {
            if (savedRec != null) {
                repository.attachLocalRecording(active.callUuid, savedRec, active.elapsedSeconds)
            }
            if (sendEndRequest) {
                if (active.role == CallRole.RESIDENT) {
                    repository.endCall(active.callUuid)
                } else if (!active.visitorToken.isNullOrBlank()) {
                    repository.cancelPublicCall(active.callUuid, active.visitorToken)
                }
            }
        }
    }

    private fun startCallTimer() {
        timerJob?.cancel()
        timerJob = viewModelScope.launch {
            while (true) {
                delay(1000L)
                _state.update { current ->
                    val active = current.activeCall ?: return@update current
                    current.copy(activeCall = active.copy(elapsedSeconds = active.elapsedSeconds + 1))
                }
            }
        }
    }

    // --- Section F: Visitor Mode (Public Endpoints) ---

    fun resolveVisitorQr(rawInput: String) {
        val extractedHash = extractQrHash(rawInput)
        if (extractedHash.isBlank()) {
            _state.update { it.copy(visitor = it.visitor.copy(errorMessage = "Ingresa o escanea un código QR válido.")) }
            return
        }
        viewModelScope.launch {
            _state.update {
                it.copy(
                    visitor = it.visitor.copy(
                        qrHash = extractedHash,
                        isResolvingQr = true,
                        errorMessage = null,
                        qrDetails = null,
                        selectedUnitUuid = null,
                        selectedUnitLabel = null
                    )
                )
            }
            when (val res = repository.resolvePublicQr(extractedHash)) {
                is ApiResult.Success -> {
                    _state.update {
                        it.copy(
                            visitor = it.visitor.copy(
                                isResolvingQr = false,
                                qrDetails = res.data
                            )
                        )
                    }
                    recomputeVisitorDistance()
                }
                is ApiResult.Error -> {
                    _state.update {
                        it.copy(
                            visitor = it.visitor.copy(
                                isResolvingQr = false,
                                errorMessage = res.message
                            )
                        )
                    }
                }
            }
        }
    }

    fun selectVisitorUnit(unitUuid: String, unitLabel: String) {
        _state.update {
            it.copy(
                visitor = it.visitor.copy(
                    selectedUnitUuid = unitUuid,
                    selectedUnitLabel = unitLabel,
                    errorMessage = null
                )
            )
        }
    }

    fun updateVisitorLocation(lat: Double, lng: Double) {
        _state.update {
            it.copy(visitor = it.visitor.copy(visitorLat = lat, visitorLng = lng, errorMessage = null))
        }
        recomputeVisitorDistance()
    }

    fun setVisitorSnapshot(path: String) {
        _state.update { it.copy(visitor = it.visitor.copy(capturedSnapshotPath = path, errorMessage = null)) }
    }

    private fun recomputeVisitorDistance() {
        val v = _state.value.visitor
        val qr = v.qrDetails ?: return
        if (!qr.geofenceEnabled || qr.lat == null || qr.lng == null || v.visitorLat == null || v.visitorLng == null) {
            return
        }
        val results = FloatArray(1)
        android.location.Location.distanceBetween(v.visitorLat, v.visitorLng, qr.lat, qr.lng, results)
        _state.update { it.copy(visitor = it.visitor.copy(computedDistanceMeters = results[0].toInt())) }
    }

    fun initiateVisitorCall() {
        val v = _state.value.visitor
        val qr = v.qrDetails ?: return
        if (qr.isPaused) {
            _state.update { it.copy(visitor = v.copy(errorMessage = "Timbre en pausa: ${qr.pauseMessage ?: "No disponible"}")) }
            return
        }
        if (qr.type == "condominium" && v.selectedUnitUuid.isNullOrBlank()) {
            _state.update { it.copy(visitor = v.copy(errorMessage = "Selecciona un número interior del directorio.")) }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(visitor = it.visitor.copy(isRingingResident = true, errorMessage = null)) }
            val snapshotFile = v.capturedSnapshotPath?.let { File(it) }
            when (
                val res = repository.initiatePublicCall(
                    qrHash = v.qrHash,
                    unitUuid = v.selectedUnitUuid,
                    lat = v.visitorLat,
                    lng = v.visitorLng,
                    snapshotFile = snapshotFile
                )
            ) {
                is ApiResult.Success -> {
                    val callUuid = res.data.callUuid
                    val visitorToken = res.data.visitorToken
                    val session = repository.sessionFlow.first()
                    reverbClient.connect(session.reverbWsUrl, session.apiBaseUrl, 0L)
                    reverbClient.subscribeCallChannel(callUuid, isPrivate = false)

                    _state.update {
                        it.copy(
                            visitor = it.visitor.copy(
                                isRingingResident = true,
                                pendingCallUuid = callUuid,
                                visitorToken = visitorToken
                            )
                        )
                    }

                    // Visitor initiates WebRTC Offer and sends via X-Visitor-Token
                    webRtcManager.startSession(
                        iceServers = res.data.iceServers,
                        isOfferer = true,
                        onLocalSdpReady = { type, payload ->
                            viewModelScope.launch {
                                repository.sendVisitorSignal(callUuid, visitorToken, type, payload)
                            }
                        },
                        onIceCandidateReady = { payload ->
                            viewModelScope.launch {
                                repository.sendVisitorSignal(callUuid, visitorToken, "ice-candidate", payload)
                            }
                        }
                    )
                }
                is ApiResult.Error -> {
                    _state.update {
                        it.copy(
                            visitor = it.visitor.copy(
                                isRingingResident = false,
                                errorMessage = res.message
                            )
                        )
                    }
                }
            }
        }
    }

    fun cancelVisitorRing() {
        val v = _state.value.visitor
        val callUuid = v.pendingCallUuid
        val token = v.visitorToken
        webRtcManager.endSession()
        _state.update {
            it.copy(visitor = it.visitor.copy(isRingingResident = false, pendingCallUuid = null, visitorToken = null))
        }
        if (!callUuid.isNullOrBlank() && !token.isNullOrBlank()) {
            reverbClient.unsubscribeCallChannel(callUuid, isPrivate = false)
            viewModelScope.launch {
                repository.cancelPublicCall(callUuid, token)
            }
        }
    }

    fun resetVisitorFlow() {
        cancelVisitorRing()
        _state.update { it.copy(visitor = VisitorUiState()) }
    }

    private fun extractQrHash(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return ""
        return trimmed.substringAfterLast("/qr/").substringBefore("?").trim()
    }

    companion object {
        fun factory(
            context: Context,
            repository: TimbreRepository,
            reverbClient: ReverbWebSocketClient,
            telecomManager: TimbreTelecomManager,
            webRtcManager: WebRtcCallManager
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                CallViewModel(context.applicationContext, repository, reverbClient, telecomManager, webRtcManager) as T
        }
    }
}
