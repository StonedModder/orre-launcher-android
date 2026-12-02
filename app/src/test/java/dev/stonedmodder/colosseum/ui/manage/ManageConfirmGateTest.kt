package dev.stonedmodder.colosseum.ui.manage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The confirmation gate.
 *
 * Two rules, and both are about not lying to the player:
 *
 *  1. A destructive action is only offered when it would actually free something, and the dialog
 *     names that exact size — no "some files", no "0 B".
 *  2. The action fires only if the state still matches what the dialog described. A dialog left
 *     open while the pack was removed on the Play screen, or while the second screen forgot the
 *     disc, must delete nothing.
 */
class ManageConfirmGateTest {

    @Test
    fun `clearing textures is not offered when no pack is installed`() {
        val state = ManageFixtures.ready(textures = ManageFixtures.textures(installed = false, bytes = 0))

        assertNull(ManageConfirms.clearTextures(state))
    }

    @Test
    fun `clearing textures is not offered when the pack reports zero bytes`() {
        // Installed but unmeasured: a dialog that says "frees 0 B" is worse than no dialog.
        val state = ManageFixtures.ready(textures = ManageFixtures.textures(installed = true, bytes = 0))

        assertNull(ManageConfirms.clearTextures(state))
    }

    @Test
    fun `clearing textures names the exact size it frees`() {
        val state = ManageFixtures.ready()
        val confirm = ManageConfirms.clearTextures(state)

        assertNotNull(confirm)
        requireNotNull(confirm)
        assertEquals(ManageConfirmKind.CLEAR_TEXTURES, confirm.kind)
        assertEquals(ManageFixtures.TEXTURE_BYTES, confirm.freesBytes)
        assertTrue(confirm.message.contains("(1,993,416,270 bytes)"))
        assertTrue(confirm.message.contains("2026.11.03"))
        // And it says what it leaves alone, which is the part a player actually needs.
        assertTrue(confirm.message.contains("disc copy"))
        assertTrue(confirm.message.contains("saves"))
    }

    @Test
    fun `an unchanged state lets the confirmed action run once`() {
        val state = ManageFixtures.ready()
        val confirm = requireNotNull(ManageConfirms.clearTextures(state))
        var calls = 0

        val ran = confirm.runIfStillValid(state) { calls++ }

        assertTrue(ran)
        assertEquals(1, calls)
    }

    @Test
    fun `a pack removed while the dialog was open blocks the delete`() {
        val before = ManageFixtures.ready()
        val confirm = requireNotNull(ManageConfirms.clearTextures(before))
        val after = ManageFixtures.ready(textures = ManageFixtures.textures(installed = false, bytes = 0))
        var calls = 0

        val ran = confirm.runIfStillValid(after) { calls++ }

        assertFalse(ran)
        assertEquals(0, calls)
        assertFalse(confirm.isStillValid(after))
    }

    @Test
    fun `a pack re-measured to a different size blocks the delete`() {
        // The token carries the byte count, so a reinstall at another size is a different subject.
        val before = ManageFixtures.ready()
        val confirm = requireNotNull(ManageConfirms.clearTextures(before))
        val after = ManageFixtures.ready(textures = ManageFixtures.textures(bytes = 1_500_000_000L))

        assertFalse(confirm.isStillValid(after))
    }

    @Test
    fun `removing the disc copy names the staged size and refuses a stale dialog`() {
        val before = ManageFixtures.ready()
        val confirm = requireNotNull(ManageConfirms.removeDiscCopy(before))
        assertEquals(ManageFixtures.DISC_BYTES, confirm.freesBytes)
        assertTrue(confirm.message.contains("(1,459,978,240 bytes)"))

        val after = ManageFixtures.ready(staged = null)
        assertFalse(confirm.isStillValid(after))
        var calls = 0
        assertFalse(confirm.runIfStillValid(after) { calls++ })
        assertEquals(0, calls)
    }

    @Test
    fun `removing the disc copy is not offered without a copy`() {
        assertNull(ManageConfirms.removeDiscCopy(ManageFixtures.ready(staged = null)))
    }

    @Test
    fun `forgetting a disc is not offered twice`() {
        val before = ManageFixtures.ready()
        val confirm = requireNotNull(ManageConfirms.forgetDisc(before))
        assertTrue(confirm.isStillValid(before))

        val after = before.copy(disc = null, staged = null)
        assertFalse(confirm.isStillValid(after))
        assertNull(ManageConfirms.forgetDisc(after))
    }

    @Test
    fun `forgetting a disc mentions the copy it takes with it`() {
        val confirm = requireNotNull(ManageConfirms.forgetDisc(ManageFixtures.ready()))

        assertEquals(ManageFixtures.DISC_BYTES, confirm.freesBytes)
        assertTrue(confirm.message.contains("(1,459,978,240 bytes)"))
        assertTrue(confirm.message.contains("not deleted"))
    }

    @Test
    fun `removing a core is keyed to that core and refuses once it is gone`() {
        val state = ManageFixtures.ready(
            cores = listOf(ManageFixtures.core(id = "core-a"), ManageFixtures.core(id = "core-b", active = false))
        )
        val confirm = requireNotNull(ManageConfirms.removeCore(state, "core-b"))

        assertEquals("core-b", confirm.coreId)
        assertTrue(confirm.isStillValid(state))

        val after = state.copy(installedCores = listOf(ManageFixtures.core(id = "core-a")))
        assertFalse(confirm.isStillValid(after))
        assertNull(ManageConfirms.removeCore(after, "core-b"))
    }

    @Test
    fun `removing an unknown core is not offered at all`() {
        assertNull(ManageConfirms.removeCore(ManageFixtures.ready(), "nope"))
    }

    @Test
    fun `core removal never claims to free bytes`() {
        val confirm = requireNotNull(ManageConfirms.removeCore(ManageFixtures.ready(), "core-a"))

        assertNull(confirm.freesBytes)
        assertTrue(confirm.message.contains("not touched"))
    }
}
