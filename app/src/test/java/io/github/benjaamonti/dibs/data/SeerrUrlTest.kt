package io.github.benjaamonti.dibs.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SeerrUrlTest {
    @Test fun `blank means not configured`() {
        assertEquals("", normalizeSeerrUrl("  "))
    }

    @Test fun `missing scheme gets http`() {
        assertEquals("http://192.168.1.10:5055", normalizeSeerrUrl(" 192.168.1.10:5055 "))
    }

    @Test fun `valid urls are kept, trailing slash dropped`() {
        assertEquals("https://seerr.tail1234.ts.net", normalizeSeerrUrl("https://seerr.tail1234.ts.net/"))
        assertEquals("http://nas:5055/seerr", normalizeSeerrUrl("http://nas:5055/seerr"))
    }

    @Test fun `invalid urls are refused`() {
        assertNull(normalizeSeerrUrl("http://"))
        assertNull(normalizeSeerrUrl("ftp://nas:5055"))
        assertNull(normalizeSeerrUrl("mi servidor"))
    }
}
