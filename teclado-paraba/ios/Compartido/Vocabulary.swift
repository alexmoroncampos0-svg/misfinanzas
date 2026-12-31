import Foundation

struct SavedWord: Codable, Equatable, Identifiable {
    var en: String
    var es: String
    var level = 0
    var dueDay = 0
    var id: String { en.lowercased() }
}

/// Repaso espaciado: cada acierto aleja la próxima revisión; un error la reinicia.
enum Vocabulary {
    private static let intervals = [1, 3, 7, 15, 30]

    static func contains(_ words: [SavedWord], _ en: String) -> Bool { words.contains { $0.id == en.lowercased() } }

    static func remove(_ words: [SavedWord], _ en: String) -> [SavedWord] { words.filter { $0.id != en.lowercased() } }

    static func toggle(_ words: [SavedWord], en: String, es: String, today: Int) -> [SavedWord] {
        contains(words, en) ? remove(words, en) : [SavedWord(en: en, es: es, dueDay: today)] + words
    }

    static func nextDue(_ words: [SavedWord], today: Int) -> SavedWord? {
        words.filter { $0.dueDay <= today }.min { $0.dueDay < $1.dueDay }
    }

    static func answer(_ words: [SavedWord], _ en: String, knewIt: Bool, today: Int) -> [SavedWord] {
        words.map { word in
            guard word.id == en.lowercased() else { return word }
            var w = word
            w.dueDay = today + (knewIt ? intervals[min(w.level, intervals.count - 1)] : 1)
            w.level = knewIt ? min(w.level + 1, intervals.count) : 0
            return w
        }
    }
}

/// Datos compartidos entre la app y el teclado (App Group). Solo guarda palabras marcadas.
enum WordStore {
    private static let defaults = UserDefaults(suiteName: "group.bo.paraba.teclado") ?? .standard

    static var words: [SavedWord] {
        get { defaults.data(forKey: "words").flatMap { try? JSONDecoder().decode([SavedWord].self, from: $0) } ?? [] }
        set { defaults.set(try? JSONEncoder().encode(newValue), forKey: "words") }
    }

    static var today: Int {
        Calendar.current.dateComponents([.day], from: Date(timeIntervalSinceReferenceDate: 0), to: Date()).day ?? 0
    }
}
