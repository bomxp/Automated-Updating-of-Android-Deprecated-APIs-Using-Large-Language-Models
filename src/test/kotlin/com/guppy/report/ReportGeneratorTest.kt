package com.guppy.report

import com.guppy.model.*
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class ReportGeneratorTest {

    private lateinit var generator: ReportGenerator

    private val sampleApiInfo = DeprecatedApiInfo(
        className = "android.content.res.Resources",
        methodName = "getColor(int)",
        deprecatedSinceApi = 23,
        replacementApi = "ContextCompat.getColor(Context, int)",
        replacementSinceApi = 23
    )

    private fun makeResult(success: Boolean, hasVersionCheck: Boolean = true): PipelineResult {
        return PipelineResult(
            usage = DeprecatedApiUsage(
                filePath = "/test/Test.kt",
                lineNumber = 10,
                lineContent = "resources.getColor(1)",
                apiInfo = sampleApiInfo
            ),
            patch = PatchResult(
                original = "resources.getColor(1)",
                patched = "ContextCompat.getColor(ctx, 1)",
                explanation = "Updated to use ContextCompat",
                hasVersionCheck = hasVersionCheck,
                usesReplacementApi = true
            ),
            test = null,
            validations = listOf(
                ValidationResult(22, success),
                ValidationResult(23, success)
            ),
            success = success,
            failureReason = if (!success) "Validation failed" else ""
        )
    }

    @BeforeEach
    fun setUp() {
        generator = ReportGenerator()
    }

    @Test
    fun `generateReport calculates correct counts`() {
        val results = listOf(
            makeResult(true),
            makeResult(true),
            makeResult(false)
        )

        val report = generator.generateReport(results)
        assertEquals(3, report.totalUsages)
        assertEquals(2, report.successCount)
        assertEquals(1, report.failureCount)
    }

    @Test
    fun `generateReport calculates success rate`() {
        val results = listOf(makeResult(true), makeResult(false))
        val report = generator.generateReport(results)
        assertEquals(50.0, report.successRate, 0.01)
    }

    @Test
    fun `generateReport handles empty results`() {
        val report = generator.generateReport(emptyList())
        assertEquals(0, report.totalUsages)
        assertEquals(0.0, report.successRate, 0.01)
    }

    @Test
    fun `generateReport maps usage details correctly`() {
        val report = generator.generateReport(listOf(makeResult(true)))
        val usage = report.results[0]

        assertEquals("/test/Test.kt", usage.filePath)
        assertEquals(10, usage.lineNumber)
        assertTrue(usage.deprecatedApi.contains("getColor"))
        assertTrue(usage.replacementApi.contains("ContextCompat"))
        assertTrue(usage.success)
        assertTrue(usage.hasVersionCheck)
    }

    @Test
    fun `toConsoleOutput contains summary section`() {
        val report = generator.generateReport(listOf(makeResult(true), makeResult(false)))
        val output = generator.toConsoleOutput(report)

        assertTrue(output.contains("GUPPY Pipeline Report"))
        assertTrue(output.contains("Total usages processed: 2"))
        assertTrue(output.contains("Successful: 1"))
        assertTrue(output.contains("Failed: 1"))
        assertTrue(output.contains("50.0%"))
    }

    @Test
    fun `toConsoleOutput shows PASS and FAIL status`() {
        val results = listOf(makeResult(true), makeResult(false))
        val report = generator.generateReport(results)
        val output = generator.toConsoleOutput(report)

        assertTrue(output.contains("Status: PASS"))
        assertTrue(output.contains("Status: FAIL"))
    }

    @Test
    fun `toConsoleOutput shows validation details`() {
        val report = generator.generateReport(listOf(makeResult(true)))
        val output = generator.toConsoleOutput(report)

        assertTrue(output.contains("API 22: PASS"))
        assertTrue(output.contains("API 23: PASS"))
    }

    @Test
    fun `toJsonString produces valid JSON`() {
        val report = generator.generateReport(listOf(makeResult(true)))
        val jsonStr = generator.toJsonString(report)

        // Verify it's parseable JSON
        val parsed = Json.parseToJsonElement(jsonStr)
        assertNotNull(parsed)
        assertTrue(jsonStr.contains("\"totalUsages\""))
        assertTrue(jsonStr.contains("\"successRate\""))
    }

    @Test
    fun `saveReport creates JSON file`(@TempDir tempDir: File) {
        val report = generator.generateReport(listOf(makeResult(true)))
        generator.saveReport(report, tempDir, ReportGenerator.ReportFormat.JSON)

        val jsonFile = File(tempDir, "report.json")
        assertTrue(jsonFile.exists())
        assertTrue(jsonFile.readText().contains("totalUsages"))

        val txtFile = File(tempDir, "report.txt")
        assertFalse(txtFile.exists())
    }

    @Test
    fun `saveReport creates text file`(@TempDir tempDir: File) {
        val report = generator.generateReport(listOf(makeResult(true)))
        generator.saveReport(report, tempDir, ReportGenerator.ReportFormat.TEXT)

        val txtFile = File(tempDir, "report.txt")
        assertTrue(txtFile.exists())
        assertTrue(txtFile.readText().contains("GUPPY Pipeline Report"))

        val jsonFile = File(tempDir, "report.json")
        assertFalse(jsonFile.exists())
    }

    @Test
    fun `saveReport creates both files`(@TempDir tempDir: File) {
        val report = generator.generateReport(listOf(makeResult(true)))
        generator.saveReport(report, tempDir, ReportGenerator.ReportFormat.BOTH)

        assertTrue(File(tempDir, "report.json").exists())
        assertTrue(File(tempDir, "report.txt").exists())
    }

    @Test
    fun `report handles result with no patch`() {
        val result = PipelineResult(
            usage = DeprecatedApiUsage(
                filePath = "/test.kt",
                lineNumber = 1,
                lineContent = "test",
                apiInfo = sampleApiInfo
            ),
            patch = null,
            test = null,
            validations = emptyList(),
            success = false,
            failureReason = "LLM error"
        )

        val report = generator.generateReport(listOf(result))
        assertEquals(1, report.failureCount)
        assertFalse(report.results[0].hasVersionCheck)
    }
}
