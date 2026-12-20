package com.example.engine.subnet

import com.example.model.SubnetCalculation

class IpCidrCalculator {

    fun parseIpToInt(ip: String): Int? {
        val parts = ip.trim().split(".")
        if (parts.size != 4) return null
        var result = 0
        for (part in parts) {
            val octet = part.toIntOrNull() ?: return null
            if (octet !in 0..255) return null
            result = (result shl 8) or octet
        }
        return result
    }

    fun intToIp(value: Int): String {
        return listOf(
            (value ushr 24) and 0xFF,
            (value ushr 16) and 0xFF,
            (value ushr 8) and 0xFF,
            value and 0xFF
        ).joinToString(".")
    }

    fun intToBinaryOctets(value: Int): List<String> {
        return listOf(
            (value ushr 24) and 0xFF,
            (value ushr 16) and 0xFF,
            (value ushr 8) and 0xFF,
            value and 0xFF
        ).map { it.toString(2).padStart(8, '0') }
    }

    fun prefixToMaskInt(prefix: Int): Int {
        if (prefix <= 0) return 0
        if (prefix >= 32) return -1
        return -1 shl (32 - prefix)
    }

    fun calculate(ipText: String, prefix: Int): SubnetCalculation {
        val ipInt = parseIpToInt(ipText) ?: return SubnetCalculation(
            inputIp = ipText,
            prefix = prefix,
            isValid = false
        )
        val clampedPrefix = prefix.coerceIn(0, 32)
        val maskInt = prefixToMaskInt(clampedPrefix)
        val wildcardInt = maskInt.inv()
        val networkInt = ipInt and maskInt
        val broadcastInt = networkInt or wildcardInt

        val totalAddresses: Long = 1L shl (32 - clampedPrefix)
        val usableHosts: Long = when {
            clampedPrefix == 32 -> 1L
            clampedPrefix == 31 -> 2L
            totalAddresses <= 2L -> 0L
            else -> totalAddresses - 2L
        }

        val firstHostInt = when {
            clampedPrefix == 32 -> networkInt
            clampedPrefix == 31 -> networkInt
            else -> networkInt + 1
        }
        val lastHostInt = when {
            clampedPrefix == 32 -> networkInt
            clampedPrefix == 31 -> broadcastInt
            else -> broadcastInt - 1
        }

        val firstOctet = (ipInt ushr 24) and 0xFF
        val secondOctet = (ipInt ushr 16) and 0xFF
        val note = when {
            firstOctet == 10 -> "RFC 1918 Private (10.0.0.0/8)"
            firstOctet == 172 && secondOctet in 16..31 -> "RFC 1918 Private (172.16.0.0/12)"
            firstOctet == 192 && secondOctet == 168 -> "RFC 1918 Private (192.168.0.0/16)"
            firstOctet == 100 && secondOctet in 64..127 -> "RFC 6598 CGNAT (100.64.0.0/10)"
            firstOctet == 169 && secondOctet == 254 -> "RFC 3927 Link-Local"
            clampedPrefix == 31 -> "RFC 3021 Point-to-Point (/31)"
            clampedPrefix == 32 -> "Host Route (/32)"
            else -> "Public / Routable IPv4"
        }

        return SubnetCalculation(
            inputIp = ipText.trim(),
            prefix = clampedPrefix,
            isValid = true,
            networkAddress = intToIp(networkInt),
            broadcastAddress = intToIp(broadcastInt),
            subnetMask = intToIp(maskInt),
            wildcardMask = intToIp(wildcardInt),
            firstHost = intToIp(firstHostInt),
            lastHost = intToIp(lastHostInt),
            usableHosts = usableHosts,
            binaryOctets = intToBinaryOctets(ipInt),
            ipClassNote = note
        )
    }

    fun summarizeCidrs(cidrs: List<Pair<String, Int>>): String {
        // Compare as unsigned 32-bit values: signed Int ordering puts 128.0.0.0+ before 10.x.
        fun u(v: Int): Long = v.toLong() and 0xFFFFFFFFL
        val networks = cidrs.mapNotNull { (ip, p) ->
            parseIpToInt(ip)?.let { u(it and prefixToMaskInt(p)) }
        }
        val broadcasts = cidrs.mapNotNull { (ip, p) ->
            parseIpToInt(ip)?.let { u((it and prefixToMaskInt(p)) or prefixToMaskInt(p).inv()) }
        }
        val minIp = networks.minOrNull() ?: return "0.0.0.0/0"
        val maxIp = broadcasts.maxOrNull() ?: return "0.0.0.0/0"
        val diff = (minIp xor maxIp).toInt()
        val commonPrefix = if (diff == 0) 32 else Integer.numberOfLeadingZeros(diff)
        val summaryNet = minIp.toInt() and prefixToMaskInt(commonPrefix)
        return "${intToIp(summaryNet)}/$commonPrefix"
    }
}
