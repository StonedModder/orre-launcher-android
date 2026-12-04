package dev.stonedmodder.colosseum.core.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Round-trip of a crash block through the on-disk cache. */
class DurableCrashStoreTest {

    @get:Rule
    val temporary = TemporaryFolder()

    private val androidBlock = listOf(
        "12-04 02:35:46.700  100  100 E Colosseum: crash: SIGSEGV (bad memory access) at 0x8: NULL",
        "12-04 02:35:46.701  100  100 E Colosseum: crash: pc    0x0000007F12345678  module base 0x0000007F00000000  module+0x12345678",
        "12-04 02:35:46.702  100  100 E Colosseum: crash: fault 0x0000000000000008  (si_addr)"
    )

    @Test
    fun `save then load recovers the android crash`() {
        val store = DurableCrashStore(temporary.root)
        val original = CrashReports.latest(androidBlock, now = 99)!!
        store.save(original)

        assertTrue(store.hasCache())
        val restored = CrashReports.latest(store.asSource().dump(), now = 100)
        assertNotNull(restored)
        assertEquals(11, restored!!.signal.signal)
        assertEquals("0x0000007F12345678", restored.signal.pc)
        assertEquals("0x0000000000000008", restored.signal.address)
    }

    @Test
    fun `empty store yields no crash`() {
        val store = DurableCrashStore(temporary.root)
        assertFalse(store.hasCache())
        assertEquals(null, CrashReports.latest(store.asSource().dump()))
    }
}
