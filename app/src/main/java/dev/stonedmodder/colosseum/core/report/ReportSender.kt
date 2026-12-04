package dev.stonedmodder.colosseum.core.report

import dev.stonedmodder.colosseum.BuildConfig
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

/**
 * What happened when a report was sent.
 *
 * Every branch carries a sentence a player can act on. "It failed" with nothing else is the exact
 * answer that made this feature necessary, so a failure always names its cause.
 */
sealed interface ReportSendResult {

    /** The report reached the destination. */
    data object Sent : ReportSendResult

    /** This build has no destination compiled in; the player must use Share or Copy. */
    data object NotConfigured : ReportSendResult

    /** The destination refused the payload (4xx). Carries the reason when the server gave one. */
    data class Rejected(val detail: String) : ReportSendResult

    /** Rate-limited (429). Retrying later is the only fix, and the message says so. */
    data object Throttled : ReportSendResult

    /** The network failed or the request timed out. */
    data class Unreachable(val detail: String) : ReportSendResult

    /** Anything else, with the status so a maintainer can see what the server actually said. */
    data class Failed(val status: Int, val detail: String) : ReportSendResult

    val succeeded: Boolean get() = this is Sent

    /** The sentence shown under the button. */
    val message: String
        get() = when (this) {
            Sent -> "Report sent. Thank you — this helps."
            NotConfigured -> "This build has no report destination. Use Share or Copy instead."
            is Rejected -> "The server refused the report: $detail"
            Throttled -> "Too many reports right now. Try again in a minute, or use Share."
            is Unreachable -> "Could not reach the server: $detail"
            is Failed -> "Sending failed (HTTP $status): $detail"
        }
}

/**
 * Sends one report to an HTTP endpoint that needs no account.
 *
 * The destination is a webhook: a URL that accepts a POST from anyone holding it. That is what makes
 * this work without a login — a player never signs into anything, and nothing secret is asked of
 * them. It also means the URL itself is the credential, so it is compiled in per build and can be
 * rotated by rebuilding rather than by asking users to sign in.
 *
 * The report goes as a **file attachment**, not as message text. Chat-style endpoints cap message
 * bodies around 2 kB and a full diagnostics report is routinely longer; chunking would split one
 * report across several messages and truncating would silently drop the part that matters. A
 * multipart upload has neither problem and keeps the report readable as one document.
 */
class ReportSender(
    private val endpoint: String? = BuildConfig.ORRE_REPORT_WEBHOOK,
    private val transport: ReportTransport = HttpReportTransport()
) {

    /** True when this build has somewhere to send to. */
    val isConfigured: Boolean get() = !endpoint.isNullOrBlank()

    /**
     * Posts [report] as a text file named [filename].
     *
     * [summary] is a short first line for the message body (game id, device, whether it crashed) so
     * a maintainer can triage from the channel without opening every attachment.
     *
     * Never throws: transport failures become [ReportSendResult] values.
     */
    fun send(
        report: String,
        summary: String,
        filename: String = "orre-diagnostics.txt"
    ): ReportSendResult {
        val url = endpoint?.takeIf { it.isNotBlank() } ?: return ReportSendResult.NotConfigured
        val payload = buildPayload(summary)
        val body = MultipartBody.create(
            payload = payload,
            filename = filename,
            fileContents = report
        )
        val response = try {
            transport.post(url, body.contentType, body.bytes)
        } catch (io: IOException) {
            return ReportSendResult.Unreachable(io.message ?: io.javaClass.simpleName)
        }
        return when {
            response.status in 200..299 -> ReportSendResult.Sent
            response.status == 429 -> ReportSendResult.Throttled
            response.status in 400..499 -> ReportSendResult.Rejected(response.detail())
            else -> ReportSendResult.Failed(response.status, response.detail())
        }
    }

    /**
     * The JSON half of the multipart request.
     *
     * `allowed_mentions` is emptied deliberately: a report contains arbitrary device and log text,
     * and a stray `@everyone` inside it must not ping a whole server.
     *
     * The timestamp is not sent here: the report body already carries its own `Generated:` line, and
     * a second, differently-formatted time in the message header would only invite the two to
     * disagree.
     */
    internal fun buildPayload(summary: String): String = buildString {
        append("{\"content\":").append(quote(summary.take(MAX_SUMMARY)))
        append(",\"username\":").append(quote(USERNAME))
        append(",\"allowed_mentions\":{\"parse\":[]}")
        append(",\"attachments\":[]")
        append("}")
    }

    companion object {
        /** How much of the summary line reaches the message body. */
        const val MAX_SUMMARY = 1_200

        /** The name reports appear under in the destination channel. */
        const val USERNAME = "Orre Diagnostics"

        internal fun quote(value: String): String = buildString {
            append('"')
            for (ch in value) {
                when (ch) {
                    '"' -> append("\\\"")
                    '\\' -> append("\\\\")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    '\t' -> append("\\t")
                    else -> if (ch < ' ') append("\\u%04x".format(ch.code)) else append(ch)
                }
            }
            append('"')
        }
    }
}

