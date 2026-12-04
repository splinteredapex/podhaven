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

data class NetState(
    val connected: Boolean,
    val unmetered: Boolean,
    val airplane: Boolean,
)

enum class OfflineReason { NONE, AIRPLANE, NO_CONNECTION, MANUAL }

/**
 * Tracks network + aeroplane mode. Offline mode switches on automatically
 * when aeroplane mode is on, when there is no validated internet, or when
 * the user forces it in Settings.
 */
class ConnectivityMonitor(
    private val context: Context,
    forceOffline: StateFlow<Boolean>,
    scope: CoroutineScope,
) {
    private val cm = context.getSystemService(ConnectivityManager::class.java)
    private val _net = MutableStateFlow(read())
    val net: StateFlow<NetState> = _net.asStateFlow()

    val offlineReason: StateFlow<OfflineReason> = combine(_net, forceOffline) { n, forced ->
        when {
            forced -> OfflineReason.MANUAL
            n.airplane && !n.connected -> OfflineReason.AIRPLANE
            !n.connected -> OfflineReason.NO_CONNECTION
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

    fun refresh() { _net.value = read() }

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
