package dev.stonedmodder.colosseum.pokedex

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Handle lifecycle for [DiscFileBridge], without a ContentResolver in sight.
 *
 * The rules that matter: a handle that was closed can never read again, ids are never reused (so a
 * stale page cannot read a different disc through an old number), and the table cannot grow without
 * bound when a page forgets to close.
 */
class DiscHandleTableTest {

    private class Resource(val name: String) : AutoCloseable {
        var closed = false
        override fun close() { closed = true }
    }

    @Test
    fun `a handle reads back until it is closed`() {
        val table = DiscHandleTable<Resource>(8)
        val resource = Resource("disc")
        val (handle, evicted) = table.put(resource)

        assertNull(evicted)
        assertSame(resource, table.get(handle))
        assertEquals(1, table.count)

        assertSame(resource, table.remove(handle))
        assertNull(table.get(handle))
        assertEquals(0, table.count)
    }

    @Test
    fun `closing twice is harmless`() {
        val table = DiscHandleTable<Resource>(8)
        val (handle, _) = table.put(Resource("disc"))
        assertNotNull(table.remove(handle))
        assertNull(table.remove(handle))
    }

    @Test
    fun `handles are never reused`() {
        val table = DiscHandleTable<Resource>(8)
        val first = table.put(Resource("one")).first
        table.remove(first)
        val second = table.put(Resource("two")).first
        assertTrue("expected a fresh id, got $second", second != first)
        assertNull(table.get(first))
        assertNotNull(table.get(second))
    }

    @Test
    fun `a zero handle is never handed out`() {
        // The page reads 0 as "no disc", so handle ids must start above it.
        val table = DiscHandleTable<Resource>(8)
        repeat(8) { assertTrue(table.put(Resource("disc$it")).first > 0) }
    }

    @Test
    fun `a full table evicts the oldest handle instead of growing`() {
        val table = DiscHandleTable<Resource>(2)
        val (first, _) = table.put(Resource("one"))
        val (second, none) = table.put(Resource("two"))
        assertNull(none)
        val (third, evicted) = table.put(Resource("three"))

        assertEquals(2, table.count)
        assertNull(table.get(first))
        assertNotNull(table.get(second))
        assertNotNull(table.get(third))
        assertEquals("one", evicted?.name)
    }

    @Test
    fun `drain empties the table and returns everything for closing`() {
        val table = DiscHandleTable<Resource>(8)
        val one = Resource("one")
        val two = Resource("two")
        table.put(one)
        table.put(two)

        val all = table.drain()
        assertEquals(2, all.size)
        assertTrue(all.contains(one) && all.contains(two))
        assertEquals(0, table.count)
        assertEquals(0, table.drain().size)
    }
}
