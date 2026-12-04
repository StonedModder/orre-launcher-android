package dev.stonedmodder.colosseum.core.report

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The send path, tested without a network.
 *
 * These cover the two things that would silently break the feature for a player: the request being
 * shaped so the destination rejects it, and a failure being reported as success.
 */
class ReportSenderTest {

    private fun sender(
        endpoint: String? = "https://example.test/hook",
        transport: ReportTransport
    ) = ReportSender(endpoint = endpoint, transport = transport)

    @Test
    fun `no endpoint means NotConfigured and no request`() {
        var called = false
        val result = sender(endpoint = null, transport = ReportTransport { _, _, _ ->
            called = true
            ReportResponse(200, "")
        }).send("report", "summary")
        assertEquals(ReportSendResult.NotConfigured, result)
        assertFalse(called)
    }

    @Test
    fun `blank endpoint counts as absent`() {
        val result = sender(endpoint = "   ", transport = ReportTransport { _, _, _ ->
            ReportResponse(200, "")
        }).send("report", "summary")
        assertEquals(ReportSendResult.NotConfigured, result)
    }

    @Test
    fun `2xx is Sent`() {
        val result = sender(transport = ReportTransport { _, _, _ -> ReportResponse(204, "") })
            .send("report", "summary")
        assertEquals(ReportSendResult.Sent, result)
        assertTrue(result.succeeded)
    }

    @Test
    fun `429 is Throttled not a generic failure`() {
        val result = sender(transport = ReportTransport { _, _, _ -> ReportResponse(429, "slow down") })
            .send("report", "summary")
        assertEquals(ReportSendResult.Throttled, result)
        assertFalse(result.succeeded)
    }

    @Test
    fun `4xx carries the server's own reason`() {
        val result = sender(transport = ReportTransport { _, _, _ ->
            ReportResponse(400, "{\"message\":\"Invalid Form Body\"}")
        }).send("report", "summary")
        assertTrue(result is ReportSendResult.Rejected)
        assertTrue(result.message.contains("Invalid Form Body"))
    }

    @Test
    fun `5xx is Failed with the status`() {
        val result = sender(transport = ReportTransport { _, _, _ -> ReportResponse(503, "down") })
            .send("report", "summary")
        assertTrue(result is ReportSendResult.Failed)
        assertEquals(503, (result as ReportSendResult.Failed).status)
    }

    @Test
    fun `io failure is Unreachable, never success`() {
        val result = sender(transport = ReportTransport { _, _, _ ->
            throw IOException("no route to host")
        }).send("report", "summary")
        assertTrue(result is ReportSendResult.Unreachable)
        assertTrue(result.message.contains("no route to host"))
        assertFalse(result.succeeded)
    }

    @Test
    fun `request is multipart and carries the report as a file`() {
        var contentType = ""
        var body = ByteArray(0)
        sender(transport = ReportTransport { _, type, bytes ->
            contentType = type
            body = bytes
            ReportResponse(200, "")
        }).send("hello report", "summary line", filename = "orre-diagnostics-0.0.4.txt")

        assertTrue(contentType.startsWith("multipart/form-data; boundary="))
        val boundary = contentType.substringAfter("boundary=")
        val text = body.toString(Charsets.UTF_8)
        assertTrue(text.startsWith("--$boundary"))
        assertTrue(text.trimEnd().endsWith("--$boundary--"))
        assertTrue(text.contains("name=\"payload_json\""))
        assertTrue(text.contains("name=\"files[0]\"; filename=\"orre-diagnostics-0.0.4.txt\""))
        assertTrue(text.contains("hello report"))
        assertTrue(text.contains("summary line"))
    }

    @Test
    fun `payload disables mentions so a log cannot ping a server`() {
        val payload = sender(transport = ReportTransport { _, _, _ -> ReportResponse(200, "") })
            .buildPayload("@everyone crashed", 0L)
        assertTrue(payload.contains("\"allowed_mentions\":{\"parse\":[]}"))
        // The literal text still travels; only the mention parsing is disabled.
        assertTrue(payload.contains("@everyone crashed"))
    }

    @Test
    fun `payload quotes are escaped so the json stays valid`() {
        val payload = sender(transport = ReportTransport { _, _, _ -> ReportResponse(200, "") })
            .buildPayload("a \"quoted\" summary", 0L)
        assertTrue(payload.contains("\\\"quoted\\\""))
    }

    @Test
    fun `filename cannot break out of its header`() {
        var body = ByteArray(0)
        sender(transport = ReportTransport { _, _, bytes ->
            body = bytes
            ReportResponse(200, "")
        }).send("x", "s", filename = "bad\"\r\nname.txt")
        val text = body.toString(Charsets.UTF_8)
        assertFalse(text.contains("bad\"\r\nname.txt"))
        assertTrue(text.contains("filename=\"badname.txt\""))
    }

    @Test
    fun `long reports are not truncated`() {
        val big = "line of log text\n".repeat(2_000)
        var body = ByteArray(0)
        sender(transport = ReportTransport { _, _, bytes ->
            body = bytes
            ReportResponse(200, "")
        }).send(big, "s")
        assertTrue(body.toString(Charsets.UTF_8).contains(big))
    }
}
