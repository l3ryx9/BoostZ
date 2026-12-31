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
        // Comme à l'origine : tout sous 80 Hz, rien au-dessus. Le maximum passe à +30 dB.
        val b = Dsp.preBands(1000, BassMode.ORIGINAL, BASS_FREQ_HZ)
        assertEquals(80f, b[1].cutoffHz, 0f)
        assertEquals(listOf(30f, 30f, 0f, 0f), b.map { it.gainDb })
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

    @Test fun lesDeuxMolettesMontentA30() {
        assertEquals(30f, Dsp.loudnessDb(100), 0.001f)
        assertEquals(0f, Dsp.loudnessDb(-5), 0f)
        assertEquals(30f, Dsp.bassDb(1000), 0.001f)
        assertEquals(30f, Dsp.bassDb(5000), 0.001f)
        for (db in 0..30) assertEquals(db.toFloat(), Dsp.bassDb(Dsp.bassFromDb(db.toFloat())), 0.03f)
    }

    @Test fun volumeQuiMonteJusquAuBout() {
        // Le niveau de sortie possible (seuil du limiteur) ne redescend jamais au-delà de +15 dB.
        val th = (50..100).map { Dsp.limiter(EqState(limiter = true), Dsp.loudnessDb(it), true).thresholdDb }
        assertEquals(th.sorted(), th)
        assertEquals(-7f, th.first(), 0.001f)
        assertEquals(-4f, th.last(), 0.001f)
    }

    @Test fun protectionDesBassesSuitLeVolume() {
        val calm = Dsp.mbc(EqState(limiter = true, bass = 1000), 0f)
        val loud = Dsp.mbc(EqState(limiter = true, bass = 1000), 20f)
        assertEquals(-7f, calm[0].thresholdDb, 0.001f)
        assertEquals(13f, loud[0].thresholdDb, 0.001f)
        assertEquals(6f, calm[0].ratio, 0.01f)
        // Les autres bandes ne sont pas touchées.
        assertTrue(calm.drop(1).all { it.ratio == 1f })
        // Sans basses ajoutées, rien n'est compressé.
        assertTrue(Dsp.mbc(EqState(limiter = true), 20f).all { it.ratio == 1f })
    }

    @Test fun repliAncienAndroid() {
        assertEquals(0, Dsp.legacyBassStrength(0))
        assertEquals(1000, Dsp.legacyBassStrength(Dsp.bassFromDb(15f)))
        assertEquals(1000, Dsp.legacyBassStrength(1000))
        assertTrue(Dsp.legacyBands(EqState(bass = Dsp.bassFromDb(15f))).all { it == 0f })
        assertEquals(listOf(15f, 15f, 0f), Dsp.legacyBands(EqState(bass = 1000)).take(3))
    }

    @Test fun boostPropreAvantLeLimiteur() {
        val s = EqState(limiter = true, cleanBoost = true)
        assertEquals(12f, Dsp.inputGainDb(s, 12f), 0f)
        assertEquals(0f, Dsp.limiter(s, 12f, true).postGainDb, 0f)
        assertTrue(Dsp.limiter(s, 12f, true).thresholdDb <= -6f)
    }

    @Test fun limiteurTransparentSansBoost() {
        assertEquals(-2f, Dsp.limiter(EqState(limiter = true), 0f, true).thresholdDb, 0.001f)
        assertEquals(-5f, Dsp.limiter(EqState(limiter = true, bass = 1000), 0f, true).thresholdDb, 0.001f)
        assertEquals(-4.5f, Dsp.limiter(EqState(limiter = true), 3f, true).thresholdDb, 0.001f)
    }

    @Test fun avantNeModifieRien() {
        val n = Dsp.NEUTRAL
        assertTrue(n.enabled)
        assertTrue(Dsp.eqCurve(n).all { it == 0f })
        assertTrue(Dsp.preBands(n.bass, n.bassMode, n.bassCutoff).all { it.gainDb == 0f })
        val l = Dsp.limiter(n, Dsp.loudnessDb(n.loudness), true)
        assertEquals(1f, l.ratio, 0f)
        assertEquals(0f, l.postGainDb, 0f)
    }

    @Test fun limiteurDesactiveParDefaut() {
        val s = EqState(bass = 1000)
        val l = Dsp.limiter(s, 30f, true)
        assertEquals("aucune compression", 1f, l.ratio, 0f)
        assertEquals("gain appliqué en entier, une seule fois", 30f, l.postGainDb + Dsp.inputGainDb(s, 30f), 0f)
        assertTrue("pas de protection des basses", Dsp.mbc(s, 0f).all { it.ratio == 1f })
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
        Dsp.mbc(EqState(), 0f).forEach {
            assertEquals(1f, it.ratio, 0f)
            assertEquals(0f, it.postGainDb, 0f)
        }
        assertTrue(Dsp.mbc(EqState(normalizer = true), 0f).all { it.ratio > 1f && it.releaseMs > 500f })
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
