package app.boostz

import app.boostz.audio.EffectHealth
import app.boostz.audio.RepairGate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class EffectHealthTest {
    /** Se comporte comme android.media.audiofx.AudioEffect : toute question lève une exception une fois libéré. */
    private class FakeEffect(var control: Boolean = true, var on: Boolean = true, var released: Boolean = false) {
        fun hasControl(): Boolean { check(!released) { "hasControl() called on uninitialized AudioEffect." }; return control }
        fun enabled(): Boolean { check(!released) { "getEnabled() called on uninitialized AudioEffect." }; return on }
        val healthy: Boolean get() = EffectHealth.isHealthy(::hasControl, ::enabled)
    }

    @Test fun activeEtControlableEstSain() = assertTrue(FakeEffect().healthy)

    @Test fun controlePerduEstDefectueuxMemeActive() {
        assertFalse(FakeEffect(control = false, on = true).healthy)
        assertFalse(FakeEffect(control = false, on = false).healthy)
    }

    @Test fun effetDesactiveEstNonSain() = assertFalse(FakeEffect(on = false).healthy)

    @Test fun effetLibereNePlantePas() = assertFalse(FakeEffect(released = true).healthy)

    @Test fun autresErreursAndroidGerees() {
        assertFalse(EffectHealth.isHealthy({ throw UnsupportedOperationException() }, { true }))
        assertFalse(EffectHealth.isHealthy({ true }, { throw RuntimeException("AudioEffect: set/get parameter error") }))
    }

    // ------------------------------------------------------------ réparations

    private var now = 0L
    private var repairs = 0

    /** Comme le service : un contrôle toutes les 5 secondes. */
    private fun RepairGate.run(checks: Int, broken: () -> Boolean) = repeat(checks) {
        now += 5_000
        check({ now }, broken) { repairs++ }
    }

    @Test fun etatPassagerPasRepare() {
        val gate = RepairGate()
        gate.run(1) { true }
        gate.run(1) { false }
        gate.run(1) { true }
        assertEquals("jamais deux contrôles défectueux de suite", 0, repairs)
        gate.run(1) { true }
        assertEquals(1, repairs)
        assertEquals("horodatage de la dernière réparation", now, gate.lastRepairAt)
    }

    @Test fun reparationsEspaceesPuisAbandonnees() {
        val gate = RepairGate()
        val times = ArrayList<Long>()
        repeat(24 * 720) { // une journée entière de panne
            now += 5_000
            if (gate.check({ now }, { true }) { repairs++ }) times += now
        }
        assertEquals("pas de boucle infinie", RepairGate.MAX_ATTEMPTS, repairs)
        val gaps = times.zipWithNext { a, b -> b - a }
        assertTrue("au moins 30 s entre deux réparations", gaps.all { it >= RepairGate.FIRST_DELAY_MS })
        assertEquals("de plus en plus espacées", gaps.sorted(), gaps)

        gate.reset()
        gate.run(2) { true }
        assertEquals("une action de l'utilisateur relance", RepairGate.MAX_ATTEMPTS + 1, repairs)
    }

    @Test fun echecsOubliesApresUnFonctionnementStable() {
        val gate = RepairGate()
        gate.run(200) { true }
        val before = repairs
        gate.run((RepairGate.STABLE_MS / 5_000).toInt() + 1) { false }
        gate.run(200) { true }
        assertTrue(before > 1 && repairs > before)
    }

    @Test fun verrouRenduMemeApresUneException() {
        val gate = RepairGate()
        fun failing() = gate.check({ now }, { true }) { throw IllegalStateException("panne") }
        assertFalse(failing())
        try {
            failing()
            fail("l'exception doit remonter")
        } catch (expected: IllegalStateException) {
        }
        assertEquals("tentative datée malgré l'échec", now, gate.lastRepairAt)
        now += RepairGate.FIRST_DELAY_MS
        gate.run(2) { true }
        assertEquals("le verrou n'est pas resté bloqué", 1, repairs)

        // Même garantie quand c'est la lecture de l'état qui échoue.
        val other = RepairGate()
        runCatching { other.check({ now }, { throw IllegalStateException("libéré") }) {} }
        repairs = 0
        other.run(2) { true }
        assertEquals(1, repairs)
    }

    @Test fun uneSeuleReparationALaFois() {
        val gate = RepairGate()
        gate.check({ 0L }, { true }) {}
        val inRepair = CountDownLatch(1)
        val finish = CountDownLatch(1)
        val count = AtomicInteger()
        val pool = Executors.newFixedThreadPool(8)
        pool.execute {
            gate.check({ 0L }, { true }) {
                count.incrementAndGet()
                inRepair.countDown()
                finish.await(5, TimeUnit.SECONDS)
            }
        }
        assertTrue(inRepair.await(5, TimeUnit.SECONDS))
        val others = (1..7).map { pool.submit<Boolean> { gate.check({ 0L }, { true }) { count.incrementAndGet() } } }
        assertTrue(others.none { it.get(5, TimeUnit.SECONDS) })
        finish.countDown()
        pool.shutdown()
        assertTrue(pool.awaitTermination(5, TimeUnit.SECONDS))
        assertEquals(1, count.get())
    }
}
