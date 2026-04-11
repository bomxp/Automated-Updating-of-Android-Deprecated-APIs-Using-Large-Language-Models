package com.guppy.generator

import com.guppy.llm.ClaudeClient
import com.guppy.model.ApiContext
import com.guppy.model.GeneratedTest
import com.guppy.model.PatchResult

class TestGenerator(
    private val client: ClaudeClient = ClaudeClient()
) {

    fun generateTest(context: ApiContext, patch: PatchResult): GeneratedTest {
        val systemPrompt = buildSystemPrompt()
        val userPrompt = buildUserPrompt(context, patch)
        val response = client.sendMessage(systemPrompt, userPrompt)
        return parseTestResponse(response, context)
    }

    internal fun buildSystemPrompt(): String = """
        You are an expert Android test engineer. Your task is to write Robolectric unit tests
        for Android code that has been updated to handle both old and new API levels.

        Rules:
        1. Use Robolectric's @Config(sdk = [API_LEVEL]) to test on specific API levels.
        2. Write at least 2 test methods: one for the old API level, one for the new API level.
        3. Use JUnit 4 with Robolectric test runner.
        4. Verify that the code behaves correctly on both API levels.
        5. Use assertions to check expected behavior.
        6. Return a complete, compilable test class.

        Response format:
        ```kotlin
        // Complete test class here
        ```
    """.trimIndent()

    internal fun buildUserPrompt(context: ApiContext, patch: PatchResult): String = """
        Write Robolectric tests for the following updated Android code.

        Original deprecated API: ${context.usage.apiInfo.className}.${context.usage.apiInfo.methodName}
        Deprecated since API level: ${context.usage.apiInfo.deprecatedSinceApi}
        Replacement API: ${context.usage.apiInfo.replacementApi}
        Replacement available since: ${context.usage.apiInfo.replacementSinceApi}

        Updated code (with backward compatibility):
        ```kotlin
        ${patch.patched}
        ```

        Original code:
        ```kotlin
        ${patch.original}
        ```

        Class name: ${context.className}

        Write a Robolectric test class that:
        1. Tests the method on API level ${context.usage.apiInfo.deprecatedSinceApi - 1} (before deprecation)
        2. Tests the method on API level ${context.usage.apiInfo.deprecatedSinceApi} (after deprecation)
        3. Verifies both code paths work correctly
        4. Uses @Config(sdk = [level]) for each test
    """.trimIndent()

    internal fun parseTestResponse(response: String, context: ApiContext): GeneratedTest {
        val codeBlockPattern = Regex("```(?:kotlin|java)?\\s*\\n([\\s\\S]*?)\\n```")
        val codeMatch = codeBlockPattern.find(response)
        val testCode = codeMatch?.groupValues?.get(1)?.trim() ?: response.trim()

        val classNamePattern = Regex("class\\s+(\\w+Test)")
        val classNameMatch = classNamePattern.find(testCode)
        val testClassName = classNameMatch?.groupValues?.get(1) ?: "${context.className}Test"

        val deprecatedApi = context.usage.apiInfo.deprecatedSinceApi
        return GeneratedTest(
            testCode = testCode,
            testClassName = testClassName,
            oldApiLevel = (deprecatedApi - 1).coerceAtLeast(21),
            newApiLevel = deprecatedApi
        )
    }
}
