package dev.stonedmodder.colosseum.display

import java.util.Locale

/**
 * One-line-per-display text for logcat, built without Android so the format itself is unit-tested.
 *
 * The real AYN Thor has never been inspected by this code before, so the first thing a device run
 * must produce is the truth: every display id, name, pixel size, density, raw flags and whether the
 * platform says it can host a presentation window. Grep `adb logcat -s colo` and the whole topology
 * is there, including the display ids the app actually saw.
 *
 * Kept separate from [DisplayCatalog] so the interesting part — what a line says, and that the
 * Thor's flags decode correctly — is asserted on the JVM.
 */
object DisplayReport {

    /** Logcat tag for the diagnostic, deliberately short so `-s colo` is easy to type. */
    const val TAG: String = "colo"

    /** Header for the block: how many displays, which is the host, and what the platform calls presentation-capable. */
    fun header(
        displays: List<DisplaySpec>,
        hostDisplayId: Int,
        presentationDisplayIds: List<Int> = emptyList()
    ): String = buildString {
        append("topology: displays=").append(displays.size)
        append(" host=").append(hostDisplayId)
        append(" presentationCategory=")
        append(presentationDisplayIds.sorted().joinToString(prefix = "[", postfix = "]") { it.toString() })
    }

    /** Every display, sorted by id so two runs on the same device produce a graphable diff. */
    fun lines(displays: List<DisplaySpec>, hostDisplayId: Int): List<String> =
        displays.sortedBy { it.id }.map { line(it, hostDisplayId) }

    /**
     * The line for one display.
     *
     * Example (the measured Thor lower panel):
     * `display id=4 name="Screen-2" kind=PHYSICAL size=1240x1080px density=369dpi dp=538x468dp
     *  compact=true flags=0x008A[SECURE,PRESENTATION,TRUSTED] presentationCapable=true private=false
     *  state=on host=false usable=true`
     */
    fun line(display: DisplaySpec, hostDisplayId: Int): String = buildString {
        append("display id=").append(display.id)
        append(" name=\"").append(display.name).append('"')
        append(" kind=").append(display.kind.name)
        append(" size=").append(display.widthPx).append('x').append(display.heightPx).append("px")
        append(" density=").append(display.densityDpi).append("dpi")
        append(" dp=").append(display.widthDp).append('x').append(display.heightDp).append("dp")
        append(" compact=").append(display.isCompact)
        append(" flags=").append(hexFlags(display.flags)).append(flagsText(display.flags))
        append(" presentationCapable=").append(display.isPresentationCapable)
        append(" private=").append(display.isPrivate)
        append(" state=").append(if (display.stateOn) "on" else "off")
        append(" host=").append(display.id == hostDisplayId)
        append(" usable=").append(display.isUsable)
    }

    /** What the policy picked, so the log says why the panel is where it is. */
    fun choice(chosen: DisplaySpec?): String =
        if (chosen == null) {
            "chosen: none"
        } else {
            "chosen: id=${chosen.id} name=\"${chosen.name}\" kind=${chosen.kind.name} " +
                "dp=${chosen.widthDp}x${chosen.heightDp} presentationCapable=${chosen.isPresentationCapable}"
        }

    /**
     * Flag bits as names, in bit order. Unknown bits are appended as raw hex rather than dropped,
     * because a flag this table does not know yet is exactly the evidence worth keeping.
     */
    fun flagsText(flags: Int): String {
        val names = buildList {
            if (flags and DisplayFlags.SUPPORTS_PROTECTED_BUFFERS != 0) add("SUPPORTS_PROTECTED_BUFFERS")
            if (flags and DisplayFlags.SECURE != 0) add("SECURE")
            if (flags and DisplayFlags.PRIVATE != 0) add("PRIVATE")
            if (flags and DisplayFlags.PRESENTATION != 0) add("PRESENTATION")
            if (flags and DisplayFlags.ROUND != 0) add("ROUND")
            if (flags and DisplayFlags.CAN_SHOW_WITH_INSECURE_KEYGUARD != 0) {
                add("CAN_SHOW_WITH_INSECURE_KEYGUARD")
            }
            if (flags and DisplayFlags.SHOULD_SHOW_SYSTEM_DECORATIONS != 0) add("SHOULD_SHOW_SYSTEM_DECORATIONS")
            if (flags and DisplayFlags.TRUSTED != 0) add("TRUSTED")
            if (flags and DisplayFlags.OWN_CONTENT_ONLY != 0) add("OWN_CONTENT_ONLY")
        }
        val unknown = flags and DisplayFlags.KNOWN.inv()
        return buildString {
            if (names.isNotEmpty()) append(names.joinToString(prefix = "[", separator = ",", postfix = "]"))
            if (unknown != 0) append("+").append(String.format(Locale.ROOT, "0x%04X", unknown))
        }
    }

    private fun hexFlags(flags: Int): String = String.format(Locale.ROOT, "0x%04X", flags and 0xFFFF)
}
