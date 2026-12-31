package bo.paraba.teclado

import android.content.Intent
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.text.SpannableString
import android.text.TextPaint
import android.text.method.LinkMovementMethod
import android.text.style.ClickableSpan
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import bo.paraba.teclado.core.Action
import bo.paraba.teclado.core.Page
import bo.paraba.teclado.core.TextLogic
import bo.paraba.teclado.core.Vocabulary

/** El teclado: escribe en la app activa y muestra la traducción en la barra superior. */
class ParabaKeyboardService : InputMethodService() {

    private val handler = Handler(Looper.getMainLooper())
    private val store by lazy { WordStore(this) }
    private val engine get() = TranslationEngine.instance

    private var keyboard: KeyboardView? = null
    private lateinit var translation: TextView
    private lateinit var scroll: HorizontalScrollView
    private lateinit var attribution: View
    private lateinit var meaning: Button
    private lateinit var useEnglish: View
    private lateinit var toggle: View

    private var allowed = false
    private var ready = false
    private var source = ""
    private var english = ""
    /** Aumenta con cada cambio; así se descartan respuestas que llegan tarde. */
    private var version = 0
    private var selectedWord: IntRange? = null
    private var lastShiftTap = 0L
    /** (original, inglés) del último reemplazo, para poder deshacerlo. */
    private var replaced: Pair<String, String>? = null

