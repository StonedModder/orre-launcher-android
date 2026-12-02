package dev.stonedmodder.colosseum.ui.manage

import dev.stonedmodder.colosseum.core.StorageInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The storage breakdown's arithmetic.
 *
 * The contract these tests hold to:
 *
 *  - `appBytes` already excludes textures, saves and backups, and the disc copy is inside it, so
 *    `disc + other == appBytes` and nothing is counted twice;
 *  - the five buckets always add up to `usedBytes`, and `usedBytes + freeBytes` is the bar's total;
 *  - every input is clamped, so a mid-copy measurement cannot draw a negative segment.
 */
class ManageStorageBreakdownTest {

    @Test
    fun `disc is taken out of app bytes instead of being added twice`() {
        val breakdown = StorageBreakdown.of(ManageFixtures.storage(), ManageFixtures.DISC_BYTES)

        assertEquals(ManageFixtures.DISC_BYTES, breakdown.bytes(StorageCategory.DISC))
        // appBytes = disc + 3 MB of settings/art, so "other" is exactly that remainder.
        assertEquals(3_000_000L, breakdown.bytes(StorageCategory.OTHER))
        assertEquals(
            ManageFixtures.APP_BYTES,
            breakdown.bytes(StorageCategory.DISC) + breakdown.bytes(StorageCategory.OTHER)
        )
    }

    @Test
    fun `used total is the five buckets and nothing else`() {
        val breakdown = StorageBreakdown.of(ManageFixtures.storage(), ManageFixtures.DISC_BYTES)

        assertEquals(
            ManageFixtures.APP_BYTES + ManageFixtures.TEXTURE_BYTES +
                ManageFixtures.SAVE_BYTES + ManageFixtures.BACKUP_BYTES,
            breakdown.usedBytes
        )
        assertEquals(breakdown.lines.sumOf { it.bytes }, breakdown.usedBytes)
        assertEquals(breakdown.usedBytes + 42_000_000_000L, breakdown.totalBytes)
    }

    @Test
    fun `a disc bigger than app bytes clamps other at zero rather than going negative`() {
        // What a measurement taken while the copy was being written can look like.
        val breakdown = StorageBreakdown.of(
            ManageFixtures.storage(app = 100_000_000L),
            stagedDiscBytes = 1_459_978_240L
        )

        assertEquals(1_459_978_240L, breakdown.bytes(StorageCategory.DISC))
        assertEquals(0L, breakdown.bytes(StorageCategory.OTHER))
        assertTrue(breakdown.lines.none { it.bytes < 0 })
    }

    @Test
    fun `negative and missing inputs are clamped`() {
        val breakdown = StorageBreakdown.of(
            StorageInfo(appBytes = -5, texturesBytes = -1, savesBytes = 0, backupsBytes = -9, freeBytes = -100),
            stagedDiscBytes = -42
        )

        assertEquals(0L, breakdown.usedBytes)
        assertEquals(0L, breakdown.freeBytes)
        assertEquals(0L, breakdown.totalBytes)
    }

    @Test
    fun `per category shares of the app add up to one`() {
        val breakdown = StorageBreakdown.of(ManageFixtures.storage(), ManageFixtures.DISC_BYTES)
        val sum = StorageCategory.entries.sumOf { breakdown.shareOfUsed(it).toDouble() }

        assertEquals(1.0, sum, 1e-6)
        assertEquals(
            ManageFixtures.TEXTURE_BYTES.toFloat() / breakdown.usedBytes.toFloat(),
            breakdown.shareOfUsed(StorageCategory.TEXTURES),
            1e-6f
        )
    }

    @Test
    fun `shares of the drawn bar include free space`() {
        val breakdown = StorageBreakdown.of(ManageFixtures.storage(), ManageFixtures.DISC_BYTES)
        val sum = StorageCategory.entries.sumOf { breakdown.shareOfTotal(it).toDouble() } +
            (breakdown.freeBytes.toDouble() / breakdown.totalBytes)

        assertEquals(1.0, sum, 1e-6)
        assertTrue(breakdown.shareOfTotal(StorageCategory.TEXTURES) < breakdown.shareOfUsed(StorageCategory.TEXTURES))
    }

    @Test
    fun `an empty snapshot has no shares and does not divide by zero`() {
        val breakdown = StorageBreakdown.EMPTY

        assertEquals(0L, breakdown.usedBytes)
        assertEquals(0L, breakdown.totalBytes)
        assertEquals(0f, breakdown.shareOfTotal(StorageCategory.DISC), 0f)
        assertEquals(0f, breakdown.shareOfUsed(StorageCategory.TEXTURES), 0f)
    }

    @Test
    fun `the state factory reads the staged copy's size, not the chosen image's`() {
        val state = ManageFixtures.ready(
            staged = ManageFixtures.staged(bytes = 1_200_000_000L)
        )
        val breakdown = StorageBreakdown.of(state)

        assertEquals(1_200_000_000L, breakdown.bytes(StorageCategory.DISC))
        assertEquals(1_200_000_000L, breakdown.discFreeableBytes)
        assertEquals(ManageFixtures.TEXTURE_BYTES, breakdown.texturesFreeableBytes)
    }

    @Test
    fun `no staged copy means no disc bytes and nothing to free there`() {
        val state = ManageFixtures.ready(staged = null)
        val breakdown = StorageBreakdown.of(state)

        assertEquals(0L, breakdown.bytes(StorageCategory.DISC))
        assertEquals(0L, breakdown.discFreeableBytes)
        // The whole app folder is "other" when there is no disc copy in it.
        assertEquals(ManageFixtures.APP_BYTES, breakdown.bytes(StorageCategory.OTHER))
    }

    @Test
    fun `every category appears exactly once`() {
        val breakdown = StorageBreakdown.of(ManageFixtures.storage(), ManageFixtures.DISC_BYTES)

        assertEquals(StorageCategory.entries.size, breakdown.lines.size)
        assertEquals(StorageCategory.entries.toSet(), breakdown.lines.map { it.category }.toSet())
    }

    @Test
    fun `exact bytes are grouped the way a device's storage screen writes them`() {
        assertEquals("2,000,000,000", exactBytes(2_000_000_000L))
        assertEquals("0", exactBytes(-1))
        assertTrue(sizePhrase(2_000_000_000L).contains("(2,000,000,000 bytes)"))
    }
}
