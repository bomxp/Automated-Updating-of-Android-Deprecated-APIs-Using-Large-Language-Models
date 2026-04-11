package com.guppy.refinement

import com.guppy.generator.PatchGenerator
import com.guppy.generator.TestGenerator
import com.guppy.llm.ClaudeClient
import com.guppy.model.*
import com.guppy.validation.MultiApiValidator

data class RefinementResult(
    val patch: PatchResult,
    val test: GeneratedTest,
    val validations: List<ValidationResult>,
    val iterations: Int,
    val success: Boolean,
    val history: List<RefinementIteration>
)

data class RefinementIteration(
    val iteration: Int,
    val action: RefinementAction,
    val analysis: FailureAnalysis,
    val patchRefined: Boolean,
    val testRefined: Boolean,
    val validationPassed: Boolean
)

class IterativeRefiner(
    private val client: ClaudeClient = ClaudeClient(),
    private val validator: MultiApiValidator = MultiApiValidator(),
    private val analyzer: FailureAnalyzer = FailureAnalyzer(),
    val maxIterations: Int = 5
) {

    fun refine(
        context: ApiContext,
        initialPatch: PatchResult,
        initialTest: GeneratedTest,
        initialValidations: List<ValidationResult>
    ): RefinementResult {
        var currentPatch = initialPatch
        var currentTest = initialTest
        var currentValidations = initialValidations
        val history = mutableListOf<RefinementIteration>()

        for (i in 1..maxIterations) {
            val analysis = analyzer.analyze(currentPatch, currentTest, currentValidations)

            if (analysis.suggestedAction == RefinementAction.ABORT) {
                break
            }

            var patchRefined = false
            var testRefined = false

            when (analysis.suggestedAction) {
                RefinementAction.REFINE_PATCH -> {
                    currentPatch = refinePatch(context, currentPatch, analysis)
                    patchRefined = true
                }
                RefinementAction.REFINE_TEST -> {
                    currentTest = refineTest(context, currentPatch, currentTest, analysis)
                    testRefined = true
                }
                RefinementAction.REFINE_BOTH -> {
                    currentPatch = refinePatch(context, currentPatch, analysis)
                    patchRefined = true
                    currentTest = refineTest(context, currentPatch, currentTest, analysis)
                    testRefined = true
                }
                RefinementAction.ABORT -> break
            }

            currentValidations = validator.validate(currentTest)
            val passed = currentValidations.all { it.passed }

            history.add(
                RefinementIteration(
                    iteration = i,
                    action = analysis.suggestedAction,
                    analysis = analysis,
                    patchRefined = patchRefined,
                    testRefined = testRefined,
                    validationPassed = passed
                )
            )

            if (passed) {
                return RefinementResult(
                    patch = currentPatch,
                    test = currentTest,
                    validations = currentValidations,
                    iterations = i,
                    success = true,
                    history = history
                )
            }
        }

        return RefinementResult(
            patch = currentPatch,
            test = currentTest,
            validations = currentValidations,
            iterations = history.size,
            success = currentValidations.all { it.passed },
            history = history
        )
    }

    internal fun refinePatch(
        context: ApiContext,
        currentPatch: PatchResult,
        analysis: FailureAnalysis
    ): PatchResult {
        val prompt = buildPatchRefinementPrompt(context, currentPatch, analysis)
        val response = client.sendMessage(PATCH_REFINEMENT_SYSTEM, prompt)
        return parsePatchRefinement(response, currentPatch)
    }

    internal fun refineTest(
        context: ApiContext,
        currentPatch: PatchResult,
        currentTest: GeneratedTest,
        analysis: FailureAnalysis
    ): GeneratedTest {
        val prompt = buildTestRefinementPrompt(context, currentPatch, currentTest, analysis)
        val response = client.sendMessage(TEST_REFINEMENT_SYSTEM, prompt)
        return parseTestRefinement(response, currentTest)
    }

    internal fun buildPatchRefinementPrompt(
        context: ApiContext,
        patch: PatchResult,
        analysis: FailureAnalysis
    ): String = """
        The following patch for replacing a deprecated Android API has test failures.
        Please fix the patch based on the error analysis.

        Deprecated API: ${context.usage.apiInfo.className}.${context.usage.apiInfo.methodName}
        Replacement API: ${context.usage.apiInfo.replacementApi}

        Current patch:
        ```kotlin
        ${patch.patched}
        ```

        Error analysis:
        ${analysis.errorSummary}

        Failed on API levels: ${analysis.failedApiLevels.joinToString(", ")}
        Error categories: ${analysis.errorCategories.joinToString(", ")}

        Please provide a corrected patch that:
        1. Fixes the identified errors
        2. Maintains backward compatibility with Build.VERSION.SDK_INT checks
        3. Works on both old and new API levels
    """.trimIndent()

    internal fun buildTestRefinementPrompt(
        context: ApiContext,
        patch: PatchResult,
        test: GeneratedTest,
        analysis: FailureAnalysis
    ): String = """
        The following Robolectric test for an Android API update has failures.
        Please fix the test based on the error analysis.

        Patched code:
        ```kotlin
        ${patch.patched}
        ```

        Current test:
        ```kotlin
        ${test.testCode}
        ```

        Error analysis:
        ${analysis.errorSummary}

        Failed on API levels: ${analysis.failedApiLevels.joinToString(", ")}

        Please provide a corrected test that:
        1. Has correct assertions matching the patched code behavior
        2. Tests both old API level (${test.oldApiLevel}) and new API level (${test.newApiLevel})
        3. Uses @Config(sdk = [level]) annotations correctly
    """.trimIndent()

    internal fun parsePatchRefinement(response: String, previous: PatchResult): PatchResult {
        val codeBlockPattern = Regex("```(?:kotlin|java)?\\s*\\n([\\s\\S]*?)\\n```")
        val codeMatch = codeBlockPattern.find(response)
        val patchedCode = codeMatch?.groupValues?.get(1)?.trim() ?: response.trim()

        return PatchResult(
            original = previous.original,
            patched = patchedCode,
            explanation = "Refined: ${previous.explanation}",
            hasVersionCheck = patchedCode.contains("Build.VERSION.SDK_INT") || patchedCode.contains("SDK_INT"),
            usesReplacementApi = previous.usesReplacementApi
        )
    }

    internal fun parseTestRefinement(response: String, previous: GeneratedTest): GeneratedTest {
        val codeBlockPattern = Regex("```(?:kotlin|java)?\\s*\\n([\\s\\S]*?)\\n```")
        val codeMatch = codeBlockPattern.find(response)
        val testCode = codeMatch?.groupValues?.get(1)?.trim() ?: response.trim()

        return GeneratedTest(
            testCode = testCode,
            testClassName = previous.testClassName,
            oldApiLevel = previous.oldApiLevel,
            newApiLevel = previous.newApiLevel
        )
    }

    companion object {
        private const val PATCH_REFINEMENT_SYSTEM = """
You are an expert Android developer. A patch for replacing a deprecated API has test failures.
Fix the patch so it passes tests on both old and new API levels.
Return ONLY the corrected code in a kotlin code block."""

        private const val TEST_REFINEMENT_SYSTEM = """
You are an expert Android test engineer. A Robolectric test has failures.
Fix the test so it correctly validates the patched code on both API levels.
Return ONLY the corrected test class in a kotlin code block."""
    }
}
