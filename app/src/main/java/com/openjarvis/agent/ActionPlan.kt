package com.openjarvis.agent

import org.json.JSONArray
import org.json.JSONObject

data class Action(
    val action: String,
    val packageName: String? = null,
    val label: String? = null,
    val text: String? = null,
    val value: String? = null,
    val hint: String? = null,
    val direction: String? = null,
    val x: Int? = null,
    val y: Int? = null,
    val distance: String? = null,
    val timeoutMs: Long = 3000L,
    val message: String? = null,
    val prompt: String? = null,
    val outputKey: String? = null,
    val description: String? = null
) {
    companion object {
        const val OPEN_APP = "open_app"
        const val TAP = "tap"
        const val TAP_COORDS = "tap_coords"
        const val TYPE = "type"
        const val CLEAR_TYPE = "clear_type"
        const val LONG_PRESS = "long_press"
        const val SWIPE = "swipe"
        const val SCROLL = "scroll"
        const val PRESS_BACK = "press_back"
        const val PRESS_HOME = "press_home"
        const val PRESS_RECENTS = "press_recents"
        const val WAIT_FOR = "wait_for"
        const val SCREENSHOT = "screenshot"
        const val READ_SCREEN = "read_screen"
        const val AI_PROMPT = "ai_prompt"
        const val EXTRACT_TEXT = "extract_text"
        const val ERROR = "error"
    }
}

data class AgentTurnPlan(
    val reply: String,
    val needsClarification: Boolean = false,
    val clarificationQuestion: String = "",
    val requiresConfirmation: Boolean = false,
    val confirmationSummary: String = "",
    val memoryUpdates: Map<String, String> = emptyMap(),
    val actions: List<Action> = emptyList()
)

sealed class AgentState {
    object Idle : AgentState()
    data class Running(val step: String) : AgentState()
    data class AwaitingConfirmation(
        val summary: String,
        val details: List<String>,
        val actions: List<Action>
    ) : AgentState()
    data class Done(val result: String) : AgentState()
    data class Error(val message: String) : AgentState()
}

object ActionJsonParser {

    fun parseTurnPlan(raw: String): AgentTurnPlan? {
        val clean = stripMarkdownFences(raw)
        if (clean.isBlank()) return null

        // Try structured object first: {"reply": "...", "actions": [...], ...}
        val objStart = clean.indexOf('{')
        val arrStart = clean.indexOf('[')

        if (objStart >= 0 && (arrStart < 0 || objStart < arrStart)) {
            val objEnd = clean.lastIndexOf('}')
            if (objEnd > objStart) {
                val slice = clean.substring(objStart, objEnd + 1)
                try {
                    val obj = JSONObject(slice)
                    val reply = obj.optString("reply", "").trim()
                    val needsClarification = obj.optBoolean("needs_clarification", false)
                    val clarificationQ = obj.optString("clarification_question", "").trim()
                    val requiresConfirm = obj.optBoolean("requires_confirmation", false)
                    val confirmSummary = obj.optString("confirmation_summary", "").trim()

                    val memMap = mutableMapOf<String, String>()
                    val memArr = obj.optJSONArray("memory_updates")
                    if (memArr != null) {
                        for (i in 0 until memArr.length()) {
                            val m = memArr.optJSONObject(i) ?: continue
                            val k = m.optString("key", "").trim()
                            val v = m.optString("value", "").trim()
                            if (k.isNotBlank() && v.isNotBlank()) memMap[k] = v
                        }
                    }

                    val actionsArr = obj.optJSONArray("actions")
                    val actions = if (actionsArr != null) parseActionsArray(actionsArr) else emptyList()

                    // Single-action JSON object fallback (e.g. {"action": "open_app", ...})
                    if (reply.isBlank() && obj.has("action")) {
                        val single = parseActionObject(obj)
                        return AgentTurnPlan(
                            reply = "",
                            actions = listOf(single)
                        )
                    }

                    return AgentTurnPlan(
                        reply = if (needsClarification && clarificationQ.isNotBlank()) clarificationQ else reply,
                        needsClarification = needsClarification,
                        clarificationQuestion = clarificationQ,
                        requiresConfirmation = requiresConfirm,
                        confirmationSummary = confirmSummary,
                        memoryUpdates = memMap,
                        actions = actions
                    )
                } catch (_: Exception) {
                    // Fall through to array or text
                }
            }
        }

        // Legacy pure JSON array fallback
        val actions = parse(clean)
        if (actions != null) {
            return AgentTurnPlan(reply = "", actions = actions)
        }

        return null
    }

    fun parse(json: String): List<Action>? {
        return try {
            val clean = stripMarkdownFences(json)
            val start = clean.indexOf('[')
            val end = clean.lastIndexOf(']')
            val slice = if (start >= 0 && end > start) clean.substring(start, end + 1) else clean
            val jsonArray = JSONArray(slice)
            parseActionsArray(jsonArray)
        } catch (_: Exception) {
            null
        }
    }

    private fun parseActionsArray(jsonArray: JSONArray): List<Action> {
        return (0 until jsonArray.length()).mapNotNull { i ->
            val obj = jsonArray.optJSONObject(i) ?: return@mapNotNull null
            if (obj.optString("action", "").isBlank()) return@mapNotNull null
            parseActionObject(obj)
        }
    }

    private fun parseActionObject(obj: JSONObject): Action {
        return Action(
            action = obj.getString("action"),
            packageName = obj.optString("package", "").takeIf { it.isNotBlank() },
            label = obj.optString("label", "").takeIf { it.isNotBlank() },
            text = obj.optString("text", "").takeIf { it.isNotBlank() },
            value = obj.optString("value", "").takeIf { it.isNotBlank() },
            hint = obj.optString("hint", "").takeIf { it.isNotBlank() },
            direction = obj.optString("direction", "").takeIf { it.isNotBlank() },
            x = if (obj.has("x") && !obj.isNull("x")) obj.optInt("x") else null,
            y = if (obj.has("y") && !obj.isNull("y")) obj.optInt("y") else null,
            distance = obj.optString("distance", "").takeIf { it.isNotBlank() },
            timeoutMs = obj.optLong("timeout_ms", 3000L),
            message = obj.optString("message", "").takeIf { it.isNotBlank() },
            prompt = obj.optString("prompt", "").takeIf { it.isNotBlank() },
            outputKey = obj.optString("outputKey", "").takeIf { it.isNotBlank() },
            description = obj.optString("description", "").takeIf { it.isNotBlank() }
        )
    }

    private fun stripMarkdownFences(raw: String): String {
        return raw.trim()
            .removePrefix("```json")
            .removePrefix("```JSON")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
    }
}