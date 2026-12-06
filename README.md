# BSBApp

An offline Android Bible reading app.

## Overview

- **Platform:** Android (`app/`) — the companion web reader lives in [BSBWeb](https://github.com/iamenianc/BSBWeb)
- **Mode:** Offline-first (uses bundled scripture data, including `bsb_usx.zip`)
- **Distribution:** Android APK deployed via Google Drive

## Tech Stack

- **Language & UI:** Kotlin 2.4, Jetpack Compose, Material 3, Jetpack Navigation 3
- **Architecture & DI:** MVVM + Unidirectional Data Flow (`StateFlow`), Koin
- **Offline Data & Search:** Build-time USX 3.1 → gzipped SQLite compiler (`assets/bsb.db.gzip`), direct `BundledSQLiteDriver` (`BibleSqliteStore`) + contentless FTS5 (`verses_fts` + 2-verse `search_windows_fts`), separate `BBCCCVVV`-keyed Room `user.db` + Preferences DataStore + lossless JSON/Markdown backup
- **Build & Tooling:** Gradle 9.6 (Kotlin DSL), AGP 9.5 (built-in Kotlin), Version Catalog, KSP2 (`compileSdk 36`, `targetSdk 35`, `minSdk 26`, JDK 17, `arm64-v8a` release ABI filter)

See [docs/tech-stack.md](docs/tech-stack.md) for the full architecture, data pipeline, and rationale.

## Repository Contents

- `AGENTS.md` — Concise repository orientation and workflow guide for coding agents
- `bsb_usx.zip` — USX 3.1 source data for the Berean Standard Bible (BSB)
- `tools/` — `build_bible_db.py` (USX → `assets/bsb.db.gzip` compiler) and `verify_bible_db.py` (integrity & FTS5 suite)
- `app/` — Android app source (`com.bsbapp`), bundled `assets/bsb.db.gzip`, fonts/OFL licenses, and unit/instrumented tests
- `docs/tech-stack.md` — Implemented tech stack, storage architecture, and project layout
- `docs/usx-reference/` — Official USX 3.1 format reference documentation and RELAX NG schemas

## Deployment

### Android APK
- **Deploy folder:** `G:\My Drive\myApps`

Run `./gradlew deployReleaseApk` to build the release APK (`assembleRelease`) and copy it to `G:\My Drive\myApps\BSBApp.apk` for distribution and installation on Android devices.
