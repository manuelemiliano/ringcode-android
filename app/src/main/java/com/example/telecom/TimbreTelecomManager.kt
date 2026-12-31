package com.example.telecom

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.telecom.DisconnectCause
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import com.example.MainActivity
import com.example.R
import com.example.data.model.IncomingCallPayload

class TimbreTelecomManager(private val context: Context) {

    private val telecomManager: TelecomManager? =
        context.getSystemService(TelecomManager::class.java)

    private val phoneAccountHandle = PhoneAccountHandle(
        ComponentName(context, TimbreConnectionService::class.java),
        ACCOUNT_ID
    )

    private var activeRingtone: Ringtone? = null

    fun registerSelfManagedAccount(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        return runCatching {
            val account = PhoneAccount.builder(
                phoneAccountHandle,
                context.getString(R.string.telecom_account_label)
            )
                .setCapabilities(PhoneAccount.CAPABILITY_SELF_MANAGED)
                .build()
            telecomManager?.registerPhoneAccount(account)
            true
        }.getOrDefault(false)
    }

    fun reportIncomingCall(
        payload: IncomingCallPayload,
        ringtoneUriString: String?,
        vibrate: Boolean
    ) {
        registerSelfManagedAccount()

        // 1. Register incoming call with Android TelecomManager (RF-10)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching {
                val extras = Bundle().apply {
                    putParcelable(
                        TelecomManager.EXTRA_INCOMING_CALL_ADDRESS,
                        Uri.fromParts("sip", payload.callUuid, null)
                    )
                    putString(TimbreConnectionService.EXTRA_CALL_UUID, payload.callUuid)
                    putString(TimbreConnectionService.EXTRA_DOORBELL_NAME, payload.doorbellName)
                }
                telecomManager?.addNewIncomingCall(phoneAccountHandle, extras)
            }
        }

        // 2. Start user-selected local device ringtone & haptic pulse
        startRinging(ringtoneUriString, vibrate)

        // 3. Post high-priority incoming call notification (after startRinging)
        showIncomingCallNotification(payload)
    }

    fun startRinging(ringtoneUriString: String?, vibrate: Boolean) {
        runCatching { activeRingtone?.stop() }
        activeRingtone = null
        stopVibration()
        val uri = ringtoneUriString?.takeIf { it.isNotBlank() }?.let { Uri.parse(it) }
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        runCatching {
            activeRingtone = RingtoneManager.getRingtone(context, uri)?.apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    isLooping = true
                }
                audioAttributes = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                play()
            }
        }
        if (vibrate) {
            triggerVibration()
        }
    }

    fun stopRinging(callUuid: String? = null, disconnectCause: Int = DisconnectCause.CANCELED) {
        runCatching { activeRingtone?.stop() }
        activeRingtone = null
        stopVibration()
        cancelIncomingNotification()
        if (!callUuid.isNullOrBlank()) {
            TimbreConnectionService.dismissCall(callUuid, disconnectCause)
        }
    }

    fun markCallAnswered(callUuid: String) {
        runCatching { activeRingtone?.stop() }
        activeRingtone = null
        stopVibration()
        cancelIncomingNotification()
        TimbreConnectionService.markAnswered(callUuid)
    }

    private fun showIncomingCallNotification(payload: IncomingCallPayload) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_INCOMING,
                context.getString(R.string.notification_channel_calls),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.notification_channel_calls_desc)
                enableVibration(true)
                lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
                setSound(null, null)
            }
            nm.createNotificationChannel(channel)
        }

        val fullScreenIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(TimbreConnectionService.EXTRA_CALL_UUID, payload.callUuid)
        }
        val fullScreenPendingIntent = PendingIntent.getActivity(
            context,
            2001,
            fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val answerIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(TimbreConnectionService.EXTRA_CALL_UUID, payload.callUuid)
            putExtra(EXTRA_CALL_ACTION, ACTION_ANSWER)
        }
        val answerPendingIntent = PendingIntent.getActivity(
            context,
            2003,
            answerIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val rejectIntent = Intent(context, CallActionReceiver::class.java).apply {
            action = CallActionReceiver.ACTION_REJECT_CALL
            putExtra(TimbreConnectionService.EXTRA_CALL_UUID, payload.callUuid)
        }
        val rejectPendingIntent = PendingIntent.getBroadcast(
            context,
            2004,
            rejectIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val unitInfo = payload.unitLabel?.takeIf { it.isNotBlank() }?.let { " • $it" }.orEmpty()
        val callerName = "${payload.doorbellName.ifBlank { "TimbreQR" }}$unitInfo"
        val caller = Person.Builder()
            .setName(callerName)
            .setImportant(true)
            .build()

        val baseBuilder = NotificationCompat.Builder(context, CHANNEL_INCOMING)
            .setSmallIcon(R.drawable.ic_stat_doorbell)
            .setContentTitle("Visitante en $callerName")
            .setContentText("Toca para ver la foto del visitante y contestar")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setOngoing(true)
            .setContentIntent(fullScreenPendingIntent)
            .setFullScreenIntent(fullScreenPendingIntent, true)

        val callStyleNotification = baseBuilder
            .setStyle(
                NotificationCompat.CallStyle.forIncomingCall(
                    caller,
                    rejectPendingIntent,
                    answerPendingIntent
                )
            )
            .build()

        wakeScreenBriefly()
        val postedCallStyle = runCatching {
            nm.notify(INCOMING_NOTIFICATION_ID, callStyleNotification)
        }.onFailure {
            Log.e("TimbreTelecomManager", "CallStyle notification failed, using standard fallback", it)
        }.isSuccess

        if (!postedCallStyle) {
            val fallbackNotification = NotificationCompat.Builder(context, CHANNEL_INCOMING)
                .setSmallIcon(R.drawable.ic_stat_doorbell)
                .setContentTitle("Visitante en $callerName")
                .setContentText("Toca para ver la foto del visitante y contestar")
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(NotificationCompat.CATEGORY_CALL)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setAutoCancel(true)
                .setOngoing(true)
                .setContentIntent(fullScreenPendingIntent)
                .setFullScreenIntent(fullScreenPendingIntent, true)
                .addAction(0, "Rechazar", rejectPendingIntent)
                .addAction(R.drawable.ic_stat_doorbell, "Contestar", answerPendingIntent)
                .build()

            runCatching { nm.notify(INCOMING_NOTIFICATION_ID, fallbackNotification) }
                .onFailure { Log.e("TimbreTelecomManager", "Fallback notification also failed", it) }
        }
    }

    @Suppress("DEPRECATION")
    private fun wakeScreenBriefly() {
        runCatching {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            if (!pm.isInteractive) {
                val wl = pm.newWakeLock(
                    PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
                    "TimbreQR:IncomingCallWake"
                )
                wl.acquire(5_000L)
            }
        }
    }

    private fun cancelIncomingNotification() {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(INCOMING_NOTIFICATION_ID)
    }

    private fun triggerVibration() {
        val pattern = longArrayOf(0, 500, 400, 500)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vm.defaultVibrator.vibrate(VibrationEffect.createWaveform(pattern, 0))
            } else {
                @Suppress("DEPRECATION")
                val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(VibrationEffect.createWaveform(pattern, 0))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(pattern, 0)
                }
            }
        }
    }

    private fun stopVibration() {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vm.defaultVibrator.cancel()
            } else {
                @Suppress("DEPRECATION")
                val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
                vibrator.cancel()
            }
        }
    }

    companion object {
        const val ACCOUNT_ID = "timbreqr_self_managed_account"
        const val CHANNEL_INCOMING = "timbreqr_incoming_calls_v2"
        const val INCOMING_NOTIFICATION_ID = 4091
        const val EXTRA_CALL_ACTION = "extra_call_action"
        const val ACTION_ANSWER = "answer"
    }
}
