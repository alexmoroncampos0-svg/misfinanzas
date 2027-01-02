package bo.paraba.teclado.core

enum class Action { TEXT, SHIFT, DELETE, SPACE, ENTER, LETTERS, NUMBERS, SYMBOLS, EMOJI, GLOBE }

/** [weight] es el ancho en décimas de fila; [alternates] aparece al mantener presionada la tecla. */
data class Key(
    val label: String,
    val action: Action = Action.TEXT,
    val weight: Float = 1f,
    val alternates: List<String> = emptyList(),
)

enum class Page { LETTERS, NUMBERS, SYMBOLS, EMOJI }

object Layouts {
    private val accents = mapOf(
        "a" to listOf("á"), "e" to listOf("é"), "i" to listOf("í"),
        "o" to listOf("ó"), "u" to listOf("ú", "ü"), "." to listOf("…", "?", "¿", "!", "¡"),
    )

    fun rows(page: Page, showGlobe: Boolean): List<List<Key>> = when (page) {
        Page.LETTERS -> listOf(
            row("q w e r t y u i o p"),
            row("a s d f g h j k l ñ"),
            listOf(Key("⇧", Action.SHIFT, 1.5f)) + row("z x c v b n m") + delete,
        )
        Page.NUMBERS -> listOf(
            row("1 2 3 4 5 6 7 8 9 0"),
            row("- / : ; ( ) $ & @ \""),
            listOf(Key("#+=", Action.SYMBOLS, 1.5f)) + row("¿ ? ¡ ! ' % Bs") + delete,
        )
        Page.SYMBOLS -> listOf(
            row("[ ] { } # ^ * + = _"),
            row("\\ | ~ < > € £ ° • …"),
            listOf(Key("123", Action.NUMBERS, 1.5f)) + row("¿ ? ¡ ! ' « »") + delete,
        )
        Page.EMOJI -> listOf(
            row("😀 😂 🤣 😊 😍 😘 😎 🤔 😅 😉"),
            row("😢 😭 😡 😱 🥳 🙄 😴 🤗 👍 👎"),
            listOf(Key("😋", weight = 1.5f)) + row("🙏 👏 💪 ❤️ 🔥 🎉 ✅") + delete,
        )
    } + listOf(bottom(page, showGlobe))

    private val delete = Key("⌫", Action.DELETE, 1.5f)

    private fun bottom(page: Page, globe: Boolean): List<Key> = buildList {
        add(if (page == Page.LETTERS) Key("123", Action.NUMBERS, 1.5f) else Key("ABC", Action.LETTERS, 1.5f))
        add(Key("☺", Action.EMOJI))
        if (globe) add(Key("🌐", Action.GLOBE))
        add(Key(","))
        add(Key("español", Action.SPACE, if (globe) 3f else 4f))
        add(Key(".", alternates = accents.getValue(".")))
        add(Key("⏎", Action.ENTER, 1.5f))
    }

    private fun row(keys: String) = keys.split(" ").map { Key(it, alternates = accents[it].orEmpty()) }
}
