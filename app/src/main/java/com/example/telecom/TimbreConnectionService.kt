package com.example.telecom

import android.net.Uri
import android.os.Build
import android.telecom.Connection
import android.telecom.ConnectionRequest
import android.telecom.ConnectionService
import android.telecom.DisconnectCause
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

sealed interface TelecomCallAction {
    data class Answer(val callUuid: String) : TelecomCallAction
    data class Reject(val callUuid: String) : TelecomCallAction
    data class Disconnect(val callUuid: String) : TelecomCallAction
}

class TimbreConnectionService : ConnectionService() {

    override fun onCreateIncomingConnection(
        connectionManagerPhoneAccount: PhoneAccountHandle?,
        request: ConnectionRequest?
    ): Connection {
        val extras = request?.extras
        val callUuid = extras?.getString(EXTRA_CALL_UUID).orEmpty()
        val callerName = extras?.getString(EXTRA_DOORBELL_NAME).orEmpty().ifBlank { "Visitante TimbreQR" }

        val connection = TimbreCallConnection(callUuid).apply {
            setAddress(
                request?.address ?: Uri.fromParts("sip", callUuid.ifBlank { "timbreqr" }, null),
                TelecomManager.PRESENTATION_ALLOWED
            )
            setCallerDisplayName(callerName, TelecomManager.PRESENTATION_ALLOWED)
            connectionProperties = Connection.PROPERTY_SELF_MANAGED
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                connectionCapabilities = Connection.CAPABILITY_SUPPORT_HOLD or Connection.CAPABILITY_MUTE
            }
            setRinging()
        }
        activeConnections[callUuid] = connection
        return connection
    }

    override fun onCreateIncomingConnectionFailed(
        connectionManagerPhoneAccount: PhoneAccountHandle?,
        request: ConnectionRequest?
    ) {
        super.onCreateIncomingConnectionFailed(connectionManagerPhoneAccount, request)
    }

    class TimbreCallConnection(private val callUuid: String) : Connection() {
        override fun onAnswer() {
            setActive()
            _actions.tryEmit(TelecomCallAction.Answer(callUuid))
        }

        override fun onReject() {
            setDisconnected(DisconnectCause(DisconnectCause.REJECTED))
            destroy()
            activeConnections.remove(callUuid)
            _actions.tryEmit(TelecomCallAction.Reject(callUuid))
        }

        override fun onDisconnect() {
            setDisconnected(DisconnectCause(DisconnectCause.LOCAL))
            destroy()
            activeConnections.remove(callUuid)
            _actions.tryEmit(TelecomCallAction.Disconnect(callUuid))
        }

        override fun onAbort() {
            setDisconnected(DisconnectCause(DisconnectCause.CANCELED))
            destroy()
            activeConnections.remove(callUuid)
        }
    }

    companion object {
        const val EXTRA_CALL_UUID = "extra_call_uuid"
        const val EXTRA_DOORBELL_NAME = "extra_doorbell_name"

        private val activeConnections = mutableMapOf<String, TimbreCallConnection>()
        private val _actions = MutableSharedFlow<TelecomCallAction>(extraBufferCapacity = 16)
        val actions: SharedFlow<TelecomCallAction> = _actions.asSharedFlow()

        fun markAnswered(callUuid: String) {
            activeConnections[callUuid]?.setActive()
        }

        fun dismissCall(callUuid: String, cause: Int = DisconnectCause.REMOTE) {
            activeConnections.remove(callUuid)?.let { conn ->
                conn.setDisconnected(DisconnectCause(cause))
                conn.destroy()
            }
        }
    }
}
