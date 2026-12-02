package dev.stonedmodder.colosseum.display

/**
 * What the panel should do about its display after a `DisplayManager` callback.
 *
 * **Why this is a decision and not two `if`s.** Custom ROMs for these handhelds lose the second
 * display mid-session and report only the display the app was launched on; the Thor's own
 * dual-screen toggle removes and re-adds the panel. A window that cached its `Display` object is then
 * attached to nothing and stays black for the rest of the session. The panel therefore re-derives the
 * display on **every** add/remove/change, and the interesting question — keep, move, or give up — is
 * answered here so it can be asserted without a device.
 *
 * [KEEP] is the common case and must stay cheap: a refresh-rate change or a rotation must not make the
 * panel flash off and on.
 */
enum class RebindDecision {
    /** The display the panel is on is still present, on, and usable: change nothing. */
    KEEP,

    /** The panel's display is gone or switched off, but another usable one exists: re-acquire. */
    MOVE,

    /** No usable display is left. The window has nowhere to live and must close itself. */
    RELEASE
}

/**
 * The re-acquire rule: which display the panel belongs on after a hot-plug.
 *
 * Pure and total, so every callback path (`onDisplayAdded`, `onDisplayRemoved`, `onDisplayChanged`)
 * funnels through one function instead of three near-copies.
 */
object CompanionDisplayRebind {

    /**
     * Decide what to do about [currentDisplayId] given the displays the app can see right now.
     *
     * @param currentDisplayId the display the panel's window is on, or
     *   [SecondScreenPolicy.NO_DISPLAY] when it is not on one.
     * @param displays every display the app can see, as [DisplayCatalog] flattens them. The host
     *   display is already marked `isDefault` there and is excluded by [DisplaySpec.isUsable].
     */
    fun decide(currentDisplayId: Int, displays: List<DisplaySpec>): RebindDecision {
        val current = displays.firstOrNull { it.id == currentDisplayId }
        if (current != null && current.isUsable) return RebindDecision.KEEP
        return if (nextDisplay(currentDisplayId, displays) != null) {
            RebindDecision.MOVE
        } else {
            RebindDecision.RELEASE
        }
    }

    /**
     * The display to move to, or null when there is none.
     *
     * Delegates to [SecondScreenPolicy.choose] after excluding the display being left, so the
     * ranking (the device's own panel before an external sink before an overlay) is the same one the
     * launcher uses — a rebind can never land the panel somewhere [SecondScreenController] would not
     * have put it.
     */
    fun nextDisplay(currentDisplayId: Int, displays: List<DisplaySpec>): DisplaySpec? =
        SecondScreenPolicy.choose(displays.filter { it.id != currentDisplayId })

    /** Short phrase for the log, so a device run says why the panel moved. */
    fun describe(decision: RebindDecision, from: Int, to: DisplaySpec?): String = when (decision) {
        RebindDecision.KEEP -> "display $from kept"
        RebindDecision.MOVE -> "display $from gone, moving to ${to?.id ?: SecondScreenPolicy.NO_DISPLAY}"
        RebindDecision.RELEASE -> "display $from gone and no replacement: closing the panel"
    }
}
