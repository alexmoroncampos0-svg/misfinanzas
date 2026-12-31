package bo.paraba.teclado

import android.graphics.Bitmap
import android.graphics.Canvas
import android.inputmethodservice.InputMethodService
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.text.Spanned
import android.text.style.ClickableSpan
import android.view.MotionEvent
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import bo.paraba.teclado.core.Action
import bo.paraba.teclado.core.Layouts
import bo.paraba.teclado.core.Page
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration

/** Traductor falso: ML Kit necesita un teléfono real. Lo demás es el código de verdad. */
private class FakeEngine(var installed: Boolean = true) : TranslationEngine {
    val asked = mutableListOf<String>()
    private val en = mapOf(
        "Perfecto, nos" to "Perfect, we", "Perfecto, nos vemos" to "Perfect, see you",
        "Perfecto, nos vemos mañana" to "Perfect, see you tomorrow",
    )
    override fun isReady(result: (Boolean) -> Unit) = result(installed)
    override fun download(result: (Boolean) -> Unit) { installed = true; result(true) }
    override fun toEnglish(text: String, result: (String?) -> Unit) { asked += text; result(en[text] ?: "[$text]") }
    override fun toSpanish(text: String, result: (String?) -> Unit) = result(if (text == "tomorrow") "mañana" else "¿$text?")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "es-w411dp-h891dp-xxhdpi")
class KeyboardTest {
    private val engine = FakeEngine()
    private lateinit var service: ParabaKeyboardService
    private lateinit var root: ViewGroup
    private lateinit var keys: KeyboardView
    private lateinit var field: EditText
    private val chat = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES

    @Before fun setUp() {
        TranslationEngine.instance = engine
        service = Robolectric.buildService(ParabaKeyboardService::class.java).create().get()
        open(chat)
    }

    private fun open(type: Int, ime: Int = 0) {
        field = EditText(RuntimeEnvironment.getApplication()).apply { inputType = type; imeOptions = ime }
        val info = EditorInfo()
        val connection: InputConnection = field.onCreateInputConnection(info)
        info.inputType = type
        info.imeOptions = ime
        for ((name, value) in listOf("mInputConnection" to connection, "mInputEditorInfo" to info))
            InputMethodService::class.java.getDeclaredField(name).apply { isAccessible = true }.set(service, value)
        root = service.onCreateInputView() as ViewGroup
        keys = root.getChildAt(1) as KeyboardView
        // Los temporizadores de una vista solo corren si está conectada a una ventana.
        Robolectric.buildActivity(android.app.Activity::class.java).setup().get().setContentView(root)
        service.onStartInputView(info, false)
        layout()
    }

