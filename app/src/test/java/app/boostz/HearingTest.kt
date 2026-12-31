package app.boostz

import app.boostz.hearing.BreakTracker
import app.boostz.hearing.Exposure
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HearingTest {
    private val threshold = 65

    @Test fun troisNiveaux() {
        // Volume moyen, sans boost
        assertEquals(Exposure.Level.NORMAL, Exposure.level(Exposure.index(null, -20f, 0f), threshold))
        // Volume maximal, sans boost
        assertEquals(Exposure.Level.HIGH, Exposure.level(Exposure.index(null, 0f, 0f), threshold))
        // Volume maximal et boost
        assertEquals(Exposure.Level.VERY_HIGH, Exposure.level(Exposure.index(null, 0f, 15f), threshold))
    }

    @Test fun silence() = assertEquals(0, Exposure.index(null, -100f, 30f))

    @Test fun leSignalNAbaisseJamaisLEstimation() {
        assertEquals(Exposure.index(null, -5f, 5f), Exposure.index(-60f, -5f, 5f))
        assertTrue(Exposure.index(-5f, -10f, 0f) > Exposure.index(null, -10f, 0f))
    }

    @Test fun indiceBorneEtCroissant() {
        var last = -1
        for (v in -60..0) {
            val i = Exposure.index(null, v.toFloat(), 10f)
            assertTrue(i in 0..100 && i >= last)
            last = i
        }
    }

    @Test fun seuilMaximalResteAtteignable() =
        assertEquals(Exposure.Level.VERY_HIGH, Exposure.level(98, 90))

    @Test fun pauseApresEcouteContinue() {
        val t = BreakTracker()
        var now = 0L
        repeat(720) { t.update(now, true); now += 5_000 }
        assertEquals(60, (t.update(now, true) / 60_000).toInt())
        // Une coupure courte ne remet pas à zéro, une coupure de 5 minutes oui.
        now += 60_000
        assertTrue(t.update(now, false) > 0)
        now += 5 * 60_000
        assertEquals(0L, t.update(now, false))
    }

    @Test fun processusSuspenduNonCompte() {
        val t = BreakTracker()
        t.update(0, true)
        assertEquals(0L, t.update(3 * 3_600_000L, true))
    }

    @Test fun deuxAppelantsNeComptentPasDouble() {
        val t = BreakTracker()
        for (ms in 0L..60_000L step 1_000) { t.update(ms, true); t.update(ms, true) }
        assertEquals(60_000L, t.update(60_000L, true))
    }
}
