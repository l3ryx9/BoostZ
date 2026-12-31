package app.boostz

import app.boostz.ai.AiTuner
import app.boostz.ai.ContentReader
import app.boostz.ai.Signal
import app.boostz.ai.SongAverage
import app.boostz.ai.SoundContent
import app.boostz.ai.SoundGoal
import app.boostz.ai.SoundType
import app.boostz.ai.Stitcher
import app.boostz.ai.Taste
import app.boostz.ai.Tone
import app.boostz.ai.ToneVerdict
import app.boostz.ai.YamNet
import app.boostz.audio.BAND_EDGES
import app.boostz.audio.Dsp
import app.boostz.audio.DynamicsMode
import app.boostz.audio.EqState
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/** Teste le VRAI modèle embarqué, sur de vrais extraits (voir docs/LICENCES_TIERCES.md). */
class AiTest {
    companion object {
        private val net by lazy {
            val file = listOf("src/main/assets/yamnet.bin", "app/src/main/assets/yamnet.bin").map(::File).first { it.exists() }
            YamNet(file.readBytes())
        }
        private val reader by lazy { ContentReader(net.labels) }
    }

    private fun clip(name: String): FloatArray {
        val bytes = javaClass.getResourceAsStream("/$name")!!.readBytes()
        return FloatArray(YamNet.INPUT) { ((bytes[it].toInt() and 0xFF) - 128) / 128f }
    }

    private fun top(wave: FloatArray): String {
        val s = net.classify(wave)
        return net.labels[s.indices.maxByOrNull { s[it] }!!]
    }

    private fun tone(hz: Double, n: Int, rate: Int) = FloatArray(n) { (0.5 * sin(2 * PI * hz * it / rate)).toFloat() }

    @Test fun modeleComplet() = assertEquals(521, net.labels.size)

    @Test fun signauxSimples() {
        assertEquals("Silence", top(FloatArray(YamNet.INPUT)))
        assertEquals("Sine wave", top(tone(440.0, YamNet.INPUT, 16000)))
    }

    @Test fun vraieVoixReconnue() {
        val content = ContentReader.content(reader.weigh(net.classify(Signal.normalize(clip("voix_16k.u8"))!!))!!)
        assertEquals(SoundType.VOICE, content.main)
        assertTrue(content.share(SoundType.VOICE) > 0.8f)
    }

    @Test fun vraieMusiqueReconnue() {
        val w = clip("musique_16k.u8")
        assertEquals("Music", top(w))
        assertTrue(ContentReader.content(reader.weigh(net.classify(w))!!).share(SoundType.VOICE) < 0.1f)
    }

    @Test fun rienAReconnaitre() = assertNull(reader.weigh(net.classify(FloatArray(YamNet.INPUT))))

    // ------------------------------------------------------------ capture

    private fun noise(n: Int) = ByteArray(n).also { Random(7).nextBytes(it) }

    @Test fun assemblageExact() {
        val source = noise(40_000)
        val st = Stitcher(20_000)
        val rnd = Random(1)
        var p = 100
        var step = 0
        while (!st.full) {
            st.add(source.copyOfRange(p, p + 1024), step)
            step = 100 + rnd.nextInt(800)
            p += step
        }
        assertEquals(0, st.gaps)
        val expected = FloatArray(20_000) { ((source[100 + it].toInt() and 0xFF) - 128) / 128f }
        assertArrayEquals(expected, st.toFloats(), 0f)
    }

    @Test fun trouDetecteSansBlocage() {
        val source = noise(40_000)
        val st = Stitcher(6_000)
        var p = 0
        while (!st.full) { st.add(source.copyOfRange(p, p + 1024), 3000); p += 3000 }
        assertTrue(st.gaps > 0)
        assertEquals(6_000, st.toFloats().size)
    }

    @Test fun captureRepeteeNAjouteRien() {
        val chunk = noise(1024)
        val st = Stitcher(5_000)
        repeat(10) { st.add(chunk, 0) }
        assertEquals(1024, st.size)
    }

