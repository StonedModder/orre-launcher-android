package dev.stonedmodder.colosseum

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Whether the game's shared object actually loads on the device.
 *
 * Everything before this was build-time evidence: 1,632 units compiled for armeabi-v7a and linked as
 * ELF32 DYN with no text relocations. Loading is the first thing the platform can refuse for reasons
 * of its own (ABI, page alignment, relocations, SELinux), so it gets its own test rather than being
 * assumed from a green link.
 *
 * The proof is the process's own memory map rather than a JNI call: `System.loadLibrary` succeeding
 * and the mapping being present is exactly the claim, and it cannot pass by accident.
 */
@RunWith(AndroidJUnit4::class)
class NativeCoreLoadTest {

    @Test
    fun theGameSharedObjectLoadsOnThisDevice() {
        val abi = android.os.Build.SUPPORTED_ABIS.joinToString(",")
        assertTrue("this device lists a 32-bit ARM ABI: $abi", abi.contains("armeabi-v7a"))

        System.loadLibrary("sms_port")

        val all = File("/proc/self/maps").readLines()
        val maps = all.filter { it.contains("sms_port") }
        val apkLines = all.filter { it.contains(".apk") }.take(3)
        assertTrue(
            "libsms_port.so is mapped into this process; ${all.size} map lines, apk lines: " +
                apkLines.joinToString(" | "), maps.isNotEmpty())

        // r-xp means its code was mapped executable by the linker — the thing an app cannot do for
        // itself (see tools/android-exec-probe), and the reason the game ships as a library.
        assertTrue("its code is mapped executable: ${maps.joinToString(" | ")}",
            maps.any { it.contains("r-xp") })
    }
}
