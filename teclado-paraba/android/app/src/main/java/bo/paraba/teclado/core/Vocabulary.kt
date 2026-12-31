package bo.paraba.teclado.core

data class SavedWord(val en: String, val es: String, val level: Int = 0, val dueDay: Long = 0)

/** Repaso espaciado: cada acierto aleja la próxima revisión; un error la reinicia. */
object Vocabulary {
    private val intervals = longArrayOf(1, 3, 7, 15, 30)

    fun toggle(words: List<SavedWord>, en: String, es: String, today: Long): List<SavedWord> =
        if (contains(words, en)) remove(words, en) else listOf(SavedWord(en, es, 0, today)) + words

    fun contains(words: List<SavedWord>, en: String) = words.any { it.en.equals(en, true) }

    fun remove(words: List<SavedWord>, en: String) = words.filterNot { it.en.equals(en, true) }

    fun nextDue(words: List<SavedWord>, today: Long): SavedWord? =
        words.filter { it.dueDay <= today }.minByOrNull { it.dueDay }

    fun answer(words: List<SavedWord>, en: String, knewIt: Boolean, today: Long): List<SavedWord> = words.map {
        if (!it.en.equals(en, true)) it
        else if (knewIt) it.copy(level = minOf(it.level + 1, intervals.size), dueDay = today + intervals[minOf(it.level, intervals.size - 1)])
        else it.copy(level = 0, dueDay = today + 1)
    }
}
