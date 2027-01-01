package com.warfarellen.netops.arena.data.ai

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ModuleReviewTest {
    private val module = JSONObject(
        """{"topic":{"titleRu":"OSPF"},"questions":[
            {"id":"q_1","section":1,"challengeType":"EXACT_INPUT","title":"Dead","scenario":"Dead timer?","expectedAnswers":["30"],"postMortem":"why"},
            {"id":"q_2","section":2,"challengeType":"MATCH_PAIRS","title":"Pairs","scenario":"Match","pairs":[{"left":"a","right":"1"},{"left":"b","right":"2"}]}]}"""
    )

    private fun question(json: JSONObject, i: Int) = json.getJSONArray("questions").getJSONObject(i)

    @Test
    fun `the reviewer sees numbers and long modules are not cut`() {
        val long = JSONObject(module.toString()).apply { question(this, 1).put("scenario", "x".repeat(40_000)) }
        val shown = JSONObject(ModuleReview.numbered(long))
        assertEquals(listOf(1, 2), listOf(0, 1).map { question(shown, it).getInt("n") })
        assertFalse(question(shown, 0).has("id"))
        assertEquals(40_000, question(shown, 1).getString("scenario").length)
    }

    @Test
    fun `only the named fields change`() {
        val fixed = ModuleReview.corrected(module, """{"fixes":[{"n":1,"change":{"expectedAnswers":["40","40 s"],"section":9}}]}""")!!
        assertEquals("[\"40\",\"40 s\"]", question(fixed, 0).getJSONArray("expectedAnswers").toString())
        assertEquals(1, question(fixed, 0).getInt("section"))
        assertEquals("why", question(fixed, 0).getString("postMortem"))
        assertEquals(question(module, 1).toString(), question(fixed, 1).toString())
        assertEquals("the original stays as it was", "30", question(module, 0).getJSONArray("expectedAnswers").getString(0))
    }

    @Test
    fun `useless corrections are skipped`() {
        assertNull(ModuleReview.corrected(module, """{"fixes":[]}"""))
        assertNull(ModuleReview.corrected(module, "no json"))
        assertNull("it would spoil the question", ModuleReview.corrected(module, """{"fixes":[{"n":2,"change":{"pairs":[]}},{"n":7,"change":{"title":"x"}}]}"""))
        // A prompt edited by the player before this version asks for the whole module.
        assertTrue(ModuleReview.corrected(module, module.toString())!!.has("questions"))
    }
}