/** One HTTP response, reduced to what the caller branches on. */
data class ReportResponse(val status: Int, val body: String) {
    /** A short, single-line reason taken from the body, for the player-facing sentence. */
    fun detail(): String = body.lineSequence()
        .map { it.trim() }
        .firstOrNull { it.isNotEmpty() }
        ?.take(160)
        ?: "no response body"
}

/**
 * The HTTP call, isolated so [ReportSender] can be tested without a network.
 *
 * Takes pre-serialised bytes rather than a string: the multipart body mixes UTF-8 text with a file,
 * and re-encoding it as a string on the way to the socket would corrupt the boundary framing.
 */
fun interface ReportTransport {
    @Throws(IOException::class)
    fun post(url: String, contentType: String, body: ByteArray): ReportResponse
}

/** [ReportTransport] over [HttpURLConnection] — the only network code in the launcher. */
class HttpReportTransport(
    private val connectTimeoutMillis: Int = 10_000,
    private val readTimeoutMillis: Int = 30_000
) : ReportTransport {

    override fun post(url: String, contentType: String, body: ByteArray): ReportResponse {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = connectTimeoutMillis
            readTimeout = readTimeoutMillis
            setRequestProperty("Content-Type", contentType)
            // A file upload is large and its length is known up front; streaming with a fixed length
            // avoids buffering the whole multipart body a second time inside the HTTP stack.
            setFixedLengthStreamingMode(body.size)
            outputStream.use { it.write(body) }
        }
        val status = connection.responseCode
        val stream = if (status in 200..299) connection.inputStream else connection.errorStream
        val text = stream?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
        connection.disconnect()
        return ReportResponse(status, text)
    }
}

/**
 * A `multipart/form-data` body with a JSON part and one text file.
 *
 * Written by hand because the app has no HTTP client dependency: OkHttp would be a megabyte of code
 * for one request shape, and the framing is small enough to keep correct and testable here.
 */
internal class MultipartBody private constructor(
    val bytes: ByteArray,
    val contentType: String
) {
    companion object {
        private const val BOUNDARY_PREFIX = "----OrreDiagnostics"

        /**
         * Builds the body.
         *
         * @param payload the JSON part, sent under `payload_json` (the field name the destination
         *   expects for a message that also carries files).
         * @param filename the attachment's name as the recipient sees it.
         * @param fileContents the report text, UTF-8.
         */
        fun create(payload: String, filename: String, fileContents: String): MultipartBody {
            val boundary = "$BOUNDARY_PREFIX${UUID.randomUUID().toString().replace("-", "")}"
            val head = buildString {
                append("--").append(boundary).append("\r\n")
                append("Content-Disposition: form-data; name=\"payload_json\"\r\n")
                append("Content-Type: application/json\r\n\r\n")
                append(payload).append("\r\n")
                append("--").append(boundary).append("\r\n")
                append("Content-Disposition: form-data; name=\"files[0]\"; filename=\"")
                append(sanitise(filename)).append("\"\r\n")
                append("Content-Type: text/plain; charset=utf-8\r\n\r\n")
            }.toByteArray(Charsets.UTF_8)
            val tail = "\r\n--$boundary--\r\n".toByteArray(Charsets.UTF_8)
            val middle = fileContents.toByteArray(Charsets.UTF_8)
            return MultipartBody(
                bytes = head + middle + tail,
                contentType = "multipart/form-data; boundary=$boundary"
            )
        }

        /**
         * Strips the characters that would break the `filename` parameter.
         *
         * A quote would end the parameter early and a CR/LF would start a new header, so both are
         * removed rather than escaped: this name is generated by the app, never typed by a user, so
         * there is nothing legitimate to preserve.
         */
        private fun sanitise(name: String): String =
            name.filterNot { it == '"' || it == '\r' || it == '\n' || it == '\\' }.ifBlank { "report.txt" }
    }
}
