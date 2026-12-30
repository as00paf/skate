package com.pafoid.skate.engine.net

import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface

/** The host's addresses other machines on its network can reach: sent with a join code and shown to players. */
object LanAddresses {
    /**
     * This machine's LAN addresses (reads the network interfaces, opens no socket). Empty when they cannot be read.
     * Takes milliseconds or more (Windows asks every adapter for each interface's state): never call it per frame.
     */
    fun local(): List<String> = runCatching {
        NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            .filter { filter(it.inetAddresses.toList()).isNotEmpty() }
            .filter { runCatching { it.isUp && !it.isLoopback && !it.isVirtual }.getOrDefault(false) }
            .flatMap { it.inetAddresses.toList() }
    }.map(::filter).getOrDefault(emptyList())

    /**
     * Keeps unicast addresses another machine can use: no loopback, wildcard, multicast or IPv6 link-local (those need
     * a zone id the other machine does not share). IPv4 first, duplicates removed, IPv6 without its zone.
     */
    fun filter(addresses: List<InetAddress>): List<String> = addresses
        .filter { !it.isLoopbackAddress && !it.isAnyLocalAddress && !it.isMulticastAddress && !it.isLinkLocalAddress }
        .sortedBy { if (it is Inet4Address) 0 else 1 }
        .map { it.hostAddress.substringBefore('%') }
        .distinct()
}
