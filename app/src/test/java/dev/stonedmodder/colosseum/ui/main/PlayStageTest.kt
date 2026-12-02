package dev.stonedmodder.colosseum.ui.main

import dev.stonedmodder.colosseum.core.DiscFormat
import dev.stonedmodder.colosseum.core.DiscInfo
import dev.stonedmodder.colosseum.core.LauncherState
import dev.stonedmodder.colosseum.core.NativeCore
import dev.stonedmodder.colosseum.core.StagedDisc
import dev.stonedmodder.colosseum.core.TaskPhase
import dev.stonedmodder.colosseum.core.TaskState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Play screen's state machine, tested as a pure function.
 *
 * Every row of the table in the screen's documentation is one case here, so a change to the
 * resolver that reorders the states (say, "core missing" before "not copied") fails a test instead
 * of quietly changing which card a player sees.
 */
class PlayStageTest {

    private val disc = DiscInfo(
        uri = "content://disc/1",
        displayName = "pokemon-colosseum.iso",
        format = DiscFormat.ISO,
        gameId = "GC6E01",
        revision = 0,
        title = "Pokémon Colosseum",
        sizeBytes = 1_459_978_240,
        neededBytes = 1_459_978_240,
        supported = true
    )

    private val staged = StagedDisc(
        path = "/data/user/0/app/files/discs/disc.iso",
        bytes = 1_459_978_240,
        gameId = "GC6E01",
        verifiedAt = 1_760_000_000_000
    )

    private val core = NativeCore.Installed(
        path = "/data/app/app/lib/armeabi-v7a/libsms_port.so",
        buildId = "build-42",
        discId = "GC6E01"
    )

    private fun state(
        disc: DiscInfo? = null,
        staged: StagedDisc? = null,
        core: NativeCore = NativeCore.unprobed,
        running: Boolean = false,
        task: TaskState = TaskState()
    ) = LauncherState(disc = disc, staged = staged, nativeCore = core, gameRunning = running, task = task)

    @Test
    fun `no disc is the first state`() {
        assertEquals(PlayStage.NO_DISC, playStage(state()))
    }

    @Test
    fun `an unsupported disc is rejected before anything else is considered`() {
        val wii = disc.copy(format = DiscFormat.WII, supported = false)
        assertEquals(PlayStage.DISC_REJECTED, playStage(state(disc = wii, staged = staged, core = core)))
    }

    @Test
    fun `a supported disc without a copy is DISC_READY`() {
        assertEquals(PlayStage.DISC_READY, playStage(state(disc = disc, core = core)))
    }

    @Test
    fun `a copy without a core is CORE_MISSING`() {
        assertEquals(PlayStage.CORE_MISSING, playStage(state(disc = disc, staged = staged)))
    }

    @Test
    fun `a core built for another disc is CORE_MISSING, not READY`() {
        val otherCore = core.copy(discId = "GXXE01")
        assertEquals(PlayStage.CORE_MISSING, playStage(state(disc = disc, staged = staged, core = otherCore)))
    }

    @Test
    fun `a core with no disc id accepts the disc`() {
        val anyCore = core.copy(discId = null)
        assertEquals(PlayStage.READY, playStage(state(disc = disc, staged = staged, core = anyCore)))
    }

    @Test
    fun `everything present is READY`() {
        assertEquals(PlayStage.READY, playStage(state(disc = disc, staged = staged, core = core)))
    }

    @Test
    fun `pressing play is LAUNCHING while the request is in flight`() {
        assertEquals(
            PlayStage.LAUNCHING,
            playStage(state(disc = disc, staged = staged, core = core), launching = true)
        )
    }

    @Test
    fun `a running game outranks every other state`() {
        assertEquals(
            PlayStage.RUNNING,
            playStage(state(disc = disc, staged = staged, core = core, running = true), launching = true)
        )
        assertEquals(PlayStage.RUNNING, playStage(state(running = true)))
    }

    @Test
    fun `a launching flag cannot make an unready state look launching`() {
        // The port would refuse this start; showing "Starting…" would be a lie.
        assertEquals(PlayStage.DISC_READY, playStage(state(disc = disc), launching = true))
        assertEquals(PlayStage.CORE_MISSING, playStage(state(disc = disc, staged = staged), launching = true))
    }

    @Test
    fun `every state has a primary action that is not Play when Play is impossible`() {
        val cases = listOf(
            PlayStage.NO_DISC to PlayActionKind.PICK_DISC,
            PlayStage.DISC_REJECTED to PlayActionKind.PICK_DISC,
            PlayStage.DISC_READY to PlayActionKind.COPY_DISC,
            PlayStage.CORE_MISSING to PlayActionKind.INSTALL_CORE,
            PlayStage.READY to PlayActionKind.PLAY,
            PlayStage.LAUNCHING to PlayActionKind.CHECK_AGAIN,
            PlayStage.RUNNING to PlayActionKind.BACKUP_SAVES
        )
        val ready = state(disc = disc, staged = staged, core = core)
        cases.forEach { (stage, expected) ->
            val action = primaryAction(stage, ready)
            assertEquals("stage $stage", expected, action.kind)
            assertTrue("stage $stage has a label", action.label.isNotBlank())
            assertTrue("stage $stage has a hint", action.hint.isNotBlank())
        }
    }

    @Test
    fun `a running copy turns the primary action into stopping it`() {
        val copying = state(
            disc = disc,
            task = TaskState(phase = TaskPhase.WORKING, title = "Copying the disc")
        )
        assertEquals(PlayActionKind.CANCEL_COPY, primaryAction(PlayStage.DISC_READY, copying).kind)
        assertEquals(PlayActionKind.COPY_DISC, primaryAction(PlayStage.DISC_READY, state(disc = disc)).kind)
    }

    @Test
    fun `a core built for another disc offers to install one for this disc`() {
        val mismatch = state(disc = disc, staged = staged, core = core.copy(discId = "GXXE01"))
        val action = primaryAction(PlayStage.CORE_MISSING, mismatch)
        assertEquals(PlayActionKind.INSTALL_CORE, action.kind)
        assertTrue(action.hint.contains("GXXE01"))
    }

    @Test
    fun `gamepad A is an activation key and other buttons are not`() {
        assertTrue(isPrimaryActivationKey(PlayKeys.BUTTON_A))
        assertTrue(isPrimaryActivationKey(PlayKeys.DPAD_CENTER))
        assertTrue(isPrimaryActivationKey(PlayKeys.ENTER))
        assertTrue(isPrimaryActivationKey(PlayKeys.NUMPAD_ENTER))
        // B, Start, Back and the d-pad directions must not fire the primary action.
        assertFalse(isPrimaryActivationKey(97))
        assertFalse(isPrimaryActivationKey(108))
        assertFalse(isPrimaryActivationKey(4))
        assertFalse(isPrimaryActivationKey(19))
    }
}
