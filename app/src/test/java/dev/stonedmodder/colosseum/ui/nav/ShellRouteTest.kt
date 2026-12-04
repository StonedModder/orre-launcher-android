package dev.stonedmodder.colosseum.ui.nav

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
 *
 * The rest pins the three things a navigation graph gets wrong quietly: two routes sharing a key
 * (restore then lands on whichever came first), a route with no title branch (the top bar shows
 * "Colosseum"), and a tab tap that grows the stack instead of replacing it.
 *
 * `ShellRouteHost`'s `when (route)` is the compile-time half of "no route is missing a screen"; a
 * new member of the sealed interface fails that `when`, so there is nothing to assert here for it.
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

    @Test
    fun `every route has a unique key`() {
        val byKey = ShellRoute.all.groupBy { it.key }
        val duplicates = byKey.filterValues { it.size > 1 }.keys
        assertTrue("duplicate route keys: $duplicates", duplicates.isEmpty())
        assertEquals(ShellRoute.all.size, byKey.size)
    }

    @Test
    fun `every route has its own title`() {
        // "Colosseum" is `title()`'s fallback, i.e. the sign that no branch matched. A route that
        // legitimately wants that word would need its own branch anyway, so this holds either way.
        ShellRoute.all.forEach { route ->
            val title = ShellRoute.title(route)
            assertTrue("blank title for ${route.key}", title.isNotBlank())
            assertNotEquals("no title branch for ${route.key}", "Colosseum", title)
        }
    }

    @Test
    fun `the five settings pages are titled by their label`() {
        SettingsPage.entries.forEach { page ->
            assertEquals(page.label, ShellRoute.title(page.route))
            assertEquals(page, page.route.settingsPage)
        }
    }

    @Test
    fun `diagnostics has a stable key and a title`() {
        assertEquals("diagnostics", ShellRoute.Diagnostics.key)
        assertEquals(ShellRoute.Diagnostics, ShellRoute.of("diagnostics"))
        assertEquals("Diagnostics", ShellRoute.title(ShellRoute.Diagnostics))
        // A setting it is not: Start must not treat it as one of the five pages.
        assertNull(ShellRoute.Diagnostics.settingsPage)
    }

    @Test
    fun `every route maps to a tab so the bar never goes blank`() {
        ShellRoute.all.forEach { route ->
            assertNotNull("no tab for ${route.key}", ShellTab.of(route))
        }
        assertEquals(ShellTab.SETTINGS, ShellTab.of(ShellRoute.Diagnostics))
    }

    @Test
    fun `selectTab replaces the stack instead of growing it`() {
        val navigator = ShellNavigator()
        navigator.push(ShellRoute.Settings)
        navigator.push(ShellRoute.About)
        assertEquals(3, navigator.entries.size)

        navigator.selectTab(ShellRoute.Roms)
        assertEquals(listOf(ShellRoute.Roms), navigator.entries)
        assertEquals(ShellRoute.Roms, navigator.current)
        assertFalse(navigator.canGoBack)
    }

    @Test
    fun `selecting the tab you are already on is a no-op`() {
        val navigator = ShellNavigator()
        navigator.selectTab(ShellRoute.Saves)
        var notified = 0
        navigator.onRouteChanged = { notified++ }
        navigator.selectTab(ShellRoute.Saves)
        assertEquals(listOf(ShellRoute.Saves), navigator.entries)
        assertEquals(0, notified)
    }

    @Test
    fun `back pops one route at a time and stops at the root`() {
        val navigator = ShellNavigator()
        navigator.selectTab(ShellRoute.Settings)
        navigator.push(ShellRoute.Diagnostics)
        navigator.push(ShellRoute.About)
        assertEquals(3, navigator.entries.size)

        assertTrue(navigator.back())
        assertEquals(ShellRoute.Diagnostics, navigator.current)
        assertTrue(navigator.back())
        assertEquals(ShellRoute.Settings, navigator.current)
        assertFalse("back must not pop the root", navigator.back())
        assertEquals(listOf(ShellRoute.Settings), navigator.entries)
    }

    @Test
    fun `diagnostics pushed from the hub round-trips through the saved keys`() {
        val navigator = ShellNavigator()
        navigator.selectTab(ShellRoute.Settings)
        navigator.push(ShellRoute.Diagnostics)
        assertEquals(listOf("settings", "diagnostics"), navigator.savedKeys())

        val restored = ShellNavigator()
        restored.restore(navigator.savedKeys())
        assertEquals(listOf(ShellRoute.Settings, ShellRoute.Diagnostics), restored.entries)
        assertEquals(ShellRoute.Diagnostics, restored.current)
    }

    @Test
    fun `the roms tab survives a save and restore`() {
        // It was missing from `all`, so a rotation on the ROMs screen silently fell back to Play.
        val navigator = ShellNavigator()
        navigator.selectTab(ShellRoute.Roms)
        val restored = ShellNavigator()
        restored.restore(navigator.savedKeys())
        assertEquals(ShellRoute.Roms, restored.current)
    }
}
