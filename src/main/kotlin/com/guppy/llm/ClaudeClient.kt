package com.guppy.llm

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

class ClaudeClient(
    private val apiKey: String = System.getenv("ANTHROPIC_API_KEY") ?: "",
    private val model: String = "claude-sonnet-4-20250514",
    private val maxTokens: Int = 4096
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(60, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()

    private val json = Json { ignoreUnknownKeys = true }

    fun sendMessage(systemPrompt: String, userMessage: String): String {
        if (apiKey.isBlank()) {
            throw IllegalStateException("ANTHROPIC_API_KEY environment variable is not set")
        }

        val requestBody = buildJsonObject {
            put("model", model)
            put("max_tokens", maxTokens)
            put("system", systemPrompt)
            putJsonArray("messages") {
                addJsonObject {
                    put("role", "user")
                    put("content", userMessage)
                }
            }
        }

        val request = Request.Builder()
            .url(API_URL)
            .addHeader("x-api-key", apiKey)
            .addHeader("anthropic-version", "2023-06-01")
            .addHeader("content-type", "application/json")
            .post(requestBody.toString().toRequestBody("application/json".toMediaType()))
            .build()

        val response = client.newCall(request).execute()
        val body = response.body?.string() ?: throw RuntimeException("Empty response from Claude API")

        if (!response.isSuccessful) {
            throw RuntimeException("Claude API error ${response.code}: $body")
        }

        val jsonResponse = json.parseToJsonElement(body).jsonObject
        val content = jsonResponse["content"]?.jsonArray
            ?: throw RuntimeException("No content in response: $body")

        return content.firstOrNull()
            ?.jsonObject?.get("text")?.jsonPrimitive?.content
            ?: throw RuntimeException("No text in response content: $body")
    }

    companion object {
        private const val API_URL = "https://api.anthropic.com/v1/messages"
    }
}
