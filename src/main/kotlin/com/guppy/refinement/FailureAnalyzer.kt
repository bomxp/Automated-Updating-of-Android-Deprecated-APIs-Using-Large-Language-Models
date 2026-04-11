package com.guppy.refinement

import com.guppy.model.PatchResult
import com.guppy.model.GeneratedTest
import com.guppy.model.ValidationResult

data class FailureAnalysis(
    val failedApiLevels: List<Int>,
    val errorCategories: List<ErrorCategory>,
    val suggestedAction: RefinementAction,
    val errorSummary: String
)

enum class ErrorCategory {
    COMPILATION_ERROR,
    TEST_ASSERTION_FAILURE,
    RUNTIME_EXCEPTION,
    MISSING_IMPORT,
    VERSION_CHECK_MISSING,
    API_NOT_FOUND,
    UNKNOWN
}

enum class RefinementAction {
    REFINE_PATCH,
    REFINE_TEST,
    REFINE_BOTH,
    ABORT
}

class FailureAnalyzer {

    fun analyze(
        patch: PatchResult,
        test: GeneratedTest,
        validations: List<ValidationResult>
    ): FailureAnalysis {
        val failures = validations.filter { !it.passed }
        if (failures.isEmpty()) {
            return FailureAnalysis(
                failedApiLevels = emptyList(),
                errorCategories = emptyList(),
                suggestedAction = RefinementAction.ABORT,
                errorSummary = "No failures to analyze"
            )
        }

        val failedLevels = failures.map { it.apiLevel }
        val categories = failures.flatMap { categorizeErrors(it) }.distinct()
        val action = determineAction(categories, patch, failures)
        val summary = buildErrorSummary(failures, categories)

        return FailureAnalysis(
            failedApiLevels = failedLevels,
            errorCategories = categories,
            suggestedAction = action,
            errorSummary = summary
        )
    }

    internal fun categorizeErrors(validation: ValidationResult): List<ErrorCategory> {
        val categories = mutableListOf<ErrorCategory>()
        val error = validation.errorMessage + " " + validation.testOutput

        if (error.contains("cannot find symbol") || error.contains("Unresolved reference") ||
            error.contains("not found") || error.contains("does not exist")
        ) {
            categories.add(ErrorCategory.API_NOT_FOUND)
        }
        if (error.contains("import") && (error.contains("cannot") || error.contains("unresolved"))) {
            categories.add(ErrorCategory.MISSING_IMPORT)
        }
        if (error.contains("compilation") || error.contains("compile") ||
            error.contains("syntax error") || error.contains("expecting")
        ) {
            categories.add(ErrorCategory.COMPILATION_ERROR)
        }
        if (error.contains("AssertionError") || error.contains("assertion") ||
            error.contains("expected") || error.contains("assert")
        ) {
            categories.add(ErrorCategory.TEST_ASSERTION_FAILURE)
        }
        if (error.contains("Exception") || error.contains("NullPointerException") ||
            error.contains("RuntimeException") || error.contains("IllegalState")
        ) {
            categories.add(ErrorCategory.RUNTIME_EXCEPTION)
        }
        if (categories.isEmpty()) {
            categories.add(ErrorCategory.UNKNOWN)
        }

        return categories
    }

    internal fun determineAction(
        categories: List<ErrorCategory>,
        patch: PatchResult,
        failures: List<ValidationResult>
    ): RefinementAction {
        // If patch doesn't have version check but should, refine patch
        if (!patch.hasVersionCheck) {
            return RefinementAction.REFINE_PATCH
        }

        // Compilation errors usually mean the patch or test has syntax issues
        if (ErrorCategory.COMPILATION_ERROR in categories || ErrorCategory.MISSING_IMPORT in categories) {
            return RefinementAction.REFINE_BOTH
        }

        // Test assertion failures usually mean the test expectations are wrong
        if (ErrorCategory.TEST_ASSERTION_FAILURE in categories && categories.size == 1) {
            return RefinementAction.REFINE_TEST
        }

        // API not found means the patch references non-existent API
        if (ErrorCategory.API_NOT_FOUND in categories) {
            return RefinementAction.REFINE_PATCH
        }

        // Runtime exceptions could be either
        if (ErrorCategory.RUNTIME_EXCEPTION in categories) {
            return RefinementAction.REFINE_PATCH
        }

        // Failed on old API only → likely patch broke backward compat
        val failedOnOldOnly = failures.all { it.apiLevel < 23 }
        if (failedOnOldOnly) {
            return RefinementAction.REFINE_PATCH
        }

        return RefinementAction.REFINE_BOTH
    }

    internal fun buildErrorSummary(
        failures: List<ValidationResult>,
        categories: List<ErrorCategory>
    ): String {
        val parts = mutableListOf<String>()
        parts.add("Failed on API levels: ${failures.map { it.apiLevel }.joinToString(", ")}")
        parts.add("Error categories: ${categories.joinToString(", ") { it.name }}")
        for (f in failures) {
            if (f.errorMessage.isNotBlank()) {
                parts.add("API ${f.apiLevel}: ${f.errorMessage.take(200)}")
            }
        }
        return parts.joinToString("\n")
    }
}