    @Test fun reechantillonnageGardeLaFrequence() {
        for (rate in listOf(44100, 48000)) {
            val y = Signal.to16k(tone(1000.0, rate, rate), rate)
            assertEquals(16000.0, y.size.toDouble(), 2.0)
            val crossings = (1 until y.size).count { y[it - 1] < 0 && y[it] >= 0 }
            assertEquals(1000.0, crossings.toDouble(), 3.0)
            // Au-dessus de 8 kHz : supprimé, pas replié dans l'audible.
            assertTrue(Signal.rms(Signal.to16k(tone(12000.0, rate, rate), rate)) < 0.01f)
        }
    }

    @Test fun silenceNonAmplifie() {
        assertNull(Signal.normalize(FloatArray(1000)))
        assertNull(Signal.normalize(FloatArray(0)))
        assertNotNull(Signal.normalize(tone(500.0, 1000, 16000)))
    }

    // ------------------------------------------------------------ réglages

    private fun only(t: SoundType) = SoundContent(listOf(t to 1f))

    @Test fun reglagesAdaptesAuContenu() {
        val s = EqState(enabled = true, loudness = 27, balance = 0.2f)
        val voice = AiTuner.tune(only(SoundType.VOICE), SoundGoal.MUSIC, s, true)
        val electro = AiTuner.tune(only(SoundType.ELECTRONIC), SoundGoal.MUSIC, s, true)
        assertTrue(Dsp.bassDb(electro.bass) > Dsp.bassDb(voice.bass) + 3f)
        assertTrue(voice.bands[6] > voice.bands[0])
        assertEquals(DynamicsMode.MEDIUM, voice.dynamics)
    }

    @Test fun jamaisDeVolumeNiDeValeurHorsLimites() {
        val s = EqState(enabled = true, loudness = 27, balance = 0.2f, limiter = true)
        for (t in SoundType.entries) for (g in SoundGoal.entries) for (h in listOf(true, false)) {
            val r = AiTuner.tune(only(t), g, s, h)
            assertEquals(27, r.loudness)
            assertEquals(0.2f, r.balance, 0f)
            assertTrue(r.limiter && r.enabled)
            assertTrue(r.bands.all { it in -12f..12f } && Dsp.bassDb(r.bass) in 0f..AiTuner.MAX_AI_BASS_DB)
            if (!h) assertEquals(0, r.virtualizer)
        }
    }

    @Test fun prioriteBassesNAlourditPasLaVoix() {
        val voice = AiTuner.tune(only(SoundType.VOICE), SoundGoal.BASS, EqState(), false)
        val rock = AiTuner.tune(only(SoundType.ROCK), SoundGoal.BASS, EqState(), false)
        assertEquals(0, voice.bass)
        assertTrue(Dsp.bassDb(rock.bass) > 6f)
    }

    @Test fun pasDeRetoucheInaudible() {
        val s = AiTuner.tune(only(SoundType.POP), SoundGoal.MUSIC, EqState(), false)
        assertFalse(AiTuner.differs(s, s))
        assertTrue(AiTuner.differs(EqState(), s))
    }

    private fun weights(t: SoundType) = FloatArray(SoundType.entries.size).also { it[t.ordinal] = 1f }

    @Test fun lissageEviteLesSauts() {
        val song = SongAverage()
        fun main() = song.content!!.main
        repeat(4) { song.add(weights(SoundType.ROCK), null) }
        song.add(weights(SoundType.VOICE), null)
        assertEquals("un passage parlé isolé ne change rien", SoundType.ROCK, main())
        song.add(weights(SoundType.VOICE), null)
        assertEquals("une vraie transition est suivie", SoundType.VOICE, main())
        song.reset()
        song.add(weights(SoundType.JAZZ), null)
        assertEquals("un nouveau titre repart de zéro", SoundType.JAZZ, main())
    }

