package com.dekiller.ai.memory

data class MemorySuggestion(
    val content: String,
    val category: String
)

object MemorySuggestionEngine {

    private data class Rule(
        val phrases: List<String>,
        val category: String
    )

    private val rules = listOf(
        Rule(
            phrases = listOf(
                "recuerda que ",
                "recuerda esto: ",
                "guarda en memoria que ",
                "quiero que recuerdes que "
            ),
            category = "general"
        ),
        Rule(
            phrases = listOf(
                "mi proyecto se llama ",
                "mi proyecto es "
            ),
            category = "proyectos"
        ),
        Rule(
            phrases = listOf(
                "prefiero que ",
                "mi preferencia es ",
                "prefiero "
            ),
            category = "preferencias"
        ),
        Rule(
            phrases = listOf(
                "mi objetivo es ",
                "mi meta es "
            ),
            category = "objetivos"
        ),
        Rule(
            phrases = listOf(
                "me gusta ",
                "me encantan ",
                "mi favorito es ",
                "mi favorita es "
            ),
            category = "gustos"
        )
    )

    fun detect(message: String): MemorySuggestion? {
        val cleanMessage = message.trim()

        if (cleanMessage.isBlank()) return null

        val lowerMessage = cleanMessage.lowercase()

        for (rule in rules) {
            for (phrase in rule.phrases) {
                val index = lowerMessage.indexOf(phrase)

                if (index >= 0) {
                    val content = cleanMessage
                        .substring(index)
                        .trim()
                        .trimEnd('.', '!', '?')

                    if (content.length < 5 || content.length > 300) {
                        return null
                    }

                    return MemorySuggestion(
                        content = content,
                        category = rule.category
                    )
                }
            }
        }

        return null
    }
}
