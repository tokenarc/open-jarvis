package com.openjarvis.bridge

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SocketServerTest {

    private fun testContext(): Context = ApplicationProvider.getApplicationContext()

    private fun createTestServer(): SocketServer {
        val ctx = testContext()
        return SocketServer(
            ctx,
            TestAgentCore(ctx),
            TestGraphifyRepo(ctx)
        )
    }

    @Test
    fun `parseRequest with valid JSON returns command and requestId`() {
        val server = createTestServer()
        val result = server.parseRequest("""{"cmd":"open chrome","requestId":"abc123"}""")

        assertNotNull(result)
        assertEquals("abc123", result?.first)
        assertEquals("open chrome", result?.second)
    }

    @Test
    fun `parseRequest with missing cmd returns null`() {
        val server = createTestServer()
        val result = server.parseRequest("""{"requestId":"abc123"}""")

        assertNull(result)
    }

    @Test
    fun `parseRequest with invalid JSON returns null`() {
        val server = createTestServer()
        val result = server.parseRequest("not json")

        assertNull(result)
    }

    @Test
    fun `parseRequest with empty requestId uses empty string`() {
        val server = createTestServer()
        val result = server.parseRequest("""{"cmd":"status"}""")

        assertNotNull(result)
        assertEquals("", result?.first)
        assertEquals("status", result?.second)
    }

    @Test
    fun `escapeJson escapes special characters`() {
        val server = createTestServer()

        val input = "hello\nworld\"test\tvalue"
        val escaped = server.escapeJson(input)

        assertTrue(escaped.contains("\\n"))
        assertTrue(escaped.contains("\\\""))
        assertTrue(escaped.contains("\\t"))
    }

    @Test
    fun `createErrorResponse formats correctly`() {
        val server = createTestServer()
        val response = server.createErrorResponse("req123", "test error")

        assertTrue(response.contains("req123"))
        assertTrue(response.contains("error"))
        assertTrue(response.contains("test error"))
    }

    @Test
    fun `special commands parsed correctly`() = runTest {
        val server = createTestServer()

        assertEquals("status", server.parseRequest("""{"cmd":"status","requestId":"s1"}""")?.second)
        assertEquals("history", server.parseRequest("""{"cmd":"history","requestId":"h1"}""")?.second)
        assertEquals("memory", server.parseRequest("""{"cmd":"memory","requestId":"m1"}""")?.second)
        assertEquals("providers", server.parseRequest("""{"cmd":"providers","requestId":"p1"}""")?.second)
    }

    @Test
    fun `requestId roundtrip preserved`() {
        val server = createTestServer()
        val testIds = listOf("abc123", "xyz789", "test-id-001", "")

        for (id in testIds) {
            val json = if (id.isEmpty()) {
                """{"cmd":"test"}"""
            } else {
                """{"cmd":"test","requestId":"$id"}"""
            }

            val result = server.parseRequest(json)
            assertNotNull("Failed for id: $id", result)
            assertEquals(id, result?.first)
        }
    }

    @Test
    fun `malformed JSON handled gracefully`() {
        val server = createTestServer()
        val malformedInputs = listOf("", "{", "{\"cmd\":", "null", "[][]")

        for (input in malformedInputs) {
            assertNull("Should return null for: $input", server.parseRequest(input))
        }
    }
}

class TestAgentCore(ctx: Context) : com.openjarvis.agent.AgentCore(ctx) {
    override fun getCurrentProviderName(): String = "test-provider"
}

class TestGraphifyRepo(ctx: Context) : com.openjarvis.graphify.GraphifyRepository(ctx) {
    override suspend fun getRecentTasks(limit: Int): List<com.openjarvis.graphify.nodes.TaskNode> = emptyList()
    override suspend fun getProviderStats(): List<ProviderStats> = emptyList()
    override fun buildMemoryContext(command: String): String = "test context"
}