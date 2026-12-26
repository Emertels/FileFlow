package com.fileflow.core.discovery

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import java.net.Inet4Address
import java.net.NetworkInterface

/**
 * Observa conectividade local (Wi-Fi, Ethernet) e expõe os endereços IPv4
 * do aparelho — usados para anunciar o serviço e diagnosticar falhas
 * ("parece que você está sem rede" etc.).
 */
class LinkMonitor(context: Context) {

    interface Listener {
        fun onNetworkChanged()
    }

    private val connectivity =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private val listeners = mutableListOf<Listener>()

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = notifyChanged()
        override fun onLost(network: Network) = notifyChanged()
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) =
            notifyChanged()
    }

    init {
        connectivity.registerNetworkCallback(
            NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build(),
            callback,
        )
    }

    fun addListener(listener: Listener) {
        synchronized(listeners) { listeners.add(listener) }
    }

    fun removeListener(listener: Listener) {
        synchronized(listeners) { listeners.remove(listener) }
    }

    fun isOnline(): Boolean {
        val networks = connectivity.allNetworks ?: return false
        return networks.any { net ->
            val caps = connectivity.getNetworkCapabilities(net) ?: return@any false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        }
    }

    /** IPs locais do aparelho, para exibição e diagnóstico. */
    fun localAddresses(): List<String> {
        val result = ArrayList<String>()
        val interfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
        for (ni in interfaces) {
            if (!ni.isUp || ni.isLoopback) continue
            for (addr in ni.inetAddresses) {
                if (addr is Inet4Address && !addr.isLoopbackAddress) {
                    result.add(addr.hostAddress ?: continue)
                }
            }
        }
        return result
    }

    private fun notifyChanged() {
        val snapshot = synchronized(listeners) { listeners.toList() }
        snapshot.forEach { it.onNetworkChanged() }
    }
}
