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
| **Target SDKs** | **`compileSdk = 35`**, **`targetSdk = 35`**, **`minSdk = 26`**, **JDK 17** | Matches the local Android 15 (API 35) SDK and Java 17 toolchain while covering Android 8.0+ |
| **UI Toolkit** | **Jetpack Compose** + **Material 3** | Declarative UI with adaptive typography, edge-to-edge support, and custom reading themes (Light, Sepia, Dark, AMOLED) |
| **Rich Text** | **`AnnotatedString`** + **`LinkAnnotation`** | Renders inline verse numbers, `wj` red-letter text, `q1`/`q2` poetry indents, `b` stanza breaks, and tappable footnotes/cross-references |
| **Navigation** | **Jetpack Navigation 3 (`androidx.navigation3`)** | Stable Compose-first navigation with a developer-owned `SnapshotStateList` back stack and native adaptive multi-pane support |
| **Architecture & DI** | **MVVM + UDF (`StateFlow`)**, **Koin** | Clean unidirectional data flow; Koin uses pure Kotlin DSL with fast incremental builds and minimal boilerplate |
| **Scripture DB & Search** | **Room** + **`BundledSQLiteDriver`** (`androidx.sqlite:sqlite-bundled`) + **`@Fts5`** | Bundles SQLite directly so FTS5 (BM25 ranking, prefix/phrase queries, `unicode61` tokenizer) works identically on every Android device |
| **User Data & Settings** | Separate **User Room DB** + **Preferences DataStore** | Isolates bookmarks, highlights, notes, and history from read-only scripture updates; DataStore handles reader font/theme/last-read state |
| **USX Build Pipeline** | **Python 3** preprocessor + `docs/usx-reference/schema/usx.rng` | Pre-compiles `bsb_usx.zip` into `app/src/main/assets/bsb.db` at build time for instant cold start |
| **Testing** | **JUnit**, **Kotlin Test**, **Turbine**, **Compose UI Test**, **Python checks** | Covers USX-to-SQLite data integrity, DAO/FTS5 search queries, ViewModel state flows, and reader UI interactions |
| **Release & Deploy** | **Signed Release APK** (`R8` + resource shrinking) → `G:\My Drive\myApps` | Produces a compact, self-contained offline APK and copies it straight to the Google Drive deploy folder |

---

## 3. Data & Storage Architecture

### Pre-Built Scripture Store (`bsb.db`)
1. A build-time Python script reads `bsb_usx.zip`, optionally validates against `docs/usx-reference/schema/usx.rng`, and outputs a deterministic SQLite file (`app/src/main/assets/bsb.db`) with:
   - Normalized tables for books, chapters, paragraphs/blocks (preserving USX `style` like `p`, `q1`, `q2`, `b`, `s1`, `d`), verses, inline spans (`wj`), footnotes (`fr`/`ft`/`fqa`/`fv`), and `<ref>` targets.
   - An **FTS5** virtual table indexing verse text for instant offline keyword and phrase search.
2. On app startup (or when a bundled DB version code increments), a lightweight version-checked helper copies `assets/bsb.db` to app storage before opening it via Room with `BundledSQLiteDriver`. *(Copying before opening avoids Room's `createFromAsset()` + custom `SQLiteDriver` incompatibility while guaranteeing FTS5 support across all Android OEMs.)*

### Separate User Store (`user.db` & DataStore)
- **`user.db` (Room):** Bookmarks, verse highlights, personal notes, and reading history keyed by canonical book/chapter/verse IDs. Keeping this separate from `bsb.db` allows replacing `bsb.db` cleanly if the scripture text or schema is updated.
- **Preferences DataStore:** Stores typography (font family, font size, line height), reading theme (Light / Sepia / Dark / AMOLED), red-letter toggle, verse-number visibility, and last-read location.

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
