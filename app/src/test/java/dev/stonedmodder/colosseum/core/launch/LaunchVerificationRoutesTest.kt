package dev.stonedmodder.colosseum.core.launch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The routes a watched start can end on, and the player-facing sentences they carry.
 *
 * The pure decision routes (`no-disc`, `core-mismatch`, …) live in [NativePortLauncherTest]; this
 * file only covers the verification layer that sits on top of a successful start.
 */
class LaunchVerificationRoutesTest {

    private val launcher = NativePortLauncher { _, _ -> }

    private fun verification(
        outcome: LaunchOutcome,
        waitedMillis: Long = 0,
        timeoutSeconds: Int = 15,
        detail: String = ""
    ) = LaunchVerification(
        outcome = outcome,
        timeoutSeconds = timeoutSeconds,
        waitedMillis = waitedMillis,
        created = outcome != LaunchOutcome.NO_WINDOW && outcome != LaunchOutcome.UNVERIFIED,
        resumed = outcome == LaunchOutcome.VERIFIED,
        destroyed = outcome == LaunchOutcome.DIED_ON_START,
        detail = detail
    )

    @Test
    fun `verified start is ok with the game-verified route`() {
        val result = launcher.watched("2026-11-01-abcd", "GC6E01", verification(LaunchOutcome.VERIFIED, 420))

        assertTrue(result.ok)
        assertEquals(LaunchRoute.GAME_VERIFIED, result.route)
        assertTrue(result.message!!.contains("build 2026-11-01-abcd"))
        assertTrue(result.message!!.contains("0.4 s"))
    }

    @Test
    fun `timeout is not ok and names the deadline`() {
        val result = launcher.watched(
            "b1",
            "GC6E01",
            verification(LaunchOutcome.NO_WINDOW, waitedMillis = 15_000, timeoutSeconds = 15)
        )

        assertFalse(result.ok)
        assertEquals(LaunchRoute.GAME_NO_WINDOW, result.route)
        assertTrue(result.message!!.contains("15 seconds"))
        assertTrue(result.message!!.contains("GC6E01"))
        assertTrue(result.message!!.contains("build b1"))
    }

    @Test
    fun `died on start is not ok and points at a boot that exited`() {
        val result = launcher.watched("b2", "GC6E01", verification(LaunchOutcome.DIED_ON_START))

        assertFalse(result.ok)
        assertEquals(LaunchRoute.GAME_DIED_ON_START, result.route)
        assertTrue(result.message!!.contains("closed as soon as it started"))
        assertTrue(result.message!!.contains("disc.iso") || result.message!!.contains("Diagnostics"))
        assertTrue(result.message!!.contains("build b2"))
    }

    @Test
    fun `unverified start is ok but not game-verified`() {
        val result = launcher.watched(
            "b3",
            "GC6E01",
            verification(LaunchOutcome.UNVERIFIED, detail = "no Application")
        )

        assertTrue(result.ok)
        assertEquals(LaunchRoute.GAME_UNVERIFIED, result.route)
        assertTrue(result.message!!.contains("cannot confirm"))
        assertTrue(result.message!!.contains("no Application"))
        assertFalse(result.route == LaunchRoute.GAME_VERIFIED)
    }

    @Test
    fun `route vocabulary includes every stage the launcher can emit`() {
        // Guard against a silent rename: a player-facing log that still says "native-core" after
        // the verify stage would hide the new outcomes from anyone reading the console.
        assertTrue(LaunchRoute.ALL.contains(LaunchRoute.GAME_VERIFIED))
        assertTrue(LaunchRoute.ALL.contains(LaunchRoute.GAME_NO_WINDOW))
        assertTrue(LaunchRoute.ALL.contains(LaunchRoute.GAME_DIED_ON_START))
        assertTrue(LaunchRoute.ALL.contains(LaunchRoute.GAME_UNVERIFIED))
        assertTrue(LaunchRoute.ALL.contains("native-core"))
        assertTrue(LaunchRoute.ALL.contains("launch-failed"))
        assertTrue(LaunchRoute.ALL.contains("no-disc"))
    }
}
