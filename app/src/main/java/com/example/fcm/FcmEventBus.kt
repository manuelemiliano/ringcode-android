package com.example.fcm

import com.example.data.model.IncomingCallPayload
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

sealed class FcmEvent {
    data class IncomingCall(val payload: IncomingCallPayload) : FcmEvent()
    data class CallCancelled(val callUuid: String) : FcmEvent()
    data class CallEnded(val callUuid: String) : FcmEvent()
    data class CallAnsweredElsewhere(
        val callUuid: String,
        val answeredByUserId: Long,
        val answeredByName: String?
    ) : FcmEvent()
}

/**
 * In-process event bus bridging [TimbreMessagingService] with [com.example.ui.viewmodel.CallViewModel].
 */
object FcmEventBus {
    private val _events = MutableSharedFlow<FcmEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<FcmEvent> = _events.asSharedFlow()

    private val _pendingIncomingCall = MutableStateFlow<IncomingCallPayload?>(null)
    val pendingIncomingCall: StateFlow<IncomingCallPayload?> = _pendingIncomingCall.asStateFlow()

    fun hasActiveCollectors(): Boolean = _events.subscriptionCount.value > 0

    fun emitEvent(event: FcmEvent) {
        if (event is FcmEvent.CallCancelled || event is FcmEvent.CallEnded || event is FcmEvent.CallAnsweredElsewhere) {
            val uuid = when (event) {
                is FcmEvent.CallCancelled -> event.callUuid
                is FcmEvent.CallEnded -> event.callUuid
                is FcmEvent.CallAnsweredElsewhere -> event.callUuid
                else -> null
            }
            if (uuid != null && _pendingIncomingCall.value?.callUuid == uuid) {
                _pendingIncomingCall.value = null
            }
        }
        _events.tryEmit(event)
    }

    fun setPendingIncomingCall(payload: IncomingCallPayload) {
        _pendingIncomingCall.value = payload
    }

    fun consumePendingIncomingCall(): IncomingCallPayload? {
        val current = _pendingIncomingCall.value
        _pendingIncomingCall.value = null
        return current
    }
}
