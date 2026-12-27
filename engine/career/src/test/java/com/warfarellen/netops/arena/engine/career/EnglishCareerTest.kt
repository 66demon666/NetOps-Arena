package com.warfarellen.netops.arena.engine.career

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.warfarellen.netops.arena.model.AppLanguage
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The game in English. A version of Android of its own keeps the language apart from the other tests, which are in Russian. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33], qualifiers = "en")
class EnglishCareerTest {
    private val russian = Regex("\\p{IsCyrillic}")
    private val bank = EventBank.builtIn

    @Test
    fun `everything the game says is in English`() {
        assertEquals(AppLanguage.EN, AppLanguage.current)
        val said = bank.events + bank.entities + bank.debts.values + bank.works + Firm.people + Firm.catalog + JobPlan.all + Net.nodes
        assertTrue(said.size > 200)
        assertEquals(emptyList<Any>(), said.filter { russian.containsMatchIn(it.toString()) })
    }

    @Test
    fun `a game begun in Russian goes on in English`() {
        val start = CareerEngine(bank).start(1, 0)
        val saved = JSONObject(CareerCodec.encode(start.copy(open = listOf(OpenEvent(5, "life_course", 0, 1, cast = mapOf("what" to "сетям", "client" to "Кафе"))))))
        saved.remove("lang")
        val people = saved.getJSONArray("entities")
        (0 until people.length()).forEach { people.getJSONObject(it).put("name", "Имя").put("role", "роль") }

        val read = CareerCodec.decode(saved.toString())!!
        assertEquals(start.entities, read.entities)
        assertEquals("the name of a client is not a word of the event", mapOf("client" to "Кафе"), read.open.single().cast)
        assertEquals("A course on networking at a discount", CareerEngine(bank).text(read, bank["life_course"]!!.title, null, 5))
    }
}
