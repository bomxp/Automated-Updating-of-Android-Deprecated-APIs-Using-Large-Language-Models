package com.guppy.refinement

import com.guppy.model.*
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class FailureAnalyzerTest {

    private lateinit var analyzer: FailureAnalyzer

    private val samplePatch = PatchResult(
        original = "old code",
        patched = "if (Build.VERSION.SDK_INT >= 23) { newApi() } else { oldApi() }",
        explanation = "test",
        hasVersionCheck = true,
        usesReplacementApi = true
    )

    private val sampleTest = GeneratedTest(
        testCode = "class Test { @Test fun t() {} }",
        testClassName = "Test",
        oldApiLevel = 22,
        newApiLevel = 23
    )

    @BeforeEach
    fun setUp() {
        analyzer = FailureAnalyzer()
    }

    @Test
    fun `analyze returns empty analysis when all pass`() {
        val validations = listOf(
            ValidationResult(22, true),
            ValidationResult(23, true)
        )

        val analysis = analyzer.analyze(samplePatch, sampleTest, validations)
        assertTrue(analysis.failedApiLevels.isEmpty())
        assertEquals(RefinementAction.ABORT, analysis.suggestedAction)
    }

    @Test
    fun `analyze identifies failed API levels`() {
        val validations = listOf(
            ValidationResult(22, false, "FAILED"),
            ValidationResult(23, true)
        )

        val analysis = analyzer.analyze(samplePatch, sampleTest, validations)
        assertEquals(listOf(22), analysis.failedApiLevels)
    }

    @Test
    fun `categorizeErrors detects compilation errors`() {
        val validation = ValidationResult(22, false, "compilation failed: syntax error")
        val categories = analyzer.categorizeErrors(validation)
        assertTrue(ErrorCategory.COMPILATION_ERROR in categories)
    }

    @Test
    fun `categorizeErrors detects assertion failures`() {
        val validation = ValidationResult(22, false, "java.lang.AssertionError: expected true")
        val categories = analyzer.categorizeErrors(validation)
        assertTrue(ErrorCategory.TEST_ASSERTION_FAILURE in categories)
    }

    @Test
    fun `categorizeErrors detects runtime exceptions`() {
        val validation = ValidationResult(22, false, "java.lang.NullPointerException")
        val categories = analyzer.categorizeErrors(validation)
        assertTrue(ErrorCategory.RUNTIME_EXCEPTION in categories)
    }

    @Test
    fun `categorizeErrors detects missing imports`() {
        val validation = ValidationResult(22, false, "import cannot be resolved")
        val categories = analyzer.categorizeErrors(validation)
        assertTrue(ErrorCategory.MISSING_IMPORT in categories)
    }

    @Test
    fun `categorizeErrors detects API not found`() {
        val validation = ValidationResult(22, false, "Unresolved reference: getActiveNetwork")
        val categories = analyzer.categorizeErrors(validation)
        assertTrue(ErrorCategory.API_NOT_FOUND in categories)
    }

    @Test
    fun `categorizeErrors returns UNKNOWN for unrecognized errors`() {
        val validation = ValidationResult(22, false, "something weird happened")
        val categories = analyzer.categorizeErrors(validation)
        assertTrue(ErrorCategory.UNKNOWN in categories)
    }

    @Test
    fun `determineAction suggests REFINE_PATCH when no version check`() {
        val patchNoCheck = samplePatch.copy(hasVersionCheck = false)
        val action = analyzer.determineAction(
            listOf(ErrorCategory.RUNTIME_EXCEPTION),
            patchNoCheck,
            listOf(ValidationResult(22, false))
        )
        assertEquals(RefinementAction.REFINE_PATCH, action)
    }

    @Test
    fun `determineAction suggests REFINE_TEST for assertion failures only`() {
        val action = analyzer.determineAction(
            listOf(ErrorCategory.TEST_ASSERTION_FAILURE),
            samplePatch,
            listOf(ValidationResult(23, false))
        )
        assertEquals(RefinementAction.REFINE_TEST, action)
    }

    @Test
    fun `determineAction suggests REFINE_BOTH for compilation errors`() {
        val action = analyzer.determineAction(
            listOf(ErrorCategory.COMPILATION_ERROR),
            samplePatch,
            listOf(ValidationResult(22, false))
        )
        assertEquals(RefinementAction.REFINE_BOTH, action)
    }

    @Test
    fun `determineAction suggests REFINE_PATCH for API not found`() {
        val action = analyzer.determineAction(
            listOf(ErrorCategory.API_NOT_FOUND),
            samplePatch,
            listOf(ValidationResult(23, false))
        )
        assertEquals(RefinementAction.REFINE_PATCH, action)
    }

    @Test
    fun `buildErrorSummary includes API levels and categories`() {
        val failures = listOf(
            ValidationResult(22, false, "AssertionError")
        )
        val categories = listOf(ErrorCategory.TEST_ASSERTION_FAILURE)

        val summary = analyzer.buildErrorSummary(failures, categories)
        assertTrue(summary.contains("22"))
        assertTrue(summary.contains("TEST_ASSERTION_FAILURE"))
        assertTrue(summary.contains("AssertionError"))
    }

    @Test
    fun `analyze full scenario with multiple failures`() {
        val validations = listOf(
            ValidationResult(22, false, "cannot find symbol: getActiveNetwork"),
            ValidationResult(23, false, "AssertionError: expected 200 but was 404")
        )

        val analysis = analyzer.analyze(samplePatch, sampleTest, validations)
        assertEquals(2, analysis.failedApiLevels.size)
        assertTrue(analysis.errorCategories.isNotEmpty())
        assertTrue(analysis.errorSummary.isNotBlank())
    }
}
