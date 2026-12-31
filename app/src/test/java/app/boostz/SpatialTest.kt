package app.boostz

import app.boostz.audio.BAND_COUNT
import app.boostz.audio.Dsp
import app.boostz.audio.EqState
import app.boostz.audio.Spatial
import app.boostz.audio.SpatialMode
import app.boostz.hearing.BoostWarning
import app.boostz.hearing.BoostWarning.Level
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpatialTest {
    @Test fun intensiteZeroSansEffet() {
        for (m in SpatialMode.entries) for (left in listOf(true, false)) {
            assertTrue(Spatial.channelEq(m, 0, left).all { it == 0f })
            assertEquals(0, Spatial.virtualizer(m, 0))
        }
        assertTrue(Dsp.channelOffsets(EqState(), true, 0.3f).all { it == 0f })
    }

    @Test fun gravesAuCentreEtScenePartagee() {
        for (m in SpatialMode.entries) {
            val l = Spatial.channelEq(m, 1000, true)
            val r = Spatial.channelEq(m, 1000, false)
            for (i in 0 until 4) assertEquals("$m bande $i", l[i], r[i], 0f)
            // Ce que l'un perd, l'autre le gagne : pas de côté plus fort que l'autre.
            val sum = (4 until BAND_COUNT).sumOf { (l[it] - r[it]).toDouble() }
            assertEquals(0.0, sum, 0.001)
            assertTrue((4 until BAND_COUNT).any { l[it] != r[it] })
            assertTrue(Spatial.virtualizer(m, 1000) in 700..1000)
        }
    }

    @Test fun ambiancesDistinctes() {
        assertEquals(4, SpatialMode.entries.map { Spatial.channelEq(it, 1000, true).toList() }.toSet().size)
    }

    @Test fun rotationSymetrique() {
        // À droite pour une oreille = à gauche pour l'autre.
        assertArrayEquals(Spatial.rotation(0.25f, true), Spatial.rotation(0.75f, false), 0.001f)
        // Devant : identique et sans effet.
        assertTrue(Spatial.rotation(0f, true).all { it == 0f } && Spatial.rotation(0f, false).all { it == 0f })
        // Source à droite : l'oreille gauche perd plus d'aigus que de graves.
        val far = Spatial.rotation(0.25f, true)
        assertTrue(far[9] < far[4] && far[4] < far[0] && far[0] < 0f)
        // Derrière : moins d'aigus des deux côtés, graves intacts.
        val back = Spatial.rotation(0.5f, true)
        assertTrue(back[8] <= -4f && back[0] == 0f)
    }

    @Test fun rotationSansSaccade() {
        // Tour le plus rapide (6 s), un pas toutes les 100 ms : jamais plus de 2 dB d'un coup.
        val step = 0.1f / Spatial.MIN_TURN_S
        var p = 0f
        var worst = 0f
        while (p < 1f) {
            val a = Spatial.rotation(p, true)
            val b = Spatial.rotation(p + step, true)
            for (i in a.indices) worst = maxOf(worst, kotlin.math.abs(a[i] - b[i]))
            p += step
        }
        assertTrue("saut de $worst dB", worst <= 2f)
    }

    // ------------------------------------------------------------ avertissement

    @Test fun avertitUneFoisParPalier() {
        val w = BoostWarning()
        assertNull(w.update(10f, 0f, true))
        assertNull("+15 dB pile n'avertit pas", w.update(15f, 0f, true))
        assertEquals(Level.HIGH, w.update(16f, 0f, true))
        assertNull(w.update(18f, 0f, true))
        assertEquals(Level.VERY_HIGH, w.update(25f, 0f, true))
        assertNull(w.update(30f, 0f, true))
    }

    @Test fun avertitPlusTotSansLimiteur() {
        assertEquals(Level.NONE, BoostWarning.level(10f, 15f, false))
        assertEquals(Level.HIGH, BoostWarning.level(11f, 0f, false))
        assertEquals(Level.VERY_HIGH, BoostWarning.level(19f, 0f, false))
        assertEquals(Level.HIGH, BoostWarning.level(0f, 16f, false))
        // Couper le limiteur sans toucher aux molettes suffit à avertir.
        val w = BoostWarning()
        assertNull(w.update(12f, 0f, true))
        assertEquals(Level.HIGH, w.update(12f, 0f, false))
    }

    @Test fun pasDeRepetitionAutourDuSeuil() {
        val w = BoostWarning()
        w.update(16f, 0f, true)
        assertNull(w.update(14f, 0f, true))
        assertNull("encore trop près du seuil", w.update(16f, 0f, true))
        w.update(8f, 0f, true)
        assertEquals("redescendu nettement : on avertit de nouveau", Level.HIGH, w.update(16f, 0f, true))
    }

    @Test fun baisserRevientSousLesPaliers() {
        for (limiter in listOf(true, false)) {
            val volume = Dsp.loudnessDb(BoostWarning.calmLoudness(limiter))
            val bass = Dsp.bassDb(BoostWarning.calmBass(limiter))
            assertEquals(Level.NONE, BoostWarning.level(volume, bass, limiter))
            assertEquals(if (limiter) 15f else 10f, volume, 0.3f)
            assertEquals(if (limiter) 20f else 15f, bass, 0.3f)
        }
    }

    @Test fun avertitAussiPourLesBasses() {
        val w = BoostWarning()
        assertEquals(Level.HIGH, w.update(0f, 21f, true))
        assertEquals(Level.VERY_HIGH, w.update(0f, 30f, true))
    }
}
