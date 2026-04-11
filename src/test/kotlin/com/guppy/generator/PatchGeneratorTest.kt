package com.guppy.generator

import com.guppy.model.ApiContext
import com.guppy.model.DeprecatedApiInfo
import com.guppy.model.DeprecatedApiUsage
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class PatchGeneratorTest {

    private lateinit var generator: PatchGenerator
    private lateinit var sampleContext: ApiContext

    @BeforeEach
    fun setUp() {
        // Create generator without real API client for unit tests
        generator = PatchGenerator()

        val apiInfo = DeprecatedApiInfo(
            className = "android.content.res.Resources",
            methodName = "getColor(int)",
            deprecatedSinceApi = 23,
            replacementApi = "ContextCompat.getColor(Context, int)",
            replacementSinceApi = 23
        )

        val usage = DeprecatedApiUsage(
            filePath = "/test/TestActivity.kt",
            lineNumber = 10,
            lineContent = "val color = resources.getColor(R.color.primary)",
            apiInfo = apiInfo
        )

        sampleContext = ApiContext(
            usage = usage,
            methodBody = """
                fun loadColor(): Int {
                    val color = resources.getColor(R.color.primary)
                    return color
                }
            """.trimIndent(),
            className = "TestActivity",
            imports = listOf("import android.content.res.Resources"),
            classBody = "class TestActivity { ... }",
            minSdkVersion = 21,
            targetSdkVersion = 34
        )
    }

    @Test
    fun `buildSystemPrompt contains key instructions`() {
        val prompt = generator.buildSystemPrompt()
        assertTrue(prompt.contains("Build.VERSION.SDK_INT"))
        assertTrue(prompt.contains("backward compatibility"))
        assertTrue(prompt.contains("deprecated"))
    }

    @Test
    fun `buildUserPrompt includes API info`() {
        val prompt = generator.buildUserPrompt(sampleContext)
        assertTrue(prompt.contains("getColor(int)"))
        assertTrue(prompt.contains("android.content.res.Resources"))
        assertTrue(prompt.contains("23"))
        assertTrue(prompt.contains("ContextCompat.getColor"))
    }

    @Test
    fun `buildUserPrompt includes SDK versions`() {
        val prompt = generator.buildUserPrompt(sampleContext)
        assertTrue(prompt.contains("21")) // minSdk
        assertTrue(prompt.contains("34")) // targetSdk
    }

    @Test
    fun `buildUserPrompt includes method body`() {
        val prompt = generator.buildUserPrompt(sampleContext)
        assertTrue(prompt.contains("fun loadColor()"))
        assertTrue(prompt.contains("resources.getColor"))
    }

    @Test
    fun `parsePatchResponse extracts code from markdown block`() {
        val response = """
            Here's the updated code:

            ```kotlin
            fun loadColor(): Int {
                return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    ContextCompat.getColor(context, R.color.primary)
                } else {
                    resources.getColor(R.color.primary)
                }
            }
            ```

            EXPLANATION:
            Added SDK_INT check to use ContextCompat.getColor on API 23+.
        """.trimIndent()

        val result = generator.parsePatchResponse(response, sampleContext)
        assertTrue(result.patched.contains("Build.VERSION.SDK_INT"))
        assertTrue(result.hasVersionCheck)
        assertTrue(result.usesReplacementApi)
        assertTrue(result.explanation.contains("SDK_INT"))
    }

    @Test
    fun `parsePatchResponse handles response without code block`() {
        val response = """
            fun loadColor(): Int {
                return if (Build.VERSION.SDK_INT >= 23) {
                    ContextCompat.getColor(context, R.color.primary)
                } else {
                    resources.getColor(R.color.primary)
                }
            }
        """.trimIndent()

        val result = generator.parsePatchResponse(response, sampleContext)
        assertTrue(result.patched.contains("SDK_INT"))
        assertTrue(result.hasVersionCheck)
    }

    @Test
    fun `parsePatchResponse detects version check`() {
        val withCheck = """
            ```kotlin
            if (Build.VERSION.SDK_INT >= 23) { doNew() } else { doOld() }
            ```
        """.trimIndent()

        val withoutCheck = """
            ```kotlin
            doNew()
            ```
        """.trimIndent()

        val resultWith = generator.parsePatchResponse(withCheck, sampleContext)
        assertTrue(resultWith.hasVersionCheck)

        val resultWithout = generator.parsePatchResponse(withoutCheck, sampleContext)
        assertFalse(resultWithout.hasVersionCheck)
    }

    @Test
    fun `parsePatchResponse preserves original code`() {
        val response = """
            ```kotlin
            fun updated() {}
            ```
        """.trimIndent()

        val result = generator.parsePatchResponse(response, sampleContext)
        assertEquals(sampleContext.methodBody, result.original)
    }

    @Test
    fun `parsePatchResponse extracts explanation`() {
        val response = """
            ```kotlin
            fun updated() {}
            ```

            EXPLANATION:
            This is the explanation for the change.
        """.trimIndent()

        val result = generator.parsePatchResponse(response, sampleContext)
        assertTrue(result.explanation.contains("explanation for the change"))
    }

    @Test
    fun `parsePatchResponse uses default explanation when none provided`() {
        val response = """
            ```kotlin
            fun updated() {}
            ```
        """.trimIndent()

        val result = generator.parsePatchResponse(response, sampleContext)
        assertTrue(result.explanation.isNotBlank())
    }
}
