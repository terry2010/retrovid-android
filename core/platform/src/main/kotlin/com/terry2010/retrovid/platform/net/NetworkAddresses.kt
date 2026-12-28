package com.terry2010.retrovid.platform.net

import java.net.Inet4Address
import java.net.NetworkInterface

data class IfaceAddress(
    val interfaceName: String,
    val ip: String,
    val isPrivate: Boolean,
    val isHotspotCandidate: Boolean,
    val isVpn: Boolean,
    val isUp: Boolean,
    val isLoopback: Boolean,
)

data class AddressReport(
    val addresses: List<IfaceAddress>,
    val hasVpnInterface: Boolean,
    val hotspotCandidates: List<IfaceAddress>,
)

object NetworkClassifier {
    private val vpnPrefixes = listOf("tun", "ppp", "wg", "utun", "ipsec", "dummy")
    private val wifiHotspotPrefixes = listOf("ap", "swlan", "softap")
    private val usbTetherPrefixes = listOf("rndis", "usb")

    fun isVpnName(name: String): Boolean {
        val n = name.lowercase()
        return vpnPrefixes.any { n.startsWith(it) }
    }

    /** Wi-Fi hotspot/AP interface (e.g. ap0, swlan0, softap0, wlan1+); wlan0 is station Wi-Fi. */
    fun isWifiHotspotName(name: String): Boolean {
        val n = name.lowercase()
        if (wifiHotspotPrefixes.any { n.startsWith(it) }) return true
        if (n.startsWith("wlan")) {
            val suffix = n.removePrefix("wlan").toIntOrNull() ?: return false
            return suffix > 0
        }
        return false
    }

    fun isHotspotName(name: String): Boolean {
        val n = name.lowercase()
        return isWifiHotspotName(n) || usbTetherPrefixes.any { n.startsWith(it) }
    }

    private fun isPrivateV4(ip: String): Boolean {
        val parts = ip.split('.').mapNotNull { it.toIntOrNull() }
        if (parts.size != 4) return false
        val a = parts[0]
        val b = parts[1]
        return a == 10 || (a == 172 && b in 16..31) || (a == 192 && b == 168)
    }

    fun isLinkLocalV4(ip: String): Boolean = ip.startsWith("169.254.")

    /**
     * Pure classifier: excludes loopback/down/VPN/link-local; prioritizes
     * active personal-hotspot interfaces (Wi-Fi AP over station Wi-Fi, then
     * USB tethering) so QR/primary URL stays reachable from the handheld.
     */
    fun classify(entries: List<IfaceAddress>): AddressReport {
        val filtered =
            entries
                .filter {
                    it.isUp && !it.isLoopback && !it.isVpn && !isLinkLocalV4(it.ip) && !it.ip.startsWith("127.")
                }.map {
                    it.copy(isHotspotCandidate = it.isHotspotCandidate || isHotspotName(it.interfaceName))
                }
        val sorted =
            filtered.sortedWith(
                compareBy<IfaceAddress> { priority(it) }
                    .thenBy { if (it.interfaceName.startsWith("wlan")) 0 else 1 }
                    .thenBy { it.interfaceName },
            )
        return AddressReport(
            addresses = sorted,
            hasVpnInterface = entries.any { it.isUp && (it.isVpn || isVpnName(it.interfaceName)) },
            hotspotCandidates = sorted.filter { it.isHotspotCandidate },
        )
    }

    private fun priority(a: IfaceAddress): Int {
        val n = a.interfaceName.lowercase()
        val wlanAp = n.startsWith("wlan") && (n.removePrefix("wlan").toIntOrNull() ?: 0) > 0
        return when {
            // When Wi-Fi STA and personal hotspot are active together, the
            // handheld is connected to the hotspot: prefer its gateway/AP IP
            // for the QR/primary URL instead of the unreachable Wi-Fi LAN IP.
            wlanAp && a.isPrivate -> 0
            n.startsWith("swlan") && a.isPrivate -> 1
            n.startsWith("softap") && a.isPrivate -> 2
            n.startsWith("ap") && a.isPrivate -> 3
            n == "wlan0" && a.isPrivate -> 4
            n.startsWith("wlan") && a.isPrivate -> 5
            usbTetherPrefixes.any { n.startsWith(it) } && a.isPrivate -> 6
            a.isPrivate -> 7
            else -> 8
        }
    }

    fun fromStringAddress(
        name: String,
        ip: String,
        up: Boolean = true,
        loopback: Boolean = false,
    ): IfaceAddress =
        IfaceAddress(
            interfaceName = name,
            ip = ip,
            isPrivate = isPrivateV4(ip),
            isHotspotCandidate = isHotspotName(name),
            isVpn = isVpnName(name),
            isUp = up,
            isLoopback = loopback,
        )
}

object NetworkAddresses {
    fun enumerate(): AddressReport {
        val list = ArrayList<IfaceAddress>()
        try {
            val ifaces = NetworkInterface.getNetworkInterfaces() ?: return AddressReport(emptyList(), false, emptyList())
            for (nif in ifaces) {
                val name = nif.name
                val up =
                    try {
                        nif.isUp
                    } catch (e: Exception) {
                        false
                    }
                val loopback =
                    try {
                        nif.isLoopback
                    } catch (e: Exception) {
                        name.lowercase().startsWith("lo")
                    }
                for (addr in nif.inetAddresses) {
                    if (addr !is Inet4Address) continue
                    val ip = addr.hostAddress ?: continue
                    list.add(NetworkClassifier.fromStringAddress(name, ip, up, loopback))
                }
            }
        } catch (_: Exception) {
        }
        return NetworkClassifier.classify(list)
    }
}
