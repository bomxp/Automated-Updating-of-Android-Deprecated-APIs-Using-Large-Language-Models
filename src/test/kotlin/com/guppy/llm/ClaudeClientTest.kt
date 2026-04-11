package com.guppy.llm

import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class ClaudeClientTest {

    private lateinit var server: MockWebServer

    @BeforeEach
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @AfterEach
    fun tearDown() {
        server.shutdown()
    }

    private fun createClient(): ClaudeClient {
        return ClaudeClient(
            apiKey = "test-api-key",
            baseUrl = server.url("").toString().trimEnd('/')
        )
    }

    @Test
    fun `sendMessage throws when API key is blank`() {
        val client = ClaudeClient(apiKey = "")
        assertThrows(IllegalStateException::class.java) {
            client.sendMessage("system", "user message")
        }
    }

    @Test
    fun `sendMessage parses successful response`() {
        server.enqueue(MockResponse()
            .setResponseCode(200)
            .setBody("""
                {
                    "content": [{"type": "text", "text": "Hello from Claude"}],
                    "model": "claude-sonnet-4-20250514",
                    "role": "assistant"
                }
            """.trimIndent())
            .addHeader("Content-Type", "application/json"))

        val client = createClient()
        val result = client.sendMessage("You are helpful", "Say hello")

        assertEquals("Hello from Claude", result)
    }

    @Test
    fun `sendMessage sends correct headers`() {
        server.enqueue(MockResponse()
            .setResponseCode(200)
            .setBody("""{"content": [{"type": "text", "text": "ok"}], "model": "test", "role": "assistant"}"""))

        val client = createClient()
        client.sendMessage("system", "user")

        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("test-api-key", request.getHeader("x-api-key"))
        assertEquals("2023-06-01", request.getHeader("anthropic-version"))
        assertTrue(request.getHeader("content-type")!!.startsWith("application/json"))
    }

    @Test
    fun `sendMessage sends correct request body`() {
        server.enqueue(MockResponse()
            .setResponseCode(200)
            .setBody("""{"content": [{"type": "text", "text": "ok"}], "model": "test", "role": "assistant"}"""))

        val client = createClient()
        client.sendMessage("Be helpful", "What is 2+2?")

        val request = server.takeRequest()
        val body = request.body.readUtf8()
        assertTrue(body.contains("Be helpful"))
        assertTrue(body.contains("What is 2+2?"))
        assertTrue(body.contains("\"model\""))
        assertTrue(body.contains("\"max_tokens\""))
    }

    @Test
    fun `sendMessage throws on API error response`() {
        server.enqueue(MockResponse()
            .setResponseCode(400)
            .setBody("""{"error": {"message": "Bad request"}}"""))

        val client = createClient()
        val ex = assertThrows(RuntimeException::class.java) {
            client.sendMessage("system", "user")
        }
        assertTrue(ex.message!!.contains("400"))
    }

    @Test
    fun `sendMessage throws on 500 error`() {
        server.enqueue(MockResponse()
            .setResponseCode(500)
            .setBody("""{"error": {"message": "Internal server error"}}"""))

        val client = createClient()
        assertThrows(RuntimeException::class.java) {
            client.sendMessage("system", "user")
        }
    }

    @Test
    fun `sendMessage throws on empty content array`() {
        server.enqueue(MockResponse()
            .setResponseCode(200)
            .setBody("""{"content": [], "model": "test", "role": "assistant"}"""))

        val client = createClient()
        assertThrows(RuntimeException::class.java) {
            client.sendMessage("system", "user")
        }
    }

    @Test
    fun `sendMessage throws on missing content field`() {
        server.enqueue(MockResponse()
            .setResponseCode(200)
            .setBody("""{"model": "test", "role": "assistant"}"""))

        val client = createClient()
        assertThrows(RuntimeException::class.java) {
            client.sendMessage("system", "user")
        }
    }

    @Test
    fun `sendMessage returns first text block from multi-block response`() {
        server.enqueue(MockResponse()
            .setResponseCode(200)
            .setBody("""
                {
                    "content": [
                        {"type": "text", "text": "First block"},
                        {"type": "text", "text": "Second block"}
                    ],
                    "model": "test",
                    "role": "assistant"
                }
            """.trimIndent()))

        val client = createClient()
        val result = client.sendMessage("system", "user")
        assertEquals("First block", result)
    }

    @Test
    fun `sendMessage hits correct endpoint path`() {
        server.enqueue(MockResponse()
            .setResponseCode(200)
            .setBody("""{"content": [{"type": "text", "text": "ok"}], "model": "test", "role": "assistant"}"""))

        val client = createClient()
        client.sendMessage("system", "user")

        val request = server.takeRequest()
        assertTrue(request.path!!.endsWith("/v1/messages"))
    }
}