    private fun layout() {
        root.measure(MeasureSpec.makeMeasureSpec(1233, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
        root.layout(0, 0, root.measuredWidth, root.measuredHeight)
    }

    private fun center(label: String, page: Page = keys.page): Pair<Float, Float> {
        val h = keys.height / 4f
        Layouts.rows(page, keys.showGlobe).forEachIndexed { r, row ->
            var x = 0f
            row.forEach { if (it.label == label) return (x + it.weight / 2) * keys.width / 10 to (r + .5f) * h; x += it.weight }
        }
        error("No existe la tecla $label")
    }

    private fun touch(action: Int, label: String) {
        val (x, y) = center(label)
        val now = SystemClock.uptimeMillis()
        MotionEvent.obtain(now, now, action, x, y, 0).let { keys.dispatchTouchEvent(it); it.recycle() }
    }

    private fun tap(label: String) { touch(MotionEvent.ACTION_DOWN, label); touch(MotionEvent.ACTION_UP, label) }
    private fun idle(ms: Long) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms)); layout() }
    private fun type(text: String) = text.forEach { tap(if (it == ' ') "español" else it.toString()) }
    private fun <T : View> id(id: Int): T = root.findViewById(id)
    private val bar get() = id<TextView>(R.id.traduccion).text.toString()

    private fun tapWord(word: String) {
        val view = id<TextView>(R.id.traduccion)
        val text = view.text as Spanned
        val at = text.indexOf(word)
        text.getSpans(at, at + word.length, ClickableSpan::class.java).single().onClick(view)
        idle(10)
    }

    private fun shot(name: String) {
        val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        File("build/capturas").apply { mkdirs() }.resolve("$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun `la escena del video`() {
        shot("1-inicio")
        type("perfecto, nos v")
        assertEquals("Perfecto, nos v", field.text.toString())
        idle(200)
        assertEquals("Perfect, we", bar) // sin la palabra a medias
        type("emos ma")
        tap("ñ")
        type("ana")
        idle(700)
        assertEquals("Perfect, see you tomorrow", bar)
        assertEquals("El mensaje sigue en español", "Perfecto, nos vemos mañana", field.text.toString())
        tapWord("tomorrow")
        val meaning = id<Button>(R.id.significado)
        assertEquals("☆ mañana", meaning.text.toString())
        meaning.performClick()
        assertEquals("★ mañana", meaning.text.toString())
        idle(10)
        shot("2-significado")
        assertEquals("tomorrow", WordStore(service).words.single().en)
    }

    @Test @Config(qualifiers = "es-w411dp-h891dp-night-xxhdpi") fun `modo oscuro y tildes`() {
        type("est")
        touch(MotionEvent.ACTION_DOWN, "a")
        idle(400)
        shot("3-oscuro-tilde")
        touch(MotionEvent.ACTION_UP, "a")
        assertEquals("Está", field.text.toString())
    }

    @Test fun `reemplaza por ingles y deshace`() {
        type("perfecto, nos vemos")
        idle(700)
        id<View>(R.id.usar).performClick()
        assertEquals("Perfect, see you", field.text.toString())
        idle(700)
        id<View>(R.id.usar).performClick()
        assertEquals("Perfecto, nos vemos", field.text.toString())
    }

    @Test fun `en contrasenas no lee ni traduce`() {
        for (t in listOf(InputType.TYPE_TEXT_VARIATION_PASSWORD, InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD, InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)) {
            engine.asked.clear()
            open(InputType.TYPE_CLASS_TEXT or t)
            type("clave")
            idle(700)
            assertEquals("clave", field.text.toString())
            assertTrue(engine.asked.isEmpty())
            assertEquals("", bar)
        }
    }

    @Test fun `apagar la traduccion`() {
        id<View>(R.id.alternar).performClick()
        type("hola")
        idle(700)
        assertTrue(engine.asked.isEmpty())
        assertEquals("Traducción apagada", bar)
        id<View>(R.id.alternar).performClick()
        idle(700)
        assertEquals("[Hola]", bar)
    }

    @Test fun `sin el modelo invita a descargarlo`() {
        engine.installed = false
        open(chat)
        type("hola")
        idle(700)
        assertTrue(engine.asked.isEmpty())
        id<TextView>(R.id.traduccion).performClick()
        assertEquals(MainActivity::class.java.name, shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity.component?.className)
    }

    @Test fun `borrar y emojis`() {
        type("hola")
        tap("☺"); tap("👍")
        assertEquals("Hola👍", field.text.toString())
        shot("4-emojis")
        tap("ABC"); tap("123"); shot("5-numeros"); tap("Bs")
        assertEquals("Hola👍Bs", field.text.toString())
    }

    @Test fun `doble espacio pone punto y mayuscula`() {
        type("hola  que")
        assertEquals("Hola. Que", field.text.toString())
    }

    @Test fun `dos pulgares no pierden letras`() {
        val (ax, ay) = center("h"); val (bx, by) = center("o")
        val p = Array(2) { i -> MotionEvent.PointerProperties().apply { id = i } }
        val c = arrayOf(MotionEvent.PointerCoords().apply { x = ax; y = ay }, MotionEvent.PointerCoords().apply { x = bx; y = by })
        fun send(action: Int, n: Int) = keys.dispatchTouchEvent(MotionEvent.obtain(0, 0, action, n, p, c, 0, 0, 1f, 1f, 0, 0, 0, 0))
        send(MotionEvent.ACTION_DOWN, 1)
        send(MotionEvent.ACTION_POINTER_DOWN or (1 shl 8), 2)
        send(MotionEvent.ACTION_POINTER_UP, 2)
        send(MotionEvent.ACTION_POINTER_UP or (1 shl 8), 2)
        assertEquals("Ho", field.text.toString())
    }

    @Test fun `pantalla de la app`() {
        WordStore(service).words = listOf(bo.paraba.teclado.core.SavedWord("tomorrow", "mañana"), bo.paraba.teclado.core.SavedWord("agenda", "agenda", 1, 999999))
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val view = (activity.findViewById<ViewGroup>(R.id.raiz)).getChildAt(0)
        view.measure(MeasureSpec.makeMeasureSpec(1233, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).apply { drawColor(activity.getColor(R.color.fondo)); view.draw(this) }
        File("build/capturas").apply { mkdirs() }.resolve("6-app.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
