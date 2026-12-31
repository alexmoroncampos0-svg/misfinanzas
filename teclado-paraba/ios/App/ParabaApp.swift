import SwiftUI
import Translation
import UIKit

@main struct ParabaApp: App {
    var body: some Scene { WindowGroup { HomeView() } }
}

/// Guía de activación, campo de prueba y repaso de palabras.
struct HomeView: View {
    @Environment(\.scenePhase) private var phase
    @State private var installed = false
    @State private var downloadFailed = false
    @State private var download: TranslationSession.Configuration?
    @State private var trial = ""
    @State private var words = WordStore.words
    @State private var revealed = false

    private let es = Locale.Language(identifier: "es"), en = Locale.Language(identifier: "en")
    private var next: SavedWord? { Vocabulary.nextDue(words, today: WordStore.today) }

    var body: some View {
        NavigationStack {
            Form {
                Section("1. Activa el teclado") {
                    Text("En Ajustes, entra en Teclados y enciende «Paraba». «Permitir acceso total» es opcional: solo sirve para guardar palabras.")
                    Button("Abrir Ajustes") {
                        if let url = URL(string: UIApplication.openSettingsURLString) { UIApplication.shared.open(url) }
                    }
                }
                Section("2. Descarga la traducción") {
                    if installed { Label("Listo", systemImage: "checkmark.circle.fill") } else {
                        Text("Se descarga una sola vez. Después funciona sin internet.")
                        Button("Descargar español e inglés") {
                            downloadFailed = false
                            if download == nil { download = .init(source: es, target: en) } else { download?.invalidate() }
                        }
                        if downloadFailed { Text("No se pudo descargar. Revisa tu conexión y vuelve a intentar.").foregroundStyle(.red) }
                    }
                }
                Section("Pruébalo aquí") {
                    TextField("Mantén 🌐, elige Paraba y escribe", text: $trial, axis: .vertical)
                }
                Section("Tus palabras") { vocabulary }
                Section {
                    Text("Tus mensajes se traducen dentro del teléfono con el traductor de Apple. La app no guarda lo que escribes, solo las palabras que tú marcas. La traducción automática puede contener errores.")
                        .font(.footnote).foregroundStyle(.secondary)
                }
            }
            .navigationTitle("Paraba")
        }
        .translationTask(download) { session in
            do { try await session.prepareTranslation() } catch { downloadFailed = true }
            await check()
        }
        .task(id: phase) {
            words = WordStore.words
            await check()
        }
    }

    @ViewBuilder private var vocabulary: some View {
        if words.isEmpty {
            Text("Aún no guardaste palabras. Aparecerán aquí las que marques con ☆ en el teclado.").foregroundStyle(.secondary)
        } else if let word = next {
            VStack(alignment: .leading, spacing: 8) {
                Text("¿Qué significa?").foregroundStyle(.secondary)
                Text(word.en).font(.title).bold()
                if revealed {
                    Text(word.es).font(.title2)
                    HStack {
                        Button("No la sabía") { answer(word, false) }
                        Button("La sabía") { answer(word, true) }.buttonStyle(.borderedProminent)
                    }
                } else { Button("Ver significado") { revealed = true } }
            }
            .buttonStyle(.bordered)
        } else {
            Text("Estás al día. No hay palabras por repasar hoy.").foregroundStyle(.secondary)
        }
        ForEach(words) { word in
            LabeledContent(word.en, value: word == next ? "" : word.es)
        }
        .onDelete { offsets in
            words.remove(atOffsets: offsets)
            WordStore.words = words
        }
    }

    private func answer(_ word: SavedWord, _ knewIt: Bool) {
        words = Vocabulary.answer(words, word.en, knewIt: knewIt, today: WordStore.today)
        WordStore.words = words
        revealed = false
    }

    private func check() async {
        installed = await LanguageAvailability().status(from: es, to: en) == .installed
    }
}
