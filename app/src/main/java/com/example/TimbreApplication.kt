package com.example

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class TimbreApplication : Application(), ImageLoaderFactory {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.telecomManager.registerSelfManagedAccount()
        syncFcmTokenOnStartup()
    }

    private fun syncFcmTokenOnStartup() {
        runCatching {
            FirebaseMessaging.getInstance().token.addOnSuccessListener { token ->
                if (token.isNullOrBlank()) return@addOnSuccessListener
                appScope.launch {
                    val session = container.sessionStore.sessionFlow.first()
                    if (session.fcmToken != token) {
                        container.sessionStore.saveFcmToken(token)
                        if (session.isAuthenticated) {
                            container.repository.updateFcmToken(token)
                        }
                    } else if (session.isAuthenticated) {
                        container.repository.updateFcmToken(token)
                    }
                }
            }
        }
    }

    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .okHttpClient { container.networkFactory.okHttpClient }
            .crossfade(true)
            .build()
}
