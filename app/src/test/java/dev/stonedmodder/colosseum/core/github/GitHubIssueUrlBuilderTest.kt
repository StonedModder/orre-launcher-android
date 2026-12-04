package dev.stonedmodder.colosseum.core.github

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubIssueUrlBuilderTest {

    @Test
    fun `url points at this project's new-issue form`() {
        val draft = IssueDraft(title = "Orre Launcher: diagnostics", body = "hello")
        val url = GitHubIssueUrlBuilder.build(GitHubIssueTarget(), draft)
        assertTrue(url.startsWith("https://github.com/StonedModder/orre-launcher-android/issues/new?"))
        assertTrue(url.contains("title="))
        assertTrue(url.contains("body="))
        assertTrue(url.contains("labels="))
    }

    @Test
    fun `spaces become percent-20 not plus`() {
        assertEquals("a%20b", GitHubIssueUrlBuilder.encode("a b"))
    }

    @Test
    fun `plus signs survive encoding`() {
        val encoded = GitHubIssueUrlBuilder.encode("C++")
        assertTrue(encoded.contains("%2B"))
    }

    @Test
    fun `long bodies are trimmed with a note`() {
        val body = "x".repeat(IssueDraft.URL_BODY_LIMIT + 500)
        val fitted = GitHubIssueUrlBuilder.fitBody(body)
        assertTrue(fitted.length <= IssueDraft.URL_BODY_LIMIT)
        assertTrue(fitted.contains("truncated") || fitted.contains("Copy report"))
    }
}

class GitHubIssueClientTest {

    @Test
    fun `no token means NoToken without touching the network`() {
        val client = GitHubIssueClient(
            token = null,
            transport = IssueTransport { _, _, _ -> error("no network") }
        )
        assertEquals(GitHubSubmitResult.NoToken, client.submit(IssueDraft(title = "t", body = "b")))
    }

    @Test
    fun `201 parses number and url`() {
        val client = GitHubIssueClient(
            token = "tok",
            transport = IssueTransport { _, _, _ ->
                201 to """{"number":42,"html_url":"https://github.com/StonedModder/orre-launcher-android/issues/42"}"""
            }
        )
        val result = client.submit(IssueDraft(title = "t", body = "b")) as GitHubSubmitResult.Created
        assertEquals(42, result.number)
        assertEquals(
            "https://github.com/StonedModder/orre-launcher-android/issues/42",
            result.url
        )
    }

    @Test
    fun `401 is BadToken`() {
        val client = GitHubIssueClient(
            token = "bad",
            transport = IssueTransport { _, _, _ -> 401 to """{"message":"Bad credentials"}""" }
        )
        assertEquals(GitHubSubmitResult.BadToken, client.submit(IssueDraft(title = "t", body = "b")))
    }

    @Test
    fun `json escapes quotes and newlines`() {
        val json = GitHubIssueClient.toJson(IssueDraft(title = "a\"b", body = "line1\nline2"))
        assertTrue(json.contains("\\\""))
        assertTrue(json.contains("\\n"))
    }
}

class GitHubIssueSubmitterTest {

    @Test
    fun `public build opens browser`() {
        val submitter = GitHubIssueSubmitter(
            client = GitHubIssueClient(
                token = null,
                transport = IssueTransport { _, _, _ -> error("no") }
            )
        )
        val outcome = submitter.send("report body")
        assertEquals(GitHubSubmitResult.NoToken, outcome.result)
        assertTrue(outcome.shouldOpenBrowser)
        assertTrue(
            outcome.openUrl.contains(
                "github.com/StonedModder/orre-launcher-android/issues/new"
            )
        )
    }
}
