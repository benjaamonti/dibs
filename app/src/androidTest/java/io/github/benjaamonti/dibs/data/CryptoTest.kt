package io.github.benjaamonti.dibs.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Real AndroidKeyStore. encrypt/decrypt return "" on any error, so a broken cipher would silently save blank keys:
 * this is the test that notices. Reuses the app's key alias without changing it.
 */
@RunWith(AndroidJUnit4::class)
class CryptoTest {
    @Test
    fun roundTrip_andCiphertextHidesTheKey() {
        val secret = "a1b2c3-seerr-api-key"
        val encrypted = CryptoManager.encrypt(secret)

        assertNotEquals("", encrypted)
        assertFalse("the plain key must not appear in what is stored", secret in encrypted)
        assertNotEquals("a fresh IV each time", encrypted, CryptoManager.encrypt(secret))
        assertEquals(secret, CryptoManager.decrypt(encrypted))
    }

    @Test
    fun blankOrGarbage_givesBlank() {
        assertEquals("", CryptoManager.encrypt(""))
        assertEquals("", CryptoManager.decrypt(""))
        assertEquals("", CryptoManager.decrypt("bm90IGEgcmVhbCBjaXBoZXJ0ZXh0"))
    }
}
