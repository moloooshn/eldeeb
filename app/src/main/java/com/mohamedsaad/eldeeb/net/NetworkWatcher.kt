package com.mohamedsaad.eldeeb.net

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Tracks whether the default network is Wi-Fi, which the "Wi-Fi only" rule needs. */
class NetworkWatcher(context: Context) {

    private val cm = context.getSystemService(ConnectivityManager::class.java)
    private val _isWifi = MutableStateFlow(readWifi())
    val isWifi: StateFlow<Boolean> = _isWifi.asStateFlow()

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) { _isWifi.value = readWifi() }
        override fun onLost(network: Network) { _isWifi.value = readWifi() }
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
            _isWifi.value = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
        }
    }

    fun start() {
        runCatching { cm.registerDefaultNetworkCallback(callback) }
        _isWifi.value = readWifi()
    }

    fun stop() {
        runCatching { cm.unregisterNetworkCallback(callback) }
    }

    private fun readWifi(): Boolean {
        val active = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(active) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }
}
