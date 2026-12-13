package com.openjarvis.agent

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

object LLMResponseValidator {

    private val knownActions = setOf(
        "open_app", "tap", "tap_coords", "long_press", "type",
        "clear_type", "swipe", "scroll", "press_back", "press_home",
        "press_recents", "wait_for", "screenshot", "read_screen",
        "ai_prompt", "extract_text", "mcp_call", "reply_notification",
        "read_clipboard", "write_clipboard", "highlight_element", "error"
    )

    fun validate(rawResponse: String): ValidationResult {
        val errors = mutableListOf<String>()
        val plan = ActionJsonParser.parseTurnPlan(rawResponse)
        if (plan != null) {
            val validActions = plan.actions.filter { it.action in knownActions }.take(50)
            val unknownCount = plan.actions.count { it.action !in knownActions }
            if (unknownCount > 0) {
                errors.add("Skipped $unknownCount unknown action(s)")
            }
            val valid = plan.reply.isNotBlank() || validActions.isNotEmpty() || plan.needsClarification
            return ValidationResult(
                isValid = valid,
                actions = validActions,
                turnPlan = plan.copy(actions = validActions),
                errors = errors,
                wasRepaired = errors.isNotEmpty() && valid
            )
        }

        val clean = rawResponse.trim()
        if (clean.isNotBlank() && !clean.startsWith("[") && !clean.startsWith("{")) {
            // Natural language conversational reply without JSON wrapper
            return ValidationResult(
                isValid = true,
                actions = emptyList(),
                turnPlan = AgentTurnPlan(reply = clean),
                errors = emptyList(),
                wasRepaired = true
            )
        }

        errors.add("Empty or malformed AI response")
        return ValidationResult(false, emptyList(), null, errors, false)
    }

    data class ValidationResult(
        val isValid: Boolean,
        val actions: List<Action>,
        val turnPlan: AgentTurnPlan? = null,
        val errors: List<String>,
        val wasRepaired: Boolean
    )
}