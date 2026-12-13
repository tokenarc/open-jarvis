package com.openjarvis.ui.prompts

object PromptLibrary {

    data class PromptCategory(
        val nameAr: String,
        val nameEn: String,
        val prompts: List<ExamplePrompt>
    )

    data class ExamplePrompt(
        val textAr: String,
        val textEn: String,
        val isFavorite: Boolean = false
    ) {
        fun localized(isArabic: Boolean): String = if (isArabic) textAr else textEn
    }

    val categories = listOf(
        PromptCategory(
            nameAr = "محادثة ومساعدة ذكية",
            nameEn = "Conversation & Planning",
            prompts = listOf(
                ExamplePrompt(
                    textAr = "رتّبلي يومي النهارده واقترح جدول شغل مريح",
                    textEn = "Organize my day today and suggest a balanced schedule"
                ),
                ExamplePrompt(
                    textAr = "اشرحلي موضوع الذكاء الاصطناعي ببساطة بالمصري",
                    textEn = "Explain how AI agents work in simple terms"
                ),
                ExamplePrompt(
                    textAr = "احفظ إن اسمي [الاسم] وإني بفضل الردود المختصرة",
                    textEn = "Remember that my name is [name] and I prefer concise replies"
                )
            )
        ),
        PromptCategory(
            nameAr = "التواصل والرسائل",
            nameEn = "Communication",
            prompts = listOf(
                ExamplePrompt(
                    textAr = "افتح واتساب وابعت رسالة لـ [الاسم]",
                    textEn = "Open WhatsApp and send a message to [name]"
                ),
                ExamplePrompt(
                    textAr = "اكتبلي رسالة اعتذار محترمة بالمصري لمديري",
                    textEn = "Draft a polite apology message to my manager"
                ),
                ExamplePrompt(
                    textAr = "لخّص آخر إشعارات وصلتلي",
                    textEn = "Summarize my recent notifications"
                )
            )
        ),
        PromptCategory(
            nameAr = "التحكم في التطبيقات والشاشة",
            nameEn = "Device & Screen Control",
            prompts = listOf(
                ExamplePrompt(
                    textAr = "افتح يوتيوب ودور على بودكاست مصري",
                    textEn = "Open YouTube and search for Egyptian podcasts"
                ),
                ExamplePrompt(
                    textAr = "اقرأ الكلام اللي على الشاشة ولخّصه",
                    textEn = "Read the text currently on screen and summarize it"
                ),
                ExamplePrompt(
                    textAr = "افتح الإعدادات ووصلني بإعدادات البلوتوث",
                    textEn = "Open Settings and go to Bluetooth"
                )
            )
        )
    )

    fun getAllPrompts(): List<ExamplePrompt> = categories.flatMap { it.prompts }

    fun search(query: String): List<ExamplePrompt> {
        val q = query.lowercase()
        return getAllPrompts().filter {
            it.textAr.lowercase().contains(q) || it.textEn.lowercase().contains(q)
        }
    }
}