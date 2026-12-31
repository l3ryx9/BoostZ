package app.boostz

import app.boostz.audio.BASS_FREQ_HZ
import app.boostz.audio.BassMode
import app.boostz.audio.Dsp
import app.boostz.audio.DynamicsMode
import app.boostz.audio.EqState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DspTest {
    @Test fun basseOriginaleIdentique() {
        // Avant la v2 : une seule bande, +15 dB maximum sous 80 Hz, rien au-dessus.
        val b = Dsp.preBands(1000, BassMode.ORIGINAL, BASS_FREQ_HZ)
        assertEquals(80f, b[1].cutoffHz, 0f)
        assertEquals(listOf(15f, 15f, 0f, 0f), b.map { it.gainDb })
    }

    @Test fun bandesDeBasseCroissantesDansTousLesModes() {
        for (mode in BassMode.entries) for (hz in listOf(0f, 50f, 80f, 160f, 999f)) {
            val cuts = Dsp.preBands(700, mode, hz).map { it.cutoffHz }
            assertEquals(Dsp.PRE_BANDS, cuts.size)
            assertEquals(cuts.sorted().distinct(), cuts)
        }
    }

    @Test fun modesDeBasseDistincts() {
        assertEquals(4, BassMode.entries.map { Dsp.preBands(1000, it, 100f) }.toSet().size)
    }

    @Test fun boostLimiteParDefaut() {
        assertEquals(15f, Dsp.loudnessDb(100, false), 0.001f)
        assertEquals(30f, Dsp.loudnessDb(100, true), 0.001f)
        assertEquals(0f, Dsp.loudnessDb(-5, true), 0f)
    }

    @Test fun boostPropreAvantLeLimiteur() {
        val s = EqState(limiter = true, cleanBoost = true)
        assertEquals(12f, Dsp.inputGainDb(s, 12f), 0f)
        assertEquals(0f, Dsp.limiter(s, 12f, true).postGainDb, 0f)
        assertTrue(Dsp.limiter(s, 12f, true).thresholdDb <= -6f)
    }

    @Test fun limiteurTransparentSansBoost() {
        assertEquals(-2f, Dsp.limiter(EqState(), 0f, true).thresholdDb, 0.001f)
        assertEquals(-8f, Dsp.limiter(EqState(bass = 1000), 0f, true).thresholdDb, 0.001f)
        assertEquals(-5f, Dsp.limiter(EqState(), 3f, true).thresholdDb, 0.001f)
    }

    @Test fun avantNeModifieRien() {
        val n = Dsp.NEUTRAL
        assertTrue(n.enabled)
        assertTrue(Dsp.eqCurve(n).all { it == 0f })
        assertTrue(Dsp.preBands(n.bass, n.bassMode, n.bassCutoff).all { it.gainDb == 0f })
        val l = Dsp.limiter(n, Dsp.loudnessDb(n.loudness, true), true)
        assertEquals(1f, l.ratio, 0f)
        assertEquals(0f, l.postGainDb, 0f)
    }

    @Test fun boostOrigineInchange() {
        val s = EqState(limiter = true, cleanBoost = false)
        assertEquals(0f, Dsp.inputGainDb(s, 12f), 0f)
        assertEquals(Dsp.LimiterParams(1f, 60f, 10f, -2f, 12f), Dsp.limiter(s, 12f, true))
    }

    @Test fun boostAppliqueUneSeuleFois() {
        for (limiter in listOf(true, false)) for (clean in listOf(true, false)) {
            val s = EqState(limiter = limiter, cleanBoost = clean)
            assertEquals(9f, Dsp.inputGainDb(s, 9f) + Dsp.limiter(s, 9f, true).postGainDb, 0.001f)
        }
    }

    @Test fun equilibreAttenueLeCoteOppose() {
        assertEquals(-20f, Dsp.channelGainDb(1f, left = true), 0f)
        assertEquals(0f, Dsp.channelGainDb(1f, left = false), 0f)
        assertEquals(-10f, Dsp.channelGainDb(-0.5f, left = false), 0f)
    }

    @Test fun dynamiqueCoupeeEstNeutre() {
        // Android traite les bandes même « désactivées » : elles doivent être sans effet.
        Dsp.mbc(DynamicsMode.OFF, false).forEach {
            assertEquals(1f, it.ratio, 0f)
            assertEquals(0f, it.postGainDb, 0f)
        }
        assertTrue(Dsp.mbc(DynamicsMode.OFF, true).all { it.ratio > 1f && it.releaseMs > 500f })
    }

    @Test fun courbeBornee() {
        val s = EqState(bands = List(10) { 12f }, clarity = true, bassTone = 6f, trebleTone = 6f)
        assertTrue(Dsp.eqCurve(s).all { it in -15f..15f })
        assertTrue(Dsp.eqCurve(EqState()).all { it == 0f })
        assertTrue(Dsp.eqCurve(EqState(bands = List(10) { 5f }, eqOn = false)).all { it == 0f })
    }

    @Test fun gratuitSansEffetsPremium() {
        val s = EqState(
            enabled = true, bass = 500, loudness = 30, virtualizer = 800, bassMode = BassMode.SUB,
            bassCutoff = 120f, dynamics = DynamicsMode.NIGHT, normalizer = true, wide = true, reverb = 2
        )
        assertEquals(s, Dsp.entitled(s, true))
        // Les fonctions gratuites d'origine restent intactes.
        assertEquals(
            EqState(enabled = true, bass = 500, loudness = 30, wide = true, reverb = 2),
            Dsp.entitled(s, false)
        )
    }
}
