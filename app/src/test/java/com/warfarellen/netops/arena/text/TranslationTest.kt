package com.warfarellen.netops.arena.text

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

/**
 * The app speaks two languages: English is in `values` and `*-en`, Russian in `values-ru` and folders with plain names.
 * These checks read the sources, so a text added in one language only, or written in the code, fails here.
 */
class TranslationTest {
    // Unit tests run in the folder of their module.
    private val root = File("..").canonicalFile
    private val sources = root.walkTopDown().onEnter { it.name != "build" && it.name != ".git" && it.name != ".gradle" }
        .filter { it.isDirectory && it.path.endsWith("src${File.separator}main") }.toList()
    private val cyrillic = Regex("\\p{IsCyrillic}")

    /** Words the app looks for in what people or AI write, in both languages at once. They are never shown. */
    private val matchedWords = setOf(
        "HintSanitizer.kt", "LessonVisuals.kt", "LieAi.kt", "MasteryModels.kt", "NetOpsDao.kt", "NetOpsRepository.kt",
        "PacketScenarioCodec.kt", "Skill.kt", "TopologyQualityChecker.kt"
    )

    /** The list of languages calls each language by its own name. */
    private val languageNames = setOf("LanguageCard.kt")

    @Test
    fun codeHasNoRussianText() {
        val token = Regex("\"\"\"[\\s\\S]*?\"\"\"|\"(?:\\\\.|[^\"\\\\\\n])*\"|'(?:\\\\.|[^'\\\\\\n])+'|/\\*[\\s\\S]*?\\*/|//[^\\n]*")
        val found = sources.flatMap { it.walkTopDown().filter { f -> f.extension == "kt" && f.name !in matchedWords + languageNames } }.flatMap { file ->
            val code = file.readText()
            token.findAll(code).filter { !it.value.startsWith("/") && cyrillic.containsMatchIn(it.value) }
                .map { "${file.name}:${code.take(it.range.first).count { c -> c == '\n' } + 1} ${it.value.take(60)}" }
        }
        assertTrue("sources are found", sources.size >= 9)
        assertEquals("move these texts to values and values-ru", emptyList<String>(), found)
    }

    @Test
    fun everyStringIsInBothLanguages() {
        val folders = sources.map { File(it, "res") }.filter { it.isDirectory }
        assertTrue(folders.size >= 7)
        folders.forEach { res ->
            val english = strings(File(res, "values"))
            val russian = strings(File(res, "values-ru"))
            assertEquals("$res: only in values", emptySet<String>(), english.keys - russian.keys)
            assertEquals("$res: only in values-ru", emptySet<String>(), russian.keys - english.keys)
            english.forEach { (key, text) ->
                assertTrue("$res: $key is not translated", !cyrillic.containsMatchIn(text.joinToString()))
                // Forms of a plural may leave the number out, so all forms are looked at together.
                assertEquals("$res: placeholders of $key", placeholders(russian.getValue(key)), placeholders(text))
            }
        }
    }

    @Test
    fun everyContentFileIsInBothLanguages() {
        val pairs = sources.map { File(it, "resources") }.flatMap { it.listFiles().orEmpty().toList() }
            .filter { it.isDirectory && it.name.endsWith("-en") }.map { File(it.path.removeSuffix("-en")) to it }
        assertEquals(setOf("builtin", "duel"), pairs.map { it.first.name }.toSet())
        pairs.forEach { (russian, english) ->
            assertEquals(russian.list().orEmpty().toSet(), english.list().orEmpty().toSet())
            russian.listFiles().orEmpty().forEach { file ->
                val translated = File(english, file.name)
                assertTrue("$translated has Russian text", translated.readLines().none { cyrillic.containsMatchIn(it) })
                // In a Russian file a Latin word with a colon is a field; in an English one it may be a part of the text.
                val fields = file.readLines().mapNotNull { FIELD.find(it)?.value }.toSet()
                val expected = blocks(file, fields)
                val actual = blocks(translated, fields)
                assertEquals("$translated: blocks", expected.map { it.first }, actual.map { it.first })
                expected.zip(actual).forEach { (a, b) -> assertEquals("$translated: lines of ${a.first}", a.second, b.second) }
            }
        }
    }

    /** The events of the game keep their languages in folders of one parent; their ids and rules are compared by the tests of the game. */
    @Test
    fun theEventsOfTheGameAreInBothLanguages() {
        val events = sources.map { File(it, "resources/game-events") }.single { it.isDirectory }
        assertEquals(setOf("en", "ru"), events.list().orEmpty().toSet())
        assertEquals(File(events, "ru").list().orEmpty().toSet(), File(events, "en").list().orEmpty().toSet())
        File(events, "en").listFiles().orEmpty().forEach { f -> assertTrue("$f has Russian text", f.readLines().none { cyrillic.containsMatchIn(it) }) }
    }

    /** Name of a block and the number of its lines with their first marks, so a missing choice or task is noticed. */
    private fun blocks(file: File, fields: Set<String>): List<Pair<String, List<String>>> {
        val out = mutableListOf("" to mutableListOf<String>())
        file.readLines().forEach { line ->
            if (line.startsWith("=== ")) out += name(line) to mutableListOf()
            else if (line.isNotBlank()) out.last().second += mark(line, fields)
        }
        return out
    }

    /** Lesson steps carry a title in their name; everywhere else the id comes first. */
    private fun name(line: String): String =
        line.removePrefix("=== ").substringBefore(" | ").let { if (it.startsWith("step ")) it.take(6) else it }

    private fun mark(line: String, fields: Set<String>): String = when {
        // What happens in the game is the same in any language.
        Regex("^\\s*!?= ").containsMatchIn(line) -> line
        else -> FIELD.find(line)?.value?.takeIf { it in fields } ?: Regex("^\\s*(?:!?> |\\* |@[a-z]+ )").find(line)?.value.orEmpty()
    }

    private fun strings(folder: File): Map<String, List<String>> =
        folder.listFiles().orEmpty().filter { it.name.startsWith("strings") }.flatMap { file ->
            val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement.childNodes
            (0 until nodes.length).mapNotNull { nodes.item(it) as? Element }.map { node ->
                val items = node.getElementsByTagName("item")
                node.getAttribute("name") to
                    if (node.tagName == "string") listOf(node.textContent) else (0 until items.length).map { items.item(it).textContent }
            }
        }.toMap()

    private fun placeholders(texts: List<String>): Set<String> =
        texts.flatMap { t -> Regex("%(?:\\d+\\$)?[-+,0-9.]*[a-zA-Z%]").findAll(t).map { it.value } }.toSet()

    private companion object {
        val FIELD = Regex("^[a-z]+: ?")
    }
}
