package dev.stonedmodder.colosseum.display

import android.content.Context
import android.graphics.SurfaceTexture
import android.util.Log
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import android.view.TextureView
import android.view.ViewConfiguration
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import dev.stonedmodder.colosseum.core.CompanionCommand
import dev.stonedmodder.colosseum.core.CompanionHost
import dev.stonedmodder.colosseum.core.SecondScreenMode
import dev.stonedmodder.colosseum.core.settings.SettingsChannel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlin.math.abs

/** Android owns only the window, touch delivery and app commands. All companion pixels, disc
 * decoding, game-state ingestion, layout and hit-testing live in liborre_companion.so. */
internal class NativeCompanionView(
    context: Context,
    private val host: CompanionHost,
    private val overrideMode: StateFlow<SecondScreenMode?> = MutableStateFlow(null)
) : FrameLayout(context), TextureView.SurfaceTextureListener {
    private val content = TextureView(context)
    private var session = 0L
    private var watch: Job? = null
    private var running = false
    private val settings by lazy { SettingsChannel(context.filesDir) }
    private var pointer = MotionEvent.INVALID_POINTER_ID
    private var downX = 0f
    private var downY = 0f
    private var moved = false
    private val slop = ViewConfiguration.get(context).scaledTouchSlop

    init {
        setBackgroundColor(0xff081117.toInt())
        addView(content, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        content.surfaceTextureListener = this
        content.isFocusable = false
        content.contentDescription = "Orre game companion"
        isFocusable = false
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (session != 0L) return
        session = if (NativeCompanionApi.loaded) NativeCompanionApi.create() else 0L
        if (session == 0L) {
            content.visibility = GONE
            if (childCount == 1) addView(TextView(context).apply {
                text = "The native Orre companion could not start."
                setTextColor(0xffffffff.toInt())
                gravity = android.view.Gravity.CENTER
            }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            return
        }
        content.surfaceTexture?.let { attach(it) }
        watch = CoroutineScope(Dispatchers.Main.immediate).launch {
            combine(host.repository.state, CompanionPause.paused, overrideMode) { state, menu, override ->
                Triple(state, menu, override ?: state.settings.secondScreenMode)
            }.collect { (state, menu, mode) ->
                val nativeMode = when (mode) {
                    SecondScreenMode.COMPANION -> 0
                    SecondScreenMode.STATUS -> 1
                    SecondScreenMode.SAVES -> 2
                    SecondScreenMode.OFF -> return@collect // the window owner closes it
                }
                running = state.gameRunning
                if (running) CompanionMenuInput.owner = this@NativeCompanionView
                else if (CompanionMenuInput.owner === this@NativeCompanionView) CompanionMenuInput.owner = null
                if (session != 0L) NativeCompanionApi.update(
                    session, state.staged?.path.orEmpty(), nativeMode, state.gameRunning,
                    state.readyToPlay, state.saves.size, menu
                )
            }
        }
    }

    override fun onDetachedFromWindow() {
        watch?.cancel()
        watch = null
        if (CompanionMenuInput.owner === this) {
            CompanionMenuInput.owner = null
            CompanionMenuInput.leaveGameWindow()
        }
        pointer = MotionEvent.INVALID_POINTER_ID
        val old = session
        session = 0
        if (old != 0L) NativeCompanionApi.destroy(old)
        super.onDetachedFromWindow()
    }

    private fun attach(texture: SurfaceTexture) {
        if (session == 0L) return
        val surface = Surface(texture)
        try { NativeCompanionApi.surface(session, surface) } finally { surface.release() }
    }

    override fun onSurfaceTextureAvailable(t: SurfaceTexture, width: Int, height: Int) = attach(t)
    override fun onSurfaceTextureSizeChanged(t: SurfaceTexture, width: Int, height: Int) = attach(t)
    override fun onSurfaceTextureDestroyed(t: SurfaceTexture): Boolean {
        pointer = MotionEvent.INVALID_POINTER_ID
        if (session != 0L) NativeCompanionApi.surface(session, null)
        return true
    }
    override fun onSurfaceTextureUpdated(t: SurfaceTexture) = Unit

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (session == 0L) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                pointer = event.getPointerId(0)
                downX = event.x
                downY = event.y
                moved = false
            }
            MotionEvent.ACTION_MOVE -> {
                val i = event.findPointerIndex(pointer)
                if (i >= 0 && (abs(event.getX(i) - downX) > slop || abs(event.getY(i) - downY) > slop)) {
                    moved = true
                }
            }
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL -> pointer = MotionEvent.INVALID_POINTER_ID
            MotionEvent.ACTION_UP -> {
                if (pointer == event.getPointerId(0)) {
                    val tap = !moved && abs(event.x - downX) <= slop && abs(event.y - downY) <= slop
                    val command = NativeCompanionApi.touch(session, downX, downY, event.x, event.y, width, height, tap)
                    if (tap) performClick()
                    handleCommand(command)
                }
                pointer = MotionEvent.INVALID_POINTER_ID
            }
        }
        return true
    }

    internal fun acceptsPad(): Boolean = running && session != 0L && content.isAvailable

    internal fun menuKey(key: Int) {
        if (key == 5) CompanionPause.close()
        else if (acceptsPad()) handleCommand(NativeCompanionApi.menuKey(session, key))
    }

    private fun handleCommand(command: Int) {
        when (command) {
            1 -> host.hub.send(CompanionCommand.LAUNCH)
            2 -> host.hub.send(CompanionCommand.PICK_DISC)
            3 -> host.hub.send(CompanionCommand.OPEN_SAVES)
            4 -> host.hub.send(CompanionCommand.OPEN_SETTINGS)
            5 -> host.hub.send(CompanionCommand.BACKUP_SAVES)
            6 -> CompanionPause.close()
            7 -> CompanionPause.open()
            else -> CompanionOption.fromAction(command)?.let(::applyOption)
        }
    }

    private fun applyOption(option: CompanionOption) {
        if (!running || !CompanionPause.isPaused()) return
        val old = NativeCompanionApi.option(option.wire, -1)
        if (old < 0) return
        val next = option.next(old)
        if (NativeCompanionApi.option(option.wire, next) != next) return
        if (option == CompanionOption.BOOST) return
        if (!settings.write(option.updated(settings.read(), next))) {
            NativeCompanionApi.option(option.wire, old)
            Toast.makeText(context, "Could not save this setting", Toast.LENGTH_SHORT).show()
        }
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }
}

