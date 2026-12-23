package com.warfarellen.netops.arena.model

/** How the value of a header cell is written. */
enum class FieldKind {
    NUMBER,
    /** A number people write in hex; decimal is accepted too. */
    HEX,
    MAC, IP4, IP6,
    /** A set of named bits, written as "SYN, ACK"; "0" when none is set. */
    FLAGS,
    TEXT
}

/** Reads and compares values typed into header cells, so 0x0800 and 2048, or two spellings of an IPv6 address, are the same. */
object FieldFormat {

    private val macRegex = Regex("(?<![0-9A-Fa-f:-])[0-9A-Fa-f]{2}([:-][0-9A-Fa-f]{2}){5}(?![0-9A-Fa-f:-])")
    private val ip4Regex = Regex("(?<![\\d.])\\d{1,3}(\\.\\d{1,3}){3}(?!\\d|\\.\\d)")
    private val ip6Regex = Regex("(?<![0-9A-Za-z:])[0-9A-Fa-f:]*:[0-9A-Fa-f:]*:[0-9A-Fa-f]*(?![0-9A-Za-z])")

    /** The best guess for a field no header layout knows. */
    fun kindOf(value: String): FieldKind = when {
        mac(value) != null -> FieldKind.MAC
        ip4(value) != null -> FieldKind.IP4
        ip6(value) != null -> FieldKind.IP6
        value.trim().startsWith("0x", ignoreCase = true) && number(value) != null -> FieldKind.HEX
        number(value) != null -> FieldKind.NUMBER
        else -> FieldKind.TEXT
    }

    fun number(v: String): Long? {
        val t = v.trim()
        return if (t.startsWith("0x", ignoreCase = true)) t.drop(2).takeIf { d -> d.isNotEmpty() && d.all { it.isLetterOrDigit() } }?.toLongOrNull(16)
        else t.takeIf { d -> d.isNotEmpty() && d.all { it in '0'..'9' } }?.toLongOrNull()
    }

    private fun mac(v: String): String? {
        val t = v.trim()
        val dotted = Regex("[0-9A-Fa-f]{4}(\\.[0-9A-Fa-f]{4}){2}").matches(t)
        if (!dotted && macRegex.matchEntire(t) == null) return null
        return t.filter { it.isLetterOrDigit() }.lowercase()
    }

    private fun ip4(v: String): List<Int>? {
        val parts = v.trim().split('.')
        if (parts.size != 4 || parts.any { p -> p.length !in 1..3 || p.any { it !in '0'..'9' } }) return null
        return parts.map { it.toInt() }.takeIf { p -> p.all { it <= 255 } }
    }

    private fun ip6(v: String): List<Int>? {
        val t = v.trim()
        if (t.windowed(2).count { it == "::" } > 1 || ":::" in t) return null
        fun groups(s: String): List<Int>? =
            if (s.isEmpty()) emptyList()
            else s.split(':').map { g -> g.takeIf { it.length in 1..4 }?.toIntOrNull(16)?.takeIf { it >= 0 } ?: return null }
        val at = t.indexOf("::")
        if (at < 0) return groups(t)?.takeIf { it.size == 8 }
        val head = groups(t.take(at)) ?: return null
        val tail = groups(t.drop(at + 2)) ?: return null
        val gap = 8 - head.size - tail.size
        return if (gap < 1) null else head + List(gap) { 0 } + tail
    }

    /** The bits named in [v], or null when it names something that is not in [known]. */
    fun flags(v: String, known: List<String>): Set<String>? {
        val words = v.uppercase().split(Regex("[^A-Z0-9]+")).filter { it.isNotEmpty() && it != "0" }
        return words.toSet().takeIf { it.all { w -> w in known } }
    }

    /** The value with [flag] switched, in the usual order of bits. */
    fun toggle(v: String, flag: String, known: List<String>): String {
        val on = flags(v, known).orEmpty()
        val next = if (flag in on) on - flag else on + flag
        return known.filter { it in next }.joinToString(", ").ifEmpty { "0" }
    }

    private fun parsed(cell: HeaderCell, v: String): Any? = when (cell.kind) {
        FieldKind.NUMBER, FieldKind.HEX -> number(v)?.takeIf { cell.bits !in 1..62 || it < (1L shl cell.bits) }
        FieldKind.MAC -> mac(v)
        FieldKind.IP4 -> ip4(v)
        FieldKind.IP6 -> ip6(v)
        FieldKind.FLAGS -> flags(v, cell.flags)
        FieldKind.TEXT -> v.trim().trimEnd('.').lowercase().ifEmpty { null }
    }

    /** Whether [v] can stand in the cell at all: the right notation, and it fits into the bits. */
    fun fits(cell: HeaderCell, v: String): Boolean = v == cell.default || parsed(cell, v) != null

    fun same(cell: HeaderCell, a: String, b: String): Boolean {
        if (a.trim().equals(b.trim(), ignoreCase = true)) return true
        val x = parsed(cell, a) ?: return false
        return x == parsed(cell, b)
    }

    /** Whether [text] states [value] of this cell, in any notation. */
    fun mentioned(cell: HeaderCell, value: String, text: String): Boolean = when (cell.kind) {
        FieldKind.MAC, FieldKind.IP4, FieldKind.IP6 -> addresses(cell.kind, text).any { same(cell, it, value) }
        FieldKind.NUMBER, FieldKind.HEX -> Regex("0[xX][0-9A-Fa-f]+|(?<![0-9A-Za-z.:])\\d+(?![0-9A-Za-z:]|\\.\\d)").findAll(text).any { same(cell, it.value, value) }
        FieldKind.FLAGS, FieldKind.TEXT -> text.contains(value.trim(), ignoreCase = true)
    }

    /** Addresses of one kind found in a text, in their order. */
    fun addresses(kind: FieldKind, text: String): List<String> = when (kind) {
        FieldKind.MAC -> macRegex.findAll(text).map { it.value }.toList()
        FieldKind.IP4 -> ip4Regex.findAll(text).map { it.value }.filter { ip4(it) != null }.toList()
        FieldKind.IP6 -> ip6Regex.findAll(text).map { it.value }.filter { ip6(it) != null }.toList()
        else -> emptyList()
    }.distinctBy { it.lowercase() }
}
