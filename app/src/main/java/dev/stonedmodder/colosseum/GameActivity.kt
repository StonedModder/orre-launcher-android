package dev.stonedmodder.colosseum

import android.os.Build
import android.os.Bundle
import android.view.SurfaceView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import dev.stonedmodder.colosseum.core.launch.FileSystemNativeCore
import dev.stonedmodder.colosseum.core.launch.NativePortLoader
import dev.stonedmodder.colosseum.core.launch.PortBoot
import dev.stonedmodder.colosseum.input.JsonLineTouchPadBridge
import dev.stonedmodder.colosseum.input.PadState
import dev.stonedmodder.colosseum.input.TouchPadBridge
import dev.stonedmodder.colosseum.ui.input.TouchPadOverlay
import dev.stonedmodder.colosseum.ui.theme.ColosseumTheme
import java.io.File

/**
 * The surface the native port draws into, and the host for the on-screen pad.
 *
 * This activity has no emulator in the loop. It looks for the port inside this build
 * (`libsms_port.so` plus `files/native-core/port.json`) and, when the core is there, asks Android
 * to load it. When it is not, it draws the exact reason, the device ABI and the path the launcher
 * expected, so a sideloaded build that is missing the port fails in a readable way instead of a
 * crash dialog.
 *
 * The touch pad is drawn only while the port is actually running, over the surface, and every
 * change is written to `files/touchpad/pad.jsonl` for the native side to read (docs/TOUCH-PAD.md).
 */
class GameActivity : ComponentActivity() {

    private lateinit var padFile: File

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val abi = Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown"
        val nativeLibraryDir = applicationInfo.nativeLibraryDir?.let { File(it) }
        val locator = FileSystemNativeCore(
            coreDir = File(filesDir, "native-core"),
            nativeLibraryDir = nativeLibraryDir,
            abi = abi
        )
        val core = locator.discover()
        val boot = NativePortLoader.load(
            core = core,
            deviceAbi = Build.SUPPORTED_ABIS.joinToString(", ").ifBlank { "unknown" },
            expectedLibraryPath = locator.expectedLibraryPath()
        )

        // Debug preview: same overlay, same file, on an empty surface instead of native frames.
        // Reached only from the debug-only Settings row (or `--ez preview-touch-pad true`), never
        // from a release build.
        val preview = intent.getBooleanExtra(EXTRA_PREVIEW_TOUCH_PAD, false)
        padFile = File(filesDir, TOUCH_PAD_FILE)
        val bridge: TouchPadBridge = JsonLineTouchPadBridge(padFile)

        setContent {
            ColosseumTheme(mode = dev.stonedmodder.colosseum.core.ThemeMode.DARK) {
                GameScreen(
                    boot = boot,
                    preview = preview,
                    bridge = bridge,
                    padFile = padFile,
                    onClose = { finish() }
                )
            }
        }
    }

    companion object {
        const val EXTRA_CORE_PATH = "native-core-path"
        const val EXTRA_BUILD_ID = "native-core-build-id"

        /**
         * Absolute path of the verified staged copy. A content URI would be useless here: the port
         * reads the disc with fopen().
         */
        const val EXTRA_DISC_PATH = "disc-path"

        /** Debug only: draw the pad over an empty surface even when no core started. */
        const val EXTRA_PREVIEW_TOUCH_PAD = "preview-touch-pad"

        /** Where the pad state goes, relative to the app's files dir. Documented in docs/TOUCH-PAD.md. */
        const val TOUCH_PAD_FILE = "touchpad/pad.jsonl"
    }
}

@Composable
private fun GameScreen(
    boot: PortBoot,
    preview: Boolean,
    bridge: TouchPadBridge,
    padFile: File,
    onClose: () -> Unit
) {
    when {
        // The real thing: native frames underneath, pad on top.
        boot is PortBoot.Running -> Box(Modifier.fillMaxSize()) {
            PortSurface()
            TouchPadOverlay(bridge = bridge)
        }
        preview -> TouchPadPreview(bridge = bridge, padFile = padFile)
        boot is PortBoot.Failed -> PortDiagnostic(title = boot.title, detail = boot.detail, onClose = onClose)
    }
}

/** The port's output. Black until the native side draws, which is the honest empty state. */
@Composable
private fun PortSurface() {
    AndroidView(
        modifier = Modifier.fillMaxSize().background(Color.Black),
        factory = { context ->
            SurfaceView(context).also { view ->
                view.setZOrderOnTop(false)
            }
        }
    )
}

/**
 * The debug preview: the same overlay on an empty black surface, with a one-line strip along the
 * bottom edge that says no game is running and shows the live state being written to the bridge.
 *
 * The strip is deliberately at the edge, outside the pad's hit areas: the screenshot exists to show
 * the control layout, so the diagnostics must not sit on top of it. The readout is fed by the same
 * [PadState] the bridge receives, so a captured frame shows real values rather than a mock-up.
 */
@Composable
private fun TouchPadPreview(bridge: TouchPadBridge, padFile: File) {
    var pad by remember { mutableStateOf(PadState.Empty) }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        TouchPadOverlay(bridge = bridge, onState = { pad = it })
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = Color(0xFF141824).copy(alpha = 0.92f),
            contentColor = Color(0xFFE7EAF3),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 14.dp)
        ) {
            Row(
                Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    "TOUCH PAD PREVIEW — NO GAME RUNNING",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace
                )
                Text(
                    String.format(
                        java.util.Locale.ROOT,
                        "x=%+.3f  y=%+.3f  btn=0x%03X",
                        pad.stickX,
                        pad.stickY,
                        pad.buttons
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = Color(0xFF9BE7C4)
                )
                Text(
                    padFile.parentFile?.name?.let { "files/$it/${padFile.name}" } ?: padFile.name,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = Color(0xFFC3CADD)
                )
            }
        }
    }
}

/** The failure screen: what is missing, which ABI, which path, what to install. */
@Composable
private fun PortDiagnostic(title: String, detail: String, onClose: () -> Unit) {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(28.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    Icons.Filled.Warning,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
            Text(
                text = detail,
                style = MaterialTheme.typography.bodyLarge,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Box(Modifier.fillMaxWidth()) {
                Button(onClick = onClose, modifier = Modifier.align(Alignment.CenterStart)) {
                    Text("Back to the launcher")
                }
            }
        }
    }
}