    // ------------------------------------------------------------ équilibre du morceau

    /** Bruit dont chaque octave a le niveau du profil type, plus un écart choisi. */
    private fun song(rate: Int, offset: (Int) -> Float): FloatArray {
        val rnd = Random(3)
        val n = rate * 2
        val out = FloatArray(n)
        for (b in Tone.REFERENCE.indices) {
            val lo = if (b == 0) 22.0 else BAND_EDGES[b - 1].toDouble()
            val hi = minOf(BAND_EDGES[b].toDouble(), rate * 0.45)
            val partials = 24
            val amp = Math.pow(10.0, (Tone.REFERENCE[b] + offset(b)) / 20.0) / Math.sqrt(partials.toDouble())
            repeat(partials) {
                val hz = lo * Math.pow(hi / lo, (it + 0.5) / partials)
                val ph = rnd.nextDouble() * 2 * PI
                for (i in 0 until n) out[i] += (amp * sin(2 * PI * hz * i / rate + ph)).toFloat()
            }
        }
        return out
    }

    @Test fun morceauEquilibrePasCorrige() {
        val t = Tone.measure(song(48000) { 0f }, 48000)!!
        for (i in 1..8) assertEquals("bande $i", Tone.REFERENCE[i], t[i], 2.5f)
        assertEquals(ToneVerdict.GOOD, Tone.verdict(t, only(SoundType.POP)))
        assertTrue(Tone.correction(t, only(SoundType.POP)).all { it == 0f })
    }

    @Test fun morceauEtouffeOuLourdCorrige() {
        val dark = Tone.measure(song(48000) { if (it >= 7) -12f else 0f }, 48000)!!
        assertEquals(ToneVerdict.DARK, Tone.verdict(dark, only(SoundType.POP)))
        val fix = Tone.correction(dark, only(SoundType.POP))
        assertTrue("aigus relevés", fix[8] > 1f)
        assertTrue("correction limitée", fix.all { it in -3f..3f })

        val heavy = Tone.measure(song(48000) { if (it in 0..2) 10f else 0f }, 48000)!!
        assertEquals(ToneVerdict.BOOMY, Tone.verdict(heavy, only(SoundType.HIPHOP)))
        val normal = AiTuner.tune(only(SoundType.HIPHOP), SoundGoal.MUSIC, EqState(), false)
        val less = AiTuner.tune(only(SoundType.HIPHOP), SoundGoal.MUSIC, EqState(), false, heavy)
        assertTrue("moins de basses si le morceau en a déjà trop", less.bass < normal.bass)
    }

    @Test fun instrumentSansGraveRespecte() {
        val solo = Tone.measure(song(48000) { if (it < 3) -30f else 0f }, 48000)!!
        assertEquals(ToneVerdict.GOOD, Tone.verdict(solo, only(SoundType.MUSIC)))
        assertTrue(Tone.correction(solo, only(SoundType.MUSIC)).take(3).all { it <= 0f })
    }

    @Test fun mesureImpossible() {
        assertNull(Tone.measure(FloatArray(48000), 48000))
        assertNull(Tone.measure(FloatArray(100) { 0.5f }, 48000))
    }

    @Test fun goutsRetenusParStyle() {
        val taste = mapOf(SoundType.ROCK to Taste(bass = 4, voice = 0, treble = -4))
        val base = AiTuner.tune(only(SoundType.ROCK), SoundGoal.MUSIC, EqState(), false)
        val mine = AiTuner.tune(only(SoundType.ROCK), SoundGoal.MUSIC, EqState(), false, null, taste)
        assertTrue(mine.bass > base.bass && mine.bands[8] < base.bands[8])
        val jazz = AiTuner.tune(only(SoundType.JAZZ), SoundGoal.MUSIC, EqState(), false, null, taste)
        assertEquals("sans effet sur les autres styles", AiTuner.tune(only(SoundType.JAZZ), SoundGoal.MUSIC, EqState(), false), jazz)
    }
}
