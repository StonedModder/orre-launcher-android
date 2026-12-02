package dev.stonedmodder.colosseum.pokedex

import dev.stonedmodder.colosseum.core.DiscBridge
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

/**
 * The bridge's byte arithmetic, tested where it lives: no Android, no WebView.
 *
 * `DiscFileBridge.read` is one `DiscReadWindow.plan`, one `DiscReadWindow.readFully` and one
 * encode. These tests pin the three things that would otherwise only show up as a mysterious
 * model failure on a phone: the [DiscBridge.MAX_READ] clamp, the end-of-file arithmetic, and the
 * loop that must keep asking until the request is satisfied.
 */
class DiscReadWindowTest {

    private val encoder = Base64Encoder { java.util.Base64.getEncoder().encodeToString(it) }

    @Test
    fun `length is clamped to MAX_READ and never negative`() {
        assertEquals(0, DiscReadWindow.clampLength(-1))
        assertEquals(0, DiscReadWindow.clampLength(0))
        assertEquals(1, DiscReadWindow.clampLength(1))
        assertEquals(DiscBridge.MAX_READ, DiscReadWindow.clampLength(DiscBridge.MAX_READ))
        assertEquals(DiscBridge.MAX_READ, DiscReadWindow.clampLength(DiscBridge.MAX_READ + 1))
        assertEquals(DiscBridge.MAX_READ, DiscReadWindow.clampLength(Int.MAX_VALUE))
    }

    @Test
    fun `a read inside the file is passed through`() {
        val plan = DiscReadWindow.plan(fileSize = 4096, offset = 0x440, requested = 1088)
        assertEquals(0x440L, plan.offset)
        assertEquals(1088, plan.length)
        assertEquals(0x440L + 1088, plan.endExclusive)
        assertEquals("bytes 1088..2176 (1088)", plan.toString())
    }

    @Test
    fun `a read that runs past the end is shortened, not refused`() {
        val plan = DiscReadWindow.plan(fileSize = 1000, offset = 900, requested = 200)
        assertEquals(900L, plan.offset)
        assertEquals(100, plan.length)
    }

    @Test
    fun `a request larger than MAX_READ is cut to one bridge call`() {
        val plan = DiscReadWindow.plan(fileSize = 4L * 1024 * 1024, offset = 0, requested = 4 * 1024 * 1024)
        assertEquals(DiscReadWindow.MAX_READ, plan.length)
    }

    @Test
    fun `end of file, bad offsets and empty requests are empty plans`() {
        assertTrue(DiscReadWindow.plan(1000, 1000, 10).isEmpty)
        assertTrue(DiscReadWindow.plan(1000, 1001, 10).isEmpty)
        assertTrue(DiscReadWindow.plan(1000, -1, 10).isEmpty)
        assertTrue(DiscReadWindow.plan(1000, 0, 0).isEmpty)
        assertTrue(DiscReadWindow.plan(1000, 0, -10).isEmpty)
        assertTrue(DiscReadWindow.plan(0, 0, 10).isEmpty)
        assertTrue(DiscReadWindow.plan(1000, Long.MAX_VALUE, 10).isEmpty)
    }

    @Test
    fun `an 8 GB image reads at 4 GB without overflowing`() {
        val size = 8L * 1024 * 1024 * 1024
        val plan = DiscReadWindow.plan(size, 4L * 1024 * 1024 * 1024, 512)
        assertEquals(4L * 1024 * 1024 * 1024, plan.offset)
        assertEquals(512, plan.length)
        assertEquals(4L * 1024 * 1024 * 1024 + 512, plan.endExclusive)
    }

    @Test
    fun `readFully asks for the whole range once when the source is generous`() {
        val bytes = ByteArray(64) { it.toByte() }
        val asked = mutableListOf<Pair<Long, Int>>()
        val got = DiscReadWindow.readFully(DiscReadWindow.Plan(100, 64)) { offset, into, at, length ->
            asked += offset to length
            bytes.copyInto(into, at, 0, length)
            length
        }
        assertArrayEquals(bytes, got)
        assertEquals(listOf(100L to 64), asked)
    }

    @Test
    fun `readFully loops over short reads`() {
        val bytes = ByteArray(100) { (it * 3).toByte() }
        val asked = mutableListOf<Long>()
        val got = DiscReadWindow.readFully(DiscReadWindow.Plan(7, 100)) { offset, into, at, length ->
            asked += offset
            val take = minOf(7, length)          // a channel that never fills the buffer
            bytes.copyInto(into, at, offset.toInt() - 7, offset.toInt() - 7 + take)
            take
        }
        assertArrayEquals(bytes, got)
        assertEquals(15, asked.size)             // 100 bytes, at most 7 at a time
        assertEquals(7L, asked.first())
        assertEquals(7L + 98, asked.last())
    }

    @Test
    fun `readFully returns what it got when the file ends early`() {
        var served = 0
        val got = DiscReadWindow.readFully(DiscReadWindow.Plan(0, 100)) { _, into, at, length ->
            if (served >= 50) return@readFully 0
            val take = minOf(10, length, 50 - served)
            for (index in 0 until take) into[at + index] = 0x5a
            served += take
            take
        }
        assertEquals(50, got.size)
        assertTrue(got.all { it == 0x5a.toByte() })
    }

    @Test
    fun `an empty plan does not touch the source`() {
        var calls = 0
        val got = DiscReadWindow.readFully(DiscReadWindow.Plan(0, 0)) { _, _, _, _ ->
            calls++
            1
        }
        assertEquals(0, got.size)
        assertEquals(0, calls)
    }

    @Test
    fun `encode skips the encoder for an empty array and uses it once otherwise`() {
        var calls = 0
        val counting = Base64Encoder { calls++; "encoded" }
        assertEquals("", DiscReadWindow.encode(ByteArray(0), counting))
        assertEquals(0, calls)
        assertEquals("encoded", DiscReadWindow.encode(ByteArray(3), counting))
        assertEquals(1, calls)
    }

    @Test
    fun `base64 length matches the platform encoder`() {
        for (size in 0..600) {
            val expected = Base64.getEncoder().encodeToString(ByteArray(size)).length
            assertEquals("size $size", expected, DiscReadWindow.base64Length(size))
        }
        assertEquals(
            Base64.getEncoder().encodeToString(ByteArray(DiscBridge.MAX_READ)).length,
            DiscReadWindow.base64Length(DiscBridge.MAX_READ)
        )
    }

    @Test
    fun `a full-size read round-trips through base64`() {
        val bytes = ByteArray(DiscBridge.MAX_READ) { (it % 251).toByte() }
        val text = DiscReadWindow.encode(bytes, encoder)
        assertEquals(DiscReadWindow.base64Length(bytes.size), text.length)
        assertArrayEquals(bytes, Base64.getDecoder().decode(text))
    }
}
