import XCTest

final class CoreTests: XCTestCase {
    func testNoTraduceLaPalabraAMedioEscribir() {
        XCTAssertEqual(TextLogic.completedPart("Perfecto, nos v"), "Perfecto, nos")
        XCTAssertEqual(TextLogic.completedPart("Sí, ¿a"), "Sí,")
        XCTAssertEqual(TextLogic.completedPart("Hol"), "")
        XCTAssertEqual(TextLogic.completedPart("¿A qué hora es?"), "¿A qué hora es?")
        XCTAssertEqual(TextLogic.currentText("uno\n dos"), "dos")
        XCTAssertEqual(TextLogic.currentText("uno\n"), "")
    }

    func testSeparaPalabras() {
        let t = "Don't worry, see you - tomorrow!"
        XCTAssertEqual(TextLogic.words(t).map { String(t[$0]) }, ["Don't", "worry", "see", "you", "tomorrow"])
    }

    func testMayusculasYDobleEspacio() {
        for s in ["", "Hola. ", "¿", "Hola. ¿", "a\n"] { XCTAssertTrue(TextLogic.shouldCapitalize(s), s) }
        for s in ["Hola", "Hola ", "Hola.", "Sí, ¿"] { XCTAssertFalse(TextLogic.shouldCapitalize(s), s) }
        XCTAssertTrue(TextLogic.isDoubleSpace("hola "))
        XCTAssertFalse(TextLogic.isDoubleSpace("hola. "))
    }

    func testFormaDeConsulta() {
        XCTAssertEqual(TextLogic.lookupForm("Perfect"), "perfect")
        for s in ["I", "I'm", "USA"] { XCTAssertEqual(TextLogic.lookupForm(s), s) }
    }

    func testFilasDelMismoAncho() {
        for page in Page.allCases { for globe in [true, false] {
            for row in Layouts.rows(page, showGlobe: globe) { XCTAssertEqual(row.map(\.weight).reduce(0, +), 10) }
        } }
    }

    func testRepasoEspaciado() {
        var w = Vocabulary.toggle([], en: "tomorrow", es: "mañana", today: 100)
        XCTAssertEqual(Vocabulary.nextDue(w, today: 100)?.en, "tomorrow")
        w = Vocabulary.answer(w, "tomorrow", knewIt: true, today: 100)
        XCTAssertNil(Vocabulary.nextDue(w, today: 100))
        w = Vocabulary.answer(w, "tomorrow", knewIt: true, today: 101)
        XCTAssertEqual(w[0].dueDay, 104)
        w = Vocabulary.answer(w, "tomorrow", knewIt: false, today: 200)
        XCTAssertEqual(w[0].level, 0)
        XCTAssertTrue(Vocabulary.toggle(w, en: "Tomorrow", es: "mañana", today: 1).isEmpty)
    }
}
