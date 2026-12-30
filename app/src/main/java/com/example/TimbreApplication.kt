package com.example

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory

class TimbreApplication : Application(), ImageLoaderFactory {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.telecomManager.registerSelfManagedAccount()
    }

    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .okHttpClient { container.networkFactory.okHttpClient }
            .crossfade(true)
            .build()
}
