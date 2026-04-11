package com.guppy.report

import com.guppy.model.PipelineResult
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class PipelineReport(
    val totalUsages: Int,
    val successCount: Int,
    val failureCount: Int,
    val successRate: Double,
    val results: List<UsageReport>
)

@Serializable
data class UsageReport(
    val filePath: String,
    val lineNumber: Int,
    val deprecatedApi: String,
    val replacementApi: String,
    val success: Boolean,
    val hasVersionCheck: Boolean,
    val patchExplanation: String,
    val failureReason: String,
    val validationResults: List<ApiLevelResult>
)

@Serializable
data class ApiLevelResult(
    val apiLevel: Int,
    val passed: Boolean,
    val error: String = ""
)

class ReportGenerator {

    private val json = Json {
        prettyPrint = true
        encodeDefaults = true
    }

    fun generateReport(results: List<PipelineResult>): PipelineReport {
        val successCount = results.count { it.success }
        return PipelineReport(
            totalUsages = results.size,
            successCount = successCount,
            failureCount = results.size - successCount,
            successRate = if (results.isNotEmpty()) {
                successCount.toDouble() / results.size * 100
            } else 0.0,
            results = results.map { toUsageReport(it) }
        )
    }

    fun toConsoleOutput(report: PipelineReport): String {
        val sb = StringBuilder()
        sb.appendLine("=" .repeat(60))
        sb.appendLine("GUPPY Pipeline Report")
        sb.appendLine("=" .repeat(60))
        sb.appendLine()
        sb.appendLine("Summary:")
        sb.appendLine("  Total usages processed: ${report.totalUsages}")
        sb.appendLine("  Successful: ${report.successCount}")
        sb.appendLine("  Failed: ${report.failureCount}")
        sb.appendLine("  Success rate: ${"%.1f".format(report.successRate)}%")
        sb.appendLine()

        if (report.results.isNotEmpty()) {
            sb.appendLine("-".repeat(60))
            sb.appendLine("Details:")
            sb.appendLine()

            for ((index, result) in report.results.withIndex()) {
                sb.appendLine("  ${index + 1}. ${result.deprecatedApi}")
                sb.appendLine("     File: ${result.filePath}:${result.lineNumber}")
                sb.appendLine("     Status: ${if (result.success) "PASS" else "FAIL"}")
                if (result.success) {
                    sb.appendLine("     Version check: ${if (result.hasVersionCheck) "Yes" else "No"}")
                    sb.appendLine("     Explanation: ${result.patchExplanation.take(80)}")
                } else {
                    sb.appendLine("     Reason: ${result.failureReason}")
                }
                if (result.validationResults.isNotEmpty()) {
                    sb.appendLine("     Validations:")
                    for (v in result.validationResults) {
                        val status = if (v.passed) "PASS" else "FAIL"
                        sb.appendLine("       API ${v.apiLevel}: $status${if (v.error.isNotBlank()) " - ${v.error.take(50)}" else ""}")
                    }
                }
                sb.appendLine()
            }
        }

        sb.appendLine("=".repeat(60))
        return sb.toString()
    }

    fun toJsonString(report: PipelineReport): String {
        return json.encodeToString(report)
    }

    fun saveReport(report: PipelineReport, outputDir: File, format: ReportFormat = ReportFormat.BOTH) {
        outputDir.mkdirs()

        if (format == ReportFormat.JSON || format == ReportFormat.BOTH) {
            File(outputDir, "report.json").writeText(toJsonString(report))
        }
        if (format == ReportFormat.TEXT || format == ReportFormat.BOTH) {
            File(outputDir, "report.txt").writeText(toConsoleOutput(report))
        }
    }

    private fun toUsageReport(result: PipelineResult): UsageReport {
        return UsageReport(
            filePath = result.usage.filePath,
            lineNumber = result.usage.lineNumber,
            deprecatedApi = "${result.usage.apiInfo.className}.${result.usage.apiInfo.methodName}",
            replacementApi = result.usage.apiInfo.replacementApi,
            success = result.success,
            hasVersionCheck = result.patch?.hasVersionCheck ?: false,
            patchExplanation = result.patch?.explanation ?: "",
            failureReason = result.failureReason,
            validationResults = result.validations.map {
                ApiLevelResult(it.apiLevel, it.passed, it.errorMessage)
            }
        )
    }

    enum class ReportFormat { JSON, TEXT, BOTH }
}
