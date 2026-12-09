package com.example.voiceagent

/** Offline, rule-based command parser. Input is the text Vosk recognised (words, not digits). */
object CommandParser {

    sealed class Command {
        data class SetAlarm(val hour: Int, val minute: Int) : Command()
        data class Call(val name: String) : Command()
        object Unknown : Command()
    }

    private val ones = mapOf(
        "zero" to 0, "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5,
        "six" to 6, "seven" to 7, "eight" to 8, "nine" to 9, "ten" to 10, "eleven" to 11,
        "twelve" to 12, "thirteen" to 13, "fourteen" to 14, "fifteen" to 15, "sixteen" to 16,
        "seventeen" to 17, "eighteen" to 18, "nineteen" to 19
    )
    private val tens = mapOf("twenty" to 20, "thirty" to 30, "forty" to 40, "fifty" to 50)
    private val fillers = setOf("to", "please", "the", "my", "a")

    fun parse(text: String): Command {
        val tokens = text.lowercase().trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return Command.Unknown

        if ("alarm" in tokens) return parseAlarm(tokens)

        val callIdx = tokens.indexOfFirst { it == "call" || it == "dial" || it == "phone" }
        if (callIdx != -1) {
            val name = tokens.drop(callIdx + 1).dropWhile { it in fillers }.joinToString(" ")
            if (name.isNotBlank()) return Command.Call(name)
        }
        return Command.Unknown
    }

    private fun parseAlarm(tokens: List<String>): Command {
        var i = tokens.indexOf("alarm") + 1
        while (i < tokens.size && number(tokens, i) == null) i++

        val h = number(tokens, i) ?: return Command.Unknown
        var hour = h.first
        if (hour !in 0..23) return Command.Unknown
        i += h.second

        var minute = 0
        val m = number(tokens, i)
        if (m != null && m.first in 0..59) {
            minute = m.first
            i += m.second
        }

        val rest = tokens.drop(i).joinToString(" ")
        val isPm = Regex("\\b(p m|pm|p\\.m\\.?|afternoon|evening|night)\\b").containsMatchIn(rest)
        val isAm = Regex("\\b(a m|am|a\\.m\\.?|morning)\\b").containsMatchIn(rest)
        if (isPm && hour < 12) hour += 12
        if (isAm && hour == 12) hour = 0

        return Command.SetAlarm(hour, minute)
    }

    private fun one(s: String?): Int? = if (s == null) null else ones[s]

    /** Returns (value, tokensConsumed) or null. Handles "7", "seven", "thirty", "forty five", "oh five". */
    private fun number(tokens: List<String>, i: Int): Pair<Int, Int>? {
        val w = tokens.getOrNull(i) ?: return null
        w.toIntOrNull()?.let { return it to 1 }
        if (w == "oh") {
            val n = one(tokens.getOrNull(i + 1))
            return if (n != null && n in 1..9) n to 2 else null
        }
        tens[w]?.let { t ->
            val n = one(tokens.getOrNull(i + 1))
            return if (n != null && n in 1..9) (t + n) to 2 else t to 1
        }
        ones[w]?.let { return it to 1 }
        return null
    }
}
