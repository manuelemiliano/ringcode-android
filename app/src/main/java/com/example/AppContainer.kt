package com.example

import android.content.Context
import com.example.data.local.AppDatabase
import com.example.data.local.SessionStore
import com.example.data.remote.NetworkClientFactory
import com.example.data.remote.ReverbWebSocketClient
import com.example.data.repository.TimbreRepository
import com.example.telecom.TimbreTelecomManager
import com.example.webrtc.WebRtcCallManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val sessionStore = SessionStore(appContext)
    val database = AppDatabase.getInstance(appContext)

    val networkFactory = NetworkClientFactory(
        sessionStore = sessionStore,
        onUnauthorized = {
            appScope.launch {
                sessionStore.clearSession()
            }
        }
    )

    val repository = TimbreRepository(
        context = appContext,
        api = networkFactory.apiService,
        okHttpClient = networkFactory.okHttpClient,
        moshi = networkFactory.moshi,
        db = database,
        sessionStore = sessionStore
    )

    val reverbClient = ReverbWebSocketClient(
        okHttpClient = networkFactory.wsOkHttpClient,
        apiService = networkFactory.apiService,
        sessionStore = sessionStore
    )

    val telecomManager = TimbreTelecomManager(appContext)
    val webRtcManager = WebRtcCallManager(appContext)
}
