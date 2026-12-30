package com.example.data.remote

import com.example.data.local.SessionStore
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.util.concurrent.TimeUnit

class NetworkClientFactory(
    private val sessionStore: SessionStore,
    private val onUnauthorized: () -> Unit
) {
    val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val authAndHostInterceptor = Interceptor { chain ->
        val original = chain.request()
        val configuredUrl = sessionStore.cachedBaseUrl.toHttpUrlOrNull()

        val isWebSocketRequest = original.header("Upgrade").equals("websocket", ignoreCase = true) ||
            original.url.encodedPath.startsWith("/app/")
        val isBroadcastingAuth = original.url.encodedPath.endsWith("/broadcasting/auth")

        var requestUrl = original.url
        if (configuredUrl != null && !isBroadcastingAuth && !isWebSocketRequest) {
            val baseSegments = configuredUrl.pathSegments.filter { it.isNotEmpty() }
            val origSegments = original.url.pathSegments.filter { it.isNotEmpty() }
            // Preserve endpoint path after /api/v1/ when user updates the server base URL at runtime
            val apiIndex = origSegments.indexOf("v1")
            val endpointTail = if (apiIndex >= 0 && apiIndex + 1 < origSegments.size) {
                origSegments.subList(apiIndex + 1, origSegments.size)
            } else {
                origSegments
            }
            val rebuiltBuilder = configuredUrl.newBuilder()
                .encodedPath("/")
            baseSegments.forEach { rebuiltBuilder.addPathSegment(it) }
            endpointTail.forEach { rebuiltBuilder.addPathSegment(it) }
            for (i in 0 until original.url.querySize) {
                rebuiltBuilder.addQueryParameter(
                    original.url.queryParameterName(i),
                    original.url.queryParameterValue(i)
                )
            }
            requestUrl = rebuiltBuilder.build()
        }

        val isPublicEndpoint = requestUrl.encodedPath.contains("/public/")
        val token = sessionStore.cachedToken
        val builder = original.newBuilder()
            .url(requestUrl)
            .header("Accept", "application/json")

        if (!isPublicEndpoint && !isWebSocketRequest && !token.isNullOrBlank() && original.header("Authorization") == null) {
            builder.header("Authorization", "Bearer $token")
        }

        val response = chain.proceed(builder.build())
        if (response.code == 401 && !isPublicEndpoint && !isWebSocketRequest && !token.isNullOrBlank()) {
            onUnauthorized()
        }
        response
    }

    private val loggingInterceptor = HttpLoggingInterceptor().apply {
        level = HttpLoggingInterceptor.Level.BASIC
        redactHeader("Authorization")
        redactHeader("X-Visitor-Token")
    }

    val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .addInterceptor(authAndHostInterceptor)
        .addInterceptor(loggingInterceptor)
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .pingInterval(25, TimeUnit.SECONDS)
        .build()

    // Dedicated OkHttpClient for Laravel Reverb WebSockets (never rewrites paths or prepends /api/v1)
    val wsOkHttpClient: OkHttpClient = OkHttpClient.Builder()
        .addInterceptor(loggingInterceptor)
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .pingInterval(25, TimeUnit.SECONDS)
        .build()

    val apiService: TimbreApiService = Retrofit.Builder()
        .baseUrl(sessionStore.cachedBaseUrl)
        .client(okHttpClient)
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .build()
        .create(TimbreApiService::class.java)
}
