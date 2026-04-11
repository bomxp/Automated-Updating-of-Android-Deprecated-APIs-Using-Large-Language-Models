package com.guppy

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class MainTest {

    @Test
    fun `parseArgs returns null for empty args`() {
        assertNull(parseArgs(emptyArray()))
    }

    @Test
    fun `parseArgs returns null for help flag`() {
        assertNull(parseArgs(arrayOf("--help")))
        assertNull(parseArgs(arrayOf("-h")))
    }

    @Test
    fun `parseArgs returns null for non-existent directory`() {
        assertNull(parseArgs(arrayOf("/nonexistent/path")))
    }

    @Test
    fun `parseArgs returns config for valid directory`(@TempDir tempDir: File) {
        val config = parseArgs(arrayOf(tempDir.absolutePath, "--api-key", "test-key"))
        assertNotNull(config)
        assertEquals(tempDir.absolutePath, config!!.sourceDir.absolutePath)
        assertEquals("test-key", config.apiKey)
    }

    @Test
    fun `parseArgs sets default values`(@TempDir tempDir: File) {
        val config = parseArgs(arrayOf(tempDir.absolutePath, "--api-key", "key"))!!
        assertEquals("claude-sonnet-4-20250514", config.model)
        assertTrue(config.enableRefinement)
        assertEquals(5, config.maxRefinements)
        assertFalse(config.autoApply)
        assertNull(config.reportDir)
    }

    @Test
    fun `parseArgs handles --no-refine flag`(@TempDir tempDir: File) {
        val config = parseArgs(arrayOf(tempDir.absolutePath, "--api-key", "key", "--no-refine"))!!
        assertFalse(config.enableRefinement)
    }

    @Test
    fun `parseArgs handles --auto-apply flag`(@TempDir tempDir: File) {
        val config = parseArgs(arrayOf(tempDir.absolutePath, "--api-key", "key", "--auto-apply"))!!
        assertTrue(config.autoApply)
    }

    @Test
    fun `parseArgs handles --max-refine option`(@TempDir tempDir: File) {
        val config = parseArgs(arrayOf(tempDir.absolutePath, "--api-key", "key", "--max-refine", "10"))!!
        assertEquals(10, config.maxRefinements)
    }

    @Test
    fun `parseArgs handles --model option`(@TempDir tempDir: File) {
        val config = parseArgs(arrayOf(tempDir.absolutePath, "--api-key", "key", "--model", "claude-opus-4-20250514"))!!
        assertEquals("claude-opus-4-20250514", config.model)
    }

    @Test
    fun `parseArgs handles --report-dir option`(@TempDir tempDir: File) {
        val config = parseArgs(arrayOf(tempDir.absolutePath, "--api-key", "key", "--report-dir", "/tmp/reports"))!!
        assertNotNull(config.reportDir)
        assertEquals("/tmp/reports", config.reportDir!!.path)
    }

    @Test
    fun `parseArgs handles multiple options`(@TempDir tempDir: File) {
        val config = parseArgs(arrayOf(
            tempDir.absolutePath,
            "--api-key", "my-key",
            "--model", "claude-opus-4-20250514",
            "--max-refine", "3",
            "--auto-apply",
            "--report-dir", "./output"
        ))!!

        assertEquals("my-key", config.apiKey)
        assertEquals("claude-opus-4-20250514", config.model)
        assertEquals(3, config.maxRefinements)
        assertTrue(config.autoApply)
        assertNotNull(config.reportDir)
    }

    @Test
    fun `parseArgs returns null when api key missing`(@TempDir tempDir: File) {
        // Only works if ANTHROPIC_API_KEY env var is not set
        val envKey = System.getenv("ANTHROPIC_API_KEY")
        if (envKey.isNullOrBlank()) {
            val config = parseArgs(arrayOf(tempDir.absolutePath))
            assertNull(config)
        }
    }
}
