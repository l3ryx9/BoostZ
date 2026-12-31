package app.boostz

import app.boostz.ai.SoundGoal
import app.boostz.ai.SoundType
import app.boostz.ai.Taste
import app.boostz.audio.BassMode
import app.boostz.audio.Dsp
import app.boostz.audio.DynamicsMode
import app.boostz.audio.EqState
import app.boostz.audio.SMART_PROFILES
import app.boostz.audio.SessionMode
import app.boostz.audio.Settings
import app.boostz.audio.SpatialMode
import app.boostz.audio.eqStateFromJson
import app.boostz.audio.settingsFromJson
import app.boostz.audio.toJson
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelsTest {
    @Test fun etatConserveApresSauvegarde() {
        val s = EqState(
            enabled = true, bands = List(10) { it - 5f }, bass = 420, loudness = 33, wide = true, reverb = 3,
            balance = -0.5f, limiter = false, virtualizer = 610, bassMode = BassMode.PUNCH, bassCutoff = 110f,
            bassTone = 2.5f, trebleTone = -3f, dynamics = DynamicsMode.NIGHT, normalizer = true,
            cleanBoost = false, smartId = "edm", spatialMode = SpatialMode.CONCERT, rotation = true, rotationSec = 20
        )
        assertEquals(s, eqStateFromJson(JSONObject(s.toJson().toString())))
    }

    @Test fun reglagesConserves() {
        val s = Settings(
            startOnBoot = false, lang = "de", introSeen = true,
            sessionMode = SessionMode.PLAYERS, hearingAlerts = false, hearingThreshold = 80,
            breakMinutes = 30, deviceAutoApply = false, aiAuto = true, aiGoal = SoundGoal.DIALOG,
            aiTaste = mapOf(SoundType.ROCK to Taste(2, -1, 3), SoundType.VOICE to Taste(-4, 4, 0))
        )
        assertEquals(s, settingsFromJson(JSONObject(s.toJson().toString())))
    }

    @Test fun donneesDeLaVersion1Relues() {
        val old = """{"enabled":true,"bands":[1.0,2.0,0.0,0.0,0.0,0.0,0.0,0.0,0.0,3.0],"bass":500,
            "loud":40,"eqOn":true,"wide":true,"clar":false,"custom":[],"rev":2,"bal":0.25,"lim":true,"preset":"Rock"}"""
        val s = eqStateFromJson(JSONObject(old))
        // Les décibels sont conservés : basses 500 = +7,5 dB, volume 40 = +12 dB.
        assertEquals(7.5f, Dsp.bassDb(s.bass), 0.03f)
        assertEquals(12f, Dsp.loudnessDb(s.loudness), 0.03f)
        assertEquals("Rock", s.presetName)
        assertEquals(BassMode.ORIGINAL, s.bassMode)
        assertNull(s.smartId)
    }

    @Test fun profilImporteMalveillantBorne() {
        val s = eqStateFromJson(
            JSONObject("""{"v":5,"bands":[999.0],"bass":99999,"rotsec":-9,"smode":"XXX","loud":5000,"bal":9.0,"virt":-4,"bcut":90000.0,"dyn":"XXX","rev":77}""")
        )
        assertEquals(12f, s.bands[0], 0f)
        assertEquals(1000, s.bass)
        assertEquals(6, s.rotationSec)
        assertEquals(SpatialMode.MUSIC, s.spatialMode)
        assertEquals(100, s.loudness)
        assertEquals(1f, s.balance, 0f)
        assertEquals(0, s.virtualizer)
        assertEquals(160f, s.bassCutoff, 0f)
        assertEquals(DynamicsMode.OFF, s.dynamics)
        assertEquals(6, s.reverb)
    }

    @Test fun reglagesDeLaVersion23Conserves() {
        val s = eqStateFromJson(JSONObject("""{"v":3,"bass":1000,"loud":100}"""))
        assertEquals("+30 dB restent +30 dB", 30f, Dsp.bassDb(s.bass), 0.03f)
        assertEquals("+30 dB restent +30 dB", 30f, Dsp.loudnessDb(s.loudness), 0.03f)
        assertEquals(s, eqStateFromJson(JSONObject(s.toJson().toString())))
        // La 2.4.0 montait à +50 dB : mêmes décibels, plafonnés à +30.
        val v4 = eqStateFromJson(JSONObject("""{"v":4,"bass":200,"loud":90,"lim":true}"""))
        assertEquals(10f, Dsp.bassDb(v4.bass), 0.03f)
        assertEquals(30f, Dsp.loudnessDb(v4.loudness), 0.03f)
        assertTrue("choix enregistré conservé", v4.limiter)
    }

    @Test fun goutsIllisiblesIgnores() {
        assertEquals(emptyMap<SoundType, Taste>(), Taste.decode("XXX:1,2,3;ROCK:1;;"))
        assertEquals(Taste(4, 0, -4), Taste.decode("POP:99,x,-99")[SoundType.POP])
    }

    @Test fun smartSoundNeToucheNiVolumeNiEquilibre() {
        assertEquals(
            setOf("bass", "vocal", "balanced", "rock", "pop", "edm", "cinema", "gaming"),
            SMART_PROFILES.map { it.id }.toSet()
        )
        val before = EqState(enabled = true, loudness = 27, balance = 0.3f, limiter = true)
        SMART_PROFILES.forEach {
            val after = it.applyTo(before)
            assertEquals(27, after.loudness)
            assertEquals(0.3f, after.balance, 0f)
            assertTrue(after.enabled && after.limiter)
            assertEquals(10, after.bands.size)
            assertTrue(after.bands.all { b -> b in -12f..12f })
        }
    }
}
