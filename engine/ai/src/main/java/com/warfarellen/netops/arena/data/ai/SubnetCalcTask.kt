package com.warfarellen.netops.arena.data.ai

import com.warfarellen.netops.arena.engine.subnet.SubnetEngineContract
import org.json.JSONObject
import java.util.Locale

/**
 * AI task type SUBNET_CALC: the model supplies only the story and the inputs ("ip", "prefix", "ask");
 * the accepted answers come from the subnet engine, so an arithmetic slip of the model can never reach the player.
 */
object SubnetCalcTask {

    data class Computed(val answers: List<String>, val hint: String)

    val ASKS = listOf("NETWORK", "BROADCAST", "FIRST_HOST", "LAST_HOST", "MASK", "WILDCARD", "HOSTS")

    fun build(obj: JSONObject, engine: SubnetEngineContract): Computed? {
        val ip = obj.optString("ip").trim()
        val prefix = obj.optInt("prefix", -1)
        if (prefix !in 0..32 || engine.parseIpToInt(ip) == null) return null
        val calc = engine.calculate(ip, prefix)
        if (!calc.isValid) return null
        return when (obj.optString("ask").trim().uppercase(Locale.US)) {
            "NETWORK" -> Computed(listOf(calc.networkAddress, "${calc.networkAddress}/$prefix"), "IPv4-адрес сети, например 10.0.0.0")
            "BROADCAST" -> Computed(listOf(calc.broadcastAddress), "IPv4-адрес, например 10.0.0.255")
            "FIRST_HOST" -> Computed(listOf(calc.firstHost), "IPv4-адрес первого хоста")
            "LAST_HOST" -> Computed(listOf(calc.lastHost), "IPv4-адрес последнего хоста")
            "MASK" -> Computed(listOf(calc.subnetMask), "Маска в десятичном виде, например 255.255.255.0")
            "WILDCARD" -> Computed(listOf(calc.wildcardMask), "Wildcard-маска в десятичном виде")
            "HOSTS" -> Computed(listOf(calc.usableHosts.toString()), "Число доступных адресов хостов (целое число)")
            else -> null
        }
    }
}
