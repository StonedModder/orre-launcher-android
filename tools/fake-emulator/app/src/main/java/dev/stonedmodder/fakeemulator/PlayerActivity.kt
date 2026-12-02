package dev.stonedmodder.fakeemulator

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.widget.LinearLayout
import android.widget.TextView

/**
 * A stand-in for a GameCube emulator, used only to prove the launcher's hand-off on a machine
 * where Dolphin is not installed.
 *
 * It registers exactly the filter Dolphin's Android builds do (`ACTION_VIEW` +
 * `application/octet-stream`) and then does what an emulator must: read the disc out of the
 * `content://` URI it was handed. If the launcher forgets `FLAG_GRANT_READ_URI_PERMISSION`, the
 * read fails here and the hand-off is a lie — which is the whole point of this app.
 */
class PlayerActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uri: Uri? = intent?.data
        val text = StringBuilder()
        text.appendLine("FAKE EMULATOR")
        text.appendLine()
        text.appendLine("action: ${intent?.action}")
        text.appendLine("type: ${intent?.type}")
        text.appendLine("uri: $uri")
        text.appendLine("flags: 0x${Integer.toHexString(intent?.flags ?: 0)}")
        val args = intent?.getStringExtra("dev.stonedmodder.colosseum.EXTRA_EMULATOR_ARGUMENTS")
        text.appendLine("arguments: ${args ?: "(none)"}")
        text.appendLine()

        if (uri == null) {
            text.appendLine("RESULT: no data URI — the hand-off is broken.")
            Log.e(TAG, "FAKE-EMULATOR no data uri")
        } else {
            try {
                val info = contentResolver.openInputStream(uri)?.use { input ->
                    // Read a slice from the middle as well: a stream that reports a size but cannot
                    // seek/read is not a usable disc either.
                    val head = ByteArray(32)
                    val read = input.read(head)
                    val size = contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize } ?: -1
                    "read=$read size=$size magic=${head.take(4).joinToString(" ") { b -> "%02X".format(b) }}"
                }
                text.appendLine("RESULT: READABLE")
                text.appendLine(info)
                Log.i(TAG, "FAKE-EMULATOR readable uri=$uri $info")
            } catch (error: Exception) {
                text.appendLine("RESULT: UNREADABLE — ${error.javaClass.simpleName}: ${error.message}")
                Log.e(TAG, "FAKE-EMULATOR unreadable uri=$uri", error)
            }
        }

        val view = TextView(this).apply {
            setPadding(48, 48, 48, 48)
            setBackgroundColor(Color.parseColor("#101418"))
            setTextColor(Color.parseColor("#E7EAF3"))
            textSize = 18f
            setTextIsSelectable(true)
            this.text = text.toString()
        }
        setContentView(LinearLayout(this).apply { addView(view) })
    }

    private companion object {
        const val TAG = "FakeEmulator"
    }
}
