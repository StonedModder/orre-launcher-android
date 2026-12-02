package dev.stonedmodder.colosseum.ui.companion.live.tabs

import dev.stonedmodder.colosseum.core.DiscFormat
import dev.stonedmodder.colosseum.core.DiscInfo
import dev.stonedmodder.colosseum.core.LauncherState
import dev.stonedmodder.colosseum.core.NativeCore
import dev.stonedmodder.colosseum.core.SaveSlot
import dev.stonedmodder.colosseum.core.companion.CompanionItem
import dev.stonedmodder.colosseum.core.companion.CompanionLive
import dev.stonedmodder.colosseum.core.companion.CompanionPosition
import dev.stonedmodder.colosseum.core.companion.CompanionState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The four new tabs' data decisions, asserted without Android.
 *
 * Every test below is about the same rule from a different angle: a tab may only print a value the
 * port (or the launcher's own state) actually supplied, and when it has nothing it says which kind
 * of nothing it has. The tab bar's membership is pinned here too, because "only while the game runs"
 * is a behaviour a player notices.
 */
class CompanionLiveTabsTest {

    private fun live(state: CompanionState) = CompanionLive.Live(state, updatedAt = 1_000L)

    // Map ---------------------------------------------------------------------

    @Test
    fun `the map tab names the area and the floor the port reported`() {
        val plan = planCompanionMap(live(CompanionState(map = "THE UNDER", floor = 12)))

        assertEquals("THE UNDER", plan.heading)
        assertEquals("Floor 12", plan.subhead)
        assertFalse(plan.hasPosition)
        assertEquals(MAP_NO_POSITION, plan.schematicTitle)
        assertTrue(plan.note!!.contains("not sending x and z"))
    }

    @Test
    fun `without a place the map tab says so instead of guessing one`() {
        val plan = planCompanionMap(live(CompanionState()))

        assertEquals("Area not reported", plan.heading)
        assertNull(plan.subhead)
        assertNull(plan.coordinates)
        assertNull(plan.facing)
    }

    @Test
    fun `a reported position produces coordinates, a facing and a needle`() {
        val plan = planCompanionMap(
            live(CompanionState(x = 120f, z = -48f, angle = 90f))
        )

        assertTrue(plan.hasPosition)
        assertEquals("x 120 · z -48", plan.coordinates)
        assertEquals("Facing 90°", plan.facing)
        assertEquals(90f, plan.needleDegrees!!, 0.001f)
        assertNull("a compass is drawn, so no empty card", plan.schematicTitle)
        assertTrue(plan.note!!.contains("not a floor plan"))
    }

    @Test
    fun `a position without an angle says the facing is missing`() {
        val plan = planCompanionMap(live(CompanionState(x = 1f, z = 2f)))

        assertTrue(plan.hasPosition)
        assertEquals("Facing not reported", plan.facing)
        assertNull(plan.needleDegrees)
    }

    @Test
    fun `half a coordinate does not become a position`() {
        val plan = planCompanionMap(live(CompanionState(x = 1f, z = null)))

        assertFalse(plan.hasPosition)
        assertNull(plan.coordinates)
        assertEquals(MAP_NO_POSITION, plan.schematicTitle)
    }

    @Test
    fun `the needle follows the angle convention in both directions`() {
        assertEquals(90f, planCompanionMap(live(CompanionState(x = 0f, z = 0f, angle = 450f))).needleDegrees!!, 0.001f)
        assertEquals(270f, planCompanionMap(live(CompanionState(x = 0f, z = 0f, angle = -90f))).needleDegrees!!, 0.001f)
        assertEquals(0f, planCompanionMap(live(CompanionState(x = 0f, z = 0f, angle = 360f))).needleDegrees!!, 0.001f)
    }

    @Test
    fun `coordinates are printed to a tenth and never as a unit`() {
        assertEquals("120", formatCoordinate(120f))
        assertEquals("-48", formatCoordinate(-48f))
        assertEquals("120.4", formatCoordinate(120.44f))
        assertEquals("-0.5", formatCoordinate(-0.46f))
        assertEquals("0", formatCoordinate(-0.01f))
        assertEquals("0", formatCoordinate(0f))
    }

    @Test
    fun `angles are printed whole and wrapped`() {
        assertEquals("0°", formatAngle(0f))
        assertEquals("90°", formatAngle(90f))
        assertEquals("270°", formatAngle(-90f))
        assertEquals("45°", formatAngle(405f))
    }

    @Test
    fun `every stopped state gives the map tab its own reason`() {
        val idle = planCompanionMap(CompanionLive.Idle)
        val absent = planCompanionMap(CompanionLive.Absent)
        val unreadable = planCompanionMap(CompanionLive.Unreadable)
        val stale = planCompanionMap(CompanionLive.Stale)

        assertEquals("Not in a game", idle.heading)
        assertEquals("Waiting for the game", absent.heading)
        assertEquals("The update could not be read", unreadable.heading)
        assertEquals("The game stopped updating", stale.heading)
        assertEquals(
            4,
            listOf(idle, absent, unreadable, stale).map { it.detail }.distinct().size
        )
        listOf(idle, absent, unreadable, stale).forEach {
            assertFalse(it.hasPosition)
            assertNull(it.coordinates)
        }
    }

    // Inventory ---------------------------------------------------------------

    @Test
    fun `the inventory lists the items the port sent, with their counts`() {
        val plan = planCompanionInventory(
            live(
                CompanionState(
                    items = listOf(
                        CompanionItem("Small Key", 1),
                        CompanionItem("Potion", 3)
                    )
                )
            )
        )

        assertEquals("Inventory", plan.heading)
        assertEquals("2 items reported by the port.", plan.detail)
        assertFalse(plan.isEmpty)
        assertEquals("×1", plan.rows[0].count)
        assertEquals("×3", plan.rows[1].count)
        assertEquals("Potion, 3", plan.rows[1].contentDescription)
    }

    @Test
    fun `an item without a count prints its name alone`() {
        val plan = planCompanionInventory(live(CompanionState(items = listOf(CompanionItem("Key")))))

        assertEquals(1, plan.rows.size)
        assertNull(plan.rows.single().count)
        assertEquals("Key, count not reported", plan.rows.single().contentDescription)
        assertEquals("1 item reported by the port.", plan.detail)
    }

    @Test
    fun `no items is a sentence, not an empty bag`() {
        val plan = planCompanionInventory(live(CompanionState()))

        assertTrue(plan.isEmpty)
        assertTrue(plan.detail.contains("not reporting items"))
        assertTrue(plan.rows.isEmpty())
    }

    @Test
    fun `the inventory keeps working with the game stopped`() {
        val plan = planCompanionInventory(CompanionLive.Idle)

        assertEquals("Not in a game", plan.heading)
        assertTrue(plan.isEmpty)
        assertTrue(plan.detail.isNotBlank())
    }

    @Test
    fun `a count of zero or less is not a count`() {
        assertEquals(false, CompanionItem("Key", 0).hasCount)
        assertEquals(false, CompanionItem("Key", -1).hasCount)
        assertEquals(true, CompanionItem("Key", 1).hasCount)
    }

    // Session -----------------------------------------------------------------

    private fun disc(gameId: String? = "GC6E01", revision: Int? = 0) = DiscInfo(
        uri = "content://disc",
        displayName = "Colosseum.iso",
        format = DiscFormat.ISO,
        gameId = gameId,
        revision = revision,
        title = "Pokemon Colosseum",
        sizeBytes = 1_400_000_000,
        supported = true
    )

    private fun save(gameId: String?) = SaveSlot(
        id = "save-$gameId",
        fileName = "save.gci",
        bytes = 65_536,
        modifiedAt = 1_700_000_000_000,
        gameId = gameId
    )

    @Test
    fun `the session tab reports play time, money, floor and the app's own facts`() {
        val state = LauncherState(
            disc = disc(),
            saves = listOf(save("GC6E01"), save("GC6E01"), save("GXXE01")),
            appVersion = "0.1.0",
            nativeCore = NativeCore.Installed(path = "/core/libsms_port.so", buildId = "build-42")
        )
        val plan = planCompanionSession(
            state,
            live(CompanionState(money = 10_000, floor = 900, playSeconds = 4_530))
        )

        assertEquals(
            listOf("Play time", "Saves", "Money", "Floor", "Disc", "Build"),
            plan.rows.map { it.label }
        )
        assertEquals("1 h 15 min", plan.rows[0].value)
        assertEquals("2 for GC6E01 · 3 in the library", plan.rows[1].value)
        assertEquals("10,000", plan.rows[2].value)
        assertEquals("900", plan.rows[3].value)
        assertEquals("GC6E01 · rev 0", plan.rows[4].value)
        assertEquals("App 0.1.0 · core build-42", plan.rows[5].value)
        assertTrue(plan.rows.all { it.known })
    }

    @Test
    fun `a field the port did not send is marked, not filled in`() {
        val plan = planCompanionSession(LauncherState(), live(CompanionState()))

        val byLabel = plan.rows.associateBy { it.label }
        assertEquals(SESSION_NOT_REPORTED, byLabel.getValue("Play time").value)
        assertEquals(SESSION_NOT_REPORTED, byLabel.getValue("Money").value)
        assertEquals(SESSION_NOT_REPORTED, byLabel.getValue("Floor").value)
        assertFalse(byLabel.getValue("Play time").known)
    }

    @Test
    fun `with the game stopped the live rows say so and the library rows stay real`() {
        val plan = planCompanionSession(
            LauncherState(disc = disc(), saves = listOf(save("GC6E01"))),
            CompanionLive.Idle
        )

        val byLabel = plan.rows.associateBy { it.label }
        assertEquals(SESSION_NO_GAME, byLabel.getValue("Money").value)
        assertEquals(SESSION_NO_GAME, byLabel.getValue("Floor").value)
        assertEquals("1 for GC6E01 · 1 in the library", byLabel.getValue("Saves").value)
        assertTrue(byLabel.getValue("Saves").known)
        assertEquals("GC6E01 · rev 0", byLabel.getValue("Disc").value)
    }

    @Test
    fun `an empty library says it is empty, and no disc says there is none`() {
        val plan = planCompanionSession(LauncherState(), CompanionLive.Idle)
        val byLabel = plan.rows.associateBy { it.label }

        assertEquals("None in the library", byLabel.getValue("Saves").value)
        assertEquals("No disc image", byLabel.getValue("Disc").value)
        assertFalse(byLabel.getValue("Disc").known)
    }

    @Test
    fun `a save for another game is counted in the library but not for this disc`() {
        val plan = planCompanionSession(
            LauncherState(disc = disc(), saves = listOf(save("GXXE01"))),
            CompanionLive.Idle
        )

        assertEquals(
            "1 in the library · none for this disc",
            plan.rows.first { it.label == "Saves" }.value
        )
    }

    @Test
    fun `a disc that did not report a revision still reports its id`() {
        val plan = planCompanionSession(
            LauncherState(disc = disc(revision = null)),
            CompanionLive.Idle
        )

        assertEquals("GC6E01", plan.rows.first { it.label == "Disc" }.value)
    }

    @Test
    fun `play time is coarse on purpose`() {
        assertEquals("0 s", formatPlayTime(0))
        assertEquals("45 s", formatPlayTime(45))
        assertEquals("10 min", formatPlayTime(600))
        assertEquals("1 h", formatPlayTime(3_600))
        assertEquals("1 h 15 min", formatPlayTime(4_530))
        assertEquals("0 s", formatPlayTime(-30))
    }

    @Test
    fun `the session detail changes with the poll, never inventing a source`() {
        val running = planCompanionSession(LauncherState(), live(CompanionState()))
        val stopped = planCompanionSession(LauncherState(), CompanionLive.Idle)

        assertTrue(running.detail.contains("Live from the running game"))
        assertTrue(stopped.detail.isNotBlank())
        assertTrue(stopped.detail != running.detail)
    }

    // Controls ----------------------------------------------------------------

    @Test
    fun `the controls tab is the documented pad mapping and nothing else`() {
        val plan = planCompanionControls()

        assertEquals("Controls", plan.headline)
        assertEquals(
            listOf("A", "B", "X", "Y", "Start", "D-pad", "C-stick", "L", "R", "Z"),
            plan.legend.map { it.cap }
        )
        assertEquals(
            listOf("X", "Y", "A", "B"),
            plan.face.map { it.cap }
        )
        assertEquals(listOf("L", "Z", "R"), plan.shoulders.map { it.cap })
        assertEquals("Start", plan.start.cap)
        assertEquals("C-stick", plan.cStick.cap)
        assertTrue(plan.legend.all { it.meaning.isNotBlank() })
        assertEquals(plan.legend.size, plan.legend.map { it.cap }.distinct().size)
    }

    @Test
    fun `the controls tab reads no game data at all`() {
        // No parameters to pass: two calls cannot disagree, and it cannot be empty mid-session.
        assertEquals(planCompanionControls(), planCompanionControls())
        assertNotNull(planCompanionControls().footnote)
    }

    // Tab bar ----------------------------------------------------------------

    @Test
    fun `the new tabs are live-only and lead the row while the game runs`() {
        val running = dev.stonedmodder.colosseum.ui.companion.visibleCompanionTabs(true)
        val stopped = dev.stonedmodder.colosseum.ui.companion.visibleCompanionTabs(false)

        assertEquals(
            listOf(
                dev.stonedmodder.colosseum.ui.companion.CompanionTab.PARTY,
                dev.stonedmodder.colosseum.ui.companion.CompanionTab.MAP,
                dev.stonedmodder.colosseum.ui.companion.CompanionTab.ITEMS,
                dev.stonedmodder.colosseum.ui.companion.CompanionTab.SESSION,
                dev.stonedmodder.colosseum.ui.companion.CompanionTab.CONTROLS
            ),
            running.take(5)
        )
        assertTrue(stopped.none { it in running.take(5) })
    }
}
