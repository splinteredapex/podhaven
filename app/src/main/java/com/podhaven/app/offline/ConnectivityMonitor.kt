package com.podhaven.app.offline

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.provider.Settings
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val PROBE_URL = "https://connectivitycheck.gstatic.com/generate_204"

data class NetState(
    val connected: Boolean,
    val unmetered: Boolean,
    val airplane: Boolean,
)

/** UNREACHABLE = the phone says it's connected, but nothing gets through (dead Wi-Fi, sign-in page, no signal). */
enum class OfflineReason { NONE, AIRPLANE, NO_CONNECTION, UNREACHABLE, MANUAL }

/**
 * Tracks network + aeroplane mode. Offline mode switches on automatically
 * when aeroplane mode is on, when there is no validated internet, or when
 * the user forces it in Settings.
 */
class ConnectivityMonitor(
    private val context: Context,
    forceOffline: StateFlow<Boolean>,
    private val scope: CoroutineScope,
) {
    private val _unreachable = MutableStateFlow(false)
    private val probing = java.util.concurrent.atomic.AtomicBoolean(false)
    private val probeClient by lazy {
        com.podhaven.app.data.net.Http.client.newBuilder()
            .callTimeout(5, java.util.concurrent.TimeUnit.SECONDS).build()
    }
    private val cm = context.getSystemService(ConnectivityManager::class.java)
    private val _net = MutableStateFlow(read())
    val net: StateFlow<NetState> = _net.asStateFlow()

    val offlineReason: StateFlow<OfflineReason> = combine(_net, forceOffline, _unreachable) { n, forced, dead ->
        when {
            forced -> OfflineReason.MANUAL
            n.airplane && !n.connected -> OfflineReason.AIRPLANE
            !n.connected -> OfflineReason.NO_CONNECTION
            dead -> OfflineReason.UNREACHABLE
            else -> OfflineReason.NONE
        }
    }.stateIn(scope, SharingStarted.Eagerly, OfflineReason.NONE)

    val isOffline: Boolean get() = offlineReason.value != OfflineReason.NONE

    init {
        cm.registerNetworkCallback(
            NetworkRequest.Builder().addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build(),
            object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) { refresh() }
                override fun onLost(network: Network) { refresh() }
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) { refresh() }
            },
        )
        ContextCompat.registerReceiver(
            context,
            object : BroadcastReceiver() {
                override fun onReceive(c: Context, i: Intent) { refresh() }
            },
            IntentFilter(Intent.ACTION_AIRPLANE_MODE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    fun refresh() {
        _net.value = read()
        if (_unreachable.value) checkReachable()
    }

    /**
     * A request just failed as if the connection were dead. Confirm with a tiny probe (the same check Android uses);
     * if that fails too, switch to offline mode and keep re-checking every 15 s until the connection works again.
     * One broken podcast host can't trigger this: the probe goes to a different, reliable server.
     */
    fun checkReachable() {
        if (!_net.value.connected || !probing.compareAndSet(false, true)) return
        scope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                while (true) {
                    val ok = runCatching {
                        probeClient.newCall(okhttp3.Request.Builder().url(PROBE_URL).build()).execute().use { it.code == 204 }
                    }.getOrDefault(false)
                    if (ok || !_net.value.connected) {
                        if (_unreachable.value) com.podhaven.app.util.AppLog.i("Net", "Connection working again")
                        _unreachable.value = false
                        break
                    }
                    if (!_unreachable.value) com.podhaven.app.util.AppLog.w("Net", "Connected but no internet: offline mode")
                    _unreachable.value = true
                    kotlinx.coroutines.delay(15_000)
                }
            } finally { probing.set(false) }
        }
    }

    private fun read(): NetState {
        val caps = cm.activeNetwork?.let { cm.getNetworkCapabilities(it) }
        val connected = caps != null &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        val unmetered = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == true
        val airplane = Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1
        return NetState(connected, unmetered, airplane)
    }
}
