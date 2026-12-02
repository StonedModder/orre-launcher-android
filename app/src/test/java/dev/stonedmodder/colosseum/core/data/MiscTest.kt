package dev.stonedmodder.colosseum.core.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Sizes, dates, storage accounting and the changelog parser. */
class MiscTest {

    @get:Rule
    val temporary = TemporaryFolder()

    // Sizes ------------------------------------------------------------------

    @Test
    fun `byte counts read like English`() {
        assertEquals("1 byte", Format.bytes(1))
        assertEquals("512 bytes", Format.bytes(512))
        assertEquals("1.0 KB", Format.bytes(1024))
        assertEquals("1.5 KB", Format.bytes(1536))
        assertEquals("96.0 KB", Format.bytes(98_304))
        assertEquals("1.9 GB", Format.bytes(2_000_000_000))
    }

    @Test
    fun `megabytes group thousands`() {
        assertEquals("1,350 MB", Format.megabytes(1_415_577_600))
        assertEquals("1 MB", Format.megabytes(1_048_576))
        assertEquals("0 MB", Format.megabytes(0))
    }

    @Test
    fun `elapsed time reads in the unit that fits`() {
        val now = 1_700_000_000_000
        assertEquals("just now", Format.since(now - 5_000, now))
        assertEquals("a minute ago", Format.since(now - 70_000, now))
        assertEquals("5 minutes ago", Format.since(now - 5 * 60_000, now))
        assertEquals("an hour ago", Format.since(now - 60 * 60_000, now))
        assertEquals("3 hours ago", Format.since(now - 3 * 3_600_000, now))
        assertEquals("yesterday", Format.since(now - 30 * 3_600_000, now))
        assertEquals("3 days ago", Format.since(now - 3 * 86_400_000, now))
    }

    @Test
    fun `a date is formatted as a person would say it`() {
        // 2026-11-08T12:00:00Z
        val millis = 1_794_139_200_000
        val text = Format.dateTime(millis, java.time.ZoneOffset.UTC)
        assertTrue(text, text.startsWith("8 Nov 2026"))
        assertEquals("8 Nov 2026", Format.date(millis, java.time.ZoneOffset.UTC))
    }

    // Storage ----------------------------------------------------------------

    @Test
    fun `storage splits the folders that dominate it out of the app total`() {
        val root = temporary.root
        val textures = File(root, "textures").also { it.mkdirs() }
        val saves = File(root, "saves").also { it.mkdirs() }
        val backups = File(root, "backups").also { it.mkdirs() }
        File(textures, "a.bin").writeBytes(ByteArray(5000))
        File(textures, "pack/b.bin").apply { parentFile!!.mkdirs() }.writeBytes(ByteArray(1000))
        File(saves, "s.gci").writeBytes(ByteArray(300))
        File(backups, "b.zip").writeBytes(ByteArray(200))
        File(root, "settings.json").writeBytes(ByteArray(50))

        val info = StorageUsage.compute(root, textures, saves, backups, freeBytes = 1234)
        assertEquals(6000L, info.texturesBytes)
        assertEquals(300L, info.savesBytes)
        assertEquals(200L, info.backupsBytes)
        assertEquals(50L, info.appBytes)
        assertEquals(1234L, info.freeBytes)
    }

    @Test
    fun `a missing folder has no size`() {
        assertEquals(0L, StorageUsage.directoryBytes(File(temporary.root, "nothing")))
    }

    // Changelog --------------------------------------------------------------

    private val json = """
        {
          "beta": { "launcher": ["Beta note"], "game": ["Beta game note"] },
          "releases": [
            {
              "version": "0.2.0",
              "date": "2026-05-01",
              "title": "  Second  ",
              "launcher": ["  Added saves  ", "", 42, "Fixed ${"x".repeat(500)}"],
              "game": { "version": "abc", "commit": "${"a".repeat(40)}", "changes": ["Game note"] }
            },
            { "version": "0.3.0", "date": "2026-06-01", "title": "Third", "launcher": ["Newest note"] },
            { "version": "0.3.0", "date": "2026-06-02", "title": "Duplicate", "launcher": ["Ignored"] },
            { "version": "not-a-version", "launcher": ["Ignored"] },
            { "version": "0.1.0", "launcher": ["", "   "] },
            { "version": "0.1.1", "hotfixFor": "0.1.0", "launcher": ["Hotfix note"] }
          ]
        }
    """.trimIndent()

