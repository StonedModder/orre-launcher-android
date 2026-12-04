package dev.stonedmodder.colosseum.core.github

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * What happened when a report was sent to GitHub.
 *
 * Every branch carries a sentence a player can act on — that is the whole point of the type. "It
 * failed" is the answer that made this feature necessary in the first place.
 */
sealed interface GitHubSubmitResult {

    /** The issue exists. [url] is its page; [number] is the issue number. */
    data class Created(val number: Int, val url: String) : GitHubSubmitResult

    /** No token is compiled into this build, so the caller must fall back to the browser URL. */
    data object NoToken : GitHubSubmitResult

    /** The token was rejected (401). Always a build-time mistake, never the user's fault. */
    data object BadToken : GitHubSubmitResult

    /** Rate-limited or forbidden (403 / 429). */
    data class RateLimited(val detail: String) : GitHubSubmitResult

    /** GitHub refused the issue itself (422) — usually labels that do not exist in the repo. */
    data class Rejected(val detail: String) : GitHubSubmitResult

    /** The network failed, or the request timed out. */
    data class Unreachable(val detail: String) : GitHubSubmitResult

    /** Anything else, with the status and body so a maintainer can see what GitHub actually said. */
    data class Failed(val status: Int, val detail: String) : GitHubSubmitResult

    /** True only for [Created]; the one place a caller needs to branch. */
    val succeeded: Boolean get() = this is Created

    /** The sentence shown to the player. */
    val message: String
        get() = when (this) {
            is Created -> "Report sent: issue #$number."
            NoToken -> "This build has no GitHub token, so the report opens in your browser instead."
            BadToken -> "This build's GitHub token was refused. Report it to the maintainer."
            is RateLimited -> "GitHub is rate-limiting submissions right now. Try again later, or open it in your browser."
            is Rejected -> "GitHub refused the issue: $detail"
            is Unreachable -> "Could not reach GitHub: $detail"
            is Failed -> "GitHub returned HTTP $status: $detail"
        }
}

/**
 * The HTTP call, isolated so the client can be tested without a network.
 *
 * Returning the status and body rather than throwing keeps the error mapping in one testable place.
 */
fun interface IssueTransport {
    /** @return the HTTP status and response body. */
    @Throws(IOException::class)
    fun post(url: String, token: String, jsonBody: String): Pair<Int, String>
}

/** [IssueTransport] over [HttpURLConnection] — the only network code in the app. */
class HttpIssueTransport(
    private val connectTimeoutMillis: Int = 10_000,
    private val readTimeoutMillis: Int = 20_000
) : IssueTransport {

    override fun post(url: String, token: String, jsonBody: String): Pair<Int, String> {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = connectTimeoutMillis
            readTimeout = readTimeoutMillis
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            // The body is a String, so its length is known: streaming mode with a fixed length keeps
            // the whole report out of a second buffer and stops the request being chunked.
            val bytes = jsonBody.toByteArray(Charsets.UTF_8)
            setFixedLengthStreamingMode(bytes.size)
            outputStream.use { it.write(bytes) }
        }
        val status = connection.responseCode
        val stream = if (status in 200..299) connection.inputStream else connection.errorStream
        val body = stream?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
        connection.disconnect()
        return status to body
    }
}

/**
 * Creates an issue through GitHub's REST API.
 *
 * This exists only for the maintainer's own device builds. It is **not** the shipping path: a token
 * compiled into a public APK is a public token, and a token that can create issues lets anyone file
 * issues as the maintainer. [GitHubIssueUrlBuilder] is what every release uses; this is what a build
 * with `ORRE_GITHUB_TOKEN` set uses, and [GitHubSubmitResult.NoToken] is what it returns when that
 * build variable was absent — which is the normal case.
 *
 * The token is read from a generated constant rather than a resource or a preference so it cannot be
 * changed at runtime, cannot be read out of app storage, and its presence in a build is a decision
 * made once, at compile time, by whoever produced the APK.
 */
class GitHubIssueClient(
    private val target: GitHubIssueTarget = GitHubIssueTarget(),
    private val token: String? = BuildToken.value,
    private val transport: IssueTransport = HttpIssueTransport()
) {

    /** True when this build can post directly; false means the caller should use the browser URL. */
    val canSubmitDirectly: Boolean get() = !token.isNullOrBlank()

    /** Sends [draft] to GitHub. Never throws: every failure is a [GitHubSubmitResult]. */
    fun submit(draft: IssueDraft): GitHubSubmitResult {
        val bearer = token?.takeIf { it.isNotBlank() } ?: return GitHubSubmitResult.NoToken
        val body = toJson(draft)
        val (status, response) = try {
            transport.post("https://api.github.com/repos/${target.slug}/issues", bearer, body)
        } catch (io: IOException) {
            return GitHubSubmitResult.Unreachable(io.message ?: io.javaClass.simpleName)
        }
        return when {
            status == 201 -> created(response)
            status == 401 -> GitHubSubmitResult.BadToken
            status == 403 || status == 429 -> GitHubSubmitResult.RateLimited(summarise(response))
            status == 422 -> GitHubSubmitResult.Rejected(summarise(response))
            status in 500..599 -> GitHubSubmitResult.Failed(status, summarise(response))
            else -> GitHubSubmitResult.Failed(status, summarise(response))
        }
    }

    /** Reads `html_url` and `number` back out of GitHub's response. */
    private fun created(response: String): GitHubSubmitResult {
        val number = NUMBER.find(response)?.groupValues?.get(1)?.toIntOrNull()
        val url = URL_FIELD.find(response)?.groupValues?.get(1)
        return if (number != null && url != null) {
            GitHubSubmitResult.Created(number, url)
        } else {
            // Created but unreadable: still a success, just without the link.
            GitHubSubmitResult.Created(number ?: 0, "")
        }
    }

    /**
     * Pulls GitHub's `message` out of an error body.
     *
     * GitHub puts the useful part in `"message"`, and for 422 it repeats the field errors in
     * `"errors"`. The message alone is usually enough and keeps the sentence short enough to show.
     */
    private fun summarise(response: String): String {
        val message = MESSAGE.find(response)?.groupValues?.get(1)?.trim()
        return message?.takeIf { it.isNotEmpty() } ?: response.take(200).ifBlank { "no response body" }
    }

    companion object {
        private val NUMBER = Regex("\"number\"\\s*:\\s*(\\d+)")
        private val URL_FIELD = Regex("\"html_url\"\\s*:\\s*\"([^\"]+)\"")
        private val MESSAGE = Regex("\"message\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"")

        /**
         * The JSON body for a create-issue call.
         *
         * Written by hand because the project has no JSON library on the Android side beyond
         * kotlinx-serialization, and pulling a model class in for three fields would be more code
         * than this. Escaping follows RFC 8259 for the characters that actually occur in a report:
         * quote, backslash, and the C0 controls (a log can contain ESC sequences).
         */
        internal fun toJson(draft: IssueDraft): String = buildString {
            append("{\"title\":").append(quote(draft.title))
            append(",\"body\":").append(quote(draft.body))
            if (draft.labels.isNotEmpty()) {
                append(",\"labels\":[")
                draft.labels.forEachIndexed { index, label ->
                    if (index > 0) append(',')
                    append(quote(label))
                }
                append(']')
            }
            append('}')
        }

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
