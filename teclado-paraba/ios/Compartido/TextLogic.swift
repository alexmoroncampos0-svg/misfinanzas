import Foundation

/// Reglas de texto puras. Deben coincidir con TextLogic.kt de Android.
enum TextLogic {
    static let maxChars = 400
    private static let openers: Set<Character> = ["¿", "¡", "(", "\"", "«"]

    /// Lo que se traduce: el párrafo actual antes del cursor.
    static func currentText(_ before: String) -> String {
        let line = before.split(separator: "\n", omittingEmptySubsequences: false).last.map(String.init) ?? ""
        return String(line.suffix(maxChars).drop(while: \.isWhitespace))
    }

    /// Quita la palabra a medio escribir: "Perfecto, nos v" -> "Perfecto, nos".
    static func completedPart(_ text: String) -> String {
        var t = Substring(text)
        while let c = t.last, isWord(c) { t.removeLast() }
        while let c = t.last, c.isWhitespace || openers.contains(c) { t.removeLast() }
        return String(t)
    }

    static func words(_ text: String) -> [Range<String.Index>] {
        var out: [Range<String.Index>] = []
        var start: String.Index?
        var i = text.startIndex
        while i < text.endIndex {
            let next = text.index(after: i)
            let joins = start != nil && "'’-".contains(text[i]) && next < text.endIndex && isWord(text[next])
            if isWord(text[i]) || joins {
                if start == nil { start = i }
            } else if let s = start {
                out.append(s..<i)
                start = nil
            }
            i = next
        }
        if let s = start { out.append(s..<text.endIndex) }
        return out
    }

    static func shouldCapitalize(_ before: String) -> Bool {
        var t = Substring(before)
        while let c = t.last, openers.contains(c) { t.removeLast() }
        if t.allSatisfy(\.isWhitespace) || t.last == "\n" { return true }
        guard t.last!.isWhitespace else { return false }
        return ".!?…".contains(t.last { !$0.isWhitespace }!)
    }

    static func isDoubleSpace(_ before: String) -> Bool {
        let end = before.suffix(2)
        return end.count == 2 && end.last == " " && isWord(end.first!)
    }

    static func lookupForm(_ word: String) -> String {
        if word.count < 2 || word.hasPrefix("I'") || word.hasPrefix("I’") || word.dropFirst().contains(where: \.isUppercase) { return word }
        return word.prefix(1).lowercased() + word.dropFirst()
    }

    private static func isWord(_ c: Character) -> Bool { c.isLetter || c.isNumber }
}
