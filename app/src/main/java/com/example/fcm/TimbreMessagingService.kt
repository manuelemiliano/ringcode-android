package com.example.fcm

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.telecom.DisconnectCause
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.TimbreApplication
import com.example.data.model.IncomingCallPayload
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

class TimbreMessagingService : FirebaseMessagingService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        Log.d(TAG, "FCM token refreshed")
        val container = (application as? TimbreApplication)?.container ?: return
        serviceScope.launch {
            container.sessionStore.saveFcmToken(token)
            val session = container.sessionStore.sessionFlow.first()
            if (session.isAuthenticated) {
                container.repository.updateFcmToken(token)
            }
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        val container = (application as? TimbreApplication)?.container ?: return
        val data = message.data
        Log.d(TAG, "FCM onMessageReceived data=$data")
        val type = (data["type"] ?: data["event"]).orEmpty().lowercase()
        val callUuid = data["call_uuid"] ?: data["callUuid"]

        when {
            type in setOf("call_cancelled", "call.cancelled", "call_canceled", "call.canceled") && !callUuid.isNullOrBlank() -> {
                container.telecomManager.stopRinging(callUuid, DisconnectCause.CANCELED)
                FcmEventBus.emitEvent(FcmEvent.CallCancelled(callUuid))
                return
            }

            type in setOf("call_ended", "call.ended") && !callUuid.isNullOrBlank() -> {
                container.telecomManager.stopRinging(callUuid, DisconnectCause.REMOTE)
                FcmEventBus.emitEvent(FcmEvent.CallEnded(callUuid))
                return
            }

            type in setOf("call_answered", "call.answered") && !callUuid.isNullOrBlank() -> {
                val answeredByUserId = (data["answered_by_user_id"] ?: data["answeredByUserId"])?.toLongOrNull() ?: 0L
                val answeredByName = data["answered_by_name"] ?: data["answeredByName"]
                runBlocking(Dispatchers.IO) {
                    val session = container.sessionStore.sessionFlow.first()
                    if (answeredByUserId != session.userId) {
                        container.telecomManager.stopRinging(callUuid, DisconnectCause.ANSWERED_ELSEWHERE)
                    }
                    FcmEventBus.emitEvent(
                        FcmEvent.CallAnsweredElsewhere(
                            callUuid = callUuid,
                            answeredByUserId = answeredByUserId,
                            answeredByName = answeredByName
                        )
                    )
                }
                return
            }

            (type in setOf("incoming_call", "call.incoming", "ring") || !callUuid.isNullOrBlank()) && !callUuid.isNullOrBlank() -> {
                val payload = IncomingCallPayload(
                    callUuid = callUuid,
                    doorbellUuid = data["doorbell_uuid"] ?: data["doorbellUuid"] ?: "",
                    doorbellName = data["doorbell_name"] ?: data["doorbellName"] ?: "TimbreQR",
                    unitLabel = data["unit_label"] ?: data["unitLabel"],
                    snapshotUrl = data["snapshot_url"] ?: data["snapshotUrl"],
                    geofenceVerified = (data["geofence_verified"] ?: data["geofenceVerified"])?.toBooleanStrictOrNull() ?: false,
                    distanceMeters = (data["distance_meters"] ?: data["distanceMeters"])?.toIntOrNull(),
                    callerId = data["caller_id"]
                        ?: data["visitor_fingerprint"]
                        ?: data["caller_identifier"]
                        ?: data["visitor_id"],
                    callerLabel = data["caller_label"] ?: data["visitor_name"]
                )
                handleIncomingCallPush(container, payload)
                return
            }
        }

        // Fallback: display standard notification if message contains a notification payload
        message.notification?.let { notif ->
            showGeneralNotification(
                title = notif.title ?: getString(R.string.app_name),
                body = notif.body.orEmpty()
            )
        }
    }

    private fun handleIncomingCallPush(
        container: com.example.AppContainer,
        payload: IncomingCallPayload
    ) {
        if (FcmEventBus.hasActiveCollectors()) {
            FcmEventBus.emitEvent(FcmEvent.IncomingCall(payload))
            return
        }

        // App is in background or cold-started: execute synchronously before onMessageReceived returns
        // so FirebaseMessagingService does not release the wake lock or destroy the service prematurely.
        runBlocking(Dispatchers.IO) {
            val session = container.sessionStore.sessionFlow.first()
            if (!session.isAuthenticated) {
                Log.w(TAG, "Ignoring incoming call push: user is not authenticated")
                return@runBlocking
            }

            FcmEventBus.setPendingIncomingCall(payload)
            container.telecomManager.reportIncomingCall(
                payload = payload,
                ringtoneUriString = session.ringtoneUri,
                vibrate = session.vibrateOnCall
            )
            container.repository.recordIncomingOrActiveLog(
                callUuid = payload.callUuid,
                doorbellUuid = payload.doorbellUuid,
                doorbellName = payload.doorbellName,
                unitLabel = payload.unitLabel,
                status = "missed",
                remoteSnapshotUrl = payload.snapshotUrl
            )
            if (session.autoDownloadSnapshots && !payload.snapshotUrl.isNullOrBlank()) {
                serviceScope.launch {
                    container.repository.downloadSnapshotLocally(payload.callUuid, payload.snapshotUrl)
                }
            }
        }
    }

    private fun showGeneralNotification(title: String, body: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_GENERAL,
                getString(R.string.app_name),
                NotificationManager.IMPORTANCE_DEFAULT
            )
            nm.createNotificationChannel(channel)
        }

        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            GENERAL_NOTIFICATION_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(this, CHANNEL_GENERAL)
            .setSmallIcon(R.drawable.ic_stat_doorbell)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        runCatching { nm.notify(System.currentTimeMillis().toInt(), notification) }
    }

    companion object {
        private const val TAG = "TimbreMessagingService"
        private const val CHANNEL_GENERAL = "timbreqr_general"
        private const val GENERAL_NOTIFICATION_REQUEST_CODE = 2002
    }
}
