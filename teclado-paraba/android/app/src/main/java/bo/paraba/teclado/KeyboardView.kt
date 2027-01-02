package bo.paraba.teclado

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import bo.paraba.teclado.core.Action
import bo.paraba.teclado.core.Key
import bo.paraba.teclado.core.Layouts
import bo.paraba.teclado.core.Page

enum class Shift { OFF, ONCE, LOCKED }

/** Dibuja las teclas y convierte los toques en acciones. No sabe nada de traducción. */
class KeyboardView(context: Context, private val onKey: (Action, String) -> Unit) : View(context) {

    private class Placed(val key: Key, val box: RectF)
    private class Touch(val id: Int, val placed: Placed) {
        var alternates: List<String>? = null
        var selected = 0
        val timer = arrayOfNulls<Runnable>(1)
    }

    var page = Page.LETTERS
        set(value) { field = value; layoutKeys() }
    var shift = Shift.OFF
        set(value) { field = value; invalidate() }
    var showGlobe = false
        set(value) { field = value; layoutKeys() }
    var enterLabel = "⏎"
        set(value) { field = value; invalidate() }

    private val dp = resources.displayMetrics.density
    private val rowHeight = resources.getDimension(R.dimen.fila)
    private var keys = emptyList<Placed>()
    private val touches = mutableListOf<Touch>()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }

    override fun onMeasure(w: Int, h: Int) =
        setMeasuredDimension(MeasureSpec.getSize(w), (rowHeight * 4 + 4 * dp).toInt())

    override fun onSizeChanged(w: Int, h: Int, oldW: Int, oldH: Int) = layoutKeys()

    private fun layoutKeys() {
        cancelTouches()
        val unit = width / 10f
        keys = Layouts.rows(page, showGlobe).flatMapIndexed { r, row ->
            var x = 0f
            row.map { key ->
                val box = RectF(x, r * rowHeight, x + key.weight * unit, (r + 1) * rowHeight)
                x = box.right
                Placed(key, box)
            }
        }
        invalidate()
    }

    private fun text(label: String) = if (page == Page.LETTERS && shift != Shift.OFF) label.uppercase() else label

    override fun onDraw(canvas: Canvas) {
        for (p in keys) {
            val pressed = touches.any { it.placed === p }
            fill.color = context.getColor(when {
                pressed -> R.color.tecla_presionada
                p.key.action == Action.SHIFT && shift != Shift.OFF -> R.color.tecla
                p.key.action == Action.ENTER -> R.color.acento
                p.key.action == Action.TEXT || p.key.action == Action.SPACE -> R.color.tecla
                else -> R.color.tecla_funcion
            })
            val b = RectF(p.box).apply { inset(2.5f * dp, 4.5f * dp) }
            canvas.drawRoundRect(b, 7 * dp, 7 * dp, fill)
            val label = when (p.key.action) {
                Action.TEXT -> text(p.key.label)
                Action.SHIFT -> if (shift == Shift.LOCKED) "⇪" else "⇧"
                Action.ENTER -> enterLabel
                else -> p.key.label
            }
            ink.color = context.getColor(if (p.key.action == Action.ENTER && !pressed) R.color.sobre_acento else R.color.texto)
            ink.typeface = Typeface.DEFAULT
            drawLabel(canvas, label, b, if (p.key.action == Action.TEXT || label.length == 1) 23f else 15f)
        }
        touches.forEach { drawPopup(canvas, it) }
    }

    /** Vista previa de la letra, o las variantes con tilde. Se dibuja encima de la fila superior. */
    private fun drawPopup(canvas: Canvas, t: Touch) {
        if (t.placed.key.action != Action.TEXT) return
        val options = t.alternates ?: listOf(t.placed.key.label)
        val area = popupArea(t, options.size)
        fill.color = context.getColor(R.color.tecla)
        fill.setShadowLayer(5 * dp, 0f, 2 * dp, 0x55000000)
        canvas.drawRoundRect(area, 9 * dp, 9 * dp, fill)
        fill.clearShadowLayer()
        val w = area.width() / options.size
        options.forEachIndexed { i, option ->
            val cell = RectF(area.left + i * w, area.top, area.left + (i + 1) * w, area.bottom)
            val on = t.alternates != null && i == t.selected
            if (on) { fill.color = context.getColor(R.color.acento); canvas.drawRoundRect(cell, 9 * dp, 9 * dp, fill) }
            ink.color = context.getColor(if (on) R.color.sobre_acento else R.color.texto)
            drawLabel(canvas, text(option), cell, 28f)
        }
    }

    private fun popupArea(t: Touch, count: Int): RectF {
        val box = t.placed.box
        val w = maxOf(box.width(), 40 * dp) * count
        val left = (box.centerX() - w / (2 * count)).coerceIn(0f, maxOf(0f, width - w))
        return RectF(left, box.top - rowHeight, left + w, box.top)
    }

    private fun drawLabel(canvas: Canvas, label: String, box: RectF, sp: Float) {
        // Se limita el tamaño para que las letras no se corten si la persona usa fuente muy grande.
        ink.textSize = minOf(sp * resources.displayMetrics.scaledDensity, sp * dp * 1.25f)
        val max = box.width() - 4 * dp
        val w = ink.measureText(label)
        if (w > max) ink.textSize *= max / w
        canvas.drawText(label, box.centerX(), box.centerY() - (ink.ascent() + ink.descent()) / 2, ink)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val i = e.actionIndex
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                // Al escribir con dos pulgares, el segundo toque confirma el primero para no perder letras.
                touches.filter { it.placed.key.action == Action.TEXT }.forEach { finish(it) }
                keyAt(e.getX(i), e.getY(i))?.let { start(Touch(e.getPointerId(i), it)) }
            }
            MotionEvent.ACTION_MOVE -> touches.forEach { t ->
                val options = t.alternates ?: return@forEach
                val p = e.findPointerIndex(t.id).takeIf { it >= 0 } ?: return@forEach
                val area = popupArea(t, options.size)
                t.selected = ((e.getX(p) - area.left) / (area.width() / options.size)).toInt().coerceIn(0, options.size - 1)
                invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP ->
                touches.firstOrNull { it.id == e.getPointerId(i) }?.let { finish(it) }
            MotionEvent.ACTION_CANCEL -> cancelTouches()
        }
        return true
    }

    private fun keyAt(x: Float, y: Float) = keys.firstOrNull { it.box.contains(x, y) }

    private fun start(t: Touch) {
        touches += t
        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        val key = t.placed.key
        when {
            key.action == Action.DELETE -> {
                onKey(Action.DELETE, "")
                schedule(t, 400) { repeatDelete(t) }
            }
            key.alternates.isNotEmpty() -> schedule(t, 350) { t.alternates = key.alternates; invalidate() }
        }
        invalidate()
    }

    private fun repeatDelete(t: Touch) {
        onKey(Action.DELETE, "")
        schedule(t, 55) { repeatDelete(t) }
    }

    private fun schedule(t: Touch, delay: Long, block: () -> Unit) {
        t.timer[0] = Runnable(block).also { postDelayed(it, delay) }
    }

    private fun finish(t: Touch) {
        removeCallbacks(t.timer[0])
        touches -= t
        val key = t.placed.key
        val out = t.alternates?.get(t.selected) ?: key.label
        if (key.action == Action.TEXT) onKey(Action.TEXT, text(out))
        else if (key.action != Action.DELETE) onKey(key.action, "")
        invalidate()
    }

    fun cancelTouches() {
        touches.forEach { removeCallbacks(it.timer[0]) }
        touches.clear()
        invalidate()
    }

    override fun onDetachedFromWindow() {
        cancelTouches()
        super.onDetachedFromWindow()
    }
}
