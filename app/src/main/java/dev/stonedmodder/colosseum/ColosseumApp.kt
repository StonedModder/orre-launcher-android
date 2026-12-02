package dev.stonedmodder.colosseum

import android.app.Application
import dev.stonedmodder.colosseum.core.data.AppContainer
import dev.stonedmodder.colosseum.display.CompanionActivity

/**
 * Creates the app container before any screen exists.
 *
 * The container is process-wide because the main window and the second-screen presentation must
 * read the same flows; creating it here is the only place that is guaranteed to run first.
 */
class ColosseumApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppContainer.init(this)
        // The fallback second-screen activity borrows the process-wide host; it must never build
        // its own repository, or the panel and the main window would drift apart.
        CompanionActivity.install { AppContainer.require() }
    }
}
