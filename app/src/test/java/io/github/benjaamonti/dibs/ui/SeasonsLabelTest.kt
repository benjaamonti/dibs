package io.github.benjaamonti.dibs.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class SeasonsLabelTest {
    private val es = SeasonWords("Todas las temporadas", "Temporadas %1\$s", "Especiales", "%1\$s + especiales")

    @Test fun `seasons label`() {
        assertEquals("Todas las temporadas", seasonsLabel(null, es))
        assertEquals("Temporadas 1, 3", seasonsLabel("1,3", es))
        assertEquals("Temporadas 1, 3 + especiales", seasonsLabel("0,1,3", es))
        assertEquals("Especiales", seasonsLabel("0", es))
    }
}
