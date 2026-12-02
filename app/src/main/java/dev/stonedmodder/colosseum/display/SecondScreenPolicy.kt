package dev.stonedmodder.colosseum.display

import dev.stonedmodder.colosseum.core.SecondScreenInfo
import dev.stonedmodder.colosseum.core.SecondScreenMode
import kotlin.math.roundToInt

/**
 * The display flag bits the companion cares about.
 *
 * Copied here instead of imported so this whole file stays free of `android.*` and runs on the JVM.
 * The first seven values are the public SDK constants (`android.view.Display.FLAG_*`); the last two
 * are hidden in the SDK (`DisplayInfo.FLAG_*`) and are decoded only so a logcat line can name them.
 */
object DisplayFlags {
    const val SUPPORTS_PROTECTED_BUFFERS: Int = 0x0001
    const val SECURE: Int = 0x0002
    const val PRIVATE: Int = 0x0004
    const val PRESENTATION: Int = 0x0008
    const val ROUND: Int = 0x0010
    const val CAN_SHOW_WITH_INSECURE_KEYGUARD: Int = 0x0020
    const val SHOULD_SHOW_SYSTEM_DECORATIONS: Int = 0x0040

    /** `DisplayInfo.FLAG_TRUSTED` (1 << 7). Hidden from the public SDK; used for logcat only. */
    const val TRUSTED: Int = 0x0080

    /** `DisplayInfo.FLAG_OWN_CONTENT_ONLY` (1 << 8). Hidden; used for logcat only. */
    const val OWN_CONTENT_ONLY: Int = 0x0100

    /** Every bit this table can name, so an unknown remainder can still be printed as hex. */
    const val KNOWN: Int = 0x01FF
}

/**
 * What a display is, as far as the companion panel is concerned.
 *
 * The Thor's measured lower panel is an internal physical display named `Screen-2`. Emulator
 * testing uses `settings put global overlay_display_devices`, which the platform exposes as an
 * overlay display; casting apps create virtual ones. A panel belongs on the device's own hardware
 * first, so [PHYSICAL] wins over everything, and the ranking in [SecondScreenPolicy.choose] is
 * expressed entirely in terms of this enum — no display ids are ever hardcoded.
 */
enum class DisplayKind {
    /** Soldered to the device: the Thor's lower panel. */
    PHYSICAL,

    /** An external sink (HDMI, cast). Usable, but never preferred over the device's own panel. */
    EXTERNAL,

    /** Unrecognised and possibly simulated. Ranked below physical, above known-fake displays. */
    UNKNOWN,

    /** `settings put global overlay_display_devices` — the fake panel used on the emulator. */
    OVERLAY,

    /** `DisplayManager.createVirtualDisplay` / a recording or casting surface. */
    VIRTUAL
}

/**
 * One display as the companion subsystem sees it, with every `android.view.Display` detail already
 * flattened into primitives.
 *
 * This type deliberately has no `android.*` imports: the whole policy — which display to use, and
 * whether to use one at all — is decided here and unit-tested on the JVM. [DisplayCatalog] is the
 * only place that touches `DisplayManager`, and it does nothing but map real displays into these
 * specs.
 */
data class DisplaySpec(
    val id: Int,
    val name: String,
    val widthPx: Int,
    val heightPx: Int,
    val densityDpi: Int,
    /** True for the display the main window is on: the companion never mirrors the main window. */
    val isDefault: Boolean,
    /** The display advertises `Display.FLAG_PRESENTATION` or is public, so a dialog may appear on it. */
    val isPresentationCapable: Boolean,
    /** `Display.FLAG_PRIVATE`: only the owning app may put windows here. */
    val isPrivate: Boolean,
    /** `Display.state != STATE_OFF`. A switched-off Thor panel still enumerates on some firmware. */
    val stateOn: Boolean,
    /** Physical, external sink, overlay or virtual display. Defaults to the neutral [DisplayKind.UNKNOWN]. */
    val kind: DisplayKind = DisplayKind.UNKNOWN,
    /** Raw `Display.getFlags()`, kept only so the startup diagnostic can print the real bits. */
    val flags: Int = 0
) {
    /**
     * Width in dp. Divides by [densityDpi] with a guard rather than trusting it: an overlay display
     * created by `settings put global overlay_display_devices` can report 0 dpi before its first
     * frame, and dividing by zero would take the whole launcher down at startup.
     */
    val widthDp: Int
        get() = pxToDp(widthPx)

    val heightDp: Int
        get() = pxToDp(heightPx)

    /** Area in dp². Compared as a Long because 4K panels overflow a 32-bit product. */
    val areaDp: Long
        get() = widthDp.toLong() * heightDp.toLong()

    /**
     * Whether the companion may be asked to appear on this display.
     *
     * Size is measured in dp, not px, so a 1240×1080 3.92" panel qualifies while a 480×480
     * simulated overlay does not. [SecondScreenPolicy.MIN_SIDE_DP] is the floor: below it a
     * Material layout cannot fit a header, a tab row and one button without clipping.
     */
    val isUsable: Boolean
        get() = !isDefault && stateOn && widthDp >= SecondScreenPolicy.MIN_SIDE_DP &&
            heightDp >= SecondScreenPolicy.MIN_SIDE_DP

    /**
     * True for a phone-sized panel (the Thor's lower screen is 538×468 dp at 369 dpi). The panel
     * layout must not assume a tablet just because the display is physically large.
     */
    val isCompact: Boolean
        get() = isUsable && widthDp < SecondScreenPolicy.COMPACT_WIDTH_DP

    private fun pxToDp(px: Int): Int =
        if (densityDpi <= 0) 0 else (px * 160f / densityDpi).roundToInt()
}

