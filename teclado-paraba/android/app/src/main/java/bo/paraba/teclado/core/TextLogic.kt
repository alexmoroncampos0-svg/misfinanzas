package bo.paraba.teclado.core

/** Reglas de texto puras (sin Android), para poder probarlas de forma aislada. */
object TextLogic {
    const val MAX_CHARS = 400

    private val openers = charArrayOf('¿', '¡', '(', '"', '«')

    /** Lo que se traduce: el párrafo actual antes del cursor. */
    fun currentText(beforeCursor: String): String =
        beforeCursor.substringAfterLast('\n').takeLast(MAX_CHARS).trimStart()

    /** Quita la palabra que está a medio escribir: "Perfecto, nos v" -> "Perfecto, nos". */
    fun completedPart(text: String): String {
        if (text.isEmpty() || !isWordChar(text.last())) return text.trimEnd().trimEnd(*openers).trimEnd()
        val cut = text.indexOfLast { !isWordChar(it) }
        return text.substring(0, cut + 1).trimEnd().trimEnd(*openers).trimEnd()
    }

    /** Posición de cada palabra, para que se puedan tocar por separado. */
    fun words(text: String): List<IntRange> {
        val out = mutableListOf<IntRange>()
        var start = -1
        for (i in 0..text.length) {
            val inWord = i < text.length && (isWordChar(text[i]) ||
                (start >= 0 && text[i] in "'’-" && i + 1 < text.length && isWordChar(text[i + 1])))
            if (inWord && start < 0) start = i
            if (!inWord && start >= 0) {
                out += start until i
                start = -1
            }
        }
        return out
    }

    fun shouldCapitalize(beforeCursor: String): Boolean {
        val t = beforeCursor.trimEnd(*openers)
        if (t.isBlank() || t.endsWith("\n")) return true
        return t.last().isWhitespace() && t.trimEnd().last() in ".!?…"
    }

    /** Doble espacio después de una palabra = punto y espacio. */
    fun isDoubleSpace(beforeCursor: String): Boolean =
        beforeCursor.length >= 2 && beforeCursor.last() == ' ' && isWordChar(beforeCursor[beforeCursor.length - 2])

    /** "Perfect" al inicio de frase se consulta como "perfect"; "I" y siglas quedan igual. */
    fun lookupForm(word: String): String =
        if (word.length > 1 && word.drop(1).none { it.isUpperCase() } && !word.startsWith("I'") && !word.startsWith("I’"))
            word.replaceFirstChar { it.lowercaseChar() } else word

    private fun isWordChar(c: Char) = c.isLetterOrDigit()
}
