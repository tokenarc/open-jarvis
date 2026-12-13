package com.openjarvis.llm.providers

import com.openjarvis.llm.HttpClient
import com.openjarvis.llm.LLMProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

/**
 * Routes LLM completions through the Open Jarvis secure backend proxy so that
 * provider API keys (OpenAI/Gemini/Groq/etc.) stay server-side and never ship in the APK.
 */
class BackendLlmProvider(
    override val baseUrl: String,
    private val clientAuthToken: String = "",
    private val preferredModel: String = ""
) : LLMProvider {

    override val name: String = "Open Jarvis Backend"

    override suspend fun complete(
        systemPrompt: String,
        userMessage: String
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanBase = baseUrl.trim().trimEnd('/')
            if (cleanBase.isBlank()) {
                throw IllegalStateException("Backend URL is not configured")
            }

            val requestBody = JSONObject().apply {
                put("systemPrompt", systemPrompt)
                put("userMessage", userMessage)
                if (preferredModel.isNotBlank()) {
                    put("model", preferredModel)
                }
            }.toString()

            val builder = Request.Builder()
                .url("$cleanBase/api/llm/complete")
                .addHeader("Content-Type", "application/json")
                .post(requestBody.toRequestBody("application/json".toMediaType()))

            if (clientAuthToken.isNotBlank()) {
                builder.addHeader("Authorization", "Bearer $clientAuthToken")
                builder.addHeader("X-Client-Token", clientAuthToken)
            }

            HttpClient.client.newCall(builder.build()).execute().use { response ->
                val body = response.body?.string() ?: throw Exception("Empty response from backend")
                if (!response.isSuccessful) {
                    val err = runCatching { JSONObject(body).optString("error") }.getOrNull()
                    throw Exception(
                        if (!err.isNullOrBlank()) "Backend (${response.code}): $err"
                        else "Backend HTTP ${response.code}"
                    )
                }
                val json = JSONObject(body)
                json.optString("content").ifBlank {
                    json.optString("reply").ifBlank {
                        throw Exception("Missing content in backend response")
                    }
                }
            }
        }
    }

    override suspend fun testConnection(): Result<Long> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanBase = baseUrl.trim().trimEnd('/')
            if (cleanBase.isBlank()) {
                throw IllegalStateException("Backend URL is not configured")
            }
            val start = System.currentTimeMillis()
            val builder = Request.Builder()
                .url("$cleanBase/health")
                .get()

            if (clientAuthToken.isNotBlank()) {
                builder.addHeader("Authorization", "Bearer $clientAuthToken")
                builder.addHeader("X-Client-Token", clientAuthToken)
            }

            HttpClient.client.newCall(builder.build()).execute().use { response ->
                if (!response.isSuccessful) {
                    throw Exception("Backend health check failed: HTTP ${response.code}")
                }
            }
            System.currentTimeMillis() - start
        }
    }
}
