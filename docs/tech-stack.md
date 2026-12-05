# BSBApp Tech Stack & Architecture

This document describes the modern Android tech stack and architecture implemented in **BSBApp**, tailored to the repository's USX 3.1 scripture source data (`bsb_usx.zip`) and offline-first Google Drive APK distribution workflow.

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
| **Language & Async** | **Kotlin 2.4**, **Coroutines & Flow**, **Kotlin Serialization** | Standard modern Android language with K2 compiler speed, structured concurrency, and type-safe serialization |
| **Build Tooling** | **Gradle 9.6** (Kotlin DSL `.kts`), **AGP 9.5** (built-in Kotlin), **Version Catalog** (`libs.versions.toml`), **KSP2** | Type-safe build scripts, AGP 9 built-in Kotlin without the legacy `kotlin-android` plugin, fast symbol processing without legacy `kapt`, and centralized dependency management |
| **Target SDKs** | **`compileSdk = 36`**, **`targetSdk = 35`**, **`minSdk = 26`**, **JDK 17** | Compiles cleanly with AndroidX Navigation 3 (`minCompileSdk = 36`) while targeting Android 15 (API 35) and supporting Android 8.0+ |
| **UI Toolkit** | **Jetpack Compose** + **Material 3** + **Jetpack WindowManager** | Declarative UI with adaptive typography, edge-to-edge support, foldable hinge posture awareness, and custom paper palettes (Archival Cream, Muted Stone, Soft Charcoal, AMOLED Night, High-Contrast Paper & Night) |
| **Rich Text** | **`AnnotatedString`** + **`LinkAnnotation`** + **`TextMeasurer`** | Renders opt-in inline verse numbers, Literata dynamic optical sizing (`opsz`), OpenType `c2sc` Divine Name small caps, `wj` red-letter text, `q1`/`q2` poetry indents, `b` stanza breaks, Frank Ruhl Libre Hebrew `qa` fallback, exact mid-paragraph pagination, and clickable footnotes/cross-references |
| **Navigation** | **Jetpack Navigation 3 (`androidx.navigation3`)** | Stable Compose-first navigation with a developer-owned `SnapshotStateList` back stack and native adaptive multi-pane support |
| **Architecture & DI** | **MVVM + UDF (`StateFlow`)**, **Koin** | Clean unidirectional data flow; Koin uses pure Kotlin DSL with fast incremental builds and minimal boilerplate |
| **Scripture DB & Search** | **Direct `BundledSQLiteDriver`** (`BibleSqliteStore`) + **SQLite FTS5** | Queries pre-compiled `assets/bsb.db.gzip` directly (bypassing Room schema-hash constraints and enabling contentless FTS5 `unicode61 remove_diacritics 2`, BM25, and SQL `GLOB` case-sensitive filters identically on every Android device) |
| **User Data & Settings** | **User Room DB** (`user.db` v3, keyed by `BBCCCVVV`) + **Preferences DataStore** | Isolates word-anchored highlights, margin notes, bookmarks, reading history, and per-book progress (`book_progress`) from read-only scripture updates with atomic `@Transaction` lossless JSON backup/restore (`BsbBackupArchive` v3, including settings) and Markdown export; DataStore handles typography/theme/reading-flow/last-read state |
| **USX Build Pipeline** | **Python 3** preprocessor (`tools/build_bible_db.py`) + `tools/verify_bible_db.py` | Pre-compiles `bsb_usx.zip` into deterministic `app/src/main/assets/bsb.db.gzip` (`noCompress += "gzip"`) at build time |
| **Testing** | **JUnit 4**, **`kotlinx-coroutines-test`**, **Turbine**, **Android Instrumented Tests** (Compose UI Test), **Python checks** | Covers USX-to-SQLite data integrity, FTS5 & case-sensitive search queries, fuzzy annotation anchoring, pagination, reference parsing, transactional JSON backup/restore, and instrumented checks |
| **Release & Deploy** | **Signed Release APK** (`R8` + resource shrinking + `arm64-v8a` ABI filter) → `G:\My Drive\myApps\BSBApp.apk` | Produces a compact (~15 MB), self-contained offline APK for modern 64-bit Android phones and deploys straight to Google Drive *(note: debug builds retain `x86_64` for emulator testing; add `armeabi-v7a` only if targeting legacy 32-bit Android e-ink devices)* |

---

## 3. Data & Storage Architecture

### Pre-Built Scripture Store (`assets/bsb.db.gzip` → `BibleSqliteStore`)
1. A build-time Python script (`tools/build_bible_db.py`) reads `bsb_usx.zip` and outputs a deterministic gzip-9 SQLite archive (`app/src/main/assets/bsb.db.gzip`, using `.gzip` + `noCompress += "gzip"` so Android AAPT2 never strips or re-inflates `.gz`) containing:
   - Normalized tables for `db_meta`, `books` (Protestant & Tanakh orders), `chapters` (with mid-sentence continuation detection), `blocks` (preserving all USX paragraph styles + backfilled `start_verse` on `s1`/`s2` pericope headings), `verse_segments` (monotonic per-verse across poetic blocks), `verses` (keyed by canonical `BBCCCVVV` integer IDs), `omitted_verses` (mapping the 16 omitted traditional verses to anchor footnotes), `inline_spans` (`wj` + `nd` Divine Name), `footnotes`, `cross_refs`, and `search_windows`.
   - Contentless **FTS5** virtual tables (`verses_fts` + 2-verse overlapping `search_windows_fts`) configured with `tokenize="unicode61 remove_diacritics 2"` and typographic punctuation normalization.
