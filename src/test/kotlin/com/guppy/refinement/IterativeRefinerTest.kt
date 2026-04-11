package com.guppy.refinement

import com.guppy.model.*
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class IterativeRefinerTest {

    private lateinit var refiner: IterativeRefiner

    private val sampleApiInfo = DeprecatedApiInfo(
        className = "android.content.res.Resources",
        methodName = "getColor(int)",
        deprecatedSinceApi = 23,
        replacementApi = "ContextCompat.getColor(Context, int)",
        replacementSinceApi = 23
    )

    private val sampleContext = ApiContext(
        usage = DeprecatedApiUsage(
            filePath = "/test.kt",
            lineNumber = 10,
            lineContent = "resources.getColor(1)",
            apiInfo = sampleApiInfo
        ),
        methodBody = "fun getColor() = resources.getColor(1)",
        className = "TestClass",
        imports = listOf("import android.content.res.Resources"),
        classBody = "class TestClass { ... }"
    )

    private val samplePatch = PatchResult(
        original = "resources.getColor(1)",
        patched = "if (Build.VERSION.SDK_INT >= 23) ContextCompat.getColor(ctx, 1) else resources.getColor(1)",
        explanation = "Added version check",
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
        // Note: IterativeRefiner with default client will fail on API calls,
        // but we can test the parsing and prompt building methods
        refiner = IterativeRefiner(maxIterations = 3)
    }

    @Test
    fun `maxIterations is configurable`() {
        val refiner3 = IterativeRefiner(maxIterations = 3)
        assertEquals(3, refiner3.maxIterations)

        val refiner5 = IterativeRefiner(maxIterations = 5)
        assertEquals(5, refiner5.maxIterations)
    }

    @Test
    fun `buildPatchRefinementPrompt includes API info`() {
        val analysis = FailureAnalysis(
            failedApiLevels = listOf(22),
            errorCategories = listOf(ErrorCategory.RUNTIME_EXCEPTION),
            suggestedAction = RefinementAction.REFINE_PATCH,
            errorSummary = "NullPointerException on API 22"
        )

        val prompt = refiner.buildPatchRefinementPrompt(sampleContext, samplePatch, analysis)
        assertTrue(prompt.contains("getColor(int)"))
        assertTrue(prompt.contains("ContextCompat"))
        assertTrue(prompt.contains("NullPointerException"))
        assertTrue(prompt.contains("22"))
    }

    @Test
    fun `buildTestRefinementPrompt includes test and error info`() {
        val analysis = FailureAnalysis(
            failedApiLevels = listOf(23),
            errorCategories = listOf(ErrorCategory.TEST_ASSERTION_FAILURE),
            suggestedAction = RefinementAction.REFINE_TEST,
            errorSummary = "AssertionError: expected 0 but was 1"
        )

        val prompt = refiner.buildTestRefinementPrompt(sampleContext, samplePatch, sampleTest, analysis)
        assertTrue(prompt.contains("class Test"))
        assertTrue(prompt.contains("AssertionError"))
        assertTrue(prompt.contains("22")) // oldApiLevel
        assertTrue(prompt.contains("23")) // newApiLevel
    }

    @Test
    fun `parsePatchRefinement extracts code from response`() {
        val response = """
            Here's the fix:
            ```kotlin
            fun getColor(): Int {
                return if (Build.VERSION.SDK_INT >= 23) {
                    ContextCompat.getColor(context, R.color.primary)
                } else {
                    resources.getColor(R.color.primary)
                }
            }
            ```
        """.trimIndent()

        val result = refiner.parsePatchRefinement(response, samplePatch)
        assertTrue(result.patched.contains("Build.VERSION.SDK_INT"))
        assertTrue(result.hasVersionCheck)
        assertEquals(samplePatch.original, result.original)
        assertTrue(result.explanation.startsWith("Refined:"))
    }

    @Test
    fun `parsePatchRefinement handles response without code block`() {
        val response = "fun updated() { doStuff() }"
        val result = refiner.parsePatchRefinement(response, samplePatch)
        assertEquals("fun updated() { doStuff() }", result.patched)
    }

    @Test
    fun `parseTestRefinement extracts test code`() {
        val response = """
            ```kotlin
            @RunWith(RobolectricTestRunner::class)
            class FixedTest {
                @Test
                @Config(sdk = [22])
                fun testOldApi() {
                    assertEquals(expected, actual)
                }
            }
            ```
        """.trimIndent()

        val result = refiner.parseTestRefinement(response, sampleTest)
        assertTrue(result.testCode.contains("FixedTest"))
        assertTrue(result.testCode.contains("@Config"))
        assertEquals(sampleTest.testClassName, result.testClassName) // preserves original name
        assertEquals(22, result.oldApiLevel)
        assertEquals(23, result.newApiLevel)
    }

    @Test
    fun `parsePatchRefinement detects version check absence`() {
        val response = """
            ```kotlin
            fun getColor() = ContextCompat.getColor(context, 1)
            ```
        """.trimIndent()

        val result = refiner.parsePatchRefinement(response, samplePatch)
        assertFalse(result.hasVersionCheck)
    }

    @Test
    fun `refine returns immediately when all validations pass`() {
        val passingValidations = listOf(
            ValidationResult(22, true),
            ValidationResult(23, true)
        )

        val result = refiner.refine(sampleContext, samplePatch, sampleTest, passingValidations)
        // When all pass, analyzer returns ABORT, loop doesn't execute
        assertTrue(result.history.isEmpty())
        assertEquals(samplePatch, result.patch)
        assertEquals(sampleTest, result.test)
    }
}
