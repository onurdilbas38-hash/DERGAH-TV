# DERGAH TV

IPTV-Player für Android TV (Kotlin, Jetpack Compose, Media3/ExoPlayer).

## Funktionen
- Anmeldung per **Xtream Codes** oder **M3U-URL** (+ optionale XMLTV-EPG-URL), mehrere Profile
- **Live TV** wie ein SAT-Receiver: Hoch/Runter = Sender wechseln, Zifferntasten = Sendernummer, OK/Links = Senderliste, Rechts/Info = Infobanner
- Infobanner mit Logo, Sendernummer, EPG (jetzt/danach, Fortschritt), **Auflösung**, **FPS**, Video-/Audio-Codec
- **Filme** und **Serien** mit Details, Staffeln, Folgen
- **Favoriten**, **Zuletzt gesehen**, **Weiterschauen**
- **Catch-up / Archiv** (Xtream, wenn der Anbieter es unterstützt)
- **Jugendschutz-PIN** (Standard: `0000`), Erwachsenen-Kategorien automatisch gesperrt
- Audio- und Untertitelspur wählbar
- Oberfläche Deutsch / Türkisch

## Build
Jeder Push auf `main` baut per GitHub Actions eine signierte APK und veröffentlicht sie als Release.

Direkter Download der neuesten Version:
`https://github.com/onurdilbas38-hash/DERGAH-TV/releases/latest/download/DERGAH-TV.apk`

Hinweis: Die App enthält keine Inhalte. Sie spielt nur ab, was dein eigener IPTV-Anbieter bereitstellt.
