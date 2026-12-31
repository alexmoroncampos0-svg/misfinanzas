package bo.paraba.teclado

import bo.paraba.teclado.core.*
import org.junit.Assert.*
import org.junit.Test

class CoreTest {
    @Test fun `no traduce la palabra a medio escribir`() {
        assertEquals("Perfecto, nos", TextLogic.completedPart("Perfecto, nos v"))
        assertEquals("Sí,", TextLogic.completedPart("Sí, ¿a"))
        assertEquals("", TextLogic.completedPart("Hol"))
        assertEquals("¿A qué hora es?", TextLogic.completedPart("¿A qué hora es?"))
    }

    @Test fun `solo usa el parrafo actual`() = assertEquals("dos", TextLogic.currentText("uno\n dos"))

    @Test fun `separa palabras en ingles`() {
        val t = "Don't worry, see you - tomorrow!"
        assertEquals(listOf("Don't", "worry", "see", "you", "tomorrow"), TextLogic.words(t).map { t.substring(it) })
    }

    @Test fun `mayusculas automaticas`() {
        for (s in listOf("", "Hola. ", "¿", "Hola. ¿", "a\n")) assertTrue(s, TextLogic.shouldCapitalize(s))
        for (s in listOf("Hola", "Hola ", "Hola.", "Sí, ¿")) assertFalse(s, TextLogic.shouldCapitalize(s))
    }

    @Test fun `forma de consulta`() {
        assertEquals("perfect", TextLogic.lookupForm("Perfect"))
        for (s in listOf("I", "I'm", "USA")) assertEquals(s, TextLogic.lookupForm(s))
    }

    @Test fun `todas las filas ocupan el mismo ancho`() {
        for (page in Page.entries) for (globe in listOf(true, false))
            Layouts.rows(page, globe).forEach { assertEquals("$page $it", 10f, it.sumOf { k -> k.weight.toDouble() }.toFloat()) }
    }

    @Test fun `repaso espaciado`() {
        var w = Vocabulary.toggle(emptyList(), "tomorrow", "mañana", 100)
        assertEquals("tomorrow", Vocabulary.nextDue(w, 100)?.en)
        w = Vocabulary.answer(w, "tomorrow", true, 100)
        assertNull(Vocabulary.nextDue(w, 100))
        w = Vocabulary.answer(w, "tomorrow", true, 101)
        assertEquals(104, w[0].dueDay)
        repeat(9) { w = Vocabulary.answer(w, "tomorrow", true, 0) }
        assertEquals(30, w[0].dueDay)
        w = Vocabulary.answer(w, "tomorrow", false, 200)
        assertEquals(0, w[0].level)
        assertTrue(Vocabulary.toggle(w, "Tomorrow", "mañana", 1).isEmpty())
    }
}
