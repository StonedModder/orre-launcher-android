/*
 * The activity that lets the game draw.
 *
 * SDL's Android backend is not a library you call: it is a contract. SDLActivity owns the thread,
 * loads the libraries, and calls the app's `SDL_main` on it — which is why the port links SDL2
 * statically into `libsms_port.so` and why that object exports `SDL_main` (host/android_main.c).
 *
 * There is exactly one thing to decide here, so this class does nothing else: which libraries to
 * load and which function to call. Everything about the launcher — picking a disc, staging it,
 * checking it — happened before we got here.
 */
package dev.stonedmodder.colosseum

import android.os.Bundle
import android.view.KeyEvent
import dev.stonedmodder.colosseum.display.CompanionMenuInput
import org.libsdl.app.SDLActivity

open class SdlGameActivity : SDLActivity() {

    /** SDL is inside our object, so there is one library and not SDL's usual pair. */
    override fun getLibraries(): Array<String> = arrayOf("sms_port")

    override fun getMainSharedObject(): String = "libsms_port.so"

    override fun getMainFunction(): String = "SDL_main"

    /**
     * The port's main() takes no arguments: it finds the disc through `COLO_DISC` or the app's
     * internal storage (host/android_main.c). Passing paths here would be a second, weaker way to
     * say the same thing.
     */
    override fun getArguments(): Array<String> = emptyArray()

    /*
     * Lifecycle tracing. Plugging in a cable is reported to restart the game, and none of the
     * obvious causes fit: the activity already declares the usual configChanges, and backgrounding
     * it by hand (HOME, then back) keeps the same process and the frame counter climbing. So the
     * next time it happens the log will say which of onCreate / onDestroy / config-change actually
     * ran, instead of us guessing at it.
     */
    private fun note(what: String) = android.util.Log.i("colo", "SdlGame lifecycle: $what")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        note("onCreate task=$taskId pid=${android.os.Process.myPid()} restored=${savedInstanceState != null}")
        registerReceiver(object : android.content.BroadcastReceiver() {
            override fun onReceive(context: android.content.Context?, intent: android.content.Intent?) {
                note("USB event: ${intent?.action}")
            }
        }, android.content.IntentFilter().apply {
            addAction(android.hardware.usb.UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(android.hardware.usb.UsbManager.ACTION_USB_DEVICE_DETACHED)
            addAction(android.content.Intent.ACTION_POWER_CONNECTED)
            addAction(android.content.Intent.ACTION_POWER_DISCONNECTED)
        }, android.content.Context.RECEIVER_EXPORTED)
    }

    override fun onResume() { super.onResume(); note("onResume") }
    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        CompanionMenuInput.dispatch(event) || super.dispatchKeyEvent(event)

    override fun onPause() {
        note("onPause")
        CompanionMenuInput.leaveGameWindow()
        super.onPause()
    }
    override fun onStop() { note("onStop"); super.onStop() }
    override fun onDestroy() { note("onDestroy finishing=$isFinishing"); super.onDestroy() }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        note("configChanged ${newConfig}")
        super.onConfigurationChanged(newConfig)
    }
}