package dev.stonedmodder.colosseum.core.github

/**
 * Where a diagnostics report is sent.
 *
 * Hard-coded to this project's own tracker: a launcher that ships one game does not need to be told
 * where its issues live, and a setting for it would only be a way to get it wrong.
 */
data class GitHubIssueTarget(
    val owner: String = DEFAULT_OWNER,
    val repo: String = DEFAULT_REPO,
    val labels: List<String> = DEFAULT_LABELS
) {
    /** `owner/repo`, the form GitHub's REST API and issue URLs both use. */
    val slug: String get() = "$owner/$repo"

    companion object {
        const val DEFAULT_OWNER = "StonedModder"
        const val DEFAULT_REPO = "orre-launcher-android"
        val DEFAULT_LABELS = listOf("bug", "from-launcher")
    }
}

/**
 * A ready-to-send issue: the title, the body, and the labels to apply.
 *
 * Kept free of Android and of the diagnostics package on purpose — the caller hands over the report
 * text it already has, so this type stays testable on the JVM and the two features do not have to
 * know about each other.
 */
data class IssueDraft(
    val title: String,
    val body: String,
    val labels: List<String> = GitHubIssueTarget.DEFAULT_LABELS
) {
    companion object {
        /**
         * How much of a body goes into a URL.
         *
         * GitHub accepts long URLs but browsers and Android's intent layer do not: past roughly
         * 8 kB the URL is refused or silently cut, and a cut issue body is worse than a short one
         * because it looks like the user sent nothing. The cap leaves room for the title, labels and
         * the rest of the URL inside that budget.
         */
        const val URL_BODY_LIMIT = 6000

        /** The note appended when a body is too long for the URL and has to be trimmed. */
        const val TRUNCATION_NOTE =
            "\n\n---\n[The launcher truncated this report to fit the issue link. " +
                "Use \"Copy report\" in Settings > Diagnostics and paste the rest here.]"
    }
}
