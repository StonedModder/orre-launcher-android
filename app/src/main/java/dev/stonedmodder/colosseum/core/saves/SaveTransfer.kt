/*
 * Getting a save off the device, and a file back in.
 *
 * Everything the app keeps lives in its private storage, which no file manager, mail client or
 * cloud app can open. To hand a save or a backup to another app, the file is copied into the app's
 * cache and shared as a `content://` URI through a [FileProvider] — the only way Android allows
 * another app to read a private file, and the only way that does not break on API 24 and later.
 *
 * The provider itself is declared in the manifest (a few lines this module cannot add), so the
 * exact declaration and paths file are kept here as constants: [PATHS_XML] and [AUTHORITY_SUFFIX].
 * A build without them fails with a message that says so, instead of handing out a URI no app can
 * open.
 *
 * Import is the other direction: the system picker gives a `content://` URI and this reads its
 * bytes, which is what [SaveStore.import] and [GciSave.parse] already know how to validate.
 */

package dev.stonedmodder.colosseum.core.saves

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException

/**
 * Shares saves and backups, and reads a picked file.
 *
 * @param context any context of the app; only its `cacheDir` and `packageName` are used.
 */
class SaveTransfer(private val context: Context) {

    /** Folder staged copies are written to, inside the app's cache. */
    val sharedDirectory: File get() = File(context.cacheDir, SaveFiles.SHARED_DIR)

    /**
     * Stages [file] and returns the `content://` URI another app can read.
     *
     * The copy is made now, not when the other app reads it: a backup can be deleted between the
     * share sheet opening and the receiver asking for the bytes.
     */
    fun export(file: File): Uri {
        val staged = SaveFiles.stage(file, sharedDirectory, file.name)
        return try {
            FileProvider.getUriForFile(context, authority(context), staged)
        } catch (missing: IllegalArgumentException) {
            throw GciException(
                "This build has no file provider, so the save cannot be handed to another app. " +
                    "It is at ${staged.absolutePath}."
            )
        }
    }

    /** A share sheet entry for [file]: the save as an attachment another app can save. */
    fun shareIntent(file: File): Intent {
        val uri = export(file)
        return Intent(Intent.ACTION_SEND).apply {
            type = "application/octet-stream"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TITLE, file.name)
            // Some receivers read the clip data rather than the extra.
            clipData = ClipData.newRawUri(file.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    /**
     * The bytes behind a URI the system picker returned.
     *
     * Refuses anything larger than [MAX_IMPORT] before reading it: a wrong pick (a disc image, a
     * video) should be a sentence, not an out-of-memory crash.
     */
    fun import(uri: Uri): ByteArray {
        val resolver = context.contentResolver
        val size = resolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
        if (size > MAX_IMPORT) {
            throw GciException("That file is ${size / 1024 / 1024} MiB, which is too large to be a save.")
        }
        val stream = try {
            resolver.openInputStream(uri)
        } catch (failure: IOException) {
            throw GciException("That file could not be opened. Choose it again from the file picker.")
        } ?: throw GciException("That file could not be opened. Choose it again from the file picker.")
        return stream.use { input ->
            val bytes = input.readBytes()
            if (bytes.size.toLong() > MAX_IMPORT) {
                throw GciException("That file is too large to be a save.")
            }
            bytes
        }
    }

    /** Drops every staged copy; the cache is the app's to clear. */
    fun clearStaged() {
        SaveFiles.clearStaged(sharedDirectory)
    }

    companion object {

        /** The provider's authority is the app id plus this, so two builds cannot collide. */
        const val AUTHORITY_SUFFIX = ".saves"

        /** The largest file an import will read: a memory card is ~483 KiB. */
        const val MAX_IMPORT = 8L * 1024 * 1024

        /**
         * The manifest entry the provider needs. Kept here so the declaration and the code that
         * uses it cannot disagree:
         *
         * ```xml
         * <provider
         *     android:name="androidx.core.content.FileProvider"
         *     android:authorities="${'$'}{applicationId}.saves"
         *     android:exported="false"
         *     android:grantUriPermissions="true">
         *     <meta-data
         *         android:name="android.support.FILE_PROVIDER_PATHS"
         *         android:resource="@xml/save_paths" />
         * </provider>
         * ```
         */
        const val PATHS_XML = """<?xml version="1.0" encoding="utf-8"?>
<paths>
    <cache-path name="shared" path="shared/" />
</paths>"""

        /** The authority [FileProvider.getUriForFile] is called with. */
        fun authority(context: Context): String = context.packageName + AUTHORITY_SUFFIX
    }
}
