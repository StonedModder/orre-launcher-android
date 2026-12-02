/*
 * The HD texture pack.
 *
 * The desktop launcher runs `scripts/install-textures.py` for this: download with resume, check the
 * SHA-256, unzip, leave a marker. Android does the same in Kotlin because there is no Python there,
 * and reports through the same task banner the rest of the app uses.
 */

package dev.stonedmodder.colosseum.core.textures

import dev.stonedmodder.colosseum.core.EventLog
import dev.stonedmodder.colosseum.core.LogLevel
import dev.stonedmodder.colosseum.core.TaskPhase
import dev.stonedmodder.colosseum.core.TextureState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.ZipException
import java.util.zip.ZipFile

/**
 * An [EventLog] that can also name a phase.
 *
 * The frozen `EventLog` contract can start, finish and fail a task but cannot move it to
 * DOWNLOADING or VERIFYING; long tasks need those phases to tell "2.0 GB of 2.0 GB" from "checking".
 */
interface PhaseLog : EventLog {
    /**
     * Moves the running task to [phase]. Negative [done] or [total] keeps the current value, so a
     * phase change can keep a progress bar that is still meaningful.
     */
    fun setPhase(phase: TaskPhase, detail: String = "", done: Long = -1, total: Long = -1)
}

/** The pack the launcher pins: one version, one hash, one folder. Mirrors `src/texture-pack.json`. */
data class TexturePackSpec(
    val version: String,
    /** Folder the pack unpacks into, and which the port's texture loader is pointed at. */
    val folder: String,
    val url: String,
    val sha256: String,
    /** Bytes of the zip. */
    val size: Long,
    /** Bytes once unpacked, for the storage screen. */
    val unpacked: Long
) {
    /** Path inside the zip that holds the textures; the pack is flat below it. */
    val prefix: String get() = "mods/textures/$folder/"

    /** Marker file written last, as `install-textures.py` does, so a partial unpack is never installed. */
    val marker: String get() = ".release"

    companion object {
        /** Version 2026.11.03, from the desktop launcher's `texture-pack.json`. */
        val COLOSSEUM_4X = TexturePackSpec(
            version = "2026.11.03",
            folder = "colo-upscale-4x",
            url = "https://github.com/chasem-dev/pokemon-colosseum-extras/releases/download/" +
                "texture-pack-2026.11.03/colosseum-texture-pack-4x-2026-11-03.zip",
            sha256 = "0ed26c9bd525c3b6bf5490421ca5466548962ce116dc54269cc7b09981721c10",
            size = 1_995_371_172L,
            unpacked = 1_993_416_270L
        )
    }
}

/** One HTTP response that may be a byte range. */
interface HttpRangeResponse : Closeable {
    /** 200 for the whole file, 206 for the range asked for; other codes mean the request failed. */
    val statusCode: Int

    /** Bytes in the body, or -1 when the server did not say. */
    val contentLength: Long

    fun stream(): InputStream
}

/**
 * Opens the URL with a `Range` header.
 *
 * Injectable so the downloader is tested against a local server or a fake, with no network in the
 * test run.
 */
interface HttpRangeSource {
    fun open(url: String, fromByte: Long): HttpRangeResponse
}

/** [HttpRangeSource] over [HttpURLConnection], the platform's own client. */
class UrlConnectionRangeSource(
    private val connectTimeoutMillis: Int = 15_000,
    private val readTimeoutMillis: Int = 30_000
) : HttpRangeSource {

    override fun open(url: String, fromByte: Long): HttpRangeResponse {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.instanceFollowRedirects = true
        connection.connectTimeout = connectTimeoutMillis
        connection.readTimeout = readTimeoutMillis
        connection.setRequestProperty("User-Agent", "colosseum-launcher")
        // Byte offsets are of the file as stored, so no transparent decompression.
        connection.setRequestProperty("Accept-Encoding", "identity")
        if (fromByte > 0) connection.setRequestProperty("Range", "bytes=$fromByte-")
        connection.connect()
        val code = connection.responseCode
        val length = connection.getHeaderField("Content-Length")?.toLongOrNull() ?: -1L
        return object : HttpRangeResponse {
            override val statusCode: Int = code
            override val contentLength: Long = length
            override fun stream(): InputStream =
                if (code in 200..299) connection.inputStream else connection.errorStream ?: InputStream.nullInputStream()
            override fun close() = connection.disconnect()
        }
    }
}

