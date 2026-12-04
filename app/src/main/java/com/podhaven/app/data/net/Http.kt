package com.podhaven.app.data.net

import okhttp3.OkHttpClient
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

object Http {
    const val USER_AGENT = "Podhaven/1.0 (Android podcast app)"

    /** Called when a request fails in a way that suggests the connection itself is dead (set by the app). */
    @Volatile var onConnectionFailure: (() -> Unit)? = null

    /** Shared client. Short connect timeout so a dead connection fails fast instead of hanging. */
    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .addInterceptor { chain ->
                try {
                    chain.proceed(chain.request().newBuilder().header("User-Agent", USER_AGENT).build())
                } catch (e: java.io.IOException) {
                    val dead = e is UnknownHostException || e is ConnectException || e is NoRouteToHostException ||
                        (e is InterruptedIOException && e.message != "Canceled" && !chain.call().isCanceled())
                    if (dead) onConnectionFailure?.invoke()
                    throw e
                }
            }
            .build()
    }

    /** For quick lookups the UI waits on (Discover, search, update check, chapters): never more than 12 s in total. */
    val quick: OkHttpClient by lazy { client.newBuilder().callTimeout(12, TimeUnit.SECONDS).build() }

    /** For feeds, which can be several MB: 45 s in total. */
    val feeds: OkHttpClient by lazy { client.newBuilder().callTimeout(45, TimeUnit.SECONDS).build() }
}
