package dk.langkilde.mindwheel.remote

/**
 * The buttons a question gets. Options as the Mac or Claude gave them; a question that is really yes or no but came
 * without options gets Yes and No (Ja and Nej for one asked in Danish), so the user never has only a text field for
 * it. The custom answer field goes beside them either way.
 */
object Answers {
    private val english = setOf(
        "should", "shall", "do", "does", "did", "can", "could", "would", "will", "is", "are", "was", "were", "may", "might",
        "want", "have", "has", "ok", "okay", "ready", "proceed", "continue", "go",
    )
    private val danish = setOf("skal", "vil", "må", "kan", "er", "har", "bør", "ønsker", "kunne", "burde", "gider", "måtte")
    private val lead = setOf("so", "then", "and", "also", "now", "ok", "okay", "great", "så", "og", "nu", "ellers")

    /** [options] when there are any, else Yes and No for a yes-or-no [text], else none. */
    fun options(text: String, options: List<String>): List<String> = when {
        options.isNotEmpty() -> options
        else -> yesNo(text) ?: emptyList()
    }

    /** Yes and No (or Ja and Nej) when [text] ends by asking a yes-or-no question; null otherwise. */
    fun yesNo(text: String): List<String>? {
        val q = lastQuestion(text) ?: return null
        val words = q.lowercase().split(Regex("[^\\p{L}']+")).filter { it.isNotEmpty() }
        if (words.isEmpty() || " or " in " ${q.lowercase()} " || " eller " in " ${q.lowercase()} ") return null
        val first = words.dropWhile { it in lead }.firstOrNull() ?: return null
        return when {
            first in danish -> listOf("Ja", "Nej")
            first in english -> listOf("Yes", "No")
            else -> null
        }
    }

    /** The last sentence of [text] that ends with a question mark, when the text ends with it (code and quotes aside). */
    private fun lastQuestion(text: String): String? {
        val prose = text.replace("\r\n", "\n").split("\n")
            .fold(mutableListOf<String>() to false) { (out, inCode), line ->
                val fence = line.trimStart().startsWith("```")
                if (!fence && !inCode) out += line
                out to (if (fence) !inCode else inCode)
            }.first.joinToString("\n").trim()
        if (!prose.endsWith("?")) return null
        val body = prose.dropLast(1)
        val start = maxOf(body.lastIndexOfAny(charArrayOf('.', '!', '?', '\n', ':')) + 1, 0)
        return body.substring(start).trim().trimStart('*', '_', '-', '•', ' ').takeIf { it.isNotEmpty() }
    }
}
