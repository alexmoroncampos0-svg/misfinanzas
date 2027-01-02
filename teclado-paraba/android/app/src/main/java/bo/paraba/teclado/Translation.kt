package bo.paraba.teclado

import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions

/** Interfaz propia: permite cambiar de motor, o usar uno falso en las pruebas. */
interface TranslationEngine {
    fun isReady(result: (Boolean) -> Unit)
    fun download(result: (Boolean) -> Unit)
    fun toEnglish(text: String, result: (String?) -> Unit)
    fun toSpanish(text: String, result: (String?) -> Unit)

    companion object {
        /** Se crea una sola vez: cargar los modelos en memoria es costoso. */
        var instance: TranslationEngine
            get() = current ?: MlKitEngine().also { current = it }
            set(value) { current = value }
        private var current: TranslationEngine? = null
    }
}

private class MlKitEngine : TranslationEngine {
    private val model = TranslateRemoteModel.Builder(TranslateLanguage.SPANISH).build()
    private val esEn by lazy { client(TranslateLanguage.SPANISH, TranslateLanguage.ENGLISH) }
    private val enEs by lazy { client(TranslateLanguage.ENGLISH, TranslateLanguage.SPANISH) }

    private fun client(from: String, to: String): Translator = Translation.getClient(
        TranslatorOptions.Builder().setSourceLanguage(from).setTargetLanguage(to).build()
    )

    override fun isReady(result: (Boolean) -> Unit) {
        RemoteModelManager.getInstance().isModelDownloaded(model)
            .addOnCompleteListener { result(it.isSuccessful && it.result == true) }
    }

    override fun download(result: (Boolean) -> Unit) {
        RemoteModelManager.getInstance().download(model, DownloadConditions.Builder().build())
            .addOnCompleteListener { result(it.isSuccessful) }
    }

    override fun toEnglish(text: String, result: (String?) -> Unit) = run(esEn, text, result)
    override fun toSpanish(text: String, result: (String?) -> Unit) = run(enEs, text, result)

    private fun run(translator: Translator, text: String, result: (String?) -> Unit) {
        translator.translate(text).addOnCompleteListener { result(if (it.isSuccessful) it.result else null) }
    }
}
