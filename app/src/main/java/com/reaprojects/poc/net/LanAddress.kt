package com.reaprojects.poc.net

import java.net.Inet4Address
import java.net.NetworkInterface

/**
 * Local IPv4 addresses of this device, for the lobby's "conectate a
 * 192.168.x.y" line. Pure JVM (java.net), so it is unit-testable and needs
 * no Wi-Fi permission: enumerating interfaces is enough to show the address
 * the peer must type, and it also works on Ethernet/emulator NAT/VPN.
 */
object LanAddress {

    /** Non-loopback, non-link-local IPv4 addresses, most LAN-like first. */
    fun ipv4(): List<String> {
        val addresses = mutableListOf<Pair<Int, String>>()
        val interfaces = runCatching { NetworkInterface.getNetworkInterfaces() }.getOrNull() ?: return emptyList()
        for (nif in interfaces) {
            val up = runCatching { nif.isUp }.getOrDefault(false)
            if (!up) continue
            if (runCatching { nif.isLoopback }.getOrDefault(true)) continue
            for (address in nif.inetAddresses) {
                val v4 = address as? Inet4Address ?: continue
                if (v4.isLoopbackAddress || v4.isLinkLocalAddress) continue
                val host = v4.hostAddress ?: continue
                // 192.168/10.0/172.16 private ranges first, then the rest.
                addresses += (if (isPrivate(v4)) 0 else 1) to host
            }
        }
        return addresses.sortedBy { it.first }.map { it.second }.distinct()
    }

    fun primary(): String? = ipv4().firstOrNull()

    private fun isPrivate(address: Inet4Address): Boolean {
        val octets = address.address.map { it.toInt() and 0xFF }
        if (octets.size != 4) return false
        return octets[0] == 10 ||
            (octets[0] == 192 && octets[1] == 168) ||
            (octets[0] == 172 && octets[1] in 16..31)
    }
}
