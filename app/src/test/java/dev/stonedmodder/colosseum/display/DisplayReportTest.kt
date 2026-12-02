package dev.stonedmodder.colosseum.display

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The startup diagnostic is the only thing that will prove what the real AYN Thor exposes, so its
 * format is pinned here: a device run that logs a line missing a field would waste the run.
 */
class DisplayReportTest {

    /** Ground truth measured with `dumpsys display` on the real AYN Thor. */
    private val thor = DisplaySpec(
        id = 4,
        name = "Screen-2",
        widthPx = 1240,
        heightPx = 1080,
        densityDpi = 369,
        isDefault = false,
        isPresentationCapable = true,
        isPrivate = false,
        stateOn = true,
        kind = DisplayKind.PHYSICAL,
        flags = DisplayFlags.PRESENTATION or DisplayFlags.TRUSTED or DisplayFlags.SECURE
    )

    private val main = DisplaySpec(
        id = 0,
        name = "Built-in Screen",
        widthPx = 1920,
        heightPx = 1080,
        densityDpi = 420,
        isDefault = true,
        isPresentationCapable = false,
        isPrivate = false,
        stateOn = true,
        kind = DisplayKind.PHYSICAL,
        flags = 0
    )

    @Test
    fun `the Thor line carries every field the device report needs`() {
        val line = DisplayReport.line(thor, hostDisplayId = 0)
        assertTrue(line, line.contains("id=4"))
        assertTrue(line, line.contains("name=\"Screen-2\""))
        assertTrue(line, line.contains("kind=PHYSICAL"))
        assertTrue(line, line.contains("size=1240x1080px"))
        assertTrue(line, line.contains("density=369dpi"))
        assertTrue(line, line.contains("dp=538x468dp"))
        assertTrue(line, line.contains("compact=true"))
        assertTrue(line, line.contains("flags=0x008A[SECURE,PRESENTATION,TRUSTED]"))
        assertTrue(line, line.contains("presentationCapable=true"))
        assertTrue(line, line.contains("private=false"))
        assertTrue(line, line.contains("state=on"))
        assertTrue(line, line.contains("host=false"))
        assertTrue(line, line.contains("usable=true"))
    }

    @Test
    fun `the host display is called out as the host`() {
        val line = DisplayReport.line(main, hostDisplayId = 0)
        assertTrue(line, line.contains("host=true"))
        assertTrue(line, line.contains("kind=PHYSICAL"))
        assertTrue(line, line.contains("flags=0x0000"))
        assertFalse(line, line.contains("PRESENTATION"))
    }

    @Test
    fun `flag bits decode in bit order`() {
        assertEquals("[SECURE,PRESENTATION,TRUSTED]", DisplayReport.flagsText(0x8A))
        assertEquals("[PRIVATE]", DisplayReport.flagsText(DisplayFlags.PRIVATE))
        assertEquals(
            "[SUPPORTS_PROTECTED_BUFFERS,ROUND,CAN_SHOW_WITH_INSECURE_KEYGUARD," +
                "SHOULD_SHOW_SYSTEM_DECORATIONS,OWN_CONTENT_ONLY]",
            DisplayReport.flagsText(0x1 or 0x10 or 0x20 or 0x40 or 0x100)
        )
        assertEquals("", DisplayReport.flagsText(0))
    }

    @Test
    fun `unknown flag bits are kept as hex instead of dropped`() {
        assertEquals("[PRIVATE]+0x2000", DisplayReport.flagsText(DisplayFlags.PRIVATE or 0x2000))
    }

    @Test
    fun `lines are sorted by id so two runs diff cleanly`() {
        val lines = DisplayReport.lines(listOf(thor, main), hostDisplayId = 0)
        assertEquals(2, lines.size)
        assertTrue(lines[0], lines[0].startsWith("display id=0 "))
        assertTrue(lines[1], lines[1].startsWith("display id=4 "))
    }

    @Test
    fun `the header names the count, host and presentation category`() {
        val header = DisplayReport.header(listOf(main, thor), hostDisplayId = 0, presentationDisplayIds = listOf(4, 0))
        assertEquals("topology: displays=2 host=0 presentationCategory=[0, 4]", header)
    }

    @Test
    fun `the choice line names what the policy picked`() {
        assertEquals(
            "chosen: id=4 name=\"Screen-2\" kind=PHYSICAL dp=538x468 presentationCapable=true",
            DisplayReport.choice(thor)
        )
        assertEquals("chosen: none", DisplayReport.choice(null))
    }

    @Test
    fun `a zero density display logs zeros rather than crashing`() {
        val broken = thor.copy(densityDpi = 0)
        val line = DisplayReport.line(broken, hostDisplayId = 0)
        assertTrue(line, line.contains("density=0dpi"))
        assertTrue(line, line.contains("dp=0x0dp"))
        assertTrue(line, line.contains("usable=false"))
    }

    @Test
    fun `the logcat tag is colo`() {
        assertEquals("colo", DisplayReport.TAG)
    }
}
