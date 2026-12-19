package com.sajid.freefall.control

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper

/** Reports whether the internet is reachable, as Android itself judges it. */
class NetworkMonitor(
    context: Context,
    /** A TV often cannot reach Google's check server, so Android never marks its working Wi-Fi as validated. */
    private val lenient: Boolean = false,
    private val onChange: (Boolean) -> Unit,
) {
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    /** A move from Wi-Fi to mobile data drops the network briefly, so offline is only reported if it lasts. */
    private val lost = Runnable { onChange(false) }

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
            val usable = usable(capabilities)
            main.post {
                main.removeCallbacks(lost)
                if (usable) onChange(true) else main.postDelayed(lost, SETTLE_MS)
            }
        }

        override fun onLost(network: Network) {
            main.post {
                main.removeCallbacks(lost)
                main.postDelayed(lost, SETTLE_MS)
            }
        }
    }

    private fun usable(capabilities: NetworkCapabilities) =
        capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            (lenient || capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED))

    /** Starts watching and returns false only when there is no network at all right now. */
    fun start(): Boolean = runCatching {
        connectivity.registerDefaultNetworkCallback(callback)
        connectivity.activeNetwork != null
    }.getOrDefault(true)

    fun hasNetwork(): Boolean = runCatching { connectivity.activeNetwork != null }.getOrDefault(true)

    private companion object {
        const val SETTLE_MS = 2_500L
    }
}