/**
 * Downloads, verifies and unpacks the HD texture pack into its own folder under app storage.
 *
 * The pack is 2 GB, so nothing here holds more than a 1 MiB buffer: the download streams to a
 * `.part` file, the hash is taken while reading it back, and the zip is read entry by entry.
 * Cancelling leaves the `.part` file where it is, so the next attempt resumes instead of starting
 * the 2 GB again.
 */
class TextureInstaller(
    /** Folder the packs live in; the unpacked pack is a child of it. */
    private val texturesDir: File,
    private val http: HttpRangeSource,
    private val log: PhaseLog,
    private val spec: TexturePackSpec = TexturePackSpec.COLOSSEUM_4X,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = System::currentTimeMillis,
    /** Waits between download attempts; tests pass a no-op. */
    private val attemptDelay: (Int) -> Long = { attempt -> attempt * 3_000L },
    private val maxAttempts: Int = 5,
    /**
     * The channel the core actually reads. The on/off toggle writes the HD-texture switch into the
     * launcher's settings file (`files/game-settings.json`), where it becomes `SMS_TEXTURE_PACKS` at
     * boot — instead of leaving a marker in the texture folder that nothing opens.
     *
     * Defaults to the app's own channel beside this installer's folder.
     */
    private val settings: HdTexturesSetting = HdTexturesSetting.inAppFiles(texturesDir.parentFile ?: texturesDir)
) {

    @Volatile
    private var running = false

    /** The unpacked pack's folder: what the port's texture loader should read. */
    fun packDirectory(): File = File(texturesDir, spec.folder)

    /** Root of app texture storage: the pack folder plus any partial download. */
    fun root(): File = texturesDir

    private fun partialFile(): File = File(texturesDir, "pack-${spec.sha256.take(12)}.zip.part")

    /**
     * Turns the installed pack on or off without deleting it.
     *
     * The pack stays on disk (2 GB is not worth re-downloading because a player turned it off for a
     * session), but the choice is written where the core reads it: the HD-texture switch in
     * `files/game-settings.json`, which the core boots with as `SMS_TEXTURE_PACKS`. [state] then
     * reports what the game will actually load, because it reads the same channel back.
     */
    fun setEnabled(value: Boolean) {
        migrateLegacyOffMarker()
        settings.set(value)
    }

    /** What is on disk now, without touching the network. */
    fun state(): TextureState {
        migrateLegacyOffMarker()
        val dir = packDirectory()
        val verified = readMarker() == spec.sha256
        // "Enabled" is not a flag of its own: it is whether the core will load a verified pack,
        // which is the install state AND the setting it reads at boot.
        val enabled = verified && settings.enabled()
        return TextureState(
            installed = verified,
            version = if (verified) spec.version else null,
            folder = spec.folder,
            path = if (verified) dir.absolutePath else null,
            enabled = enabled,
            bytes = sizeOf(dir),
            verified = verified
        )
    }

    /**
     * Converts the old `.off` marker into the real setting, once.
     *
     * Builds before the settings channel wrote a marker nothing read. A player who had turned the
     * textures off gets that choice carried into the settings file rather than silently switched
     * back on; the marker is then deleted so there is one source of truth.
     */
    private fun migrateLegacyOffMarker() {
        val legacy = File(texturesDir, LEGACY_OFF_MARKER)
        if (!legacy.isFile) return
        // Only when the channel says nothing yet: a setting the player made since then wins.
        if (!settings.file.isFile) settings.set(false)
        legacy.delete()
    }

    /**
     * Installs the pack, reporting progress through [log].
     *
     * Throws [CancellationException] when the coroutine is cancelled (the partial download stays)
     * and [IOException] with a player-facing message when the download or the pack is bad.
     */
    suspend fun install() = withContext(io) {
        if (running) throw IOException("The HD textures are already being installed.")
        running = true
        try {
            if (state().installed) {
                log.log(LogLevel.INFO, "The HD textures are already installed.")
                log.startTask("HD texture pack", "Already installed")
                log.finishTask("The HD textures are already installed (version ${spec.version}).")
                return@withContext
            }
            texturesDir.mkdirs()
            val part = partialFile()

            log.startTask("HD texture pack", "Downloading the HD texture pack", spec.size)
            log.setPhase(TaskPhase.DOWNLOADING, "Downloading the HD texture pack", part.length(), spec.size)
            download(part)

            log.setPhase(TaskPhase.VERIFYING, "Checking the download's SHA-256", 0, 0)
            log.log(LogLevel.INFO, "Checking the HD texture download.")
            if (!verify(part)) {
                part.delete()
                throw IOException(
                    "The HD texture download failed its SHA-256 check, so it was discarded. Try again."
                )
            }

            log.setPhase(TaskPhase.EXTRACTING, "Unpacking the HD textures", 0, 0)
            val count = extract(part)

            writeMarker()
            part.delete()
            log.log(
                LogLevel.INFO,
                "Installed $count HD textures into ${packDirectory().absolutePath}."
            )
            log.finishTask("Installed $count HD textures (version ${spec.version}).")
        } catch (cancelled: CancellationException) {
            log.cancelTask()
            log.log(LogLevel.WARN, "The HD texture install was cancelled. It continues where it stopped next time.")
            throw cancelled
        } catch (error: IOException) {
            log.failTask(error.message ?: "The HD texture install failed.")
            throw error
        } finally {
            running = false
        }
    }

    /** Removes the unpacked pack and any partial download. */
    fun remove() {
        val dir = packDirectory()
        val removed = dir.exists() && dir.deleteRecursively()
        partialFile().delete()
        log.log(
            LogLevel.INFO,
            if (removed) "Removed the HD textures." else "There were no HD textures to remove."
        )
    }

    // Download ---------------------------------------------------------------

    private suspend fun download(part: File) {
        var attempt = 0
        while (true) {
            var have = if (part.isFile) part.length() else 0L
            if (have > spec.size) {
                // Longer than the pack: not a prefix of it, so it cannot be resumed from.
                part.delete()
                have = 0
            }
            if (have == spec.size) return
            attempt++
            try {
                copy(part, have)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: DownloadStopped) {
                if (error.permanent) {
                    throw IOException("The HD texture download failed: ${error.message}. Try again later.", error)
                }
                retry(attempt, error, part)
                continue
            } catch (error: IOException) {
                retry(attempt, error, part)
                continue
            }
            if ((if (part.isFile) part.length() else 0L) >= spec.size) return
            retry(attempt, null, part)
        }
    }

    /** Waits before the next attempt, or gives the player the one message that matters. */
    private suspend fun retry(attempt: Int, error: IOException?, part: File) {
        if (attempt >= maxAttempts) {
            throw IOException(
                "The HD texture download is incomplete (${part.length()} of ${spec.size} bytes). " +
                    "Check your connection and try again: it continues where it stopped.",
                error
            )
        }
        val reason = error?.message?.let { " ($it)" }.orEmpty()
        log.log(LogLevel.WARN, "The HD texture download stopped$reason. Trying again.")
        delay(attemptDelay(attempt))
    }

    /**
     * Copies one response into [part], resuming at [have].
     *
     * A server that ignores the range answers 200 with the whole file, so the partial file is
     * thrown away and the copy restarts — the same rule the desktop installer applies.
     */
    private suspend fun copy(part: File, have: Long) {
        val response = http.open(spec.url, have)
        try {
            val code = response.statusCode
            if (code == HTTP_RANGE_NOT_SATISFIABLE) {
                part.delete()
                throw DownloadStopped("HTTP 416: the partial file is not the start of this download", false)
            }
            if (code != HttpURLConnection.HTTP_OK && code != HttpURLConnection.HTTP_PARTIAL) {
                throw DownloadStopped(
                    "HTTP $code",
                    permanent = code in 400..499
                )
            }
            val start = if (code == HttpURLConnection.HTTP_PARTIAL) have else 0L
            if (start == 0L && have > 0) part.delete()
            var done = start
            var lastBytes = done
            var lastReport = 0L
            val buffer = ByteArray(BUFFER_BYTES)
            FileOutputStream(part, start > 0).use { out ->
                response.stream().use { input ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read <= 0) break
                        out.write(buffer, 0, read)
                        done += read
                        val now = clock()
                        if (now - lastReport >= PROGRESS_MILLIS || done - lastBytes >= PROGRESS_BYTES) {
                            lastReport = now
                            lastBytes = done
                            log.setPhase(
                                TaskPhase.DOWNLOADING,
                                "Downloading the HD texture pack",
                                done,
                                spec.size
                            )
                        }
                    }
                }
            }
            log.setPhase(TaskPhase.DOWNLOADING, "Downloading the HD texture pack", done, spec.size)
        } finally {
            response.close()
        }
    }

    // Verify and unpack ------------------------------------------------------

    /** Streams the file through SHA-256; 2 GB never sits in memory. */
    private suspend fun verify(part: File): Boolean {
        val digest = MessageDigest.getInstance("SHA-256")
        var done = 0L
        var lastReport = 0L
        val buffer = ByteArray(BUFFER_BYTES)
        part.inputStream().buffered().use { input ->
            while (true) {
                currentCoroutineContext().ensureActive()
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
                done += read
                val now = clock()
                if (now - lastReport >= PROGRESS_MILLIS) {
                    lastReport = now
                    log.setPhase(TaskPhase.VERIFYING, "Checking the download's SHA-256", done, spec.size)
                }
            }
        }
        log.setPhase(TaskPhase.VERIFYING, "Checking the download's SHA-256", done, spec.size)
        return hex(digest.digest()) == spec.sha256
    }

    /**
     * Unpacks the pack's textures, flat, into [packDirectory].
     *
     * Only files below the pack's prefix are taken, and each keeps its base name, so an archive
     * cannot write outside the folder it is unpacking into.
     */
    private suspend fun extract(part: File): Int {
        val target = packDirectory()
        return try {
            ZipFile(part).use { zip ->
                val entries = zip.entries().asSequence()
                    .filter { !it.isDirectory && it.name.startsWith(spec.prefix) }
                    .filter { entry ->
                        val name = entry.name.substringAfterLast('/')
                        name.isNotEmpty() && name != "." && name != ".." && !name.contains('\\')
                    }
                    .toList()
                if (entries.isEmpty()) {
                    throw IOException("The HD texture pack holds no textures. Try downloading it again.")
                }
                if (target.exists() && !target.deleteRecursively()) {
                    throw IOException("The old HD textures could not be removed. Restart the app and try again.")
                }
                if (!target.mkdirs()) {
                    throw IOException("The HD textures could not be unpacked: app storage is full or unavailable.")
                }
                var count = 0
                for (entry in entries) {
                    currentCoroutineContext().ensureActive()
                    val name = entry.name.substringAfterLast('/')
                    zip.getInputStream(entry).use { input ->
                        FileOutputStream(File(target, name)).buffered().use { out -> input.copyTo(out, BUFFER_BYTES) }
                    }
                    count++
                    if (count % PROGRESS_ENTRIES == 0 || count == entries.size) {
                        log.setPhase(TaskPhase.EXTRACTING, "Unpacking the HD textures", count.toLong(), entries.size.toLong())
                    }
                }
                count
            }
        } catch (error: ZipException) {
            throw IOException("The HD texture download is not a readable zip file. Try again.", error)
        }
    }

    private fun writeMarker() {
        File(packDirectory(), spec.marker)
            .writeText("{\"sha256\":\"${spec.sha256}\",\"version\":\"${spec.version}\"}", Charsets.UTF_8)
    }

    private fun readMarker(): String? = runCatching {
        val marker = File(packDirectory(), spec.marker)
        if (!marker.isFile) return null
        val text = marker.readText(Charsets.UTF_8)
        val match = MARKER_SHA.find(text) ?: return null
        match.groupValues[1]
    }.getOrNull()

    private fun sizeOf(dir: File): Long {
        var total = 0L
        val pending = ArrayDeque<File>()
        pending.addLast(dir)
        while (pending.isNotEmpty()) {
            val children = pending.removeLast().listFiles() ?: continue
            for (child in children) {
                if (child.isDirectory) pending.addLast(child) else total += child.length()
            }
        }
        return total
    }

    private fun hex(bytes: ByteArray): String {
        val out = StringBuilder(bytes.size * 2)
        for (byte in bytes) {
            val value = byte.toInt() and 0xFF
            out.append(HEX[value ushr 4]).append(HEX[value and 0x0F])
        }
        return out.toString()
    }

    /** A download that failed in a way worth retrying (or worth explaining). */
    private class DownloadStopped(message: String, val permanent: Boolean) : IOException(message) {
    }

    private companion object {
        /** The server rejected the range: what is on disk is not the start of this file. */
        const val HTTP_RANGE_NOT_SATISFIABLE = 416

        const val BUFFER_BYTES = 1 shl 20
        const val PROGRESS_BYTES = 16L * 1024 * 1024
        const val PROGRESS_MILLIS = 500L
        const val PROGRESS_ENTRIES = 64
        const val HEX = "0123456789abcdef"

        /** The marker an earlier build wrote; read once, then replaced by the settings channel. */
        const val LEGACY_OFF_MARKER = ".off"

        val MARKER_SHA = Regex("\"sha256\"\\s*:\\s*\"([0-9a-fA-F]{64})\"")
    }
}
