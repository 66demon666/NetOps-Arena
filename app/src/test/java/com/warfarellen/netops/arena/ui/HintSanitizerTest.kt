package com.warfarellen.netops.arena.ui

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HintSanitizerTest {
    @Test fun hidesHintContainingAnswer() {
        assertTrue(HintSanitizer.leaks("Протокол: OSPF", listOf("ospf")))
        assertTrue(HintSanitizer.leaks("напр. 192.168.0.0/16", listOf("192.168.0.0/16")))
        assertEquals("", HintSanitizer.safe("Ответ — BGP", listOf("BGP")))
    }

    @Test fun keepsGenericHint() {
        assertFalse(HintSanitizer.leaks("Формат CIDR, напр. 10.0.0.0/8", listOf("192.168.0.0/16")))
        assertEquals("Аббревиатура из 3 букв", HintSanitizer.safe("Аббревиатура из 3 букв", listOf("OSPF")))
        assertFalse(HintSanitizer.leaks("Формат: /XX", listOf("24")))
    }

    @Test fun matchesWholeTokensOnly() {
        assertFalse(HintSanitizer.leaks("Протокол маршрутизации", listOf("rout")))
    }
}
