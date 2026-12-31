package app.boostz

import app.boostz.ai.SoundGoal
import app.boostz.audio.BassMode
import app.boostz.audio.DynamicsMode
import app.boostz.audio.EqState
import app.boostz.audio.SMART_PROFILES
import app.boostz.audio.SessionMode
import app.boostz.audio.Settings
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
            cleanBoost = false, smartId = "edm"
        )
        assertEquals(s, eqStateFromJson(JSONObject(s.toJson().toString())))
    }

    @Test fun reglagesConserves() {
        val s = Settings(
            startOnBoot = false, lang = "de", introSeen = true, highBoost = true,
            sessionMode = SessionMode.PLAYERS, hearingAlerts = false, hearingThreshold = 80,
            breakMinutes = 30, deviceAutoApply = false, aiAuto = true, aiGoal = SoundGoal.DIALOG
        )
        assertEquals(s, settingsFromJson(JSONObject(s.toJson().toString())))
    }

    @Test fun donneesDeLaVersion1Relues() {
        val old = """{"enabled":true,"bands":[1.0,2.0,0.0,0.0,0.0,0.0,0.0,0.0,0.0,3.0],"bass":500,
            "loud":40,"eqOn":true,"wide":true,"clar":false,"custom":[],"rev":2,"bal":0.25,"lim":true,"preset":"Rock"}"""
        val s = eqStateFromJson(JSONObject(old))
        assertEquals(500, s.bass)
        assertEquals(40, s.loudness)
        assertEquals("Rock", s.presetName)
        assertEquals(BassMode.ORIGINAL, s.bassMode)
        assertNull(s.smartId)
    }

    @Test fun profilImporteMalveillantBorne() {
        val s = eqStateFromJson(
            JSONObject("""{"bands":[999.0],"bass":99999,"loud":5000,"bal":9.0,"virt":-4,"bcut":90000.0,"dyn":"XXX","rev":77}""")
        )
        assertEquals(12f, s.bands[0], 0f)
        assertEquals(1000, s.bass)
        assertEquals(100, s.loudness)
        assertEquals(1f, s.balance, 0f)
        assertEquals(0, s.virtualizer)
        assertEquals(160f, s.bassCutoff, 0f)
        assertEquals(DynamicsMode.OFF, s.dynamics)
        assertEquals(6, s.reverb)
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