/** What the controller should do with the panel window right now. */
enum class PanelAction {
    /** A window (dialog or fallback activity) is already where it belongs. */
    KEEP,

    /** Put a `Presentation` on the chosen display, replacing anything already there. */
    SHOW_PRESENTATION,

    /** The display refused a dialog before: hand the panel to [CompanionActivity] instead. */
    SHOW_ACTIVITY,

    /** Nothing should be on screen: mode is off, the display went away, or it is unusable. */
    DISMISS
}

/**
 * Which second display the companion panel belongs on, and whether it belongs on one at all.
 *
 * Deterministic by construction: [choose] is a total order over the candidates, so the same set of
 * displays in any order yields the same answer. That matters because `DisplayManager.getDisplays()`
 * makes no ordering promise and a hot-plug can reshuffle it mid-session — a panel that hops between
 * screens when the Thor's second display is toggled would be worse than no panel.
 */
object SecondScreenPolicy {

    /** Smallest side a display must offer before it is worth putting a panel on. */
    const val MIN_SIDE_DP: Int = 320

    /** Width below which the panel is treated as phone-sized rather than tablet-sized. */
    const val COMPACT_WIDTH_DP: Int = 600

    /** Refresh rate reported when a caller has no real one to hand. */
    const val DEFAULT_REFRESH_HZ: Float = 60f

    /**
     * Sentinel for "no display", matching `Display.INVALID_DISPLAY` without importing Android.
     */
    const val NO_DISPLAY: Int = -1

    /**
     * Classify a display from the facts a non-privileged app can observe.
     *
     * `Display.getType()` is not in the public SDK any more, so the name is the primary signal:
     * `overlay_display_devices` publishes displays called `overlay:WxH/DPI`, and virtual displays
     * are named `virtual:…` or contain `VirtualDisplay`. Everything else that is public and named
     * is treated as the device's own panel — which is exactly what the Thor's `Screen-2` is.
     *
     * [builtInSink] / [externalSink] come from `Display.getDeviceProductInfo()` where the platform
     * reports it (API 31+); when it is absent the name alone decides.
     */
    fun classify(
        name: String,
        flags: Int,
        builtInSink: Boolean = false,
        externalSink: Boolean = false
    ): DisplayKind {
        val label = name.trim().lowercase()
        val private = (flags and DisplayFlags.PRIVATE) != 0
        return when {
            label.startsWith("overlay:") || label.startsWith("overlay ") -> DisplayKind.OVERLAY
            label.startsWith("virtual:") || label.contains("virtualdisplay") -> DisplayKind.VIRTUAL
            builtInSink -> DisplayKind.PHYSICAL
            externalSink -> DisplayKind.EXTERNAL
            private -> DisplayKind.UNKNOWN
            label.isNotEmpty() -> DisplayKind.PHYSICAL
            else -> DisplayKind.UNKNOWN
        }
    }

