package dev.stonedmodder.colosseum.ui.nav

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.snapshots.SnapshotStateList

/**
 * The shell's back stack.
 *
 * Owned by [dev.stonedmodder.colosseum.MainActivity], not by the composition: the second screen's
 * remote control, the launch intent and the hardware back key all have to move the same stack, and
 * a navigator created inside `setContent` would only be reachable from inside it. It is Compose
 * snapshot state, so the shell still recomposes when it changes.
 *
 * [onRouteChanged] fires after every move (tab, push, pop) and is how the activity persists
 * `Settings.lastPage` — the same write the old `onPageChange` callback performed.
 */
class ShellNavigator(start: ShellRoute = ShellRoute.Play) {

    private val stack: SnapshotStateList<ShellRoute> = mutableStateListOf()

    /** Called after the visible route changes; set once by the activity. */
    var onRouteChanged: ((ShellRoute) -> Unit)? = null

    init {
        // A settings sub-page is never a root: restoring straight into Gameplay must still leave
        // Settings underneath it, or B would fall out of the app instead of going back one page.
        if (start.settingsPage != null) {
            stack.add(ShellRoute.Settings)
            stack.add(start)
        } else {
            stack.add(start)
        }
    }

    /** The route on screen. */
    val current: ShellRoute get() = stack.last()

    /** The whole stack, bottom first — for the saved instance state and for tests. */
    val entries: List<ShellRoute> get() = stack.toList()

    val canGoBack: Boolean get() = stack.size > 1

    /** The tab the frame should highlight while a sub-page is open. */
    val activeTab: ShellTab? get() = ShellTab.of(current)

    /**
     * A tab tap. Replaces the stack rather than growing it: the bar is a root selector, and a
     * player who taps Play twice should not have to press B twice to get out.
     */
    fun selectTab(route: ShellRoute) {
        if (stack.size == 1 && stack.first() == route) return
        stack.clear()
        stack.add(route)
        notifyChanged()
    }

    /**
     * Swap the visible route for [route] without growing the stack.
     *
     * This is the settings pages' LB/RB switch: the five pages are five routes, and stepping between
     * them must not pile five entries on the stack — B from any of them goes back to the hub.
     */
    fun replaceTop(route: ShellRoute) {
        if (current == route) return
        stack[stack.lastIndex] = route
        notifyChanged()
    }

    /** Open a sub-page on top of whatever is showing. */
    fun push(route: ShellRoute) {
        if (current == route) return
        stack.add(route)
        notifyChanged()
    }

    /**
     * B / Back. Returns false when there is nothing to go back to, so the caller can let the
     * platform close the app instead of swallowing the press.
     */
    fun back(): Boolean {
        if (!canGoBack) return false
        stack.removeAt(stack.lastIndex)
        notifyChanged()
        return true
    }

    /** Pop back to [route] if it is already underneath; otherwise select it as a root. */
    fun popTo(route: ShellRoute) {
        val index = stack.indexOfLast { it == route }
        if (index < 0) {
            selectTab(route)
            return
        }
        while (stack.size > index + 1) stack.removeAt(stack.lastIndex)
        notifyChanged()
    }

    /**
     * The Start button, and the companion panel's own Settings command.
     *
     * From a settings sub-page this pops to the hub instead of re-selecting it, so Start behaves
     * like "go up one level" where the player already is — which is what the button means on a pad.
     */
    fun openSettings(): Boolean {
        if (current.settingsPage != null) {
            popTo(ShellRoute.Settings)
        } else if (current != ShellRoute.Settings) {
            selectTab(ShellRoute.Settings)
        }
        return true
    }

    /** Save form: the keys, bottom first. */
    fun savedKeys(): ArrayList<String> = ArrayList(entries.map { it.key })

    /** Restore from [savedKeys]; unknown keys (an older build) are dropped rather than crashing. */
    fun restore(keys: List<String>) {
        val restored = keys.mapNotNull { ShellRoute.of(it) }
        if (restored.isEmpty()) return
        stack.clear()
        stack.addAll(restored)
        notifyChanged()
    }

    private fun notifyChanged() {
        onRouteChanged?.invoke(current)
    }
}
