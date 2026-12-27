package com.olgun.cephoparlor

import java.net.Inet4Address
import java.net.NetworkInterface

/** Only recognized Bluetooth PAN interfaces; never silently fall back to Wi-Fi. */
object PanAddress {
    fun find(): Inet4Address? = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { iface ->
                val name = iface.name.lowercase()
                iface.isUp && (name.startsWith("bnep") || name.startsWith("bt-pan") ||
                    name.startsWith("btpan") || name.startsWith("bluetooth"))
            }.flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .firstOrNull { it.isSiteLocalAddress && !it.isLoopbackAddress }
    }.getOrNull()
}
