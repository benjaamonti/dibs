package io.github.benjaamonti.dibs.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FirstRunTest {
    @Test fun `a fresh install gets the setup, an update from 1_0 doesn't`() {
        assertTrue(Onboarding.needsSetup(Config()))
        assertFalse(Onboarding.needsSetup(Config(seerrUrl = "http://192.168.1.10:5055", seerrKey = "k", tmdbToken = "t")))
        assertFalse("anything set counts as set up", Onboarding.needsSetup(Config(tmdbToken = "t")))
    }
}