2. On first IO query (lazily off the main thread on `Dispatchers.IO`, never blocking cold-start UI), `BibleSqliteStore` streams and decompresses `assets/bsb.db.gzip` once per `BUNDLED_DB_VERSION` (currently `v2`, unpacked to `bsb_v2.db`) via atomic `.tmp` rename to internal storage and opens it read-only via `BundledSQLiteDriver`. Every subsequent launch verifies the unpacked file in `< 1ms`.

### Separate User Store (`user.db` & DataStore)
- **`user.db` (Room v3 + `BundledSQLiteDriver`):** Word-anchored Highlights, collapsible Margin Notes, Bookmarks, Reading History, and per-book Reading Progress (`book_progress`) keyed by canonical `BBCCCVVV` integer `verse_id`s (legacy `ribbons` table removed in v3), with atomic `@Transaction` lossless JSON backup/restore (`BsbBackupArchive` v3, including `ReaderSettingsSnapshot`) and human-readable Markdown export.
- **Preferences DataStore:** Stores typography (font family: Literata / EB Garamond / Source Serif 4 / Spectral / Alegreya / Atkinson Hyperlegible, font size, line height, margins, justification), reading theme (Archival Cream / Muted Stone / Soft Charcoal / AMOLED Night / High-Contrast Paper & Night, plus optional system Light/Dark mapping), reading mode (Continuous Scroll / Paginated Pages), page-turn tap mode (Left-Right / Swipe Only / One-Handed), volume-key page turning, chapter numeral style (Margin / Drop), E-Ink instant-cut mode, keep-screen-awake & brightness override, red-letter toggle, verse-number & heading toggles (off by default), canonical order, copy format, picker preferences, and last-read location (`blockId`, `blockScrollFraction`, `charOffset`).

---

## 4. Project Layout

```text
BSBApp/
├── AGENTS.md                           # Concise agent orientation guide
├── README.md                           # Project overview & deployment summary
├── bsb_usx.zip                         # BSB USX 3.1 source archive (66 books)
├── docs/
│   ├── README.md                       # Documentation index
│   ├── tech-stack.md                   # This document
│   └── usx-reference/                  # Official UBS USX 3.1 specification & RELAX NG schemas
├── tools/
│   ├── build_bible_db.py               # Compiles bsb_usx.zip -> assets/bsb.db.gzip (with FTS5)
│   └── verify_bible_db.py              # Validates corpus counts, omitted verses & FTS5 search
├── gradle/
│   └── libs.versions.toml              # Centralized version catalog
├── webApp/                             # Web app (React, Vite, Three.js) -> GitHub Pages
└── app/
    └── src/
        ├── main/
        │   ├── assets/
        │   │   ├── bsb.db.gzip         # Pre-built offline scripture database (gzip-9)
        │   │   └── licenses/           # SIL OFL font license texts
        │   ├── res/font/               # Bundled fonts (Literata, EB Garamond, Source Serif 4, Spectral, Alegreya, Atkinson Next, Frank Ruhl Libre)
        │   └── java/com/bsbapp/
        │       ├── data/
        │       │   ├── bible/          # Direct BundledSQLiteDriver store (BibleSqliteStore) & entities (VerseId)
        │       │   ├── user/           # Room v3 user.db (highlights, notes, bookmarks, history, book_progress)
        │       │   ├── prefs/          # Preferences DataStore (ReaderPreferences)
        │       │   └── repository/     # BibleRepository, UserDataRepository, AnnotationAnchorResolver, ReferenceParser
        │       ├── di/                 # Koin module (AppModules)
        │       └── ui/
        │           ├── navigation/     # Navigation 3 routes (AppRoutes)
        │           ├── reader/         # ReaderScreen, Scroll/Paginated canvases, BookPaginator & measurers, ParagraphBlockView & typography/headers/geometry, Editorial controls/chrome/sheets, ReaderViewModel & domain controllers
        │           ├── picker/         # Book/chapter/verse selector & quick reference jump
        │           ├── search/         # Offline FTS5 & case-sensitive search screen
        │           ├── library/        # Study Archive (notes, highlights, bookmarks, recent passages)
        │           ├── settings/       # Typography & display settings, SAF backup/restore, ColophonScreen
        │           └── theme/          # Paper palettes, BsbFonts & monochrome EditorialIcons
        ├── test/java/com/bsbapp/       # JVM unit tests (anchors, paginator, parser, FTS, typography)
        └── androidTest/java/com/bsbapp/# Instrumented Android tests
```

---

## 5. Build & Google Drive Deployment Workflow

1. **Pre-build / update data (when `bsb_usx.zip` or schema changes):** Run `python tools/build_bible_db.py` to regenerate `app/src/main/assets/bsb.db.gzip`, then `python tools/verify_bible_db.py` to verify corpus counts, omitted verses, and FTS5 queries.
2. **Test & build signed APK:** Run `./gradlew testDebugUnitTest` and `./gradlew assembleRelease` (with R8 code/resource shrinking and `arm64-v8a` ABI filter enabled so the final APK stays compact alongside the bundled DB).
3. **Deploy (Android):** Run `./gradlew deployReleaseApk` (depends on `assembleRelease`), which copies `app/build/outputs/apk/release/app-release.apk` to `G:\My Drive\myApps\BSBApp.apk` for offline installation on Android devices.
4. **Deploy (Web App):** Web app deployment is to GitHub Pages (`https://iamenianc.github.io/BSBApp/`), built from `webApp/` with `npm run build` and deployed via `.github/workflows/deploy-web.yml`.
