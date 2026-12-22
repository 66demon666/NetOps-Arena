package com.warfarellen.netops.arena.model

import androidx.compose.runtime.Immutable

@Immutable
data class SubnetCalculation(
    val inputIp: String,
    val prefix: Int,
    val isValid: Boolean,
    val networkAddress: String = "",
    val broadcastAddress: String = "",
    val subnetMask: String = "",
    val wildcardMask: String = "",
    val firstHost: String = "",
    val lastHost: String = "",
    val usableHosts: Long = 0L,
    val binaryOctets: List<String> = emptyList(),
    val ipClassNote: String = ""
)
