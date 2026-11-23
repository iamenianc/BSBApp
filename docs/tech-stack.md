# BSBApp Tech Stack & Architecture

This document defines the recommended modern Android tech stack for **BSBApp**, tailored to the repository's USX 3.1 scripture source data (`bsb_usx.zip`) and offline-first Google Drive APK distribution workflow.

## 1. Source Data Profile (`bsb_usx.zip`)

Inspection of `bsb_usx.zip` shapes the storage and rendering architecture:

- **Files & Size:** 66 USX 3.1 XML files (`6.87 MB` uncompressed, `1.65 MB` compressed)
- **Structure:** 1,189 chapters, 31,086 verses, 46,756 `<para>` elements
- **Rich Markup Used:**
  - **Prose & Lists:** `p` (12,283), `li1` (1,343), `li2` (194)
  - **Poetry & Formatting:** `q1` (11,628), `q2` (12,549), `b` stanza breaks (3,303), `pmo` (233), `qr` (223), `qa` (44), `pc` (11)
  - **Headings & Metadata:** `s1` (3,016), `s2` (80), `r` parallel references (1,325), `d` Psalm superscriptions (122), `h` / `toc1`–`toc3` / `mt1`–`mt2`
  - **Inline & Study Features:** 4,854 footnotes (`<note style="f">` with `fr`, `ft`, `fqa`, `fv`), 3,283 cross-references (`<ref>`), and 1,420 red-letter *Words of Jesus* spans (`<char style="wj">`)

Because parsing ~7 MB of XML and indexing 31,086 verses on a mobile device at first launch would waste startup time and battery, BSBApp compiles `bsb_usx.zip` into an indexed SQLite database at build time.

---

## 2. Core Technology Choices

| Layer | Choice | Why |
| :--- | :--- | :--- |
| **Language & Async** | **Kotlin 2.x**, **Coroutines & Flow**, **Kotlin Serialization** | Standard modern Android language with K2 compiler speed, structured concurrency, and type-safe serialization |
| **Build Tooling** | **Gradle Kotlin DSL** (`.kts`), **Version Catalog** (`libs.versions.toml`), **KSP**, **AGP** | Type-safe build scripts, fast symbol processing without legacy `kapt`, and centralized dependency management |
| **Target SDKs** | **`compileSdk = 36`**, **`targetSdk = 35`**, **`minSdk = 26`**, **JDK 17** | Compiles cleanly with AndroidX Navigation 3 (`minCompileSdk = 36`) while targeting Android 15 (API 35) and supporting Android 8.0+ |
| **UI Toolkit** | **Jetpack Compose** + **Material 3** | Declarative UI with adaptive typography, edge-to-edge support, and custom reading themes (Archival Cream, Muted Stone, Soft Charcoal, AMOLED Night, High-Contrast) |
| **Rich Text** | **`AnnotatedString`** + **`LinkAnnotation`** | Renders inline verse numbers (opt-in), OpenType `c2sc` Divine Name small caps, `wj` red-letter text, `q1`/`q2` poetry indents, `b` stanza breaks, Hebrew serif `qa` fallback, and clickable footnotes/cross-references |
| **Navigation** | **Jetpack Navigation 3 (`androidx.navigation3`)** | Stable Compose-first navigation with a developer-owned `SnapshotStateList` back stack and native adaptive multi-pane support |
| **Architecture & DI** | **MVVM + UDF (`StateFlow`)**, **Koin** | Clean unidirectional data flow; Koin uses pure Kotlin DSL with fast incremental builds and minimal boilerplate |
| **Scripture DB & Search** | **Direct `BundledSQLiteDriver`** (`BibleSqliteStore`) + **SQLite FTS5** | Queries pre-compiled `assets/bsb.db.gzip` directly (bypassing Room schema-hash constraints and enabling contentless FTS5 `unicode61 remove_diacritics 2`, BM25, and SQL `GLOB` case-sensitive filters identically on every Android device) |
| **User Data & Settings** | **User Room DB** (`user.db`, keyed by `BBCCCVVV`) + **Preferences DataStore** | Isolates ribbons, word-anchored highlights, notes, bookmarks, and history from read-only scripture updates with atomic `@Transaction` lossless JSON restore; DataStore handles typography/theme/last-read state |
| **USX Build Pipeline** | **Python 3** preprocessor (`tools/build_bible_db.py`) + `tools/verify_bible_db.py` | Pre-compiles `bsb_usx.zip` into deterministic `app/src/main/assets/bsb.db.gzip` (`noCompress += "gzip"`) at build time |
| **Testing** | **JUnit**, **Kotlin Test**, **Turbine**, **Android Instrumented Tests**, **Python checks** | Covers USX-to-SQLite data integrity, FTS5 & case-sensitive search queries, fuzzy annotation anchoring, transactional JSON backup/restore, and emulator visual checks |
| **Release & Deploy** | **Signed Release APK** (`R8` + resource shrinking + `arm64-v8a` ABI filter) → `G:\My Drive\myApps\BSBApp.apk` | Produces a compact (~15 MB), self-contained offline APK for modern 64-bit Android phones and deploys straight to Google Drive *(note: debug builds retain `x86_64` for emulator testing; add `armeabi-v7a` only if targeting legacy 32-bit Android e-ink devices)* |

