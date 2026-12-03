package dev.stonedmodder.colosseum.ui.nav

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The restore path is the only caller of [ShellRoute.of] that runs before anything else has touched
 * the class, so it is the one that exposes an initialisation-order fault.
 *
 * `all` used to be an eager `val` in the companion: building it ran inside `ShellRoute`'s own class
 * initialisation, and reading the nested `data object`s from there re-entered their initialisation
 * on the same thread, so the list could hold nulls and `of()` threw
 * `ShellRoute.getKey() on a null object reference`. On the device that was a crash on launcher
 * start after a rotation or a process death.
 *
 * A JVM test cannot reproduce the re-entrant class initialisation deterministically, so these
 * assertions pin the contract that matters: every entry of `all` is a real route, and `of()`
 * resolves each of its own keys.
 */
class ShellRouteTest {

    @Test
    fun `every route in all is non-null`() {
        ShellRoute.all.forEach { route ->
            assertNotNull("ShellRoute.all holds a null entry", route)
            assertNotNull("a route has a null key", route.key)
        }
    }

    @Test
    fun `of resolves every key in all`() {
        ShellRoute.all.forEach { route ->
            assertEquals(route, ShellRoute.of(route.key))
        }
    }

    @Test
    fun `of returns null for an unknown or absent key`() {
        assertNull(ShellRoute.of("no-such-route"))
        assertNull(ShellRoute.of(null))
        assertNull(ShellRoute.of(""))
    }

    @Test
    fun `restoring a saved stack round-trips`() {
        val navigator = ShellNavigator()
        navigator.selectTab(ShellRoute.Settings)
        val saved = navigator.savedKeys()
        val restored = ShellNavigator()
        restored.restore(saved)
        assertEquals(navigator.current, restored.current)
    }

    @Test
    fun `restoring keys from an older build drops them instead of crashing`() {
        val navigator = ShellNavigator()
        navigator.restore(listOf("retired-route", ShellRoute.Play.key, "another-gone"))
        assertEquals(ShellRoute.Play, navigator.current)
    }
}
