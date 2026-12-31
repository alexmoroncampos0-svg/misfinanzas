import Foundation

enum Action { case text, shift, delete, space, enter, letters, numbers, symbols, emoji, globe }
enum Page: CaseIterable { case letters, numbers, symbols, emoji }

/// `weight` es el ancho en décimas de fila; `alternates` aparece al mantener presionada la tecla.
struct Key {
    let label: String
    var action: Action = .text
    var weight: Double = 1
    var alternates: [String] = []
}

/// Debe coincidir con Layouts.kt de Android.
enum Layouts {
    private static let accents: [String: [String]] = [
        "a": ["á"], "e": ["é"], "i": ["í"], "o": ["ó"], "u": ["ú", "ü"], ".": ["…", "?", "¿", "!", "¡"],
    ]
    private static let delete = Key(label: "⌫", action: .delete, weight: 1.5)

    static func rows(_ page: Page, showGlobe: Bool) -> [[Key]] {
        let top: [[Key]]
        switch page {
        case .letters:
            top = [row("q w e r t y u i o p"), row("a s d f g h j k l ñ"),
                   [Key(label: "⇧", action: .shift, weight: 1.5)] + row("z x c v b n m") + [delete]]
        case .numbers:
            top = [row("1 2 3 4 5 6 7 8 9 0"), row("- / : ; ( ) $ & @ \""),
                   [Key(label: "#+=", action: .symbols, weight: 1.5)] + row("¿ ? ¡ ! ' % Bs") + [delete]]
        case .symbols:
            top = [row("[ ] { } # ^ * + = _"), row("\\ | ~ < > € £ ° • …"),
                   [Key(label: "123", action: .numbers, weight: 1.5)] + row("¿ ? ¡ ! ' « »") + [delete]]
        case .emoji:
            top = [row("😀 😂 🤣 😊 😍 😘 😎 🤔 😅 😉"), row("😢 😭 😡 😱 🥳 🙄 😴 🤗 👍 👎"),
                   [Key(label: "😋", weight: 1.5)] + row("🙏 👏 💪 ❤️ 🔥 🎉 ✅") + [delete]]
        }
        return top + [bottom(page, showGlobe)]
    }

    private static func bottom(_ page: Page, _ globe: Bool) -> [Key] {
        [page == .letters ? Key(label: "123", action: .numbers, weight: 1.5) : Key(label: "ABC", action: .letters, weight: 1.5),
         Key(label: "☺", action: .emoji)]
            + (globe ? [Key(label: "🌐", action: .globe)] : [])
            + [Key(label: ","), Key(label: "español", action: .space, weight: globe ? 3 : 4),
               Key(label: ".", alternates: accents["."]!), Key(label: "⏎", action: .enter, weight: 1.5)]
    }

    private static func row(_ keys: String) -> [Key] {
        keys.split(separator: " ").map { Key(label: String($0), alternates: accents[String($0)] ?? []) }
    }
}
