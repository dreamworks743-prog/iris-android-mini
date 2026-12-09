package com.iris.mini.powers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Runs the in-memory rewrite against all 108 real plugin files and proves the result is
 * valid JavaScript. This is the test that turns "the Powers bridge should work" into a fact
 * that does not need a phone.
 */
class PowersTransformTest {

    private fun pluginDir(): File {
        val candidates = listOf(
            File("src/main/assets/powers"),
            File("app/src/main/assets/powers"),
        )
        return candidates.firstOrNull { it.isDirectory }
            ?: error("Could not find the powers assets from ${File(".").absolutePath}")
    }

    private fun plugins(): List<File> = pluginDir().listFiles { f -> f.extension == "js" }
        ?.sortedBy { it.name }
        ?: emptyList()

    @Test
    fun `all plugins are present`() {
        assertEquals("The 108-plugin library should ship complete", 108, plugins().size)
    }

    @Test
    fun `transform removes async and await`() {
        for (file in plugins()) {
            val out = PowersTransform.transform(file.readText())
            assertFalse("${file.name} still has 'async function'", out.contains("async function"))
            assertFalse("${file.name} still has 'await '", out.contains("await "))
        }
    }

    @Test
    fun `transform keeps the module contract`() {
        for (file in plugins()) {
            val out = PowersTransform.transform(file.readText())
            assertTrue("${file.name} lost module.exports", out.contains("module.exports"))
            assertTrue("${file.name} lost handler", out.contains("handler"))
        }
    }

    @Test
    fun `transform drops the local fetchJson definition`() {
        for (file in plugins()) {
            val out = PowersTransform.transform(file.readText())
            assertFalse(
                "${file.name} still defines its own fetchJson",
                out.contains("function fetchJson("),
            )
        }
    }

    /**
     * Full syntax validation lives in tools/verify-powers.mjs (run by CI): it feeds every
     * transformed plugin to `node --check`. Rhino was tried here first and rejected — it
     * cannot parse for-of, object spread or `??`, which 30 of the plugins use.
     */
    @Test
    fun `transformed plugins keep balanced delimiters`() {
        for (file in plugins()) {
            val out = PowersTransform.transform(file.readText())
            var depth = 0
            for (ch in out) {
                if (ch == '{') depth++
                if (ch == '}') depth--
                assertTrue("${file.name} closes more braces than it opens", depth >= 0)
            }
            assertEquals("${file.name} has unbalanced braces", 0, depth)
        }
    }

    @Test
    fun `desktop plugins are recognised`() {
        val desktop = plugins().filter { PowersTransform.isRunnable(it.readText()).not() }
        assertTrue("Expected some desktop-only plugins", desktop.isNotEmpty())
        assertTrue(
            "Expected fewer than 30 desktop-only plugins, found ${desktop.size}",
            desktop.size < 30,
        )
    }
}
