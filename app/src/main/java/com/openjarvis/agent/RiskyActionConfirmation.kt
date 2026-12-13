package com.openjarvis.agent

import android.content.Context
import com.openjarvis.util.SecurePrefsHelper

class RiskyActionConfirmation(private val context: Context) {

    private val prefs = SecurePrefsHelper.get(context, "risky_prefs")

    fun shouldConfirm(action: Action, currentPackage: String = ""): Boolean {
        if (!isEnabled()) return false
        val pkg = action.packageName ?: currentPackage
        return when (action.action) {
            Action.TYPE, Action.CLEAR_TYPE -> {
                pkg in messagingPackages || pkg in financialPackages
            }
            Action.TAP -> {
                val label = action.text?.lowercase().orEmpty()
                sensitiveTapKeywords.any { label.contains(it) }
            }
            Action.OPEN_APP -> {
                pkg in financialPackages
            }
            else -> false
        }
    }

    fun shouldConfirmPlan(actions: List<Action>, currentPackage: String = ""): Boolean {
        if (!isEnabled()) return false
        var activePkg = currentPackage
        for (action in actions) {
            if (action.action == Action.OPEN_APP && !action.packageName.isNullOrBlank()) {
                activePkg = action.packageName
            }
            if (shouldConfirm(action, activePkg)) {
                return true
            }
        }
        return false
    }

    fun getRiskLevel(action: Action): RiskLevel {
        return when (action.action) {
            Action.TYPE, Action.CLEAR_TYPE -> {
                if (action.packageName in messagingPackages) RiskLevel.MEDIUM else RiskLevel.LOW
            }
            Action.TAP -> {
                val label = action.text?.lowercase().orEmpty()
                if (sensitiveTapKeywords.any { label.contains(it) }) RiskLevel.HIGH else RiskLevel.LOW
            }
            Action.OPEN_APP -> {
                when (action.packageName) {
                    in financialPackages -> RiskLevel.HIGH
                    in socialPackages -> RiskLevel.MEDIUM
                    else -> RiskLevel.LOW
                }
            }
            else -> RiskLevel.LOW
        }
    }

    fun buildPreview(actions: List<Action>, isArabic: Boolean = true): ActionPreview {
        val maxRisk = actions.maxOfOrNull { getRiskLevel(it) } ?: RiskLevel.LOW
        val summary = if (isArabic) {
            actions.joinToString(" ← ") { describeActionArabic(it) }
        } else {
            actions.joinToString(" -> ") { describeActionEnglish(it) }
        }
        val details = if (isArabic) {
            listOf(
                "الإجراء ده هينفذ خطوات حساسة أو نهائية على التطبيق.",
                "راجع الخطوات قبل الموافقة — تقدر تلغي في أي وقت."
            )
        } else {
            listOf(
                "This plan performs sensitive or irreversible actions.",
                "Review steps before confirming — you can cancel anytime."
            )
        }
        return ActionPreview(
            riskLevel = maxRisk,
            summary = summary,
            details = details,
            canUndo = false
        )
    }

    private fun describeActionArabic(action: Action): String = when (action.action) {
        Action.OPEN_APP -> "فتح ${action.label ?: action.packageName ?: "التطبيق"}"
        Action.TAP -> "الضغط على \"${action.text ?: "عنصر"}\""
        Action.TYPE, Action.CLEAR_TYPE -> "كتابة \"${action.value?.take(30) ?: ""}\""
        else -> action.action
    }

    private fun describeActionEnglish(action: Action): String = when (action.action) {
        Action.OPEN_APP -> "Open ${action.label ?: action.packageName ?: "app"}"
        Action.TAP -> "Tap \"${action.text ?: "element"}\""
        Action.TYPE, Action.CLEAR_TYPE -> "Type \"${action.value?.take(30) ?: ""}\""
        else -> action.action
    }

    fun isEnabled(): Boolean = prefs.getBoolean("risky_confirmation_enabled", true)
    fun setEnabled(enabled: Boolean) = prefs.edit().putBoolean("risky_confirmation_enabled", enabled).apply()

    data class ActionPreview(
        val riskLevel: RiskLevel,
        val summary: String,
        val details: List<String>,
        val canUndo: Boolean
    )

    enum class RiskLevel { LOW, MEDIUM, HIGH }

    companion object {
        private val sensitiveTapKeywords = setOf(
            "send", "pay", "transfer", "confirm", "delete", "remove", "call", "buy", "order",
            "إرسال", "ابعت", "ارسل", "دفع", "تحويل", "تأكيد", "حذف", "مسح", "اتصال", "شراء"
        )

        private val messagingPackages = listOf(
            "com.whatsapp",
            "com.google.android.apps.messaging",
            "com.samsung.android.messaging",
            "com.instagram.android",
            "com.facebook.orca",
            "org.telegram.messenger",
            "com.discord"
        )

        private val financialPackages = listOf(
            "com.google.android.apps.wallet",
            "com.paytm",
            "com.phonepe",
            "com.razorpay"
        )

        private val socialPackages = listOf(
            "com.instagram.android",
            "com.twitter.android",
            "com.facebook.katana",
            "com.snapchat.android",
            "com.tiktok"
        )
    }
}