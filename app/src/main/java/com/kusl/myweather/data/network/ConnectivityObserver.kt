package com.kusl.myweather.data.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged

enum class NetworkStatus(val label: String) {
    Wifi("Online \u00B7 Wi-Fi"),
    Cellular("Online \u00B7 Cellular"),
    Other("Online"),
    Offline("Offline"),
}

class ConnectivityObserver(context: Context) {
    private val manager = context.getSystemService(ConnectivityManager::class.java)

    val status: Flow<NetworkStatus> = callbackFlow {
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                trySend(networkCapabilities.toStatus())
            }

            override fun onLost(network: Network) {
                trySend(NetworkStatus.Offline)
            }
        }
        trySend(currentStatus())
        manager?.registerDefaultNetworkCallback(callback)
        awaitClose { manager?.unregisterNetworkCallback(callback) }
    }.distinctUntilChanged()

    private fun currentStatus(): NetworkStatus {
        val manager = manager ?: return NetworkStatus.Offline
        return manager.getNetworkCapabilities(manager.activeNetwork)?.toStatus() ?: NetworkStatus.Offline
    }

    private fun NetworkCapabilities.toStatus(): NetworkStatus = when {
        !hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) -> NetworkStatus.Offline
        hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NetworkStatus.Wifi
        hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> NetworkStatus.Cellular
        else -> NetworkStatus.Other
    }
}
