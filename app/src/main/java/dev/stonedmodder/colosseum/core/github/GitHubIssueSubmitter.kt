package dev.stonedmodder.colosseum.core.github

/**
 * Turns a diagnostics report into an [IssueDraft] and decides how it leaves the device.
 *
 * Two paths, one decision:
 *  - **URL (default).** Build a pre-filled "new issue" link and hand it to the browser. No token,
 *    no network call from the app, works for every user of a public APK.
 *  - **API (opt-in).** Post the issue with a token compiled into this specific build. Only the
 *    maintainer's own device builds do this; the public release never has a token.
 *
 * The caller does not choose between the two: [prepare] always produces a draft and a URL, and
 * [submitOrOpen] tries the API only when a token exists, falling back to the URL otherwise. That
 * keeps the UI simple — one "Send to GitHub" button — and keeps the dangerous path unreachable
 * from a public build.
 */
class GitHubIssueSubmitter(
    private val target: GitHubIssueTarget = GitHubIssueTarget(),
    private val client: GitHubIssueClient = GitHubIssueClient(target = target),
    private val urlBuilder: (GitHubIssueTarget, IssueDraft) -> String = GitHubIssueUrlBuilder::build
) {

    /** True when this build can post without opening a browser. */
    val canSubmitDirectly: Boolean get() = client.canSubmitDirectly

    /**
     * Builds the draft and the browser URL for [report].
     *
     * [titleHint] is what the player typed, if anything; blank means the default title. The body is
     * the report itself — no wrapping, no extra sections — so what the player previews is what
     * lands in the issue.
     */
    fun prepare(report: String, titleHint: String = ""): PreparedIssue {
        val title = titleHint.trim().ifBlank { defaultTitle(report) }
        val draft = IssueDraft(title = title, body = report, labels = target.labels)
        return PreparedIssue(draft = draft, url = urlBuilder(target, draft))
    }

    /**
     * Tries the API when a token exists; otherwise returns [GitHubSubmitResult.NoToken] so the
     * caller opens [PreparedIssue.url] instead.
     *
     * Never throws. A direct success is [GitHubSubmitResult.Created]; every other branch is a
     * reason the UI can show, and [GitHubSubmitResult.NoToken] is the expected branch for public
     * builds.
     */
    fun submitOrOpen(prepared: PreparedIssue): GitHubSubmitResult = client.submit(prepared.draft)

    /**
     * One-shot convenience for the screen: prepare, try submit, and tell the caller which URL to
     * open when the API is unavailable or refused.
     */
    fun send(report: String, titleHint: String = ""): SendOutcome {
        val prepared = prepare(report, titleHint)
        val result = submitOrOpen(prepared)
        return SendOutcome(result = result, openUrl = prepared.url)
    }

    private fun defaultTitle(report: String): String {
        // Prefer a crash signal or a launch route when the report carries one, so the issue list
        // is scannable without opening every body. Fall back to a dated generic title.
        val crash = SIGNAL.find(report)?.groupValues?.get(1)
        val route = ROUTE.find(report)?.groupValues?.get(1)
        val tip = when {
            crash != null -> "native crash $crash"
            route != null -> route
            else -> "diagnostics"
        }
        return "Orre Launcher: $tip"
    }

    companion object {
        private val SIGNAL = Regex("""(?im)^signal:\s*([A-Z0-9]+)""")
        private val ROUTE = Regex("""(?im)^last launch:\s*([a-z0-9\-_]+)""")
    }
}

/** A draft plus the browser URL that carries the same content. */
data class PreparedIssue(
    val draft: IssueDraft,
    val url: String
)

/**
 * What [GitHubIssueSubmitter.send] produced.
 *
 * [openUrl] is always set: even after a successful API post the caller may want to open the new
 * issue, and after [GitHubSubmitResult.NoToken] it is the only way the report leaves the device.
 */
data class SendOutcome(
    val result: GitHubSubmitResult,
    val openUrl: String
) {
    /** True when the caller should hand [openUrl] to a browser (no token, or API failed). */
    val shouldOpenBrowser: Boolean
        get() = when (result) {
            is GitHubSubmitResult.Created -> false
            GitHubSubmitResult.NoToken -> true
            else -> true
        }
}
