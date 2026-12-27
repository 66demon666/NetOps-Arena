package com.warfarellen.netops.arena.data.ai

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SecretBoxTest {
    /** Reversible stand-in for the Keystore cipher. */
    private class FakeCipher(var failEncrypt: Boolean = false, var failDecrypt: Boolean = false) : SecretCipher {
        override fun encrypt(plain: String): String {
            if (failEncrypt) error("no keystore")
            return plain.reversed()
        }
        override fun decrypt(encoded: String): String? {
            if (failDecrypt) error("key invalidated")
            return encoded.reversed()
        }
    }

    @Test
    fun `round trip never stores plaintext`() {
        val box = SecretBox(FakeCipher())
        val sealed = box.seal("AIza-secret")
        assertTrue(sealed.startsWith(SecretBox.PREFIX))
        assertTrue(!sealed.contains("AIza-secret"))
        assertEquals("AIza-secret", box.open(sealed))
    }

    @Test
    fun `legacy plaintext is still readable`() {
        assertEquals("old-key", SecretBox(FakeCipher()).open("old-key"))
    }

    @Test
    fun `empty and null are empty`() {
        val box = SecretBox(FakeCipher())
        assertEquals("", box.seal(""))
        assertEquals("", box.open(null))
        assertEquals("", box.open(""))
    }

    @Test
    fun `when keystore is unavailable the secret is not written`() {
        assertEquals("", SecretBox(FakeCipher(failEncrypt = true)).seal("secret"))
    }

    @Test
    fun `invalidated key yields empty key instead of crash`() {
        val sealed = SecretBox(FakeCipher()).seal("secret")
        assertEquals("", SecretBox(FakeCipher(failDecrypt = true)).open(sealed))
    }
}
