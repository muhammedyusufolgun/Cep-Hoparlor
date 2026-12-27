package com.olgun.cephoparlor

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.net.Inet4Address
import java.net.NetworkInterface

/** Resolve only the selected network; never accidentally route Bluetooth through Wi-Fi. */
object PanAddress {
    private fun usable(address: Inet4Address) = address.isSiteLocalAddress && !address.isLoopbackAddress
    private fun interfaces(matches: (String) -> Boolean): Inet4Address? = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && matches(it.name.lowercase()) }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>().firstOrNull(::usable)
    }.getOrNull()
    fun find(context: Context, bluetooth: Boolean): Inet4Address? {
        val capability = if (bluetooth) NetworkCapabilities.TRANSPORT_BLUETOOTH else NetworkCapabilities.TRANSPORT_WIFI
        val fromNetwork = runCatching {
            val manager = context.getSystemService(ConnectivityManager::class.java)
            manager.allNetworks.filter { manager.getNetworkCapabilities(it)?.hasTransport(capability) == true }
                .flatMap { manager.getLinkProperties(it)?.linkAddresses.orEmpty() }
                .map { it.address }.filterIsInstance<Inet4Address>().firstOrNull(::usable)
        }.getOrNull()
        return fromNetwork ?: interfaces { name ->
            if (bluetooth) name.startsWith("bnep") || name.startsWith("bt-pan") ||
                name.startsWith("btpan") || name.startsWith("bluetooth") || name.startsWith("pan")
            else name.startsWith("wlan") || name.startsWith("wifi") || name.startsWith("swlan")
        }
    }
}
