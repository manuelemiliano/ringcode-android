package com.example.telecom

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telecom.DisconnectCause
import com.example.TimbreApplication
import com.example.fcm.FcmEvent
import com.example.fcm.FcmEventBus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class CallActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_REJECT_CALL) return
        val callUuid = intent.getStringExtra(TimbreConnectionService.EXTRA_CALL_UUID) ?: return
        val app = context.applicationContext as? TimbreApplication ?: return

        app.container.telecomManager.stopRinging(callUuid, DisconnectCause.REJECTED)
        FcmEventBus.emitEvent(FcmEvent.CallCancelled(callUuid))

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            runCatching {
                app.container.repository.rejectCall(callUuid)
            }
            pendingResult.finish()
        }
    }

    companion object {
        const val ACTION_REJECT_CALL = "com.example.telecom.ACTION_REJECT_CALL"
    }
}
