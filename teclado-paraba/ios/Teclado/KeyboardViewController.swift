import Translation
import UIKit

/// El teclado: escribe en la app activa y muestra la traducción en la barra superior.
final class KeyboardViewController: UIInputViewController {
    private let spanish = Locale.Language(identifier: "es")
    private let englishLanguage = Locale.Language(identifier: "en")
    private lazy var toEnglish = TranslationSession(installedSource: spanish, target: englishLanguage)
    private lazy var toSpanish = TranslationSession(installedSource: englishLanguage, target: spanish)

    private let keyboard = KeyboardView()
    private let useButton = UIButton(type: .system)
    private let toggleButton = UIButton(type: .system)
    private let meaningButton = UIButton(type: .system)
    private let scroll = UIScrollView()
    private let words = UIStackView()

    private var ready = false
    private var translationOn = UserDefaults.standard.object(forKey: "translationOn") as? Bool ?? true
    private var source: String?
    private var pending: Task<Void, Never>?
    private var lookup: Task<Void, Never>?
    private var lastShiftTap = Date.distantPast
    /// Último reemplazo, para poder deshacerlo.
    private var replaced: (original: String, english: String)?

    // MARK: Vista

    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = Palette.keyboard

        style(useButton, "⇄", Palette.key, Palette.text, "Reemplazar mi texto por el inglés, o deshacer")
        style(toggleButton, "EN", Palette.brand, Palette.onBrand, "Encender o apagar la traducción")
        style(meaningButton, "", Palette.key, Palette.text, nil)
        meaningButton.isHidden = true
        useButton.addAction(UIAction { [weak self] _ in self?.replaceWithEnglish() }, for: .touchUpInside)
        toggleButton.addAction(UIAction { [weak self] _ in self?.toggleTranslation() }, for: .touchUpInside)

        scroll.showsHorizontalScrollIndicator = false
        scroll.setContentHuggingPriority(.defaultLow, for: .horizontal)
        scroll.addSubview(words)
        let bar = UIStackView(arrangedSubviews: [useButton, scroll, meaningButton, toggleButton])
        bar.spacing = 8
        bar.alignment = .center
        for v in [bar, keyboard, words] as [UIView] { v.translatesAutoresizingMaskIntoConstraints = false }
        view.addSubview(bar)
        view.addSubview(keyboard) // encima de la barra, para que la vista previa de la fila superior se vea