    @Test
    fun `releases are normalised, deduplicated and sorted newest first`() {
        val changelog = ChangelogParser.parse(json)
        assertEquals(listOf("0.3.0", "0.2.0", "0.1.1"), changelog.releases.map { it.version })
        val second = changelog.releases.first { it.version == "0.2.0" }
        assertEquals("Second", second.title)
        assertEquals("2026-05-01", second.date)
        assertEquals("Added saves", second.launcher.first())
        assertEquals(400, second.launcher.last().length) // long notes are cut, not rejected
        assertEquals(listOf("Game note"), second.game)
        assertEquals("0.1.0", changelog.releases.first { it.version == "0.1.1" }.hotfixFor)
        assertNotNull(changelog.beta)
        assertEquals(listOf("Beta note"), changelog.beta!!.launcher)
    }

    @Test
    fun `unreadable changelog JSON is empty, not an exception`() {
        assertTrue(ChangelogParser.parse("{ truncated").releases.isEmpty())
        assertTrue(ChangelogParser.parse("[]").releases.isEmpty())
        assertTrue(ChangelogParser.parse("{}").releases.isEmpty())
    }

    @Test
    fun `published notes win and bundled-only versions stay`() {
        val published = ChangelogParser.parse("""{"releases":[{"version":"0.3.0","launcher":["Published"]}]}""")
        val bundled = ChangelogParser.parse(
            """{"releases":[{"version":"0.3.0","launcher":["Bundled"]},{"version":"0.4.0","launcher":["Preview"]}]}"""
        )
        val merged = ChangelogParser.merge(published, bundled)
        assertEquals(listOf("0.4.0", "0.3.0"), merged.releases.map { it.version })
        assertEquals(listOf("Published"), merged.releases.first { it.version == "0.3.0" }.launcher)
        assertEquals(listOf("Preview"), merged.releases.first { it.version == "0.4.0" }.launcher)
    }

    @Test
    fun `unseen releases are only the ones between what was seen and what runs`() {
        val changelog = ChangelogParser.parse(json)
        assertEquals(
            listOf("0.3.0", "0.2.0"),
            ChangelogParser.unseen(changelog, seen = "0.1.1", current = "0.3.0", returning = true)
                .map { it.version }
        )
        // A brand-new install has nothing to catch up on.
        assertTrue(ChangelogParser.unseen(changelog, seen = null, current = "0.3.0", returning = false).isEmpty())
        // A player from before the changelog existed sees this release's notes.
        assertEquals(
            listOf("0.3.0"),
            ChangelogParser.unseen(changelog, seen = null, current = "0.3.0", returning = true)
                .map { it.version }
        )
    }

    @Test
    fun `a beta build shares the notes of the version it builds on`() {
        assertEquals("0.1.55", ChangelogParser.baseVersion("0.1.55-beta.25"))
        assertEquals("0.1.55", ChangelogParser.baseVersion("0.1.55+build7"))
        assertNull(ChangelogParser.baseVersion("nightly"))
        assertTrue(ChangelogParser.isBeta("0.1.55-beta.25"))
        assertFalse(ChangelogParser.isBeta("0.1.55"))
    }

    @Test
    fun `versions compare numerically, not as text`() {
        assertTrue(ChangelogParser.compareVersions("0.10.0", "0.9.0") > 0)
        assertEquals(0, ChangelogParser.compareVersions("1.2.3", "1.2.3"))
        assertTrue(ChangelogParser.compareVersions("1.2.3", "1.3.0") < 0)
    }

    @Test
    fun `a release can be found for the running version`() {
        val changelog = ChangelogParser.parse(json)
        assertEquals("Third", changelog.release("0.3.0-beta.4")!!.title)
        assertNull(changelog.release("9.9.9"))
    }
}