---

## 3. Data & Storage Architecture

### Pre-Built Scripture Store (`assets/bsb.db.gzip` → `BibleSqliteStore`)
1. A build-time Python script (`tools/build_bible_db.py`) reads `bsb_usx.zip` and outputs a deterministic gzip-9 SQLite archive (`app/src/main/assets/bsb.db.gzip`, using `.gzip` + `noCompress += "gzip"` so Android AAPT2 never strips or re-inflates `.gz`) containing:
   - Normalized tables for `books` (Protestant & Tanakh orders), `chapters` (with mid-sentence continuation detection), `blocks` (preserving all USX paragraph styles + backfilled `start_verse` on `s1`/`s2` pericope headings), `verse_segments` (monotonic per-verse across poetic blocks), `verses` (keyed by canonical `BBCCCVVV` integer IDs), `omitted_verses` (mapping the 16 omitted traditional verses to anchor footnotes), `inline_spans` (`wj` + `nd` Divine Name), `footnotes`, and `cross_refs`.
   - Contentless **FTS5** virtual tables (`verses_fts` + 2-verse overlapping `search_windows_fts`) configured with `tokenize="unicode61 remove_diacritics 2"` and typographic punctuation normalization.
2. On first IO query (lazily off the main thread on `Dispatchers.IO`, never blocking cold-start UI), `BibleSqliteStore` streams and decompresses `assets/bsb.db.gzip` once per `BUNDLED_DB_VERSION` via atomic `.tmp` rename to internal storage and opens it read-only via `BundledSQLiteDriver`. Every subsequent launch verifies the unpacked file in `< 1ms`.

### Separate User Store (`user.db` & DataStore)
- **`user.db` (Room + `BundledSQLiteDriver`):** Physical-book Ribbons (2–4), word-anchored Highlights, collapsible Margin Notes, Bookmarks, and Reading History keyed by canonical `BBCCCVVV` integer `verse_id`s with atomic `@Transaction` lossless JSON backup/restore and human-readable Markdown export.
- **Preferences DataStore:** Stores typography (font family, font size, line height, margins), reading theme (Archival Cream / Muted Stone / Soft Charcoal / AMOLED Night / High-Contrast Light & Dark), reading mode (Continuous Scroll / Paginated Pages), E-Ink instant-cut mode, red-letter toggle, verse-number & heading toggles (off by default), canonical order, and last-read location.

---

## 4. Planned Project Layout

```text
BSBApp/
├── bsb_usx.zip                         # BSB USX 3.1 source archive
├── docs/
│   ├── tech-stack.md                   # This document
│   └── usx-reference/                  # Official UBS USX specification & schemas
├── tools/
│   └── build_bible_db.py               # Compiles bsb_usx.zip -> bsb.db (with FTS5)
├── gradle/
│   └── libs.versions.toml              # Centralized version catalog
└── app/
    └── src/main/
        ├── assets/bsb.db               # Pre-built offline scripture database
        └── java/com/bsbapp/            # (or Kotlin source root)
            ├── data/
            │   ├── bible/              # Read-only Room entities, FTS5 entity, BibleDao
            │   ├── user/               # Bookmarks, highlights, notes, history Room DB
            │   ├── prefs/              # DataStore reader settings
            │   └── repository/         # BibleRepository, UserDataRepository
            ├── di/                     # Koin modules
            └── ui/
                ├── navigation/         # Navigation 3 back stack & adaptive scenes
                ├── reader/             # Chapter view, USX paragraph/poem/note rendering
                ├── picker/             # Book & chapter selector
                ├── search/             # Offline FTS5 search screen
                ├── library/            # Bookmarks, highlights, notes, history
                └── theme/              # Material 3 + reading palettes & typography
```

---

## 5. Build & Google Drive Deployment Workflow

1. **Pre-build / update data (when `bsb_usx.zip` or schema changes):** Run `tools/build_bible_db.py` to regenerate `app/src/main/assets/bsb.db` and verify book/chapter/verse/footnote counts.
2. **Build signed APK:** `./gradlew assembleRelease` (with R8 code/resource shrinking enabled so the final APK stays compact alongside the bundled DB).
3. **Deploy:** Copy `app/build/outputs/apk/release/app-release.apk` (via a Gradle task or PowerShell script) to `G:\My Drive\myApps\BSBApp.apk` for offline installation on Android devices.