/** Game activity keeps controller focus. Claim matched key down/up pairs only while the menu owns input. */
internal object CompanionMenuInput {
    var owner: NativeCompanionView? = null
    private val claimed = mutableSetOf<Int>()

    fun dispatch(event: KeyEvent): Boolean {
        val code = event.keyCode
        if (event.action == KeyEvent.ACTION_UP) return claimed.remove(code)
        if (event.action != KeyEvent.ACTION_DOWN) return false
        if (code in claimed) return true
        val panel = owner?.takeIf { it.acceptsPad() } ?: return false
        if (code == KeyEvent.KEYCODE_BUTTON_THUMBR || code == KeyEvent.KEYCODE_MENU) {
            claimed.add(code)
            CompanionPause.toggle()
            return true
        }
        if (!CompanionPause.isPaused()) return false
        val direction = when (code) {
            KeyEvent.KEYCODE_DPAD_UP -> 0
            KeyEvent.KEYCODE_DPAD_DOWN -> 1
            KeyEvent.KEYCODE_DPAD_LEFT -> 2
            KeyEvent.KEYCODE_DPAD_RIGHT -> 3
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> 4
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> 5
            else -> return false
        }
        claimed.add(code)
        panel.menuKey(direction)
        return true
    }

    fun leaveGameWindow() {
        CompanionPause.close()
        if (NativeCompanionApi.loaded && NativeCompanionApi.option(CompanionOption.BOOST.wire, -1) == 1) {
            NativeCompanionApi.option(CompanionOption.BOOST.wire, 0)
        }
    }
}

internal object NativeCompanionApi {
    val loaded: Boolean = try {
        System.loadLibrary("orre_companion")
        true
    } catch (failure: LinkageError) {
        Log.e("OrreCompanion", "Could not load the native panel", failure)
        false
    }
    external fun create(): Long
    external fun destroy(session: Long)
    external fun surface(session: Long, surface: Surface?)
    external fun update(session: Long, path: String, mode: Int, running: Boolean, ready: Boolean, saves: Int, menu: Boolean)
    external fun touch(session: Long, x1: Float, y1: Float, x2: Float, y2: Float, w: Int, h: Int, tap: Boolean): Int
    external fun menuKey(session: Long, key: Int): Int
    external fun option(id: Int, value: Int): Int
}