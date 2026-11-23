# BSBApp

An offline Android Bible reading app.

## Overview

- **Platform:** Android
- **Mode:** Offline-first (uses bundled scripture data, including `bsb_usx.zip`)
- **Distribution:** Deployed via Google Drive

## Tech Stack

- **Language & UI:** Kotlin 2.x, Jetpack Compose, Material 3, Jetpack Navigation 3
- **Architecture & DI:** MVVM + Unidirectional Data Flow (`StateFlow`), Koin
- **Offline Data & Search:** Build-time USX 3.1 → gzipped SQLite compiler (`assets/bsb.db.gzip`), direct `BundledSQLiteDriver` (`BibleSqliteStore`) + contentless FTS5 (`verses_fts` + 2-verse `search_windows_fts`), separate `BBCCCVVV`-keyed Room `user.db` + Preferences DataStore + lossless JSON/Markdown backup
- **Build & Tooling:** Gradle Kotlin DSL, Version Catalog, KSP, AGP (`compileSdk 36`, `targetSdk 35`, `minSdk 26`, JDK 17, `arm64-v8a` release ABI filter)

See [docs/tech-stack.md](docs/tech-stack.md) for the full architecture, data pipeline, and rationale.

## Repository Contents

- `bsb_usx.zip` — USX 3.1 source data for the Berean Standard Bible (BSB)
- `docs/tech-stack.md` — Selected tech stack and architecture documentation
- `docs/usx-reference/` — Official USX format reference documentation and RELAX NG schemas

## Deployment

- **Deploy folder:** `G:\My Drive\myApps`

Build the Android APK and copy it to `G:\My Drive\myApps` for distribution and installation on Android devices.
