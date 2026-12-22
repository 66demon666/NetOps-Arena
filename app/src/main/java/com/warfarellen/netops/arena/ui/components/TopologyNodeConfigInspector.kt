package com.warfarellen.netops.arena.ui.components

import com.warfarellen.netops.arena.R

import androidx.compose.ui.res.stringResource

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.SettingsApplications
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.model.NodeConfigRequirement
import com.warfarellen.netops.arena.model.TopologyDeviceConfig
import com.warfarellen.netops.arena.model.TopologyNodeSpec
import com.warfarellen.netops.arena.model.TopologyNodeType
import com.warfarellen.netops.arena.ui.theme.AmberTertiary
import com.warfarellen.netops.arena.ui.theme.CrimsonError
import com.warfarellen.netops.arena.ui.theme.EmeraldSecondary
import com.warfarellen.netops.arena.ui.theme.JetBrainsMonoFontFamily

@Composable
fun TopologyNodeConfigInspector(
    nodes: List<TopologyNodeSpec>,
    selectedNodeId: String?,
    editable: Boolean,
    requiredConfigs: List<NodeConfigRequirement> = emptyList(),
    onSelectNode: (String) -> Unit,
    onSaveConfig: (nodeId: String, config: TopologyDeviceConfig) -> Unit,
    modifier: Modifier = Modifier
) {
    val activeNode = nodes.firstOrNull { it.id == selectedNodeId } ?: nodes.firstOrNull() ?: return
    val cfg = activeNode.config

    var adminUp by remember(activeNode.id, cfg.adminUp) { mutableStateOf(cfg.adminUp) }
    var managementIp by remember(activeNode.id, cfg.managementIp) { mutableStateOf(cfg.managementIp) }
    var mtuText by remember(activeNode.id, cfg.mtu) { mutableStateOf(cfg.mtu.toString()) }
    var vlanText by remember(activeNode.id, cfg.vlanId) { mutableStateOf(cfg.vlanId?.toString().orEmpty()) }
    var stpText by remember(activeNode.id, cfg.stpPriority) { mutableStateOf(cfg.stpPriority?.toString().orEmpty()) }
    var ospfText by remember(activeNode.id, cfg.ospfArea) { mutableStateOf(cfg.ospfArea?.toString().orEmpty()) }
    var bgpText by remember(activeNode.id, cfg.bgpAsn) { mutableStateOf(cfg.bgpAsn?.toString().orEmpty()) }
    var fwPolicy by remember(activeNode.id, cfg.firewallPolicy) { mutableStateOf(cfg.firewallPolicy) }
    var customMap by remember(activeNode.id, cfg.customSettings) { mutableStateOf(cfg.customSettings) }
    var newCustomKey by remember(activeNode.id) { mutableStateOf("") }
    var newCustomVal by remember(activeNode.id) { mutableStateOf("") }

    fun buildConfig(
        nextAdminUp: Boolean = adminUp,
        nextMtu: String = mtuText,
        nextStp: String = stpText,
        nextPolicy: String = fwPolicy,
        nextCustom: Map<String, String> = customMap
    ): TopologyDeviceConfig {
        return TopologyDeviceConfig(
            managementIp = managementIp.trim(),
            vlanId = vlanText.trim().toIntOrNull(),
            stpPriority = nextStp.trim().toIntOrNull(),
            mtu = nextMtu.trim().toIntOrNull()?.coerceIn(68, 65535) ?: 1500,
            ospfArea = ospfText.trim().toIntOrNull(),
            bgpAsn = bgpText.trim().toIntOrNull(),
            firewallPolicy = nextPolicy.trim(),
            adminUp = nextAdminUp,
            customSettings = nextCustom
        )
    }

    val nodeReqs = remember(requiredConfigs, activeNode.id) {
        requiredConfigs.filter { it.nodeId == activeNode.id }
    }
    val statusBadge = buildString {
        append(activeNode.label)
        append(" • ")
        append(if (adminUp) "UP" else "DOWN")
        if (nodeReqs.isNotEmpty()) append(stringResource(R.string.topology_node_config_inspector_tz, nodeReqs.size))
    }

    BlueprintCollapsibleCard(
        title = stringResource(R.string.topology_node_config_inspector_parametry_ustroystva),
        subtitle = "${activeNode.type.titleRu} • ${managementIp.ifBlank { stringResource(R.string.node_ip_unset) }}",
        badgeText = statusBadge,
        icon = Icons.Rounded.Tune,
        accent = if (nodeReqs.isNotEmpty()) AmberTertiary else MaterialTheme.colorScheme.primary,
        initiallyExpanded = nodeReqs.isNotEmpty(),
        modifier = modifier,
        testTag = "topology_node_config_inspector"
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {

            // Quick Node Selector Strip
            ChipFlow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                nodes.forEach { n ->
                    val hasReq = requiredConfigs.any { it.nodeId == n.id }
                    FilterChip(
                        selected = n.id == activeNode.id,
                        onClick = { onSelectNode(n.id) },
                        label = {
                            Text(
                                text = if (hasReq) "${n.label} *" else n.label,
                                style = MaterialTheme.typography.labelSmall
                            )
                        },
                        modifier = Modifier.testTag("config_select_node_${n.id}")
                    )
                }
            }

            if (nodeReqs.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, AmberTertiary.copy(alpha = 0.4f))
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.topology_node_config_inspector_trebovaniya_zadachi_dlya, activeNode.label),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = AmberTertiary
                        )
                        nodeReqs.forEach { req ->
                            Text(
                                text = "• ${req.descriptionRu.ifBlank { "${req.fieldKey} = ${req.expectedValue}" }}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            // Admin UP Toggle
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainer
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = stringResource(R.string.topology_node_config_inspector_sostoyanie_interfeysa_admin_up),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = if (adminUp) stringResource(R.string.topology_node_config_inspector_porty_i_forvarding_aktivny) else stringResource(R.string.topology_node_config_inspector_shutdown_trafik_cherez_uzel),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (adminUp) EmeraldSecondary else CrimsonError
                        )
                    }
                    Switch(
                        checked = adminUp,
                        enabled = editable,
                        onCheckedChange = { checked ->
                            adminUp = checked
                            onSaveConfig(activeNode.id, buildConfig(nextAdminUp = checked))
                        },
                        modifier = Modifier.testTag("node_cfg_admin_switch")
                    )
                }
            }

            // Basic IP & MTU
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = managementIp,
                    onValueChange = { managementIp = it },
                    enabled = editable,
                    singleLine = true,
                    label = { Text("IP / Loopback") },
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                    modifier = Modifier
                        .weight(1.4f)
                        .testTag("node_cfg_ip_input")
                )
                OutlinedTextField(
                    value = mtuText,
                    onValueChange = { mtuText = it.filter(Char::isDigit) },
                    enabled = editable,
                    singleLine = true,
                    label = { Text("MTU") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("node_cfg_mtu_input")
                )
            }

            if (editable) {
                ChipFlow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(1420, 1500, 1600, 9000, 9216).forEach { presetMtu ->
                        FilterChip(
                            selected = mtuText == presetMtu.toString(),
                            onClick = {
                                val next = presetMtu.toString()
                                mtuText = next
                                onSaveConfig(activeNode.id, buildConfig(nextMtu = next))
                            },
                            label = { Text("MTU $presetMtu") }
                        )
                    }
                }
            }

            // L2 / L3 Protocol Fields (collapsible)
            val protoBadge = listOfNotNull(
                vlanText.takeIf { it.isNotBlank() }?.let { "V$it" },
                ospfText.takeIf { it.isNotBlank() }?.let { "OSPF $it" },
                bgpText.takeIf { it.isNotBlank() }?.let { "AS$it" },
                fwPolicy.takeIf { it.isNotBlank() }
            ).joinToString(" · ").ifBlank { stringResource(R.string.topology_node_config_inspector_ne_zadany) }

            BlueprintCollapsibleSection(
                title = stringResource(R.string.topology_node_config_inspector_l2_l3_protokoly_i),
                badgeText = protoBadge,
                initiallyExpanded = nodeReqs.any {
                    it.fieldKey in setOf("vlanId", "stpPriority", "ospfArea", "bgpAsn", "firewallPolicy")
                },
                testTag = "node_cfg_protocols_section"
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = vlanText,
                        onValueChange = { vlanText = it.filter(Char::isDigit) },
                        enabled = editable,
                        singleLine = true,
                        label = { Text("VLAN ID") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("node_cfg_vlan_input")
                    )
                    OutlinedTextField(
                        value = stpText,
                        onValueChange = { stpText = it.filter(Char::isDigit) },
                        enabled = editable,
                        singleLine = true,
                        label = { Text("STP Priority") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("node_cfg_stp_input")
                    )
                }

                if (editable && activeNode.type == TopologyNodeType.SWITCH) {
                    ChipFlow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(4096, 8192, 32768).forEach { prio ->
                            FilterChip(
                                selected = stpText == prio.toString(),
                                onClick = {
                                    val next = prio.toString()
                                    stpText = next
                                    onSaveConfig(activeNode.id, buildConfig(nextStp = next))
                                },
                                label = { Text("STP $prio") }
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = ospfText,
                        onValueChange = { ospfText = it.filter(Char::isDigit) },
                        enabled = editable,
                        singleLine = true,
                        label = { Text("OSPF Area") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("node_cfg_ospf_input")
                    )
                    OutlinedTextField(
                        value = bgpText,
                        onValueChange = { bgpText = it.filter(Char::isDigit) },
                        enabled = editable,
                        singleLine = true,
                        label = { Text("BGP ASN") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("node_cfg_bgp_input")
                    )
                }

                if (activeNode.type == TopologyNodeType.FIREWALL || fwPolicy.isNotBlank() || nodeReqs.any { it.fieldKey == "firewallPolicy" }) {
                    OutlinedTextField(
                        value = fwPolicy,
                        onValueChange = { fwPolicy = it },
                        enabled = editable,
                        singleLine = true,
                        label = { Text("Firewall / ACL Policy") },
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("node_cfg_fw_input")
                    )
                    if (editable) {
                        ChipFlow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf("STRICT_DMZ", "ALLOW_ALL", "WG_CRYPTOKEY", "DROP_UNTRUSTED").forEach { pol ->
                                FilterChip(
                                    selected = fwPolicy == pol,
                                    onClick = {
                                        fwPolicy = pol
                                        onSaveConfig(activeNode.id, buildConfig(nextPolicy = pol))
                                    },
                                    label = { Text(pol) }
                                )
                            }
                        }
                    }
                }
            }

            // Task-Specific / Custom Settings (collapsible)
            if (customMap.isNotEmpty() || editable) {
                BlueprintCollapsibleSection(
                    title = stringResource(R.string.topology_node_config_inspector_dop_parametry_zadachi),
                    badgeText = if (customMap.isEmpty()) "0" else stringResource(R.string.topology_node_config_inspector_sht, customMap.size),
                    icon = Icons.Rounded.SettingsApplications,
                    initiallyExpanded = customMap.isNotEmpty(),
                    testTag = "node_cfg_custom_section"
                ) {
                    customMap.entries.forEach { (key, value) ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = value,
                                onValueChange = { updatedVal ->
                                    val next = customMap.toMutableMap()
                                    next[key] = updatedVal
                                    customMap = next
                                },
                                enabled = editable,
                                singleLine = true,
                                label = { Text(key) },
                                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("node_cfg_custom_$key")
                            )
                            if (editable) {
                                IconButton(
                                    onClick = {
                                        val next = customMap.toMutableMap()
                                        next.remove(key)
                                        customMap = next
                                        onSaveConfig(activeNode.id, buildConfig(nextCustom = next))
                                    }
                                ) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.topology_node_config_inspector_udalit, key), tint = CrimsonError)
                                }
                            }
                        }
                    }

                    if (editable) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = newCustomKey,
                                onValueChange = { newCustomKey = it },
                                singleLine = true,
                                label = { Text(stringResource(R.string.topology_node_config_inspector_klyuch_napr_vni)) },
                                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = newCustomVal,
                                onValueChange = { newCustomVal = it },
                                singleLine = true,
                                label = { Text(stringResource(R.string.topology_node_config_inspector_znachenie)) },
                                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                enabled = newCustomKey.isNotBlank() && newCustomVal.isNotBlank(),
                                onClick = {
                                    val next = customMap.toMutableMap()
                                    next[newCustomKey.trim()] = newCustomVal.trim()
                                    customMap = next
                                    newCustomKey = ""
                                    newCustomVal = ""
                                    onSaveConfig(activeNode.id, buildConfig(nextCustom = next))
                                }
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.topology_node_config_inspector_dobavit_parametr), tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }

            if (editable) {
                Button(
                    onClick = { onSaveConfig(activeNode.id, buildConfig()) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("node_cfg_apply_button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.secondary,
                        contentColor = MaterialTheme.colorScheme.onSecondary
                    )
                ) {
                    Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.topology_node_config_inspector_primenit_nastroyki_k, activeNode.label), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
