package com.openjarvis.intelligence

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class TaskRouter(private val context: Context) {

    private val analyzer = AppAnalyzer(context)

    suspend fun analyze(command: String): ExecutionPlan = withContext(Dispatchers.IO) {
        val lower = command.lowercase()
        val neededCaps = detectNeededCapabilities(lower)
        val targetCategory = detectTargetCategory(lower)

        val candidates = analyzer.getAllSortedByTrust()
            .filter { entity ->
                (targetCategory.isEmpty() || entity.category == targetCategory) ||
                    neededCaps.any { cap -> entity.capabilities.contains(cap.name) }
            }
            .take(5)

        if (candidates.isEmpty()) {
            return@withContext ExecutionPlan(
                steps = emptyList(),
                reasoning = "No pre-indexed app matched; agent can resolve installed apps dynamically or reply conversationally."
            )
        }

        val scoring = candidates.mapIndexed { index, entity ->
            val trustScore = entity.trustScore * 0.4f
            val capMatch = if (neededCaps.any { entity.capabilities.contains(it.name) }) 0.4f else 0f
            val recency = (1f - index * 0.2f).coerceAtLeast(0f) * 0.2f
            val total = trustScore + capMatch + recency

            ScoredApp(
                packageName = entity.packageName,
                appName = entity.appName,
                score = total,
                isAIApp = entity.isAIApp
            )
        }.sortedByDescending { it.score }

        val topApp = scoring.firstOrNull()
        val reasoning = buildString {
            append("Selected ${topApp?.appName} (score: ${String.format("%.2f", topApp?.score ?: 0f)})")
            if (scoring.size > 1) {
                append(". Alternatives: ${scoring.drop(1).take(2).joinToString { it.appName }}")
            }
        }

        val steps = if (topApp != null) {
            listOf(
                ExecutionStep(
                    appPackage = topApp.packageName,
                    appLabel = topApp.appName,
                    stepType = StepType.OPEN_APP
                )
            )
        } else emptyList()

        ExecutionPlan(
            steps = steps,
            reasoning = reasoning,
            scoredApps = scoring
        )
    }

    private fun detectNeededCapabilities(command: String): List<Capability> {
        val caps = mutableListOf<Capability>()

        when {
            command.contains("search") || command.contains("دور") || command.contains("ابحث") ->
                caps.add(Capability.SEARCH)
            command.contains("ask ai") || command.contains("ask chat") || command.contains("reason") ->
                caps.add(Capability.AI_REASONING)
            command.contains("message") || command.contains("send") || command.contains("text to") ||
                command.contains("ابعت") || command.contains("رسالة") || command.contains("كلم") ->
                caps.add(Capability.MESSAGING)
            command.contains("read") || command.contains("file") || command.contains("اقرا") ->
                caps.add(Capability.FILE_READ)
            command.contains("write") || command.contains("save") || command.contains("note") ||
                command.contains("احفظ") || command.contains("ملاحظة") ->
                caps.add(Capability.FILE_WRITE)
            command.contains("navigate") || command.contains("direction") || command.contains("خريطة") || command.contains("طريق") ->
                caps.add(Capability.NAVIGATION)
            command.contains("pay") || command.contains("payment") || command.contains("buy") || command.contains("ادفع") ->
                caps.add(Capability.PAYMENT)
            command.contains("music") || command.contains("play") || command.contains("شغل") || command.contains("اغنية") ->
                caps.add(Capability.MEDIA_PLAY)
            command.contains("browse") || command.contains("web") || command.contains("internet") || command.contains("افتح موقع") ->
                caps.add(Capability.WEB_BROWSE)
            command.contains("photo") || command.contains("capture") || command.contains("camera") || command.contains("صور") ->
                caps.add(Capability.IMAGE_CAPTURE)
            command.contains("email") || command.contains("mail") || command.contains("ايميل") ->
                caps.add(Capability.EMAIL)
            command.contains("calendar") || command.contains("schedule") || command.contains("ميعاد") || command.contains("تقويم") ->
                caps.add(Capability.CALENDAR)
            command.contains("translate") || command.contains("ترجم") ->
                caps.add(Capability.TRANSLATE)
        }

        if (caps.isEmpty()) caps.add(Capability.AI_REASONING)
        return caps
    }

    private fun detectTargetCategory(command: String): String {
        return when {
            command.contains("message") || command.contains("text to") || command.contains("whatsapp") ||
                command.contains("واتساب") || command.contains("ابعت") || command.contains("رسالة") -> "COMMUNICATION"
            command.contains("social") || command.contains("post") || command.contains("facebook") ||
                command.contains("فيسبوك") || command.contains("انستجرام") -> "SOCIAL"
            command.contains("search") || command.contains("browse") || command.contains("كروم") ||
                command.contains("جوجل") || command.contains("دور") -> "BROWSER"
            command.contains("music") || command.contains("spotify") || command.contains("يوتيوب") ||
                command.contains("شغل") -> "ENTERTAINMENT"
            command.contains("maps") || command.contains("navigate") || command.contains("خرائط") -> "UTILITIES"
            command.contains("drive") || command.contains("docs") || command.contains("document") -> "PRODUCTIVITY"
            command.contains("shop") || command.contains("buy") || command.contains("اشتري") -> "SHOPPING"
            command.contains("email") || command.contains("mail") || command.contains("ايميل") -> "EMAIL"
            command.contains("calendar") || command.contains("schedule") || command.contains("ميعاد") -> "CALENDAR"
            command.contains("note") || command.contains("keep") || command.contains("ملاحظة") -> "NOTES"
            else -> ""
        }
    }

    data class ScoredApp(
        val packageName: String,
        val appName: String,
        val score: Float,
        val isAIApp: Boolean
    )
}