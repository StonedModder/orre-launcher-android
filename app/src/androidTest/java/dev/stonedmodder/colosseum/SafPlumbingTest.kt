package dev.stonedmodder.colosseum

import android.content.Intent
import android.provider.DocumentsContract
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * The Android file-picker plumbing, exercised against a real `DocumentsProvider` instead of a mock:
 * a `content://` document URI is resolved, read through a file descriptor, and checked for the
 * persistable grant the app relies on to keep the disc across reboots.
 *
 * These are facts about Android's SAF behaviour on the target API level, which is why they run on a
 * device rather than as JVM tests.
 */
@RunWith(AndroidJUnit4::class)
class SafPlumbingTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val authority = "${context.packageName}.fixtures"

    @Test
    fun documentUriReadsThroughFileDescriptor() {
        val payload = ByteArray(256 * 1024) { (it % 251).toByte() }
        val file = fixtureFile("pattern.bin", payload)

        val uri = DocumentsContract.buildDocumentUri(authority, file.name)
        val resolver = context.contentResolver

        resolver.openFileDescriptor(uri, "r").use { pfd ->
            requireNotNull(pfd) { "provider returned no descriptor for $uri" }
            assertEquals(payload.size.toLong(), pfd.statSize)
            resolver.openInputStream(uri).use { input ->
                val read = input!!.readBytes()
                assertArrayEquals(payload, read)
            }
        }
    }

    @Test
    fun documentMetadataIsVisibleToThePicker() {
        val payload = "disc".toByteArray()
        val file = fixtureFile("meta.bin", payload)
        val uri = DocumentsContract.buildDocumentUri(authority, file.name)
        val resolver = context.contentResolver

        resolver.query(uri, null, null, null, null).use { cursor ->
            requireNotNull(cursor) { "provider returned no cursor" }
            assertTrue("provider returned no row for $uri", cursor.moveToFirst())
            val name = cursor.getString(
                cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            )
            val size = cursor.getLong(
                cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_SIZE)
            )
            assertEquals(file.name, name)
            assertEquals(payload.size.toLong(), size)
        }
    }

    /**
     * A same-UID provider cannot hand out a persistable grant (Android only issues those through
     * the system picker), so this records the two behaviours the app must tolerate: either the
     * grant is taken, or the call refuses with a SecurityException and the caller keeps working
     * with the plain read permission for the session.
     */
    @Test
    fun persistableGrantIsEitherTakenOrRefusedCleanly() {
        val file = fixtureFile("grant.bin", "grant".toByteArray())
        val uri = DocumentsContract.buildDocumentUri(authority, file.name)
        val resolver = context.contentResolver

        val taken = try {
            resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            true
        } catch (expected: SecurityException) {
            false
        }
        println("persistable-grant-taken=$taken")
        if (taken) {
            val persisted = resolver.persistedUriPermissions.any { it.uri == uri && it.isReadPermission }
            assertTrue("grant was taken but not listed as persisted", persisted)
            resolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        // Either way the document stays readable for this process.
        resolver.openInputStream(uri).use { input ->
            assertEquals("grant", input!!.readBytes().toString(Charsets.UTF_8))
        }
    }

    @Test
    fun missingDocumentFailsWithFileNotFound() {
        val uri = DocumentsContract.buildDocumentUri(authority, "does-not-exist.bin")
        val failed = try {
            context.contentResolver.openInputStream(uri)?.close()
            false
        } catch (expected: java.io.FileNotFoundException) {
            true
        }
        assertTrue("reading a missing document should raise FileNotFoundException", failed)
    }

    private fun fixtureFile(name: String, bytes: ByteArray): File {
        val dir = File(context.filesDir, "fixtures").apply { mkdirs() }
        return File(dir, name).apply { writeBytes(bytes) }
    }
}