    /**
     * Best companion display, or null when nothing qualifies.
     *
     * Ordering: a physical panel first (the Thor's own lower screen beats any simulated overlay,
     * whatever their sizes), then an external sink, then an unclassified display, then overlays,
     * then known virtual displays. Within one kind: presentation-capable first, then the largest
     * area, then public before private, then the lowest id — the only stable, non-visual tie-break
     * available, which keeps the choice reproducible.
     *
     * `isPrivate` is not a rejection reason: the AYN Thor's lower panel is reported private on some
     * firmware builds even though `Presentation.show()` succeeds on it, and a display that throws
     * `InvalidDisplayException` is filtered by the controller afterwards.
     */
    fun choose(displays: List<DisplaySpec>): DisplaySpec? =
        displays.filter { it.isUsable }
            .minWithOrNull(
                compareBy<DisplaySpec> { kindRank(it.kind) }
                    .thenByDescending { it.isPresentationCapable }
                    .thenByDescending { it.areaDp }
                    .thenBy { it.isPrivate }
                    .thenBy { it.id }
            )

    /**
     * The single decision the controller makes on every sync: keep the panel, draw a dialog, hand
     * it to the fallback activity, or take it down.
     *
     * Kept pure so the interesting transitions — a display added, a display removed while the panel
     * was on it, a dialog that was refused earlier — are asserted on the JVM instead of discovered
     * on the device. [showingDisplayId] is where the dialog currently is (or [NO_DISPLAY]);
     * [fallbackDisplayId] is where [CompanionActivity] is currently showing (or [NO_DISPLAY]);
     * [refusedDisplayIds] are displays whose dialog window already failed.
     *
     * A live fallback on the target display is [KEEP] even if that display is in the refused set:
     * the panel is there, it is just owned by another activity.
     */
    fun panelAction(
        mode: SecondScreenMode,
        target: DisplaySpec?,
        showingDisplayId: Int = NO_DISPLAY,
        fallbackDisplayId: Int = NO_DISPLAY,
        refusedDisplayIds: Set<Int> = emptySet()
    ): PanelAction = when {
        !shouldShow(mode, target) -> PanelAction.DISMISS
        target == null -> PanelAction.DISMISS
        showingDisplayId == target.id -> PanelAction.KEEP
        fallbackDisplayId == target.id -> PanelAction.KEEP
        target.id in refusedDisplayIds -> PanelAction.SHOW_ACTIVITY
        else -> PanelAction.SHOW_PRESENTATION
    }

    /**
     * Which refusal ids still mean anything after the display set changed.
     *
     * A refusal is a property of one window on one display in one state; a hot-plug or a panel
     * being switched off and on invalidates it, and retrying is cheap because the retry only
     * happens on a display callback, not per frame. Anything else (a refresh of the same displays)
     * keeps the refusals, which is what stops a refused display from spinning the window manager
     * on every rotation.
     */
    fun retainedRefusals(
        previous: List<DisplaySpec>,
        current: List<DisplaySpec>,
        refusedDisplayIds: Set<Int>
    ): Set<Int> {
        val before = previous.associateBy { it.id }
        val after = current.associateBy { it.id }
        if (before.keys != after.keys) return emptySet()
        val stateToggled = after.any { (id, spec) -> before[id]?.stateOn != spec.stateOn }
        if (stateToggled) return emptySet()
        return refusedDisplayIds intersect after.keys
    }

    /**
     * Project a spec into the model the settings screen and the controller publish.
     *
     * [refreshHz] is a separate parameter because a `DisplaySpec` only carries what the policy
     * needs; the controller reads the real rate from `Display.Mode` and passes it through here.
     */
    fun toInfo(
        spec: DisplaySpec,
        active: Boolean,
        refreshHz: Float = DEFAULT_REFRESH_HZ
    ): SecondScreenInfo = SecondScreenInfo(
        id = spec.id,
        label = spec.name.ifBlank { "Display ${spec.id}" },
        widthDp = spec.widthDp,
        heightDp = spec.heightDp,
        refreshHz = if (refreshHz > 0f) refreshHz else DEFAULT_REFRESH_HZ,
        active = active,
        presentationCapable = spec.isPresentationCapable
    )

    /**
     * Whether the companion should be shown for this settings mode and display availability.
     *
     * Kept separate from [choose] so the two questions stay answerable independently: `choose`
     * answers "which screen", this answers "at all". [SecondScreenMode.OFF] beats everything — a
     * player who switched the second screen off must never see a panel appear because a display
     * happened to be plugged in afterwards.
     */
    fun shouldShow(mode: SecondScreenMode, display: DisplaySpec?): Boolean =
        mode != SecondScreenMode.OFF && display != null && display.isUsable

    private fun kindRank(kind: DisplayKind): Int = when (kind) {
        DisplayKind.PHYSICAL -> 0
        DisplayKind.EXTERNAL -> 1
        DisplayKind.UNKNOWN -> 2
        DisplayKind.OVERLAY -> 3
        DisplayKind.VIRTUAL -> 4
    }
}
