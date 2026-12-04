package dev.stonedmodder.colosseum.core.github

import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/**
 * Builds the "new issue" URL that opens GitHub in the user's own browser with the report already in
 * the form.
 *
 * This is the default way a report leaves the launcher, and the reason is worth stating: the APK is
 * published publicly, so any token compiled into it is public too. A token that can create issues,
 * sitting in a downloadable APK, lets anyone file issues as the maintainer. Opening the browser
 * needs no secret at all, works for every user, and leaves the user in control of what they submit.
 *
 * The trade-off is that the body travels in a URL, which browsers cap. [IssueDraft.URL_BODY_LIMIT]
 * is where that is handled: an over-long report is trimmed and says so, so the user is told to
 * paste the rest rather than silently sending half a report.
 */
object GitHubIssueUrlBuilder {

    /** The URL that opens the issue form for [target], pre-filled from [draft]. */
    fun build(target: GitHubIssueTarget, draft: IssueDraft): String {
        val body = fitBody(draft.body)
        return buildString {
            append("https://github.com/")
            append(target.owner).append('/').append(target.repo)
            append("/issues/new")
            append("?title=").append(encode(draft.title))
            if (body.isNotBlank()) append("&body=").append(encode(body))
            if (draft.labels.isNotEmpty()) {
                // GitHub expects labels comma-separated in a single parameter.
                append("&labels=").append(encode(draft.labels.joinToString(",")))
            }
        }
    }

    /**
     * Trims [body] to [IssueDraft.URL_BODY_LIMIT] characters, appending [IssueDraft.TRUNCATION_NOTE]
     * when it had to.
     *
     * Truncation is done on the raw text before encoding, not on the encoded string: percent-encoding
     * can triple a character's width, so measuring after encoding would either cut far too early or
     * not at all depending on how much non-ASCII the report happens to contain.
     */
    fun fitBody(body: String): String {
        if (body.length <= IssueDraft.URL_BODY_LIMIT) return body
        val room = IssueDraft.URL_BODY_LIMIT - IssueDraft.TRUNCATION_NOTE.length
        if (room <= 0) return IssueDraft.TRUNCATION_NOTE
        return body.take(room) + IssueDraft.TRUNCATION_NOTE
    }

    /**
     * Percent-encodes one query-parameter value.
     *
     * `URLEncoder` implements form encoding, which differs from RFC 3986 in two ways that matter to
     * GitHub: a space becomes `+` and a literal `+` must therefore become `%2B`. GitHub's issue form
     * reads `+` as a space, so the space conversion is correct here, but `+` itself has to be
     * escaped first or a report containing `C++` or `a+b` would arrive as `C  ` / `a b`. The
     * `~` fix-up is cosmetic: Java encodes it though RFC 3986 leaves it unreserved.
     */
    fun encode(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.name())
            .replace("+", "%20")
            .replace("%7E", "~")
}
