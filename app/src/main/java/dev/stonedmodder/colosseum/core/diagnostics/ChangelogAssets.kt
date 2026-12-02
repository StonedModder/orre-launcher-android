/*
 * Loading the changelog asset.
 *
 * The read itself is trivial; what matters is that a missing or unreadable asset yields an empty
 * changelog rather than an exception on the What's new screen, and that the file is handed to
 * [ChangelogDocument] so its `changes` key is adapted for the shared parser.
 */

package dev.stonedmodder.colosseum.core.diagnostics

import android.content.res.AssetManager
import dev.stonedmodder.colosseum.core.data.Changelog

class AssetChangelog(
    private val assets: AssetManager,
    private val assetName: String = DEFAULT_ASSET
) {

    /** The parsed bundled changelog; empty when the asset is absent or unreadable. */
    fun load(): Changelog = try {
        assets.open(assetName).bufferedReader(Charsets.UTF_8).use { reader ->
            ChangelogDocument.parse(reader.readText())
        }
    } catch (_: Exception) {
        Changelog()
    }

    companion object {
        const val DEFAULT_ASSET = "changelog.json"
    }
}
