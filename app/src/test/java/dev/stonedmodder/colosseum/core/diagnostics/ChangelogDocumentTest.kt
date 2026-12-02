package dev.stonedmodder.colosseum.core.diagnostics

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
    fun `the changelog shipped in the APK parses to its two releases`() {
        val asset = listOf(
            File("src/main/assets/changelog.json"),
            File("app/src/main/assets/changelog.json")
        ).firstOrNull { it.isFile }
        assumeTrue("changelog asset not found from the test working directory", asset != null)

        val changelog = ChangelogDocument.parse(asset!!.readText())

        assertEquals(listOf("0.2.0", "0.1.0"), changelog.releases.map { it.version })
        assertTrue(changelog.releases.first().launcher.isNotEmpty())
    }
}
