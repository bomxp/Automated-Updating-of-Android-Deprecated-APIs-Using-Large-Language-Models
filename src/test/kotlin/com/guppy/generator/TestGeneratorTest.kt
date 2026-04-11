package com.guppy.generator

import com.guppy.model.*
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class TestGeneratorTest {

    private lateinit var generator: TestGenerator
    private lateinit var sampleContext: ApiContext
    private lateinit var samplePatch: PatchResult

    @BeforeEach
    fun setUp() {
        generator = TestGenerator()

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
            lineContent = "resources.getColor(R.color.primary)",
            apiInfo = apiInfo
        )

        sampleContext = ApiContext(
            usage = usage,
            methodBody = "fun loadColor() { resources.getColor(R.color.primary) }",
            className = "TestActivity",
            imports = listOf("import android.content.res.Resources"),
            classBody = "class TestActivity { ... }"
        )

        samplePatch = PatchResult(
            original = "fun loadColor() { resources.getColor(R.color.primary) }",
            patched = """
                fun loadColor(): Int {
                    return if (Build.VERSION.SDK_INT >= 23) {
                        ContextCompat.getColor(context, R.color.primary)
                    } else {
                        resources.getColor(R.color.primary)
                    }
                }
            """.trimIndent(),
            explanation = "Added version check",
            hasVersionCheck = true,
            usesReplacementApi = true
        )
    }

    @Test
    fun `buildSystemPrompt contains Robolectric instructions`() {
        val prompt = generator.buildSystemPrompt()
        assertTrue(prompt.contains("Robolectric"))
        assertTrue(prompt.contains("@Config"))
        assertTrue(prompt.contains("API"))
    }

    @Test
    fun `buildUserPrompt includes deprecated API info`() {
        val prompt = generator.buildUserPrompt(sampleContext, samplePatch)
        assertTrue(prompt.contains("getColor(int)"))
        assertTrue(prompt.contains("23"))
        assertTrue(prompt.contains("ContextCompat"))
    }

    @Test
    fun `buildUserPrompt includes patched code`() {
        val prompt = generator.buildUserPrompt(sampleContext, samplePatch)
        assertTrue(prompt.contains("Build.VERSION.SDK_INT"))
    }

    @Test
    fun `buildUserPrompt includes original code`() {
        val prompt = generator.buildUserPrompt(sampleContext, samplePatch)
        assertTrue(prompt.contains("resources.getColor(R.color.primary)"))
    }

    @Test
    fun `parseTestResponse extracts test class name`() {
        val response = """
            ```kotlin
            @RunWith(RobolectricTestRunner::class)
            class TestActivityColorTest {
                @Test
                @Config(sdk = [22])
                fun testOldApi() { }

                @Test
                @Config(sdk = [23])
                fun testNewApi() { }
            }
            ```
        """.trimIndent()

        val result = generator.parseTestResponse(response, sampleContext)
        assertEquals("TestActivityColorTest", result.testClassName)
    }

    @Test
    fun `parseTestResponse sets correct API levels`() {
        val response = """
            ```kotlin
            class MyTest {
                @Test fun test() {}
            }
            ```
        """.trimIndent()

        val result = generator.parseTestResponse(response, sampleContext)
        assertEquals(22, result.oldApiLevel) // deprecatedSinceApi - 1
        assertEquals(23, result.newApiLevel) // deprecatedSinceApi
    }

    @Test
    fun `parseTestResponse uses default class name when not found`() {
        val response = """
            ```kotlin
            fun testSomething() {}
            ```
        """.trimIndent()

        val result = generator.parseTestResponse(response, sampleContext)
        assertEquals("TestActivityTest", result.testClassName) // className + "Test"
    }

    @Test
    fun `parseTestResponse extracts code from markdown block`() {
        val response = """
            Here's the test:
            ```kotlin
            class TestActivityTest {
                @Test
                fun testGetColor() {
                    assertNotNull(color)
                }
            }
            ```
            That should cover both paths.
        """.trimIndent()

        val result = generator.parseTestResponse(response, sampleContext)
        assertTrue(result.testCode.contains("assertNotNull"))
        assertFalse(result.testCode.contains("Here's the test"))
    }

    @Test
    fun `parseTestResponse old API level is at least 21`() {
        val lowApiInfo = DeprecatedApiInfo(
            className = "android.view.View",
            methodName = "setBackgroundDrawable(Drawable)",
            deprecatedSinceApi = 16,
            replacementApi = "View.setBackground(Drawable)",
            replacementSinceApi = 16
        )

        val lowContext = sampleContext.copy(
            usage = sampleContext.usage.copy(apiInfo = lowApiInfo)
        )

        val response = "```kotlin\nclass Test { @Test fun t() {} }\n```"
        val result = generator.parseTestResponse(response, lowContext)
        assertEquals(21, result.oldApiLevel) // coerced to 21 minimum
    }
}
