package dev.stonedmodder.colosseum

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * The decisive question for the port's architecture: may an **app** execute a binary it owns?
 *
 * The launcher's exec probe (`tools/android-exec-probe`) already showed that an app cannot make
 * memory executable with `mprotect`. This asks the other half: whether the *kernel's* exec path is
 * open to a file in the app's own data directory. If it is, the game could ship as a normal
 * executable and be started as a child process; if it is not, the game has to live inside a shared
 * object that linker64 loads.
 *
 * Instrumentation runs inside the app's own process, so the SELinux domain here is the real
 * `untrusted_app` one — not the more permissive `runas_app` that `adb shell run-as` gives, which is
 * why this test exists instead of trusting the adb experiment.
 */
@RunWith(AndroidJUnit4::class)
class ExecProbeTest {

    @Test
    fun anAppMayExecuteABinaryInItsOwnDataDirectory() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        // The probe binary lives in the *test* APK's assets, while the file has to be written into
        // the app's own data directory — that combination is the thing being measured.
        val binary = File(context.filesDir, "colo-exec-probe")

        instrumentation.context.assets.open("colo-exec-probe").use { input ->
            binary.outputStream().use { output -> input.copyTo(output) }
        }
        assertTrue("the probe binary was written", binary.length() > 0)
        assertTrue("chmod +x", binary.setExecutable(true))

        val process = ProcessBuilder(binary.absolutePath).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().readText().trim()
        val exit = process.waitFor()

        assertEquals("the binary ran and printed its line", 0, exit)
        assertEquals("colo-exec-ok", output)
    }
}
