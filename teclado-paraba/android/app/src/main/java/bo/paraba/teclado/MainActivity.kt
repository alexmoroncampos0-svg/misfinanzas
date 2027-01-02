package bo.paraba.teclado

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import bo.paraba.teclado.core.SavedWord
import bo.paraba.teclado.core.Vocabulary

/** Guía de activación, campo de prueba y repaso de palabras. */
class MainActivity : Activity() {
    private val store by lazy { WordStore(this) }
    private val imm by lazy { getSystemService(InputMethodManager::class.java) }
    private lateinit var enable: Button
    private lateinit var choose: Button
    private lateinit var download: Button
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.principal)
        enable = findViewById(R.id.activar)
        choose = findViewById(R.id.elegir)
        download = findViewById(R.id.descargar)
        status = findViewById(R.id.estado)
        enable.setOnClickListener { startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) }
        choose.setOnClickListener { imm.showInputMethodPicker() }
        download.setOnClickListener { downloadModel() }
        if (Build.VERSION.SDK_INT >= 35) findViewById<View>(R.id.raiz).setOnApplyWindowInsetsListener { v, insets ->
            val i = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
            v.setPadding(i.left, i.top, i.right, i.bottom)
            insets
        }
    }

    /** El selector de teclados no pausa la pantalla, por eso se revisa al recuperar el foco. */
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) refresh()
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        mark(enable, imm.enabledInputMethodList.any { it.packageName == packageName }, R.string.paso1_boton)
        val current = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD).orEmpty()
        mark(choose, current.startsWith("$packageName/"), R.string.paso2_boton)
        if (download.tag == null) TranslationEngine.instance.isReady { ok -> if (download.tag == null) showDownloaded(ok) }
        showWords()
    }

    private fun mark(button: Button, done: Boolean, label: Int) {
        button.setText(if (done) R.string.listo else label)
        button.alpha = if (done) 0.6f else 1f
    }

    private fun showDownloaded(ok: Boolean) {
        mark(download, ok, R.string.paso3_boton)
        download.isEnabled = !ok
    }

    private fun downloadModel() {
        download.tag = "descargando"
        download.isEnabled = false
        download.setText(R.string.descargando)
        TranslationEngine.instance.download { ok ->
            download.tag = null
            showDownloaded(ok)
            status.setText(if (ok) R.string.paso3_texto else R.string.descarga_error)
        }
    }

    // --- Palabras guardadas ---

    private fun showWords() {
        val words = store.words
        val review = findViewById<LinearLayout>(R.id.repaso).apply { removeAllViews() }
        val list = findViewById<LinearLayout>(R.id.lista).apply { removeAllViews() }
        if (words.isEmpty()) {
            review.addView(label(getString(R.string.palabras_vacio)))
            return
        }
        val next = Vocabulary.nextDue(words, WordStore.today())
        if (next == null) review.addView(label(getString(R.string.al_dia))) else showReview(review, next)
        words.forEach { word ->
            val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
            // Se oculta la respuesta de la palabra que se está preguntando.
            val text = if (word == next) word.en else "${word.en}  ·  ${word.es}"
            row.addView(label(text, R.color.texto), LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(button(R.string.borrar) {
                store.words = Vocabulary.remove(store.words, word.en)
                showWords()
            }.apply { contentDescription = getString(R.string.borrar_de, word.en) })
            list.addView(row)
        }
    }

    private fun showReview(box: LinearLayout, word: SavedWord) {
        box.addView(label(getString(R.string.repasar)))
        box.addView(label(word.en, R.color.acento, 28f))
        box.addView(button(R.string.ver) {
            box.removeViewAt(2)
            box.addView(label(word.es, R.color.texto, 22f))
            val row = LinearLayout(this)
            row.addView(button(R.string.no_la_se) { answer(word, false) })
            row.addView(button(R.string.la_se) { answer(word, true) })
            box.addView(row)
        })
    }

    private fun answer(word: SavedWord, knewIt: Boolean) {
        store.words = Vocabulary.answer(store.words, word.en, knewIt, WordStore.today())
        showWords()
    }

    private fun label(value: String, color: Int = R.color.suave, size: Float = 16f) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(getColor(color))
        setPadding(0, 8, 0, 8)
    }

    private fun button(label: Int, onClick: () -> Unit) =
        Button(this, null, android.R.attr.borderlessButtonStyle).apply {
            setText(label)
            isAllCaps = false
            setTextColor(getColor(R.color.acento))
            setOnClickListener { onClick() }
        }
}
