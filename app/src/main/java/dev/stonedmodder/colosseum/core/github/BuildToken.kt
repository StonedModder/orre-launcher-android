package dev.stonedmodder.colosseum.core.github

import dev.stonedmodder.colosseum.BuildConfig

/**
 * The GitHub token baked into this APK, or null when none was.
 *
 * Release and public debug builds leave this empty on purpose. A token that can create issues,
 * compiled into a downloadable APK, is a public token: anyone who unpacks the package can file
 * issues as the maintainer. The shipping path is therefore the browser URL from
 * [GitHubIssueUrlBuilder], which needs no secret at all.
 *
 * Maintainer-only builds can pass `-PORRE_GITHUB_TOKEN=ghp_…` (or the matching environment
 * variable) at Gradle time; the value lands in [BuildConfig.ORRE_GITHUB_TOKEN] and nowhere else.
 * Reading it through this object, rather than BuildConfig directly, keeps the rest of the github
 * package free of an Android-generated class so unit tests can substitute a plain string.
 */
object BuildToken {
    /**
     * The token, or null when this build was produced without one.
     *
     * An empty string is treated as absent: Gradle still emits the field when the property is
     * missing, and an empty field must not look like a real token to [GitHubIssueClient].
     */
    val value: String?
        get() = runCatching { BuildConfig.ORRE_GITHUB_TOKEN }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
}
