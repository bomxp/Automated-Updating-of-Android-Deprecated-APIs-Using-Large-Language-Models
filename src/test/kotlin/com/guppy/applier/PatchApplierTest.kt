package com.guppy.applier

import com.guppy.model.*
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class PatchApplierTest {

    private lateinit var applier: PatchApplier

    private val sampleApiInfo = DeprecatedApiInfo(
        className = "android.content.res.Resources",
        methodName = "getColor(int)",
        deprecatedSinceApi = 23,
        replacementApi = "ContextCompat.getColor(Context, int)",
        replacementSinceApi = 23
    )

    @BeforeEach
    fun setUp() {
        applier = PatchApplier(createBackup = true)
    }

    @Test
    fun `apply patches source file successfully`(@TempDir tempDir: File) {
        val sourceFile = File(tempDir, "Test.kt")
        val original = "val color = resources.getColor(R.color.primary)"
        sourceFile.writeText("""
            class Test {
                fun loadColor() {
                    $original
                }
            }
        """.trimIndent())

        val patch = PatchResult(
            original = original,
            patched = """if (Build.VERSION.SDK_INT >= 23) {
    ContextCompat.getColor(context, R.color.primary)
} else {
    resources.getColor(R.color.primary)
}""",
            explanation = "test",
            hasVersionCheck = true,
            usesReplacementApi = true
        )

        val usage = DeprecatedApiUsage(
            filePath = sourceFile.absolutePath,
            lineNumber = 3,
            lineContent = original,
            apiInfo = sampleApiInfo
        )

        val pipelineResult = PipelineResult(
            usage = usage,
            patch = patch,
            test = null,
            validations = emptyList(),
            success = true
        )

        val result = applier.apply(pipelineResult)
        assertTrue(result.applied)
        assertNotNull(result.backupPath)

        val newContent = sourceFile.readText()
        assertTrue(newContent.contains("Build.VERSION.SDK_INT"))
        assertTrue(newContent.contains("ContextCompat.getColor"))
    }

    @Test
    fun `apply skips when patch is null`(@TempDir tempDir: File) {
        val usage = DeprecatedApiUsage(
            filePath = "/test.kt",
            lineNumber = 1,
            lineContent = "test",
            apiInfo = sampleApiInfo
        )

        val result = applier.apply(PipelineResult(
            usage = usage,
            patch = null,
            test = null,
            validations = emptyList(),
            success = false,
            failureReason = "no patch"
        ))

        assertFalse(result.applied)
        assertTrue(result.errorMessage.contains("No patch"))
    }

    @Test
    fun `apply skips when pipeline failed`(@TempDir tempDir: File) {
        val usage = DeprecatedApiUsage(
            filePath = "/test.kt",
            lineNumber = 1,
            lineContent = "test",
            apiInfo = sampleApiInfo
        )

        val result = applier.apply(PipelineResult(
            usage = usage,
            patch = PatchResult("old", "new", "test", true, true),
            test = null,
            validations = emptyList(),
            success = false,
            failureReason = "validation failed"
        ))

        assertFalse(result.applied)
        assertTrue(result.errorMessage.contains("failure"))
    }

    @Test
    fun `apply returns error for non-existent file`() {
        val result = applier.applyPatch(
            "/nonexistent/file.kt",
            PatchResult("old", "new", "test", true, true)
        )

        assertFalse(result.applied)
        assertTrue(result.errorMessage.contains("not found"))
    }

    @Test
    fun `apply creates backup when enabled`(@TempDir tempDir: File) {
        val sourceFile = File(tempDir, "Test.kt")
        val originalContent = "val x = oldApi()"
        sourceFile.writeText(originalContent)

        applier.applyPatch(
            sourceFile.absolutePath,
            PatchResult(originalContent, "val x = newApi()", "test", true, true)
        )

        val backup = File("${sourceFile.absolutePath}.bak")
        assertTrue(backup.exists())
        assertEquals(originalContent, backup.readText())
    }

    @Test
    fun `apply skips backup when disabled`(@TempDir tempDir: File) {
        val noBkApplier = PatchApplier(createBackup = false)
        val sourceFile = File(tempDir, "Test.kt")
        sourceFile.writeText("val x = oldApi()")

        val result = noBkApplier.applyPatch(
            sourceFile.absolutePath,
            PatchResult("val x = oldApi()", "val x = newApi()", "test", true, true)
        )

        assertTrue(result.applied)
        assertNull(result.backupPath)
    }

    @Test
    fun `restore reverts file from backup`(@TempDir tempDir: File) {
        val sourceFile = File(tempDir, "Test.kt")
        sourceFile.writeText("original content")

        val result = applier.applyPatch(
            sourceFile.absolutePath,
            PatchResult("original content", "new content", "test", true, true)
        )

        assertEquals("new content", sourceFile.readText())

        val restored = applier.restore(result)
        assertTrue(restored)
        assertEquals("original content", sourceFile.readText())
    }

    @Test
    fun `restore returns false when no backup`() {
        val result = ApplyResult(filePath = "/test.kt", applied = true, backupPath = null)
        assertFalse(applier.restore(result))
    }

    @Test
    fun `normalizeWhitespace strips indentation and compresses spaces`() {
        val text = """
              val x = foo()
              val y = bar()
        """.trimIndent()

        val normalized = applier.normalizeWhitespace(text)
        assertFalse(normalized.contains("  "))
    }

    @Test
    fun `replacePreservingIndent maintains file indentation`(@TempDir tempDir: File) {
        val content = """
            class Test {
                fun method() {
                    val x = oldApi()
                }
            }
        """.trimIndent()

        val result = applier.replacePreservingIndent(
            content,
            "val x = oldApi()",
            "val x = newApi()"
        )

        assertTrue(result.contains("newApi"))
        // Check that the replacement is indented properly
        val replacedLine = result.lines().find { it.contains("newApi") }
        assertNotNull(replacedLine)
        assertTrue(replacedLine!!.startsWith("    "), "Should preserve 4-space indent")
    }

    @Test
    fun `tryLineByLineReplace finds and replaces key line`(@TempDir tempDir: File) {
        val content = """
            class Test {
                fun method() {
                    val color = resources.getColor(R.color.primary)
                }
            }
        """.trimIndent()

        val result = applier.tryLineByLineReplace(
            content,
            "val color = resources.getColor(R.color.primary)",
            "val color = ContextCompat.getColor(context, R.color.primary)"
        )

        assertNotNull(result)
        assertTrue(result!!.contains("ContextCompat.getColor"))
    }

    @Test
    fun `tryLineByLineReplace returns null when line not found`() {
        val result = applier.tryLineByLineReplace(
            "class Test { }",
            "nonexistent line",
            "replacement"
        )
        assertNull(result)
    }
}
