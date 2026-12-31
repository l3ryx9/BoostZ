package app.boostz

import app.boostz.audio.BAND_COUNT
import app.boostz.audio.EqState
import app.boostz.audio.MAX_DB
import app.boostz.audio.Profile
import app.boostz.audio.ProfileBook
import app.boostz.audio.collectPaced
import app.boostz.audio.eqStateFromJson
import app.boostz.audio.readEach
import app.boostz.audio.toJson
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfilesTest {
    private val rock = Profile("Rock", EqState(bass = 100))
    private val jazz = Profile("Jazz", EqState(bass = 200))
    private val list = listOf(rock, jazz)

    @Test fun renommerGardeLesReglagesEtLOrdre() =
        assertEquals(listOf(Profile("Métal", rock.state), jazz), ProfileBook.rename(list, "Rock", "  Métal "))

    @Test fun renommagesRefuses() {
        assertNull("profil inexistant", ProfileBook.rename(list, "Pop", "Autre"))
        assertNull("nom vide", ProfileBook.rename(list, "Rock", "   "))
        assertNull("nom identique", ProfileBook.rename(list, "Rock", " Rock "))
        assertNull("nom déjà pris", ProfileBook.rename(list, "Rock", "Jazz"))
        assertNull("liste vide", ProfileBook.rename(emptyList(), "Rock", "Autre"))
        assertNotNull("changer la casse reste possible", ProfileBook.rename(list, "Rock", "ROCK"))
    }

    @Test fun enregistrerRemplaceSansDoublon() {
        val new = ProfileBook.save(list, " Rock ", EqState(bass = 500))!!
        assertEquals(2, new.size)
        assertEquals(500, new.single { it.name == "Rock" }.state.bass)
        assertTrue(jazz in new)
        assertNull(ProfileBook.save(list, "  ", EqState()))
    }

    @Test fun importNeRemplaceJamais() {
        val once = ProfileBook.import(list, "Rock", EqState())
        val twice = ProfileBook.import(once, "Rock", EqState())
        assertEquals(listOf("Rock", "Jazz", "Rock 2", "Rock 3"), twice.map { it.name })
        assertEquals(rock, twice.first())
        assertEquals("Import", ProfileBook.import(emptyList(), " ", EqState()).single().name)
    }

    @Test fun nomsLongsBornesEtUniques() {
        val long = "x".repeat(80)
        var l = ProfileBook.import(emptyList(), long, EqState())
        repeat(12) { l = ProfileBook.import(l, long, EqState()) }
        assertTrue(l.all { it.name.length <= ProfileBook.MAX_NAME })
        assertEquals(l.size, l.map { it.name }.toSet().size)
        // Un emoji à cheval sur la limite n'est pas coupé en deux.
        val cut = ProfileBook.cleanName("a".repeat(29) + "\uD83C\uDFB8")
        assertEquals("a".repeat(29), cut)
    }

    @Test fun supprimerNeToucheQueLeBon() {
        assertEquals(listOf(jazz), ProfileBook.delete(list, "Rock"))
        assertEquals(list, ProfileBook.delete(list, "Pop"))
    }

    // ------------------------------------------------------------ chargement

    @Test fun profilAbimeNEffacePasLesAutres() {
        val saved = JSONArray("""[{"name":"A","state":{"bass":10,"v":5}},{"name":"cassé"},42,{"name":"B","state":{}}]""")
        val read = readEach(saved) { Profile(it.getString("name"), eqStateFromJson(it.getJSONObject("state"))) }
        assertEquals(listOf("A", "B"), read.map { it.name })
    }

    @Test fun valeursNonNumeriquesNeBloquentPasLaSauvegarde() {
        val s = eqStateFromJson(
            JSONObject("""{"v":5,"bands":["NaN","Infinity",3],"bal":"NaN","bcut":"NaN","btone":"-Infinity","ttone":"NaN"}""")
        )
        assertTrue(s.bands.all { !it.isNaN() } && s.bands[2] == 3f)
        assertTrue(!s.balance.isNaN() && !s.bassCutoff.isNaN() && !s.bassTone.isNaN() && !s.trebleTone.isNaN())
        // Android refuse d'écrire un NaN : la sauvegarde doit fonctionner et se relire à l'identique.
        assertEquals(s, eqStateFromJson(JSONObject(s.toJson().toString())))
    }

    // ------------------------------------------------------------ bandes de l'égaliseur

    @Test fun bandesHorsLimitesIgnorees() {
        val s = EqState(presetName = "Rock")
        for (i in listOf(-1, BAND_COUNT, BAND_COUNT + 5, Int.MIN_VALUE, Int.MAX_VALUE)) assertNull("$i", s.withBand(i, 3f))
        assertNull(s.withBand(0, Float.NaN))
    }

    @Test fun bandesValidesBornees() {
        val s = EqState(presetName = "Rock", smartId = "edm")
        for (i in 0 until BAND_COUNT) {
            val r = s.withBand(i, 4.5f)!!
            assertEquals(4.5f, r.bands[i], 0f)
            assertEquals("les autres bandes ne bougent pas", 1, r.bands.count { it != 0f })
            assertEquals(r.bands, r.customBands)
            assertNull(r.presetName)
            assertNull(r.smartId)
        }
        assertEquals(MAX_DB, s.withBand(0, 99f)!!.bands[0], 0f)
        assertEquals(-MAX_DB, s.withBand(9, Float.NEGATIVE_INFINITY)!!.bands[9], 0f)
        assertTrue("l'état d'origine n'est pas modifié", s.bands.all { it == 0f })
    }

    // ------------------------------------------------------------ application pendant un mouvement continu

    @Test fun leSonSuitLeDoigtSansAttendreLaPause() = runBlocking {
        val trigger = MutableSharedFlow<Unit>(replay = 1, extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
        var value = 0
        val applied = ArrayList<Int>()
        var errors = 0
        val job = launch {
            trigger.collectPaced(30, onError = { errors++ }) {
                applied += value
                if (applied.size == 2) throw IllegalStateException("effet refusé")
            }
        }
        repeat(60) { value++; trigger.tryEmit(Unit); delay(8) } // molette tournée sans pause
        assertTrue("appliqué pendant le geste : ${applied.size} fois", applied.size >= 5)
        delay(200)
        assertEquals("la dernière valeur est toujours appliquée", 60, applied.last())
        assertEquals("une erreur n'arrête pas le moteur", 1, errors)
        job.cancel()
    }
}
