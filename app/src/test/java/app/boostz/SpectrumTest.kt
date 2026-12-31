package app.boostz

import app.boostz.audio.Spectrum
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpectrumTest {
    private fun tone(hz: Float, rate: Int = 48000, n: Int = 1024): ByteArray {
        val fft = ByteArray(n)
        fft[2 * (hz / (rate.toFloat() / n)).toInt()] = 100
        return fft
    }

    @Test fun silence() = assertTrue(Spectrum.bands(ByteArray(1024), 48000).all { it == 0f })

    @Test fun trenteDeuxBandesCroissantes() {
        assertTrue(Spectrum.BANDS >= 32)
        for (i in 0 until Spectrum.BANDS) assertTrue(Spectrum.edge(i) < Spectrum.edge(i + 1))
    }

    @Test fun sonPlaceDansLaBonneBande() {
        for (hz in listOf(1000f, 4000f, 10000f)) {
            val b = Spectrum.bands(tone(hz), 48000)
            val top = b.indices.maxByOrNull { b[it] }!!
            assertTrue("$hz", hz in Spectrum.edge(top) * 0.8f..Spectrum.edge(top + 1) * 1.2f)
        }
    }

    @Test fun regions() {
        val (l1, m1, h1) = Spectrum.regions(Spectrum.bands(tone(100f), 48000))
        assertTrue(l1 > m1 && l1 > h1)
        val (l2, m2, h2) = Spectrum.regions(Spectrum.bands(tone(9000f), 48000))
        assertTrue(h2 > l2 && h2 > m2)
    }

    @Test fun entreesInvalides() {
        assertEquals(32, Spectrum.bands(ByteArray(0), 48000).size)
        assertEquals(32, Spectrum.bands(ByteArray(1024), 0).size)
        assertTrue(Spectrum.bands(ByteArray(1024) { -128 }, 44100).all { it in 0f..1f })
        assertTrue(Spectrum.bands(ByteArray(128) { 50 }, 192000).all { it in 0f..1f })
    }
}
