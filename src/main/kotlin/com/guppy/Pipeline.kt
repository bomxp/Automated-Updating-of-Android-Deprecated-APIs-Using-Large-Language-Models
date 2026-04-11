package com.guppy

import com.guppy.detector.DeprecatedApiDetector
import com.guppy.extractor.ContextExtractor
import com.guppy.generator.PatchGenerator
import com.guppy.generator.TestGenerator
import com.guppy.applier.PatchApplier
import com.guppy.model.PipelineResult
import com.guppy.refinement.IterativeRefiner
import com.guppy.report.ReportGenerator
import com.guppy.validation.MultiApiValidator
import java.io.File

class Pipeline(
    private val detector: DeprecatedApiDetector = DeprecatedApiDetector(),
    private val extractor: ContextExtractor = ContextExtractor(),
    private val patchGenerator: PatchGenerator = PatchGenerator(),
    private val testGenerator: TestGenerator = TestGenerator(),
    private val validator: MultiApiValidator = MultiApiValidator(),
    private val refiner: IterativeRefiner = IterativeRefiner(),
    private val applier: PatchApplier = PatchApplier(),
    private val reportGenerator: ReportGenerator = ReportGenerator(),
    private val enableRefinement: Boolean = true,
    private val enableAutoApply: Boolean = false,
    private val reportOutputDir: File? = null
) {

    fun run(sourceDir: File): List<PipelineResult> {
        println("=== GUPPY Pipeline Starting ===")
        println("Scanning directory: ${sourceDir.absolutePath}")

        // Step 1: Detect deprecated API usages
        println("\n[Step 1] Detecting deprecated API usages...")
        val usages = detector.detectInDirectory(sourceDir)
        println("Found ${usages.size} deprecated API usage(s)")

        if (usages.isEmpty()) {
            println("No deprecated API usages found. Pipeline complete.")
            return emptyList()
        }

        val results = mutableListOf<PipelineResult>()

        for ((index, usage) in usages.withIndex()) {
            println("\n--- Processing usage ${index + 1}/${usages.size} ---")
            println("File: ${usage.filePath}:${usage.lineNumber}")
            println("API: ${usage.apiInfo.className}.${usage.apiInfo.methodName}")

            try {
                val result = processUsage(usage)
                results.add(result)
                println("Result: ${if (result.success) "SUCCESS" else "FAILED - ${result.failureReason}"}")
            } catch (e: Exception) {
                println("Error processing usage: ${e.message}")
                results.add(
                    PipelineResult(
                        usage = usage,
                        patch = null,
                        test = null,
                        validations = emptyList(),
                        success = false,
                        failureReason = "Exception: ${e.message}"
                    )
                )
            }
        }

        // Step 7: Apply patches if auto-apply enabled
        if (enableAutoApply) {
            println("\n[Step 7] Applying patches to source files...")
            for (result in results.filter { it.success }) {
                val applyResult = applier.apply(result)
                if (applyResult.applied) {
                    println("  Applied: ${applyResult.filePath}")
                } else {
                    println("  Skipped: ${applyResult.filePath} - ${applyResult.errorMessage}")
                }
            }
        }

        // Generate report
        val report = reportGenerator.generateReport(results)
        println(reportGenerator.toConsoleOutput(report))

        if (reportOutputDir != null) {
            reportGenerator.saveReport(report, reportOutputDir)
            println("Report saved to: ${reportOutputDir.absolutePath}")
        }

        return results
    }

    internal fun processUsage(usage: com.guppy.model.DeprecatedApiUsage): PipelineResult {
        // Step 2: Extract context
        println("  [Step 2] Extracting context...")
        val context = extractor.extract(usage)

        // Step 3: Generate patch
        println("  [Step 3] Generating patch via Claude API...")
        val patch = patchGenerator.generatePatch(context)
        println("  Patch has version check: ${patch.hasVersionCheck}")
        println("  Patch uses replacement API: ${patch.usesReplacementApi}")

        // Step 4: Generate test
        println("  [Step 4] Generating test via Claude API...")
        val test = testGenerator.generateTest(context, patch)
        println("  Generated test class: ${test.testClassName}")

        // Step 5: Validate on multiple API levels
        println("  [Step 5] Validating on API levels ${test.oldApiLevel} and ${test.newApiLevel}...")
        val validations = validator.validate(test)
        val allPassed = validations.all { it.passed }

        for (v in validations) {
            println("  API ${v.apiLevel}: ${if (v.passed) "PASS" else "FAIL - ${v.errorMessage}"}")
        }

        // Step 6: Iterative refinement if validation failed
        if (!allPassed && enableRefinement) {
            println("  [Step 6] Starting iterative refinement (max ${refiner.maxIterations} iterations)...")
            val refinementResult = refiner.refine(context, patch, test, validations)
            println("  Refinement completed in ${refinementResult.iterations} iteration(s)")
            println("  Refinement success: ${refinementResult.success}")

            return PipelineResult(
                usage = usage,
                patch = refinementResult.patch,
                test = refinementResult.test,
                validations = refinementResult.validations,
                success = refinementResult.success,
                failureReason = if (!refinementResult.success) {
                    "Still failing after ${refinementResult.iterations} refinement iteration(s)"
                } else ""
            )
        }

        return PipelineResult(
            usage = usage,
            patch = patch,
            test = test,
            validations = validations,
            success = allPassed,
            failureReason = if (!allPassed) {
                val failed = validations.filter { !it.passed }
                "Validation failed on API levels: ${failed.map { it.apiLevel }}"
            } else ""
        )
    }

    private fun printSummary(results: List<PipelineResult>) {
        println("\n=== Pipeline Summary ===")
        println("Total usages processed: ${results.size}")
        println("Successful: ${results.count { it.success }}")
        println("Failed: ${results.count { !it.success }}")

        val failedResults = results.filter { !it.success }
        if (failedResults.isNotEmpty()) {
            println("\nFailed usages:")
            for (r in failedResults) {
                println("  - ${r.usage.filePath}:${r.usage.lineNumber} (${r.usage.apiInfo.methodName}): ${r.failureReason}")
            }
        }
    }
}
