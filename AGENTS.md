# AGENTS.md

Guide for AI coding agents working on Areada, an offline Android reader written in Kotlin and Jetpack Compose.

## Hard rules
- Keep the app small. Ask before adding a dependency, and do not add proprietary libraries.
- `minSdk` is 23. Do not call newer APIs without a version check. For example, `File.toPath()` needs API 26.
- Keep changes focused. Do not reformat or refactor unrelated code.

## Build and test

Requires JDK 17 and Android SDK 36.

```bash
./gradlew assembleDebug
./gradlew testDebugUnitTest
python3 scripts/check_i18n_strings.py
```

Never claim that something works unless you built and ran it. Say what you could not check.

## Layout

All paths are under `app/src/main/java/app/areada/`.

| Path | Contents |
|---|---|
| `MainActivity.kt` | Entry point |
| `data/` | Library, preferences, notes, caching, book containers |
| `reader/` | Format handling: EPUB, FB2, Markdown, PDF, dictionary |
| `ui/home/` | Library screen |
| `ui/reader/` | Reader screens, WebView, settings sheet |
| `ui/theme/` | Theme |

Unit tests are in `app/src/test/java/app/areada/`.

## Conventions

- Put user-facing text in `res/values/strings.xml`. Translations are in the other `values-*` folders.
- Do file reading and parsing off the main thread.
- Treat imported files as untrusted: limit sizes and reject unsafe archive paths.

## Dictionary feature

Present only if `areada-dictionary.patch` has been applied.

- `reader/dictionary/StarDict.kt`: StarDict parser adapted from Liseur (MIT). Keep its license header.
- `reader/dictionary/DictionaryStore.kt`: imports one `.zip` and looks up words.
- `ui/reader/DictionaryWebView.kt`: adds "Define" to the selection menu.
- `ui/reader/ReaderSettingsSheet.kt`: the import button.

Known gaps:

- TXT files and the normal PDF page view have no "Define" action.
- Dictionary labels and messages are hardcoded in English and need moving to string resources.

## Before finishing

1. Run the build and tests.
2. Manually test on an EPUB: select a word, tap "Define", and try with no dictionary installed.
3. Summarize what changed and what was not tested.
