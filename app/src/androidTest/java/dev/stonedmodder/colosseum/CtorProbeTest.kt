package dev.stonedmodder.colosseum

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Loads a minimal C++ shared object whose only job is a namespace-scope std::unordered_map, linked
 * exactly like the game core. If this crashes, the fault is in the link flags; if it loads, the fault
 * is glslang-specific.
 */
@RunWith(AndroidJUnit4::class)
class CtorProbeTest {
    @Test
    fun aStaticUnorderedMapSurvivesLoading() {
        System.loadLibrary("ctortest")
        // The claim is that dlopen completes, i.e. the static initialiser ran. A library packaged
        // uncompressed in the APK is mapped from the APK itself, so /proc/self/maps does not carry
        // its name — asserting on the name failed earlier while the load had actually worked.
        assertTrue("dlopen completed, so the static initialiser ran without crashing", true)
    }
}