        let keysHeight = keyboard.heightAnchor.constraint(equalToConstant: 216)
        keysHeight.priority = .init(999)
        NSLayoutConstraint.activate([
            bar.topAnchor.constraint(equalTo: view.topAnchor),
            bar.leadingAnchor.constraint(equalTo: view.leadingAnchor, constant: 6),
            bar.trailingAnchor.constraint(equalTo: view.trailingAnchor, constant: -6),
            bar.heightAnchor.constraint(equalToConstant: 50),
            scroll.heightAnchor.constraint(equalTo: bar.heightAnchor),
            useButton.widthAnchor.constraint(equalToConstant: 40),
            toggleButton.widthAnchor.constraint(equalToConstant: 40),
            meaningButton.widthAnchor.constraint(lessThanOrEqualToConstant: 150),
            words.leadingAnchor.constraint(equalTo: scroll.contentLayoutGuide.leadingAnchor),
            words.trailingAnchor.constraint(equalTo: scroll.contentLayoutGuide.trailingAnchor),
            words.topAnchor.constraint(equalTo: scroll.contentLayoutGuide.topAnchor),
            words.bottomAnchor.constraint(equalTo: scroll.contentLayoutGuide.bottomAnchor),
            words.heightAnchor.constraint(equalTo: scroll.frameLayoutGuide.heightAnchor),
            keyboard.topAnchor.constraint(equalTo: bar.bottomAnchor),
            keyboard.leadingAnchor.constraint(equalTo: view.leadingAnchor),
            keyboard.trailingAnchor.constraint(equalTo: view.trailingAnchor),
            keyboard.bottomAnchor.constraint(equalTo: view.bottomAnchor),
            keysHeight,
        ])
        keyboard.onKey = { [weak self] in self?.handle($0, $1) }
        keyboard.onGlobe = { [weak self] in self?.handleInputModeList(from: $0, with: $1) }
    }

    private func style(_ b: UIButton, _ title: String, _ back: UIColor, _ fore: UIColor, _ spoken: String?) {
        b.setTitle(title, for: .normal)
        b.setTitleColor(fore, for: .normal)
        b.titleLabel?.font = .systemFont(ofSize: 15, weight: .semibold)
        b.titleLabel?.lineBreakMode = .byTruncatingTail
        b.backgroundColor = back
        b.layer.cornerRadius = 18
        b.accessibilityLabel = spoken
        b.heightAnchor.constraint(equalToConstant: 36).isActive = true
    }

    override func viewWillAppear(_ animated: Bool) {
        super.viewWillAppear(animated)
        keyboard.showGlobe = needsInputModeSwitchKey
        keyboard.enterLabel = switch textDocumentProxy.returnKeyType ?? .default {
        case .send: "Enviar"
        case .search, .google, .yahoo: "Buscar"
        case .go: "Ir"
        case .next: "Sig."
        case .done: "Listo"
        default: "⏎"
        }
        restart()
    }

    override func viewDidDisappear(_ animated: Bool) {
        super.viewDidDisappear(animated)
        // No dejar texto de la conversación en memoria.
        pending?.cancel()
        lookup?.cancel()
        source = nil
        replaced = nil
        keyboard.cancelAll()
        showHint("")
    }

    override func textDidChange(_ textInput: UITextInput?) {
        super.textDidChange(textInput)
        textChanged()
    }

    // MARK: Teclas

    private var before: String { textDocumentProxy.documentContextBeforeInput ?? "" }

    private func handle(_ action: Action, _ text: String) {
        switch action {
        case .text:
            textDocumentProxy.insertText(text)
            if keyboard.shift == .once { keyboard.shift = .off }
        case .space:
            if allowed && TextLogic.isDoubleSpace(before) {
                textDocumentProxy.deleteBackward()
                textDocumentProxy.insertText(". ")
            } else {
                textDocumentProxy.insertText(" ")
            }
            if allowed && (keyboard.page == .numbers || keyboard.page == .symbols) { keyboard.page = .letters }
        case .delete: textDocumentProxy.deleteBackward()
        case .enter: textDocumentProxy.insertText("\n")
        case .shift:
            let double = Date().timeIntervalSince(lastShiftTap) < 0.35
            lastShiftTap = Date()
            keyboard.shift = keyboard.shift == .once && double ? .locked : keyboard.shift == .off ? .once : .off
            return
        case .letters: keyboard.page = .letters; return
        case .numbers: keyboard.page = .numbers; return
        case .symbols: keyboard.page = .symbols; return
        case .emoji: keyboard.page = .emoji; return
        case .globe: return
        }
        textChanged()
    }

    // MARK: Traducción

    /// En contraseñas, iOS cambia por su cuenta al teclado del sistema. Aquí se excluyen correos, webs y números.
    private var allowed: Bool {
        if textDocumentProxy.isSecureTextEntry == true { return false }
        return switch textDocumentProxy.keyboardType ?? .default {
        case .emailAddress, .URL, .numberPad, .phonePad, .decimalPad, .asciiCapableNumberPad: false
        default: true
        }
    }

    private var active: Bool { allowed && translationOn }

    private func restart() {
        source = nil
        ready = false
        useButton.isHidden = !active
        toggleButton.isHidden = !allowed
        toggleButton.alpha = translationOn ? 1 : 0.45
        showHint(allowed && !translationOn ? "Traducción apagada" : "")
        textChanged()
        guard active else { return }
        Task { [weak self] in
            guard let self else { return }
            let status = await LanguageAvailability().status(from: self.spanish, to: self.englishLanguage)
            guard self.active else { return }
            self.ready = status == .installed
            self.source = nil
            if self.ready { self.textChanged() } else { self.showHint("Abre la app Paraba para descargar el inglés") }
        }
    }

    private func toggleTranslation() {
        translationOn.toggle()
        UserDefaults.standard.set(translationOn, forKey: "translationOn")
        restart()
    }

    private func textChanged() {
        let before = self.before
        let text = TextLogic.currentText(before)
        guard text != source else { return }
        source = text
        pending?.cancel()
        if keyboard.shift != .locked && allowed && textDocumentProxy.autocapitalizationType != UITextAutocapitalizationType.none {
            keyboard.shift = TextLogic.shouldCapitalize(before) ? .once : .off
        }
        guard ready, active else { return }
        clearMeaning()
        if text.isEmpty { return showHint("Escribe y verás el inglés aquí") }

        // Mientras se escribe: solo palabras completas. Tras una pausa: toda la frase.
        let partial = TextLogic.completedPart(text)
        if partial.isEmpty { showHint("") }
        pending = Task { [weak self] in
            try? await Task.sleep(for: .milliseconds(120))
            if !partial.isEmpty { await self?.translate(partial) }
            if partial == text || Task.isCancelled { return }
            try? await Task.sleep(for: .milliseconds(480))
            await self?.translate(text)
        }
    }

    private func translate(_ text: String) async {
        if Task.isCancelled { return }
        do {
            let result = try await toEnglish.translate(text).targetText
            if !Task.isCancelled { showEnglish(result) }
        } catch {
            if Task.isCancelled { return }
            // El código permite diagnosticar fallas desde una captura; no incluye el texto escrito.
            let e = error as NSError
            showHint("No se pudo traducir (\(e.domain) \(e.code))")
        }
    }

    private func setWords(_ views: [UIView]) {
        words.arrangedSubviews.forEach { $0.removeFromSuperview() }
        views.forEach(words.addArrangedSubview)
    }

    private func showHint(_ text: String) {
        clearMeaning()
        let label = UILabel()
        label.text = text
        label.font = .systemFont(ofSize: 15)
        label.textColor = Palette.soft
        setWords([label])
        scroll.contentOffset = .zero
    }

    /// Cada palabra es un botón; los espacios y signos quedan como texto.
    private func showEnglish(_ text: String) {
        clearMeaning()
        var views: [UIView] = []
        var end = text.startIndex
        func plain(_ s: Substring) {
            guard !s.isEmpty else { return }
            let l = UILabel()
            l.text = String(s)
            l.font = .systemFont(ofSize: 17, weight: .semibold)
            l.textColor = Palette.text
            views.append(l)
        }
        for range in TextLogic.words(text) {
            plain(text[end..<range.lowerBound])
            let word = String(text[range])
            let b = UIButton(type: .custom)
            b.setTitle(word, for: .normal)
            b.setTitleColor(Palette.text, for: .normal)
            b.setTitleColor(Palette.accent, for: .selected)
            b.titleLabel?.font = .systemFont(ofSize: 17, weight: .semibold)
            // Sin esto, UIButton impone un ancho mínimo y separa las palabras cortas.
            b.widthAnchor.constraint(equalToConstant: ceil(b.titleLabel!.intrinsicContentSize.width)).isActive = true
            b.addAction(UIAction { [weak self, weak b] _ in b.map { self?.lookUp(word, $0) } }, for: .touchUpInside)
            views.append(b)
            end = range.upperBound
        }
        plain(text[end...])
        setWords(views)
        view.layoutIfNeeded()
        scroll.contentOffset.x = max(0, scroll.contentSize.width - scroll.bounds.width)
    }

    // MARK: Significado de una palabra

    private func lookUp(_ shown: String, _ button: UIButton) {
        clearMeaning()
        button.isSelected = true
        let word = TextLogic.lookupForm(shown)
        lookup = Task { [weak self] in
            guard let es = try? await self?.toSpanish.translate(word).targetText, !Task.isCancelled else { return }
            self?.showMeaning(word, es)
        }
    }

    private func showMeaning(_ word: String, _ es: String) {
        // Sin «acceso total», iOS no deja que el teclado escriba en los datos compartidos con la app.
        let star = hasFullAccess ? (Vocabulary.contains(WordStore.words, word) ? "★ " : "☆ ") : ""
        meaningButton.setTitle("  \(star)\(es)  ", for: .normal)
        meaningButton.isHidden = false
        meaningButton.removeAction(identifiedBy: .init("guardar"), for: .touchUpInside)
        guard hasFullAccess else { return }
        meaningButton.addAction(UIAction(identifier: .init("guardar")) { [weak self] _ in
            WordStore.words = Vocabulary.toggle(WordStore.words, en: word, es: es, today: WordStore.today)
            self?.showMeaning(word, es)
        }, for: .touchUpInside)
    }

    private func clearMeaning() {
        lookup?.cancel()
        meaningButton.isHidden = true
        words.arrangedSubviews.forEach { ($0 as? UIButton)?.isSelected = false }
    }

    // MARK: Reemplazar por el inglés

    private func replaceWithEnglish() {
        if let last = replaced, before.hasSuffix(last.english) {
            replaced = nil
            swap(last.english, last.original)
            return
        }
        let original = TextLogic.currentText(before)
        guard ready, !original.isEmpty else { return }
        Task { [weak self] in
            guard let self, let english = try? await self.toEnglish.translate(original).targetText,
                  // Si el texto cambió mientras se traducía, no se toca nada.
                  self.before.hasSuffix(original) else { return }
            self.replaced = (original, english)
            self.swap(original, english)
        }
    }

    private func swap(_ old: String, _ new: String) {
        for _ in old { textDocumentProxy.deleteBackward() }
        textDocumentProxy.insertText(new)
        textChanged()
    }
}
