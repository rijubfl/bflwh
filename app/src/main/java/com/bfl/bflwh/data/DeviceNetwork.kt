package com.bfl.bflwh.data

import android.content.Context
import android.net.ConnectivityManager
import java.net.Inet4Address

object DeviceNetwork {

    /** The device's current IPv4 address (e.g. 10.20.228.48), or null when not connected. */
    fun localIpv4(context: Context): String? {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return null
        val network = cm.activeNetwork ?: return null
        return cm.getLinkProperties(network)
            ?.linkAddresses
            ?.map { it.address }
            ?.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
            ?.hostAddress
    }

    /** Server IP convention: same subnet as the device, last part ".2" (10.20.228.48 -> 10.20.228.2). */
    fun defaultServerIp(context: Context): String? =
        localIpv4(context)?.substringBeforeLast('.')?.plus(".2")
}
