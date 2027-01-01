package com.example.data.remote

import com.example.data.local.SessionStore
import com.example.data.model.BroadcastingAuthRequest
import com.example.data.model.IncomingCallPayload
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject

enum class ReverbConnectionState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    ERROR
}

sealed interface ReverbEvent {
    data class IncomingCall(val payload: IncomingCallPayload) : ReverbEvent
    data class CallAnswered(val callUuid: String, val answeredByUserId: Long?, val answeredByName: String?) : ReverbEvent
    data class CallCancelled(val callUuid: String) : ReverbEvent
    data class CallEnded(val callUuid: String) : ReverbEvent
    data class WebRtcSignal(
        val callUuid: String,
        val type: String,
        val payloadJson: String,
        val sender: String? = null
    ) : ReverbEvent
}

class ReverbWebSocketClient(
    private val okHttpClient: OkHttpClient,
    private val apiService: TimbreApiService,
    private val sessionStore: SessionStore
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _connectionState = MutableStateFlow(ReverbConnectionState.DISCONNECTED)
    val connectionState: StateFlow<ReverbConnectionState> = _connectionState.asStateFlow()

    private val _events = MutableSharedFlow<ReverbEvent>(extraBufferCapacity = 128)
    val events: SharedFlow<ReverbEvent> = _events.asSharedFlow()

    private var webSocket: WebSocket? = null
    private var socketId: String? = null
    private var activeWsUrl: String = ""
    private var activeApiUrl: String = ""
    private var activeUserId: Long = 0L
    private val subscribedChannels = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private val activeOrPendingChannels = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private var reconnectJob: Job? = null
    private var shouldReconnect = false

    fun connect(wsUrl: String, apiBaseUrl: String, userId: Long) {
        if (wsUrl.isBlank()) return
        shouldReconnect = true
        activeWsUrl = wsUrl
        activeApiUrl = apiBaseUrl
        activeUserId = userId
        reconnectJob?.cancel()
        openSocket()
    }

    fun disconnect() {
        shouldReconnect = false
        reconnectJob?.cancel()
        webSocket?.close(1000, "Client logout")
        webSocket = null
        socketId = null
        subscribedChannels.clear()
        activeOrPendingChannels.clear()
        _connectionState.value = ReverbConnectionState.DISCONNECTED
    }

    fun subscribeCallChannel(callUuid: String, isPrivate: Boolean = true) {
        val channel = if (isPrivate) "private-call.$callUuid" else "call.$callUuid"
        subscribedChannels.add(channel)
        if (_connectionState.value == ReverbConnectionState.CONNECTED && socketId != null) {
            if (activeOrPendingChannels.add(channel)) {
                subscribeChannel(channel)
            } else {
                android.util.Log.d("ReverbWS", "Already subscribed/subscribing to $channel on socket_id=$socketId")
            }
        }
    }

    fun unsubscribeCallChannel(callUuid: String, isPrivate: Boolean = true) {
        val channel = if (isPrivate) "private-call.$callUuid" else "call.$callUuid"
        subscribedChannels.remove(channel)
        activeOrPendingChannels.remove(channel)
        val msg = JSONObject().apply {
            put("event", "pusher:unsubscribe")
            put("data", JSONObject().put("channel", channel))
        }
        webSocket?.send(msg.toString())
    }

    private fun openSocket() {
        webSocket?.cancel()
        socketId = null
        activeOrPendingChannels.clear()
        _connectionState.value = ReverbConnectionState.CONNECTING
        val normalizedWsUrl = SessionStore.normalizeWsUrl(activeWsUrl) ?: activeWsUrl
        val finalUrl = if (normalizedWsUrl.contains("protocol=")) {
            normalizedWsUrl
        } else {
            val sep = if (normalizedWsUrl.contains("?")) "&" else "?"
            "${normalizedWsUrl}${sep}protocol=7&client=android&version=1.0"
        }
        val request = runCatching { Request.Builder().url(finalUrl).build() }.getOrElse {
            _connectionState.value = ReverbConnectionState.ERROR
            return
        }
        webSocket = okHttpClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                _connectionState.value = ReverbConnectionState.CONNECTED
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                runCatching { handleMessage(text) }
                    .onFailure { e -> android.util.Log.e("ReverbWS", "Error handling WS frame", e) }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                activeOrPendingChannels.clear()
                _connectionState.value = ReverbConnectionState.DISCONNECTED
                scheduleReconnect()
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                activeOrPendingChannels.clear()
                _connectionState.value = ReverbConnectionState.ERROR
                scheduleReconnect()
            }
        })
    }

    private fun scheduleReconnect() {
        if (!shouldReconnect) return
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            delay(5000L)
            if (shouldReconnect) openSocket()
        }
    }

    private fun handleMessage(raw: String) {
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return
        val rawEvent = root.optString("event")
        val eventName = rawEvent.trim().removePrefix(".").lowercase()
        val channel = root.optString("channel")
        android.util.Log.d("ReverbWS", "RX event=$rawEvent channel=$channel bytes=${raw.length}")

        val rawData = root.opt("data")
        val dataObj = when (rawData) {
            is JSONObject -> rawData
            is String -> parseDataString(rawData)
            else -> JSONObject()
        }

        fun JSONObject.optNullableString(key: String): String? =
            if (!has(key) || isNull(key)) null else optString(key).takeIf { it.isNotBlank() && it != "null" }

        val callUuidFromChannel = channel
            .removePrefix("private-call.")
            .removePrefix("call.")
            .takeIf { channel.contains("call.") && it.isNotBlank() }
            .orEmpty()

        fun extractPayloadJson(obj: JSONObject): String {
            val rawPayload = if (obj.has("payload") && !obj.isNull("payload")) obj.opt("payload") else null
            return when (rawPayload) {
                is JSONObject -> rawPayload.toString()
                is String -> rawPayload.trim().ifBlank { "{}" }
                else -> obj.toString()
            }
        }

        when (eventName) {
            "pusher:connection_established" -> {
                socketId = dataObj.optNullableString("socket_id")
                activeOrPendingChannels.clear()
                android.util.Log.d("ReverbWS", "Connected socket_id=$socketId userId=$activeUserId")
                if (activeUserId > 0L) {
                    val userChannel = "private-user.$activeUserId"
                    subscribedChannels.add(userChannel)
                }
                val snapshot = synchronized(subscribedChannels) { subscribedChannels.toList() }
                snapshot.forEach { ch ->
                    if (activeOrPendingChannels.add(ch)) {
                        subscribeChannel(ch)
                    }
                }
            }
            "pusher:ping" -> {
                webSocket?.send(JSONObject().put("event", "pusher:pong").put("data", JSONObject()).toString())
            }
            "pusher_internal:subscription_succeeded" -> {
                android.util.Log.d("ReverbWS", "Subscribed successfully to channel=$channel")
            }
            "pusher:error" -> {
                android.util.Log.e("ReverbWS", "Pusher/Reverb error channel=$channel data=$dataObj")
            }
            "call.incoming", "incoming.call", "app\\events\\callincoming", "app\\events\\incomingcall" -> {
                val callUuid = dataObj.optNullableString("call_uuid") ?: callUuidFromChannel
                val payload = IncomingCallPayload(
                    callUuid = callUuid,
                    doorbellUuid = dataObj.optNullableString("doorbell_uuid").orEmpty(),
                    doorbellName = dataObj.optNullableString("doorbell_name") ?: "Timbre QR",
                    unitLabel = dataObj.optNullableString("unit_label"),
                    snapshotUrl = dataObj.optNullableString("snapshot_url"),
                    geofenceVerified = dataObj.optBoolean("geofence_verified", false),
                    distanceMeters = if (dataObj.has("distance_meters") && !dataObj.isNull("distance_meters")) {
                        dataObj.optInt("distance_meters")
                    } else null,
                    callerId = dataObj.optNullableString("caller_id")
                        ?: dataObj.optNullableString("visitor_fingerprint")
                        ?: dataObj.optNullableString("caller_identifier")
                        ?: dataObj.optNullableString("visitor_id"),
                    callerLabel = dataObj.optNullableString("caller_label")
                        ?: dataObj.optNullableString("visitor_name")
                )
                android.util.Log.d("ReverbWS", "Incoming call parsed: uuid=${payload.callUuid} doorbell=${payload.doorbellName}")
                if (payload.callUuid.isNotBlank()) {
                    _events.tryEmit(ReverbEvent.IncomingCall(payload))
                }
            }
            "call.answered", "app\\events\\callanswered" -> {
                val callUuid = dataObj.optNullableString("call_uuid") ?: callUuidFromChannel
                if (callUuid.isNotBlank()) {
                    val answeredById = if (dataObj.has("answered_by_user_id") && !dataObj.isNull("answered_by_user_id")) {
                        dataObj.optLong("answered_by_user_id")
                    } else null
                    val answeredByName = dataObj.optNullableString("answered_by_name")
                    _events.tryEmit(ReverbEvent.CallAnswered(callUuid, answeredById, answeredByName))
                }
            }
            "call.cancelled", "call.canceled", "app\\events\\callcancelled", "app\\events\\callcanceled" -> {
                val callUuid = dataObj.optNullableString("call_uuid") ?: callUuidFromChannel
                if (callUuid.isNotBlank()) _events.tryEmit(ReverbEvent.CallCancelled(callUuid))
            }
            "call.ended", "app\\events\\callended" -> {
                val callUuid = dataObj.optNullableString("call_uuid") ?: callUuidFromChannel
                if (callUuid.isNotBlank()) _events.tryEmit(ReverbEvent.CallEnded(callUuid))
            }
            "webrtc.offer", "app\\events\\webrtcoffersent" -> {
                val callUuid = dataObj.optNullableString("call_uuid") ?: callUuidFromChannel
                val sender = dataObj.optNullableString("sender")
                val payloadStr = extractPayloadJson(dataObj)
                android.util.Log.d("ReverbWS", "Parsed webrtc.offer call=$callUuid sender=$sender payloadLen=${payloadStr.length}")
                if (callUuid.isNotBlank()) {
                    val emitted = _events.tryEmit(ReverbEvent.WebRtcSignal(callUuid, "offer", payloadStr, sender))
                    if (!emitted) android.util.Log.e("ReverbWS", "Dropped webrtc.offer (SharedFlow buffer full)")
                }
            }
            "webrtc.answer", "app\\events\\webrtcanswersent" -> {
                val callUuid = dataObj.optNullableString("call_uuid") ?: callUuidFromChannel
                val sender = dataObj.optNullableString("sender")
                val payloadStr = extractPayloadJson(dataObj)
                android.util.Log.d("ReverbWS", "Parsed webrtc.answer call=$callUuid sender=$sender payloadLen=${payloadStr.length}")
                if (callUuid.isNotBlank()) {
                    _events.tryEmit(ReverbEvent.WebRtcSignal(callUuid, "answer", payloadStr, sender))
                }
            }
            "webrtc.ice-candidate", "webrtc.ice_candidate", "app\\events\\webrtcicecandidatesent" -> {
                val callUuid = dataObj.optNullableString("call_uuid") ?: callUuidFromChannel
                val sender = dataObj.optNullableString("sender")
                val payloadStr = extractPayloadJson(dataObj)
                android.util.Log.d("ReverbWS", "Parsed webrtc.ice-candidate call=$callUuid sender=$sender")
                if (callUuid.isNotBlank()) {
                    _events.tryEmit(ReverbEvent.WebRtcSignal(callUuid, "ice-candidate", payloadStr, sender))
                }
            }
            "webrtc.signal", "call.signal", "signal", "app\\events\\webrtcsignal", "app\\events\\callsignal" -> {
                val callUuid = dataObj.optNullableString("call_uuid") ?: callUuidFromChannel
                val signalType = dataObj.optNullableString("type").orEmpty()
                val sender = dataObj.optNullableString("sender")
                val payloadStr = extractPayloadJson(dataObj)
                if (callUuid.isNotBlank() && signalType.isNotBlank()) {
                    _events.tryEmit(ReverbEvent.WebRtcSignal(callUuid, signalType, payloadStr, sender))
                }
            }
        }
    }

    private fun parseDataString(rawData: String): JSONObject {
        val trimmed = rawData.trim()
        if (trimmed.isEmpty()) return JSONObject()
        if (trimmed.startsWith("{")) {
            return runCatching { JSONObject(trimmed) }.getOrElse { JSONObject() }
        }
        // Handle double-encoded JSON string if any proxy/broker wraps it
        if (trimmed.startsWith("\"") && trimmed.endsWith("\"")) {
            val unwrapped = runCatching {
                JSONObject("{\"v\":$trimmed}").optString("v")
            }.getOrNull().orEmpty().trim()
            if (unwrapped.startsWith("{")) {
                return runCatching { JSONObject(unwrapped) }.getOrElse { JSONObject() }
            }
        }
        return JSONObject()
    }

    private fun subscribeChannel(channelName: String) {
        val currentSocketId = socketId ?: run {
            activeOrPendingChannels.remove(channelName)
            return
        }
        if (channelName.startsWith("private-") || channelName.startsWith("presence-")) {
            scope.launch {
                val authUrl = SessionStore.deriveBroadcastingAuthUrl(activeApiUrl)
                val response = runCatching {
                    apiService.authenticateBroadcasting(
                        authUrl,
                        BroadcastingAuthRequest(socketId = currentSocketId, channelName = channelName)
                    )
                }.onFailure { e ->
                    android.util.Log.e("ReverbWS", "Broadcasting auth exception for $channelName", e)
                }.getOrNull()
                if (response == null || !response.isSuccessful) {
                    activeOrPendingChannels.remove(channelName)
                    android.util.Log.e(
                        "ReverbWS",
                        "Broadcasting auth failed for $channelName code=${response?.code()}"
                    )
                    return@launch
                }
                val authToken = response.body()?.auth ?: run {
                    activeOrPendingChannels.remove(channelName)
                    return@launch
                }
                val subscribeFrame = JSONObject().apply {
                    put("event", "pusher:subscribe")
                    put(
                        "data",
                        JSONObject().apply {
                            put("channel", channelName)
                            put("auth", authToken)
                        }
                    )
                }
                android.util.Log.d("ReverbWS", "Sending pusher:subscribe for $channelName")
                val sent = webSocket?.send(subscribeFrame.toString()) ?: false
                if (!sent) {
                    activeOrPendingChannels.remove(channelName)
                }
            }
        } else {
            val subscribeFrame = JSONObject().apply {
                put("event", "pusher:subscribe")
                put("data", JSONObject().put("channel", channelName))
            }
            val sent = webSocket?.send(subscribeFrame.toString()) ?: false
            if (!sent) {
                activeOrPendingChannels.remove(channelName)
            }
        }
    }
}
