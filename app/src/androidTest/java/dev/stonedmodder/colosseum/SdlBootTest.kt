package dev.stonedmodder.colosseum

import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Starting the activity that hands the game a surface.
 *
 * This is the first test that can fail for reasons inside the *game*: SDL loads the library, starts
 * its thread and calls `SDL_main`, which runs the port's boot sequence (MEM1, the disc, the DOL).
 * Any of that failing is information, so the test reports the lifecycle state it reached rather than
 * asserting a frame was drawn — no disc is staged here, and a boot without one is expected to say so
 * and stop.
 */
@RunWith(AndroidJUnit4::class)
class SdlBootTest {

    @Test
    fun theActivityReachesResumedWithoutTheProcessDying() {
        ActivityScenario.launch(SdlGameActivity::class.java).use { scenario ->
            Thread.sleep(3000)
            var alive = false
            var detail = ""
            scenario.onActivity { activity ->
                alive = !activity.isFinishing && !activity.isDestroyed
                detail = "finishing=${activity.isFinishing} destroyed=${activity.isDestroyed} " +
                    "hasWindowFocus=${activity.hasWindowFocus()}"
            }
            assertTrue("the activity survived starting SDL and running the port: $detail", alive)
        }
    }
}
