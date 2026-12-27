package com.warfarellen.netops.arena.data.ai

import com.warfarellen.netops.arena.engine.ai.R
import com.warfarellen.netops.arena.engine.subnet.SubnetEngineContract
import com.warfarellen.netops.arena.model.AppText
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
            "NETWORK" -> Computed(listOf(calc.networkAddress, "${calc.networkAddress}/$prefix"), AppText.get(R.string.subnet_task_ipv4_network_address_e_g_10_0_0_0))
            "BROADCAST" -> Computed(listOf(calc.broadcastAddress), AppText.get(R.string.subnet_task_ipv4_address_e_g_10_0_0_255))
            "FIRST_HOST" -> Computed(listOf(calc.firstHost), AppText.get(R.string.subnet_task_ipv4_address_of_the_first_host))
            "LAST_HOST" -> Computed(listOf(calc.lastHost), AppText.get(R.string.subnet_task_ipv4_address_of_the_last_host))
            "MASK" -> Computed(listOf(calc.subnetMask), AppText.get(R.string.subnet_task_mask_in_decimal_form_e_g_255_255_255_0))
            "WILDCARD" -> Computed(listOf(calc.wildcardMask), AppText.get(R.string.subnet_task_wildcard_mask_in_decimal_form))
            "HOSTS" -> Computed(listOf(calc.usableHosts.toString()), AppText.get(R.string.subnet_task_number_of_usable_host_addresses_an_integer))
            else -> null
        }
    }
}
