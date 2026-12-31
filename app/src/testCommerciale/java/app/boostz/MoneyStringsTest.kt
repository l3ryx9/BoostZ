package app.boostz

import org.junit.Assert.assertTrue
import org.junit.Test

class MoneyStringsTest {
    @Test fun chaqueTexteExisteDansChaqueLangue() {
        for (k in M.entries) for (l in Lang.entries) {
            assertTrue("$k / $l", MoneyTexts.get(k, l).isNotBlank())
        }
    }
}
