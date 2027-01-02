import UIKit

enum Shift { case off, once, locked }

/// Color distinto para modo claro y oscuro.
func adaptive(_ light: UInt32, _ dark: UInt32) -> UIColor {
    UIColor { traits in
        let v = traits.userInterfaceStyle == .dark ? dark : light
        return UIColor(red: CGFloat(v >> 16 & 255) / 255, green: CGFloat(v >> 8 & 255) / 255, blue: CGFloat(v & 255) / 255, alpha: 1)
    }
}

enum Palette {
    static let text = adaptive(0x10202E, 0xEAF1F6)
    static let soft = adaptive(0x50626F, 0xA3B4C1)
    static let accent = adaptive(0x0A62A8, 0x7CC0F5)
    static let onAccent = adaptive(0xFFFFFF, 0x06243C)
    static let brand = adaptive(0xFFC21A, 0xFFC21A)
    static let onBrand = adaptive(0x10202E, 0x10202E)
    static let keyboard = adaptive(0xD5DEE6, 0x16202A)
    static let key = adaptive(0xFFFFFF, 0x36454F)
    static let functionKey = adaptive(0xB7C5D1, 0x24313B)
    static let pressed = adaptive(0x94A8B8, 0x5A6D7A)
}

/// Dibuja las teclas y convierte los toques en acciones. No sabe nada de traducción.
final class KeyboardView: UIView {
    private final class KeyLayer: UILabel {
        var key = Key(label: "")
        /// Zona táctil completa, sin espacios muertos entre teclas.
        var hit = CGRect.zero
    }

    private final class Press {
        let view: KeyLayer
        var timer: Timer?
        var alternates: [String]?
        var selected = 0
        var popup: UIStackView?
        init(_ view: KeyLayer) { self.view = view }
    }

    var onKey: (Action, String) -> Void = { _, _ in }
    var onGlobe: (UIView, UIEvent) -> Void = { _, _ in }
    var page = Page.letters { didSet { rebuild() } }
    var shift = Shift.off { didSet { refresh() } }
    var showGlobe = false { didSet { if showGlobe != oldValue { rebuild() } } }
    var enterLabel = "⏎" { didSet { refresh() } }

    private var keys: [KeyLayer] = []
    private var presses: [UITouch: Press] = [:]

    override init(frame: CGRect) {
        super.init(frame: frame)
        isMultipleTouchEnabled = true
        backgroundColor = Palette.keyboard
        rebuild()
    }

    required init?(coder: NSCoder) { fatalError("No se usa Storyboard") }

    private func rebuild() {
        cancelAll()
        keys.forEach { $0.removeFromSuperview() }
        keys = Layouts.rows(page, showGlobe: showGlobe).flatMap { $0 }.map { key in
            let v = KeyLayer()
            v.key = key
            v.textAlignment = .center
            v.adjustsFontSizeToFitWidth = true
            v.layer.cornerRadius = 7
            v.clipsToBounds = true
            v.isAccessibilityElement = true
            v.accessibilityTraits = .keyboardKey
            v.accessibilityLabel = Self.spoken(key)
            addSubview(v)
            return v
        }
        refresh()
        setNeedsLayout()
    }

    private static func spoken(_ key: Key) -> String {
        switch key.action {
        case .text: key.label
        case .shift: "mayúsculas"
        case .delete: "borrar"
        case .space: "espacio"
        case .enter: "intro"
        case .letters: "letras"
        case .numbers: "números"
        case .symbols: "símbolos"
        case .emoji: "emojis"
        case .globe: "siguiente teclado"
        }
    }

    override func layoutSubviews() {
        super.layoutSubviews()
        let unit = bounds.width / 10, height = bounds.height / 4
        var index = 0
        for (r, row) in Layouts.rows(page, showGlobe: showGlobe).enumerated() {
            var x: CGFloat = 0
            for key in row {
                let w = CGFloat(key.weight) * unit
                keys[index].hit = CGRect(x: x, y: CGFloat(r) * height, width: w, height: height)
                keys[index].frame = keys[index].hit.insetBy(dx: 2.5, dy: 4.5)
                x += w
                index += 1
            }
        }
    }

    private func shown(_ label: String) -> String { page == .letters && shift != .off ? label.uppercased() : label }

