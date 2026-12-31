package bo.paraba.teclado

import android.content.Context
import bo.paraba.teclado.core.SavedWord
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/** Guarda en el teléfono únicamente las palabras que la persona marca. */
class WordStore(context: Context) {
    private val prefs = context.getSharedPreferences("paraba", Context.MODE_PRIVATE)

    var words: List<SavedWord>
        get() {
            val array = JSONArray(prefs.getString("words", "[]"))
            return (0 until array.length()).map {
                val o = array.getJSONObject(it)
                SavedWord(o.getString("en"), o.getString("es"), o.getInt("level"), o.getLong("due"))
            }
        }
        set(value) {
            val array = JSONArray()
            value.forEach { array.put(JSONObject().put("en", it.en).put("es", it.es).put("level", it.level).put("due", it.dueDay)) }
            prefs.edit().putString("words", array.toString()).apply()
        }

    var translationOn: Boolean
        get() = prefs.getBoolean("translationOn", true)
        set(value) = prefs.edit().putBoolean("translationOn", value).apply()

    companion object {
        fun today(): Long = LocalDate.now().toEpochDay()
    }
}