    override fun onCreateInputView(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(getColor(R.color.teclado))
            clipChildren = false
        }
        val bar = LayoutInflater.from(this).inflate(R.layout.barra, root, false)
        translation = bar.findViewById(R.id.traduccion)
        scroll = bar.findViewById(R.id.desplazar)
        attribution = bar.findViewById(R.id.atribucion)
        meaning = bar.findViewById(R.id.significado)
        useEnglish = bar.findViewById(R.id.usar)
        toggle = bar.findViewById(R.id.alternar)
        translation.movementMethod = LinkMovementMethod.getInstance()
        translation.highlightColor = 0
        useEnglish.setOnClickListener { replaceWithEnglish() }
        toggle.setOnClickListener {
            store.translationOn = !store.translationOn
            restart()
        }
        root.addView(bar)
        val keys = KeyboardView(this, ::onKey)
        keyboard = keys
        root.addView(keys)
        // Desde Android 15 el teclado se dibuja detrás de la barra de navegación del sistema.
        root.setOnApplyWindowInsetsListener { v, insets ->
            if (Build.VERSION.SDK_INT >= 35) v.setPadding(0, 0, 0, insets.getInsets(WindowInsets.Type.navigationBars()).bottom)
            insets
        }
        return root
    }

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        val keys = keyboard ?: return
        if (!restarting) replaced = null
        allowed = canTranslate(info)
        val type = info.inputType and InputType.TYPE_MASK_CLASS
        keys.page = if (type in listOf(InputType.TYPE_CLASS_NUMBER, InputType.TYPE_CLASS_PHONE, InputType.TYPE_CLASS_DATETIME))
            Page.NUMBERS else Page.LETTERS
        keys.showGlobe = Build.VERSION.SDK_INT >= 28 && shouldOfferSwitchingToNextInputMethod()
        keys.enterLabel = when (enterAction(info)) {
            EditorInfo.IME_ACTION_SEND -> "Enviar"
            EditorInfo.IME_ACTION_SEARCH -> "Buscar"
            EditorInfo.IME_ACTION_GO -> "Ir"
            EditorInfo.IME_ACTION_NEXT -> "Sig."
            EditorInfo.IME_ACTION_DONE -> "Listo"
            else -> "⏎"
        }
        keys.shift = Shift.OFF
        restart()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        // No dejar texto de la conversación en memoria ni en pantalla.
        handler.removeCallbacksAndMessages(null)
        version++
        source = ""
        replaced = null
        keyboard?.let { it.cancelTouches(); showHint("") }
    }

    override fun onUpdateSelection(oStart: Int, oEnd: Int, nStart: Int, nEnd: Int, cStart: Int, cEnd: Int) {
        super.onUpdateSelection(oStart, oEnd, nStart, nEnd, cStart, cEnd)
        if (keyboard != null) textChanged()
    }

    // --- Teclas ---

    private fun onKey(action: Action, text: String) {
        val input = currentInputConnection ?: return
        val keys = keyboard ?: return
        when (action) {
            Action.TEXT -> {
                input.commitText(text, 1)
                if (keys.shift == Shift.ONCE) keys.shift = Shift.OFF
            }
            Action.SPACE -> {
                if (allowed && TextLogic.isDoubleSpace(before())) {
                    input.beginBatchEdit()
                    input.deleteSurroundingText(1, 0)
                    input.commitText(". ", 1)
                    input.endBatchEdit()
                } else input.commitText(" ", 1)
                if (keys.page == Page.NUMBERS || keys.page == Page.SYMBOLS) if (allowed) keys.page = Page.LETTERS
            }
            Action.DELETE -> sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
            Action.ENTER -> {
                val editorAction = enterAction(currentInputEditorInfo)
                if (editorAction != 0) input.performEditorAction(editorAction) else input.commitText("\n", 1)
            }
            Action.SHIFT -> {
                val now = android.os.SystemClock.uptimeMillis()
                keys.shift = when {
                    keys.shift == Shift.ONCE && now - lastShiftTap < 350 -> Shift.LOCKED
                    keys.shift == Shift.OFF -> Shift.ONCE
                    else -> Shift.OFF
                }
                lastShiftTap = now
                return
            }
            Action.LETTERS -> { keys.page = Page.LETTERS; return }
            Action.NUMBERS -> { keys.page = Page.NUMBERS; return }
            Action.SYMBOLS -> { keys.page = Page.SYMBOLS; return }
            Action.EMOJI -> { keys.page = Page.EMOJI; return }
            Action.GLOBE -> { if (Build.VERSION.SDK_INT >= 28) switchToNextInputMethod(false); return }
        }
        textChanged()
    }

    private fun before(): String = currentInputConnection?.getTextBeforeCursor(TextLogic.MAX_CHARS + 1, 0)?.toString().orEmpty()

    private fun enterAction(info: EditorInfo): Int {
        if (info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0) return 0
        val action = info.imeOptions and EditorInfo.IME_MASK_ACTION
        return if (action == EditorInfo.IME_ACTION_NONE) 0 else action
    }

    // --- Traducción ---

    private fun restart() {
        source = "\u0000" // fuerza a recalcular
        ready = false
        val on = allowed && store.translationOn
        useEnglish.visibility = if (on) View.VISIBLE else View.INVISIBLE
        toggle.visibility = if (allowed) View.VISIBLE else View.INVISIBLE
        toggle.alpha = if (store.translationOn) 1f else 0.45f
        if (!on) showHint(if (allowed) getString(R.string.barra_apagada) else "")
        else engine.isReady { ok ->
            if (!allowed || !store.translationOn) return@isReady
            ready = ok
            if (ok) { source = "\u0000"; textChanged() }
            else showHint(getString(R.string.barra_descargar)) { openApp() }
        }
        textChanged()
    }

    private fun textChanged() {
        val keys = keyboard ?: return
        val before = before()
        val text = TextLogic.currentText(before)
        if (text == source) return
        source = text
        version++
        handler.removeCallbacksAndMessages(null)
        if (keys.shift != Shift.LOCKED && wantsCapitals())
            keys.shift = if (TextLogic.shouldCapitalize(before)) Shift.ONCE else Shift.OFF
        if (!ready || !allowed || !store.translationOn) return
        clearMeaning()
        if (text.isBlank()) return showHint(getString(R.string.barra_inicio))

        // Mientras se escribe: solo palabras completas. Tras una pausa: toda la frase.
        val partial = TextLogic.completedPart(text)
        if (partial.isEmpty()) showHint("")
        else if (partial != text) handler.postDelayed({ translate(partial) }, 120)
        handler.postDelayed({ translate(text) }, if (partial == text) 120 else 600)
    }

    private fun wantsCapitals(): Boolean {
        val type = currentInputEditorInfo?.inputType ?: return false
        return type and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_TEXT && type and InputType.TYPE_TEXT_FLAG_CAP_SENTENCES != 0
    }

    private fun translate(text: String) {
        val asked = version
        engine.toEnglish(text) { result ->
            if (asked != version) return@toEnglish
            if (result == null) showHint(getString(R.string.barra_error)) else showEnglish(result)
        }
    }

    private fun showEnglish(text: String) {
        english = text
        selectedWord = null
        attribution.visibility = View.VISIBLE
        translation.setOnClickListener(null)
        renderWords()
        scroll.post { scroll.fullScroll(View.FOCUS_RIGHT) }
    }

    private fun renderWords() {
        val styled = SpannableString(english)
        for (range in TextLogic.words(english)) styled.setSpan(object : ClickableSpan() {
            override fun onClick(widget: View) = lookUp(range)
            override fun updateDrawState(ds: TextPaint) {
                val on = range == selectedWord
                ds.isFakeBoldText = true
                ds.color = getColor(if (on) R.color.acento else R.color.texto)
                ds.isUnderlineText = on
            }
        }, range.first, range.last + 1, 0)
        translation.setTextColor(getColor(R.color.texto))
        translation.text = styled
    }

    private fun showHint(text: String, onClick: (() -> Unit)? = null) {
        english = ""
        clearMeaning()
        attribution.visibility = View.GONE
        translation.setTextColor(getColor(R.color.suave))
        translation.text = text
        translation.setOnClickListener(onClick?.let { action -> View.OnClickListener { action() } })
        translation.isClickable = onClick != null
    }

    // --- Significado de una palabra ---

    private fun lookUp(range: IntRange) {
        if (range.last >= english.length) return
        val word = TextLogic.lookupForm(english.substring(range))
        val asked = version
        selectedWord = range
        renderWords()
        engine.toSpanish(word) { result ->
            if (asked != version || selectedWord != range || result == null) return@toSpanish
            showMeaning(word, result)
            meaning.setOnClickListener {
                store.words = Vocabulary.toggle(store.words, word, result, WordStore.today())
                showMeaning(word, result)
            }
        }
    }

    private fun showMeaning(word: String, es: String) {
        meaning.text = "${if (Vocabulary.contains(store.words, word)) "★" else "☆"} $es"
        meaning.visibility = View.VISIBLE
    }

    private fun clearMeaning() {
        selectedWord = null
        meaning.visibility = View.GONE
    }

    // --- Reemplazar por el inglés ---

    private fun replaceWithEnglish() {
        val last = replaced
        if (last != null && before().endsWith(last.second)) {
            replaced = null
            swap(last.second, last.first)
            return
        }
        val original = TextLogic.currentText(before())
        if (!ready || original.isBlank()) return
        val asked = version
        engine.toEnglish(original) { result ->
            // Si el texto cambió mientras se traducía, no se toca nada.
            if (result == null || asked != version || !before().endsWith(original)) return@toEnglish
            replaced = original to result
            swap(original, result)
        }
    }

    private fun swap(old: String, new: String) {
        val input = currentInputConnection ?: return
        input.beginBatchEdit()
        input.finishComposingText()
        input.deleteSurroundingText(old.length, 0)
        input.commitText(new, 1)
        input.endBatchEdit()
        textChanged()
    }

    private fun openApp() = startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

    companion object {
        /** Campos sensibles o sin lenguaje natural: la barra no lee ni traduce nada. */
        fun canTranslate(info: EditorInfo): Boolean {
            if (info.inputType and InputType.TYPE_MASK_CLASS != InputType.TYPE_CLASS_TEXT) return false
            if (info.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0) return false
            return info.inputType and InputType.TYPE_MASK_VARIATION !in listOf(
                InputType.TYPE_TEXT_VARIATION_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
                InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
                InputType.TYPE_TEXT_VARIATION_URI,
            )
        }
    }
}