    private func refresh() {
        for v in keys {
            let down = presses.values.contains { $0.view === v }
            let isEnter = v.key.action == .enter
            switch v.key.action {
            case .text: v.text = shown(v.key.label)
            case .shift: v.text = shift == .locked ? "⇪" : "⇧"
            case .enter: v.text = enterLabel
            default: v.text = v.key.label
            }
            v.font = .systemFont(ofSize: v.key.action == .text || (v.text?.count ?? 0) == 1 ? 23 : 15)
            v.textColor = isEnter && !down ? Palette.onAccent : Palette.text
            let plain = [.text, .space].contains(v.key.action) || (v.key.action == .shift && shift != .off)
            v.backgroundColor = down ? Palette.pressed : isEnter ? Palette.accent : plain ? Palette.key : Palette.functionKey
        }
    }

    // MARK: Toques

    override func touchesBegan(_ touches: Set<UITouch>, with event: UIEvent?) {
        for touch in touches {
            // Al escribir con dos pulgares, el segundo toque confirma el primero para no perder letras.
            for (t, p) in presses where p.view.key.action == .text { finish(t) }
            let point = touch.location(in: self)
            guard let view = keys.first(where: { $0.hit.contains(point) }) else { continue }
            if view.key.action == .globe, let event { onGlobe(view, event); continue }
            let press = Press(view)
            presses[touch] = press
            if view.key.action == .delete {
                onKey(.delete, "")
                press.timer = .scheduledTimer(withTimeInterval: 0.4, repeats: false) { [weak self, weak press] _ in
                    press?.timer = .scheduledTimer(withTimeInterval: 0.055, repeats: true) { _ in self?.onKey(.delete, "") }
                }
            } else if view.key.action == .text {
                showPopup(press)
                if !view.key.alternates.isEmpty {
                    press.timer = .scheduledTimer(withTimeInterval: 0.35, repeats: false) { [weak self, weak press] _ in
                        guard let self, let press else { return }
                        press.alternates = press.view.key.alternates
                        self.showPopup(press)
                    }
                }
            }
        }
        refresh()
    }

    override func touchesMoved(_ touches: Set<UITouch>, with event: UIEvent?) {
        for touch in touches {
            guard let p = presses[touch], let options = p.alternates, let popup = p.popup else { continue }
            let x = touch.location(in: popup).x
            p.selected = min(max(Int(x / (popup.bounds.width / CGFloat(options.count))), 0), options.count - 1)
            highlight(p)
        }
    }

    override func touchesEnded(_ touches: Set<UITouch>, with event: UIEvent?) {
        touches.forEach(finish)
        refresh()
    }

    override func touchesCancelled(_ touches: Set<UITouch>, with event: UIEvent?) {
        touches.forEach { discard($0) }
        refresh()
    }

    @discardableResult private func discard(_ touch: UITouch) -> Press? {
        guard let p = presses.removeValue(forKey: touch) else { return nil }
        p.timer?.invalidate()
        p.popup?.removeFromSuperview()
        return p
    }

    private func finish(_ touch: UITouch) {
        guard let p = discard(touch) else { return }
        let key = p.view.key
        if key.action == .text { onKey(.text, shown(p.alternates?[p.selected] ?? key.label)) }
        else if key.action != .delete { onKey(key.action, "") }
    }

    func cancelAll() { Array(presses.keys).forEach { discard($0) } }

    // MARK: Vista previa y tildes

    private func showPopup(_ p: Press) {
        p.popup?.removeFromSuperview()
        let options = p.alternates ?? [p.view.key.label]
        let labels = options.map { option in
            let l = UILabel()
            l.text = shown(option)
            l.font = .systemFont(ofSize: 28)
            l.textAlignment = .center
            l.layer.cornerRadius = 8
            l.clipsToBounds = true
            return l
        }
        let popup = UIStackView(arrangedSubviews: labels)
        popup.distribution = .fillEqually
        popup.backgroundColor = Palette.key
        popup.layer.cornerRadius = 8
        popup.layer.shadowOpacity = 0.3
        popup.layer.shadowRadius = 4
        let hit = p.view.hit
        let cell = max(hit.width, 40), width = cell * CGFloat(options.count)
        let x = min(max(hit.midX - cell / 2, 0), max(0, bounds.width - width))
        popup.frame = CGRect(x: x, y: hit.minY - hit.height, width: width, height: hit.height)
        addSubview(popup)
        p.popup = popup
        highlight(p)
    }

    private func highlight(_ p: Press) {
        for (i, v) in (p.popup?.arrangedSubviews ?? []).enumerated() {
            let on = p.alternates != nil && i == p.selected
            v.backgroundColor = on ? Palette.accent : .clear
            (v as? UILabel)?.textColor = on ? Palette.onAccent : Palette.text
        }
    }
}
