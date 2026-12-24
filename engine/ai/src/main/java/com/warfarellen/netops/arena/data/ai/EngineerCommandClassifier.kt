package com.warfarellen.netops.arena.data.ai

/**
 * Tells commands that change the simulated network from commands that only read it.
 * Read-only commands are recognised first, because they share vocabulary with configuration
 * ("show ip route", "show interfaces", "systemctl status frr").
 */
internal object EngineerCommandClassifier {

    /** Marker the app adds to a turn when the engineer edited the diagram on the canvas. */
    const val DIAGRAM_EDIT_MARKER = "Engineer edited the diagram"

    private val SEPARATORS = Regex("\\n|;|&&|\\|\\|")
    /** Shell or router prompt ("R1(config)#", "root@srv1:~$") and a "R1:" device prefix. */
    private val PROMPT = Regex("^(?:[\\w.()@:~/-]*[#>$]\\s*|[\\w.-]+:\\s+)")
    private val PREFIX = Regex("^(?:sudo|do)\\s+", RegexOption.IGNORE_CASE)
    private val VTYSH_COMMAND = Regex("-c\\s+(?:\"([^\"]*)\"|'([^']*)')")

    private val READ_ONLY = listOf(
        "(?:sh|show|display|get|ping6?|mtr|traceroute6?|tracert|tracepath|tcpdump|tshark|dig|nslookup|host|curl|wget|ss|netstat|" +
            "cat|less|more|head|tail|grep|journalctl|dmesg|nmap|nc|telnet|whoami|uptime|help|exit|end|quit)\\b.*",
        "ip\\s+(?:-\\S+\\s+)*(?:route|ro?|addr(?:ess)?|a|link|l|rule|ru|neigh(?:bour)?|n)(?:\\s+(?:show|list|ls|get)\\b.*)?",
        "ifconfig(?:\\s+\\S+)?",
        "arp(?:\\s+-[an]+)?",
        "systemctl\\s+(?:status|show|cat|is-active|is-enabled|list-\\S+)\\b.*",
        "sysctl\\s+(?!.*(?:-w|-p|=)).*",
        "nft\\s+(?:-\\S+\\s+)*list\\b.*",
        "wg(?:\\s+show\\b.*)?",
        "kubectl\\s+(?:get|describe|logs|top|explain|rollout\\s+(?:status|history))\\b.*",
        "clear\\s+(?:counters|screen)\\b.*",
        // A question to the simulator is not a change, whatever it mentions.
        ".*\\?"
    ).joinToString("|", prefix = "(?:", postfix = ")").toRegex(RegexOption.IGNORE_CASE)

    /** Case matters here: "-L"/"-S" list the rules, "-s" is a source address. */
    private val IPTABLES_LIST = Regex("ip6?tables(?:\\s.*)?\\s(?:-[a-zA-Z]*[LS][a-zA-Z]*|--list\\S*)(?:\\s.*)?")

    private val CHANGE = Regex(
        "(?:conf(?:ig(?:ure)?)?\\s+t|\\bset\\b|^no\\s|\\bip\\s+(?:route|address|addr|link|rule|mtu|ospf)|ifconfig|route\\s+(?:add|del)|" +
            "ip6?tables|\\bnft\\b|sysctl|systemctl|\\bmtu\\b|vlan|shutdown|interface|router\\s|neighbor|allowed-ips|" +
            "kubectl\\s+(?:apply|patch|edit|delete|rollout|scale)|\\bclear\\b|reload|restart|\\benable\\b|\\bdisable\\b|commit|write\\s)",
        RegexOption.IGNORE_CASE
    )

    /** Commands that only look, so the same one shows the same again. "clear counters" changes what is shown; a question depends on the talk. */
    fun isReadOnly(text: String): Boolean = !text.contains(DIAGRAM_EDIT_MARKER) &&
        text.split(SEPARATORS).flatMap(::unwrap).filter { it.isNotEmpty() }.let { commands ->
            commands.isNotEmpty() && commands.all { c ->
                !c.startsWith("clear", ignoreCase = true) && !c.endsWith("?") && (READ_ONLY.matches(c) || IPTABLES_LIST.matches(c))
            }
        }

    fun isChange(text: String): Boolean =
        text.contains(DIAGRAM_EDIT_MARKER) || text.split(SEPARATORS).flatMap(::unwrap).any(::isChangeCommand)

    private fun unwrap(segment: String): List<String> {
        val bare = segment.trim().replace(PROMPT, "").trim().replace(PREFIX, "").trim()
        if (!bare.startsWith("vtysh", ignoreCase = true)) return listOf(bare)
        return VTYSH_COMMAND.findAll(bare).map { m -> m.groupValues[1].ifEmpty { m.groupValues[2] }.trim() }.toList()
    }

    private fun isChangeCommand(command: String): Boolean =
        command.isNotEmpty() && !READ_ONLY.matches(command) && !IPTABLES_LIST.matches(command) && CHANGE.containsMatchIn(command)
}
