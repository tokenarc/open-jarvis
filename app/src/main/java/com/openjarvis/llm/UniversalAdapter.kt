package com.openjarvis.llm

import android.content.Context
import com.openjarvis.llm.providers.*
import com.openjarvis.local.ModelManager
import com.openjarvis.util.SecurePrefsHelper

class UniversalAdapter(private val context: Context) {

    private val prefs = SecurePrefsHelper.get(context, "jarvis_encrypted_prefs")

    private val voicePrefs = SecurePrefsHelper.get(context, "voice_prefs")

    fun getActiveProvider(): LLMProvider = getProviderByName(getProviderName())

    fun getProviderByName(providerName: String): LLMProvider {
        val baseUrl = prefs.getString("provider_base_url", "") ?: ""
        val apiKey = prefs.getString("provider_api_key", "") ?: ""
        val model = prefs.getString("provider_model", "") ?: ""
        val backendUrl = voicePrefs.getString("backend_base_url", "") ?: ""
        val clientToken = voicePrefs.getString("client_auth_token", "") ?: ""

        return when (providerName) {
            "Open Jarvis Backend" -> BackendLlmProvider(
                baseUrl = backendUrl.ifBlank { baseUrl },
                clientAuthToken = clientToken.ifBlank { apiKey },
                preferredModel = model
            )
            "Groq" -> GroqProvider(apiKey, model.ifBlank { getDefaultModel("Groq") })
            "Google Gemini", "gemini" -> GeminiProvider(apiKey, model.ifBlank { getDefaultModel("Google Gemini") })
            "OpenRouter" -> OpenRouterProvider(apiKey, model.ifBlank { getDefaultModel("OpenRouter") })
            "Anthropic Claude" -> AnthropicProvider(apiKey, model.ifBlank { getDefaultModel("Anthropic Claude") })
            "OpenAI" -> OpenAIProvider(apiKey, model.ifBlank { getDefaultModel("OpenAI") })
            "Ollama (Local)" -> OllamaProvider(baseUrl.ifBlank { "http://localhost:11434" }, model.ifBlank { getDefaultModel("Ollama (Local)") })
            "Local (LlamaCpp)" -> {
                val mm = getModelManager(context)
                val tier = mm.getDownloadedTier() ?: ModelManager.ModelTier.MINIMUM
                LlamaProvider(mm.getModelPath(tier), tier.displayName)
            }
            "Custom" -> CustomProvider(baseUrl, apiKey, model.ifBlank { getDefaultModel("Custom") })
            else -> CustomProvider(baseUrl, apiKey, model.ifBlank { getDefaultModel("Custom") })
        }
    }

    suspend fun complete(
        systemPrompt: String,
        userMessage: String
    ): Result<String> = getActiveProvider().complete(systemPrompt, userMessage)

    suspend fun testConnection(): Result<Long> = getActiveProvider().testConnection()

    fun saveSettings(name: String, baseUrl: String, apiKey: String, model: String) {
        prefs.edit().apply {
            putString("provider_name", name)
            putString("provider_base_url", baseUrl.trim())
            putString("provider_api_key", apiKey.trim())
            putString("provider_model", model.trim())
            apply()
        }
    }

    fun getProviderName(): String = prefs.getString("provider_name", "Open Jarvis Backend") ?: "Open Jarvis Backend"
    fun getBaseUrl(): String = prefs.getString("provider_base_url", "") ?: ""
    fun getApiKey(): String = prefs.getString("provider_api_key", "") ?: ""
    fun getModel(): String = prefs.getString("provider_model", "") ?: ""

    fun getSystemPrompt(): String {
        return prefs.getString("custom_system_prompt", DEFAULT_ARABIC_SYSTEM_PROMPT)
            ?.takeIf { it.isNotBlank() }
            ?: DEFAULT_ARABIC_SYSTEM_PROMPT
    }

    fun saveSystemPrompt(prompt: String) {
        prefs.edit().putString("custom_system_prompt", prompt.trim()).apply()
    }

    fun resetSystemPrompt() {
        prefs.edit().remove("custom_system_prompt").apply()
    }

    fun getPreferredUiLanguage(): String {
        val localLang = com.openjarvis.util.LocaleHelper.getLanguage(context)
        return prefs.getString("ui_language", localLang) ?: localLang
    }

    fun setPreferredUiLanguage(langCode: String) {
        prefs.edit().putString("ui_language", langCode).apply()
        com.openjarvis.util.LocaleHelper.setLanguage(context, langCode)
    }

    fun hasAnyLlmConfiguration(): Boolean {
        val name = getProviderName()
        return when (name) {
            "Open Jarvis Backend" -> {
                val b = voicePrefs.getString("backend_base_url", "").orEmpty()
                b.isNotBlank() || getBaseUrl().isNotBlank()
            }
            "Ollama (Local)", "Local (LlamaCpp)" -> true
            "Custom" -> getBaseUrl().isNotBlank()
            else -> getApiKey().isNotBlank()
        }
    }

    companion object {
        const val DEFAULT_ARABIC_SYSTEM_PROMPT =
            "You are an intelligent personal AI assistant. Your primary language is natural Egyptian Arabic. " +
            "Understand informal Egyptian expressions, context, incomplete sentences, and natural conversational intent. " +
            "Respond clearly and naturally in Egyptian Arabic unless the user requests another language."

        private var modelManager: ModelManager? = null

        val AVAILABLE_PROVIDERS = listOf(
            "Open Jarvis Backend",
            "Groq",
            "Google Gemini",
            "OpenRouter",
            "Anthropic Claude",
            "OpenAI",
            "Ollama (Local)",
            "Local (LlamaCpp)",
            "Custom"
        )

        fun getModelManager(context: Context): ModelManager {
            return modelManager ?: synchronized(this) {
                modelManager ?: ModelManager(context.applicationContext).also { modelManager = it }
            }
        }

        fun isLocalModelLoaded(): Boolean {
            return modelManager?.state?.value is ModelManager.ModelState.Loaded
        }

        suspend fun loadLocalModel(tier: ModelManager.ModelTier): Result<Unit> {
            return modelManager?.loadModel(tier) ?: Result.failure(Exception("ModelManager not initialized"))
        }

        fun getDefaultModel(provider: String): String = when (provider) {
            "Open Jarvis Backend" -> "default"
            "Groq" -> "llama-3.3-70b-versatile"
            "Google Gemini" -> "gemini-2.0-flash"
            "OpenRouter" -> "meta-llama/llama-3.3-70b-instruct:free"
            "Anthropic Claude" -> "claude-haiku-4-20250514"
            "OpenAI" -> "gpt-4o-mini"
            "Ollama (Local)" -> "llama3"
            else -> "gpt-4o-mini"
        }
    }
}