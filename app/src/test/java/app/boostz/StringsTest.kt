package app.boostz

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StringsTest {
    @Test fun chaqueTexteExisteDansChaqueLangue() {
        for (k in K.entries) for (l in Lang.entries) {
            assertTrue("$k / $l", I18n.get(k, l).isNotBlank())
        }
    }

    @Test fun languesPrioritaires() {
        val codes = Lang.entries.map { it.code }
        assertTrue(codes.containsAll(listOf("en", "fr", "de", "es", "pt", "it")))
        assertTrue("langues existantes conservées", codes.containsAll(listOf("ru", "zh")))
        assertEquals(codes.size, codes.toSet().size)
    }

    @Test fun languesDansLeBonOrdre() {
        assertEquals("Retour", I18n.get(K.BACK, Lang.FR))
        assertEquals("Back", I18n.get(K.BACK, Lang.EN))
        assertEquals("Zurück", I18n.get(K.BACK, Lang.DE))
        assertEquals("Voltar", I18n.get(K.BACK, Lang.PT))
        assertEquals("Назад", I18n.get(K.BACK, Lang.RU))
    }

    @Test fun langueInconnueEnAnglais() = assertEquals(Lang.EN, I18n.resolve("xx"))
}
