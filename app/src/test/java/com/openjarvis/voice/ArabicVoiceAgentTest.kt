package com.openjarvis.voice

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.openjarvis.R
import com.openjarvis.agent.Action
import com.openjarvis.agent.LLMResponseValidator
import com.openjarvis.agent.RiskyActionConfirmation
import com.openjarvis.graphify.GraphifyRepository
import com.openjarvis.intelligence.TaskRouter
import com.openjarvis.util.LocaleHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ArabicVoiceAgentTest {

    private fun context(): Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `LLMResponseValidator parses Egyptian Arabic conversational turn with memory updates`() {
        val raw = """
            ```json
            {
              "reply": "صباح الفل يا أحمد! تحب أرتبلك مواعيد النهارده؟",
              "needs_clarification": false,
              "requires_confirmation": false,
              "memory_updates": [{"key": "user_name", "value": "أحمد"}],
              "actions": []
            }
            ```
        """.trimIndent()

        val result = LLMResponseValidator.validate(raw)
        assertTrue(result.isValid)
        val plan = result.turnPlan!!
        assertEquals("صباح الفل يا أحمد! تحب أرتبلك مواعيد النهارده؟", plan.reply)
        assertFalse(plan.needsClarification)
        assertEquals("أحمد", plan.memoryUpdates["user_name"])
        assertTrue(plan.actions.isEmpty())
    }

    @Test
    fun `LLMResponseValidator parses clarification request and risky multi-step plan`() {
        val clarificationRaw = """
            {
              "reply": "تحب أبعت الرسالة لمين على واتساب؟",
              "needs_clarification": true,
              "clarification_question": "تحب أبعت الرسالة لمين على واتساب؟",
              "actions": []
            }
        """.trimIndent()
        val clarificationRes = LLMResponseValidator.validate(clarificationRaw)
        assertTrue(clarificationRes.isValid)
        assertTrue(clarificationRes.turnPlan!!.needsClarification)

        val multiStepRaw = """
            {
              "reply": "تمام، هفتح واتساب وأجهز الرسالة.",
              "requires_confirmation": true,
              "confirmation_summary": "إرسال رسالة واتساب",
              "actions": [
                {"action": "open_app", "package": "com.whatsapp", "label": "WhatsApp"},
                {"action": "type", "value": "أهلاً يا كريم"},
                {"action": "tap", "text": "إرسال"}
              ]
            }
        """.trimIndent()
        val multiRes = LLMResponseValidator.validate(multiStepRaw)
        assertTrue(multiRes.isValid)
        assertEquals(3, multiRes.turnPlan!!.actions.size)
        assertTrue(RiskyActionConfirmation(context()).shouldConfirmPlan(multiRes.turnPlan!!.actions))
    }

    @Test
    fun `RiskyActionConfirmation detects Arabic and English send or call actions`() {
        val gate = RiskyActionConfirmation(context())
        assertTrue(gate.shouldConfirm(Action(action = Action.TAP, text = "إرسال"), ""))
        assertTrue(gate.shouldConfirm(Action(action = Action.TAP, text = "Call"), ""))
        assertFalse(gate.shouldConfirm(Action(action = Action.OPEN_APP, packageName = "com.google.android.youtube"), ""))
    }

    @Test
    fun `STT language selection is independent of Android system locale`() {
        assertEquals(SttLanguage.AR_EG, SttLanguage.fromCode("ar-EG"))
        assertEquals(SttLanguage.AR_GENERAL, SttLanguage.fromCode("ar-SA"))
        assertEquals(SttLanguage.EN_US, SttLanguage.fromCode("en-US"))
        assertEquals(SttLanguage.AR_EG, SttLanguage.fromCode(null))
    }

    @Test
    fun `LocaleHelper switches RTL Arabic and LTR English resources`() {
        val base = context()
        LocaleHelper.setLanguage(base, LocaleHelper.LANG_ARABIC)
        val arCtx = LocaleHelper.wrapContext(base)
        assertTrue(LocaleHelper.isRtl(base))
        assertEquals("أوبن جارفيس", arCtx.getString(R.string.app_name))

        LocaleHelper.setLanguage(base, LocaleHelper.LANG_ENGLISH)
        val enCtx = LocaleHelper.wrapContext(base)
        assertFalse(LocaleHelper.isRtl(base))
        assertEquals("Open Jarvis", enCtx.getString(R.string.app_name))
    }

    @Test
    fun `GraphifyRepository stores, retrieves, and deletes conversation history and preferences`() = runTest {
        val repo = GraphifyRepository(context())
        repo.clearAllMemory()

        repo.upsertUserPreference("dialect", "Egyptian Arabic")
        repo.addConversationMessage("user", "إزيك يا جارفيس")
        repo.addConversationMessage("assistant", "الحمد لله تمام، أساعدك بإيه؟")

        val history = repo.getConversationHistory(10)
        assertEquals(2, history.size)
        val prefs = repo.getUserPreferences()
        assertEquals("Egyptian Arabic", prefs.firstOrNull { it.prefKey == "dialect" }?.prefValue)

        val contextSummary = repo.buildMemoryContextAsync("جارفيس")
        assertTrue(contextSummary.contains("Egyptian Arabic"))
        assertTrue(contextSummary.contains("إزيك يا جارفيس"))

        repo.deleteUserPreference("dialect")
        assertTrue(repo.getUserPreferences().isEmpty())

        repo.clearAllMemory()
        assertTrue(repo.getConversationHistory(10).isEmpty())
    }

    @Test
    fun `TaskRouter handles Egyptian Arabic command cleanly`() = runTest {
        val router = TaskRouter(context())
        val plan = router.analyze("افتح يوتيوب وشغل بودكاست")
        assertTrue(plan.reasoning.isNotBlank())
    }
}
