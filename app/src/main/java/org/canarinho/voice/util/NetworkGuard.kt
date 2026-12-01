package org.canarinho.voice.util

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest

object NetworkGuard {

    enum class NetworkState {
        UNMETERED_WIFI,
        METERED_OR_CELLULAR,
        OFFLINE
    }

    fun getNetworkState(context: Context): NetworkState {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return NetworkState.OFFLINE
        val activeNetwork = cm.activeNetwork ?: return NetworkState.OFFLINE
        val caps = cm.getNetworkCapabilities(activeNetwork) ?: return NetworkState.OFFLINE

        val hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        if (!hasInternet) return NetworkState.OFFLINE

        val isWifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
        val isUnmetered = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) &&
            !cm.isActiveNetworkMetered

        return if (isWifi && isUnmetered) {
            NetworkState.UNMETERED_WIFI
        } else {
            NetworkState.METERED_OR_CELLULAR
        }
    }

    fun isUnmeteredWifiAvailable(context: Context): Boolean {
        return getNetworkState(context) == NetworkState.UNMETERED_WIFI
    }

    fun registerUnmeteredWifiCallback(
        context: Context,
        onWifiAvailable: () -> Unit
    ): ConnectivityManager.NetworkCallback? {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return null
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
            .build()

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                onWifiAvailable()
            }
        }
        return try {
            cm.registerNetworkCallback(request, callback)
            callback
        } catch (_: Exception) {
            null
        }
    }

    fun unregisterCallback(context: Context, callback: ConnectivityManager.NetworkCallback?) {
        if (callback == null) return
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        try {
            cm.unregisterNetworkCallback(callback)
        } catch (_: Exception) {
        }
    }
}
