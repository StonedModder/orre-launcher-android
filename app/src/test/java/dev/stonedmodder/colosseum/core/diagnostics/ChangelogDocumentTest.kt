package dev.stonedmodder.colosseum.core.diagnostics

import dev.stonedmodder.colosseum.BuildConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** Adapting the bundled changelog's `changes` key for the shared parser. */
class ChangelogDocumentTest {

    @Test
    fun `the bundled shape is read through the existing parser`() {
        val json = """
            {"app":"colosseum-launcher-droid","releases":[
              {"version":"0.2.0","date":"2026-11-09","title":"Plays the port",
               "changes":["Play now starts the game's own native program."]}
            ]}
        """.trimIndent()

        val changelog = ChangelogDocument.parse(json)

        assertEquals(1, changelog.releases.size)
        val release = changelog.releases.single()
        assertEquals("0.2.0", release.version)
        assertEquals("Plays the port", release.title)
        assertEquals(listOf("Play now starts the game's own native program."), release.launcher)
    }

    @Test
    fun `a desktop-shaped release keeps its launcher notes untouched`() {
        val json = """{"releases":[{"version":"0.3.0","launcher":["From launcher"]}]}"""

        val release = ChangelogDocument.parse(json).releases.single()

        assertEquals(listOf("From launcher"), release.launcher)
    }

    @Test
    fun `game changes survive the adaptation`() {
        val json = """
            {"releases":[{"version":"0.3.0","changes":["Launcher note"],
              "game":{"version":"abc","changes":["Game note"]}}]}
        """.trimIndent()

        val release = ChangelogDocument.parse(json).releases.single()

        assertEquals(listOf("Launcher note"), release.launcher)
        assertEquals(listOf("Game note"), release.game)
    }

    @Test
    fun `beta notes with changes are adapted too`() {
        val json = """{"beta":{"changes":["In progress"]},"releases":[]}"""

        val changelog = ChangelogDocument.parse(json)

        assertEquals(listOf("In progress"), changelog.beta!!.launcher)
    }

    @Test
    fun `unreadable input is an empty changelog, not an exception`() {
        assertTrue(ChangelogDocument.parse("{ truncated").releases.isEmpty())
        assertTrue(ChangelogDocument.parse("[]").releases.isEmpty())
        assertTrue(ChangelogDocument.parse("").releases.isEmpty())
    }

    @Test
    fun `normalize leaves an unreadable string exactly as it was`() {
        val broken = "{ truncated"
        assertEquals(broken, ChangelogDocument.normalize(broken))
    }

    @Test
    fun `the changelog shipped in the APK is newest first and lists this release`() {
        val asset = listOf(
            File("src/main/assets/changelog.json"),
            File("app/src/main/assets/changelog.json")
        ).firstOrNull { it.isFile }
        assumeTrue("changelog asset not found from the test working directory", asset != null)

        val changelog = ChangelogDocument.parse(asset!!.readText())
        val versions = changelog.releases.map { it.version }

        // The shipped file must carry the version this build reports, or "What's new" opens on an
        // older release and the player is told about work that shipped two versions ago. Debug
        // builds carry a "-debug" suffix that the changelog never uses, so it is stripped first.
        val buildVersion = BuildConfig.VERSION_NAME.substringBefore('-')
        assertTrue(
            "bundled changelog has no entry for $buildVersion (has $versions)",
            versions.contains(buildVersion)
        )
        // Newest first: the screen shows the head of this list.
        assertEquals(buildVersion, versions.first())
        // Every entry renders something; an empty notes list is a blank card.
        changelog.releases.forEach { release ->
            assertTrue("release ${release.version} has no notes", release.launcher.isNotEmpty())
        }
    }
}
