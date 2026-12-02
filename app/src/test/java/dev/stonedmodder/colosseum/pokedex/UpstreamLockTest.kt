package dev.stonedmodder.colosseum.pokedex

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.security.MessageDigest

/**
 * Proves the vendored upstream parsers are still the ones the desktop launcher ships.
 *
 * The six modules in `web/upstream/` are byte-for-byte copies of `chasem-dev/colosseum-launcher`
 * @ 78a970f. That
 * is the whole argument for reusing them instead of rewriting 1,500 lines of HSD parsing in
 * Kotlin, so it has to be checked by CI and not by trust: any edit to a copy — a "quick fix", a
 * stray formatting pass — fails here, and `web/scripts/verify-upstream.sh` fails the same way for
 * the Node side.
 *
 * The three.js copies are checked too, because they are the other thing the stage ships that we
 * did not write: `app/src/main/assets/pokedex/three.*.js`, straight out of the pinned package.
 */
class UpstreamLockTest {

    @Test
    fun `the lock names the upstream commit and every vendored file`() {
        val lock = readLock()
        val text = lock.readText()

        assertTrue("the lock should pin commit 78a970f", text.contains("\"commit\": \"78a970fb385adaf485e320f8aae733f4dccb1bd9\""))

        val hashes = hashes(text)
        val upstream = hashes.keys.filterNot { it.startsWith("three.") }.sorted()
        assertEquals(
            "every vendored module must be listed in web/upstream-lock.json",
            listOf("disc.js", "fsys.js", "gx-texture.js", "hsd-model.js", "model-rig.js", "pokedex.js"),
            upstream
        )
        val three = hashes.keys.filter { it.startsWith("three.") }.sorted()
        assertEquals(listOf("three.core.js", "three.module.js"), three)
    }

    @Test
    fun `every vendored copy matches its recorded hash`() {
        val hashes = hashes(readLock().readText())
        assertTrue(hashes.isNotEmpty())
        hashes.forEach { (name, expected) ->
            val file = if (name.startsWith("three.")) asset("pokedex/$name") else repoFile("web/upstream/$name")
            assertTrue("${file.path} is missing", file.isFile)
            assertEquals("$name does not match web/upstream-lock.json", expected, sha256(file))
        }
    }

    @Test
    fun `the shipped bundle exists and imports three relatively`() {
        val bundle = asset("pokedex/pokedex-stage.js")
        assertTrue("app/src/main/assets/pokedex/pokedex-stage.js is missing — run `npm --prefix web run build`", bundle.isFile)
        assertTrue("the bundle looks empty", bundle.length() > 50_000)

        val source = bundle.readText()
        assertTrue(
            "the bundle must import three from ./three.module.js so the asset folder stays self-contained",
            source.contains("from \"./three.module.js\"") || source.contains("from './three.module.js'")
        )
        assertTrue(
            "the bundle still imports a node: builtin — the esbuild shim plugin did not apply",
            !source.contains("node:fs") && !source.contains("node:zlib") && !source.contains("node:path")
        )
        assertTrue("the bridge object must still be called ColoHost", source.contains("ColoHost"))
    }

    @Test
    fun `the asset folder holds the page, styles and three`() {
        for (name in listOf("index.html", "pokedex-stage.css", "pokedex-stage.js", "three.module.js", "three.core.js")) {
            val file = asset("pokedex/$name")
            assertTrue("app/src/main/assets/pokedex/$name is missing", file.isFile)
            assertTrue("$name is empty", file.length() > 0)
        }
        val html = asset("pokedex/index.html").readText()
        assertTrue("index.html must load the bundle", html.contains("pokedex-stage.js"))
        assertTrue("index.html must load the stylesheet", html.contains("pokedex-stage.css"))
        assertTrue("the stage canvas must keep its contract id", html.contains("id=\"stage\""))
    }

    // --- Plumbing ---------------------------------------------------------------------------

    private fun hashes(lockText: String): Map<String, String> =
        Regex("\"([A-Za-z0-9._-]+\\.js)\"\\s*:\\s*\"([0-9a-f]{64})\"")
            .findAll(lockText)
            .associate { it.groupValues[1] to it.groupValues[2] }

    private fun readLock(): File {
        val lock = repoFile("web/upstream-lock.json")
        if (!lock.isFile) fail("web/upstream-lock.json is missing (looked from ${File("").absolutePath})")
        return lock
    }

    /** Walk up to the Gradle root, so the test works from `app/`, the repo root or an IDE. */
    private fun repoRoot(): File {
        var directory: File? = File("").absoluteFile
        while (directory != null) {
            if (File(directory, "settings.gradle.kts").isFile) return directory
            directory = directory.parentFile
        }
        fail("could not find the Gradle root above ${File("").absolutePath}")
        error("unreachable")
    }

    private fun repoFile(relative: String): File = File(repoRoot(), relative)

    private fun asset(relative: String): File = File(repoRoot(), "app/src/main/assets/$relative")

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { stream ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = stream.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
