package com.warfarellen.netops.arena.data.content

import com.warfarellen.netops.arena.model.AppLanguage

/** Text files of the duel modes: blocks that start with `=== a | b | c`, comments with `#`. */
internal object DuelText {
    fun read(name: String): String = requireNotNull(DuelText::class.java.classLoader?.getResourceAsStream("${AppLanguage.current.dir("duel")}/$name")) { name }.bufferedReader().use { it.readText() }

    fun blocks(text: String): List<Pair<List<String>, List<String>>> =
        text.lines().filterNot { it.startsWith("#") }.joinToString("\n").split(Regex("(?m)^=== ")).drop(1).map { block ->
            val lines = block.trim().lines().map { it.trim() }.filter { it.isNotEmpty() }
            lines.first().split(" | ").map { it.trim() } to lines.drop(1)
        }
}
