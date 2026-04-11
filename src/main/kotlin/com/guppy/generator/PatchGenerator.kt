package com.guppy.generator

import com.guppy.llm.ClaudeClient
import com.guppy.model.ApiContext
import com.guppy.model.PatchResult

class PatchGenerator(
    private val client: ClaudeClient = ClaudeClient()
) {

    fun generatePatch(context: ApiContext): PatchResult {
        val systemPrompt = buildSystemPrompt()
        val userPrompt = buildUserPrompt(context)
        val response = client.sendMessage(systemPrompt, userPrompt)
        return parsePatchResponse(response, context)
    }

    internal fun buildSystemPrompt(): String = """
        You are an expert Android developer. Your task is to update deprecated Android API usages
        to use the modern replacement API while maintaining backward compatibility.

        Rules:
        1. The updated code MUST work on BOTH old and new Android API levels.
        2. Use Build.VERSION.SDK_INT checks to branch between old and new APIs.
        3. Keep the same method signature and behavior.
        4. Only modify the minimum code necessary.
        5. Return ONLY the updated method body, no explanations outside the code blocks.

        Response format:
        ```kotlin
        // Updated code here
        ```

        EXPLANATION:
        Brief explanation of changes made.
    """.trimIndent()

    internal fun buildUserPrompt(context: ApiContext): String = """
        Update the following code that uses a deprecated Android API.

        Deprecated API: ${context.usage.apiInfo.className}.${context.usage.apiInfo.methodName}
        Deprecated since API level: ${context.usage.apiInfo.deprecatedSinceApi}
        Replacement API: ${context.usage.apiInfo.replacementApi}
        Replacement available since API level: ${context.usage.apiInfo.replacementSinceApi}

        Min SDK: ${context.minSdkVersion}
        Target SDK: ${context.targetSdkVersion}

        Current imports:
        ${context.imports.joinToString("\n")}

        Current method:
        ```
        ${context.methodBody}
        ```

        Class context:
        ```
        ${context.className}
        ```

        Please update this code to:
        1. Use the replacement API when running on API level >= ${context.usage.apiInfo.replacementSinceApi}
        2. Keep the deprecated API for older versions using Build.VERSION.SDK_INT check
        3. Add any necessary new imports
        4. Maintain the exact same behavior and method signature
    """.trimIndent()

    internal fun parsePatchResponse(response: String, context: ApiContext): PatchResult {
        val codeBlockPattern = Regex("```(?:kotlin|java)?\\s*\\n([\\s\\S]*?)\\n```")
        val codeMatch = codeBlockPattern.find(response)
        val patchedCode = codeMatch?.groupValues?.get(1)?.trim() ?: response.trim()

        val explanationStart = response.indexOf("EXPLANATION:")
        val explanation = if (explanationStart >= 0) {
            response.substring(explanationStart + "EXPLANATION:".length).trim()
        } else {
            "Replaced deprecated API with version-checked implementation"
        }

        val hasVersionCheck = patchedCode.contains("Build.VERSION.SDK_INT") ||
                patchedCode.contains("SDK_INT")
        val usesReplacement = context.usage.apiInfo.replacementApi.split(" ", ".", "(")
            .filter { it.length > 3 }
            .any { patchedCode.contains(it) }

        return PatchResult(
            original = context.methodBody,
            patched = patchedCode,
            explanation = explanation,
            hasVersionCheck = hasVersionCheck,
            usesReplacementApi = usesReplacement
        )
    }
}
