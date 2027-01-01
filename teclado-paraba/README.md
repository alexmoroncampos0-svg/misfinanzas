# Paraba — teclado que enseña inglés mientras escribes

Escribes en español en cualquier app (WhatsApp, Facebook, correo) y la barra superior muestra el inglés
en vivo. El mensaje se envía en español. «Paraba» es un nombre provisional.

| En la barra | Qué hace |
|---|---|
| Tocar una palabra en inglés | Muestra su significado en español |
| ☆ junto al significado | Guarda la palabra para repasarla en la app |
| ⇄ | Reemplaza tu texto por el inglés; otra vez, lo deshace |
| EN | Enciende o apaga la traducción |

## Carpetas

- `android/` — app nativa en Kotlin. Traduce con ML Kit (Google). Android 8 o superior.
- `ios/` — app nativa en Swift. Traduce con el framework Translation (Apple). iOS 26 o superior.

Son dos programas separados porque cada sistema exige que los teclados se hagan con sus propias
herramientas. Las reglas de texto (`TextLogic`, `Layouts`, `Vocabulary`) están en ambos y **deben cambiarse a la par**.

## Probar en Android

1. En GitHub: **Actions → Teclado Paraba → última ejecución → Artifacts → paraba-android**.
2. Descomprime el archivo, pasa `app-debug.apk` al teléfono, ábrelo y acepta instalar.
3. Abre Paraba y sigue los tres pasos de la pantalla.

Para compilarlo tú: abre la carpeta `android/` en Android Studio, o ejecuta `./gradlew assembleDebug`.

## Probar en iPhone

Requiere una Mac con Xcode 26 y un iPhone con iOS 26 (el simulador no traduce).

```bash
brew install xcodegen     # crea el proyecto de Xcode a partir de project.yml
cd ios && xcodegen generate && open TecladoParaba.xcodeproj
```

En Xcode, elige tu equipo en *Signing & Capabilities* para `Paraba` y `ParabaTeclado`, y pulsa ▶.
Para publicar en el App Store hace falta el Apple Developer Program (de pago).

### Sin Mac: TestFlight

`codemagic.yaml` (en la raíz del repositorio) arma la app y la sube a TestFlight desde Codemagic.
Identificadores: `bo.paraba.teclado`, `bo.paraba.teclado.extension` y el grupo `group.bo.paraba.teclado`.
No se ven en la tienda y no cambian aunque cambie el nombre de la app.

## Privacidad

- El texto se traduce dentro del teléfono; no hay servidor propio ni claves de API.
- La traducción se apaga en contraseñas, correos y direcciones web.
- Solo se guardan las palabras marcadas con ☆.
- En Android, ML Kit puede enviar a Google métricas técnicas de uso (no el texto). Hay que declararlo en
  *Seguridad de los datos* de Google Play.

## Pendiente antes de publicar

- Probar en teléfonos reales, sobre todo la traducción dentro del teclado en iPhone.
- Compatibilidad con TalkBack (lector de pantalla) en Android: las teclas aún no se anuncian.
- Autocorrector y sugerencias de palabras.
- Política de privacidad propia, firma de la app y nombre definitivo.
