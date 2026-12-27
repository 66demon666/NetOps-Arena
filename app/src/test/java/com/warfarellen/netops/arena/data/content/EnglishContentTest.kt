package com.warfarellen.netops.arena.data.content

import com.warfarellen.netops.arena.model.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

/**
 * The same checks for the English lessons and tasks. The language stays the same until the process ends, and Robolectric
 * loads the app once for each Android version, so every test in English runs on its own version: 33.
 */
@Config(sdk = [33], qualifiers = "en")
class EnglishContentTest : BuiltInContentTest() {
    @Test
    fun theAppIsInEnglishOnAPhoneInEnglish() {
        assertEquals(AppLanguage.EN, AppLanguage.current)
        val russian = Regex("\\p{IsCyrillic}")
        assertTrue(BuiltInContent.topics.none { russian.containsMatchIn(it.toString()) })
    }

    @Test
    fun theModesAreInEnglishToo() {
        val russian = Regex("\\p{IsCyrillic}")
        assertTrue(HorizonBank.cards.isNotEmpty() && HorizonBank.cards.none { russian.containsMatchIn(it.toString()) })
        assertTrue(ProtocolHeaderBank.protocols.none { russian.containsMatchIn(it.toString()) })
        listOf("support.txt", "interview.txt").forEach { name ->
            val blocks = DuelText.blocks(DuelText.read(name))
            assertTrue(name, blocks.isNotEmpty() && blocks.none { russian.containsMatchIn(it.toString()) })
        }
    }
}
