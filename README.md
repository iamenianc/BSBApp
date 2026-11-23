# BSBApp

An offline Android Bible reading app.

## Overview

- **Platform:** Android
- **Mode:** Offline-first (uses bundled scripture data, including `bsb_usx.zip`)
- **Distribution:** Deployed via Google Drive

## Tech Stack

- **Language & UI:** Kotlin 2.x, Jetpack Compose, Material 3, Jetpack Navigation 3
- **Architecture & DI:** MVVM + Unidirectional Data Flow (`StateFlow`), Koin
- **Offline Data & Search:** Build-time USX 3.1 → SQLite compiler (`bsb.db`), Room + `BundledSQLiteDriver` + FTS5 for scripture/search, separate Room DB + Preferences DataStore for user bookmarks/notes/settings
- **Build & Tooling:** Gradle Kotlin DSL, Version Catalog, KSP, AGP targeting Android API 35 (`minSdk 26`, JDK 17)

See [docs/tech-stack.md](docs/tech-stack.md) for the full architecture, data pipeline, and rationale.

## Repository Contents

- `bsb_usx.zip` — USX 3.1 source data for the Berean Standard Bible (BSB)
- `docs/tech-stack.md` — Selected tech stack and architecture documentation
- `docs/usx-reference/` — Official USX format reference documentation and RELAX NG schemas

## Deployment

- **Deploy folder:** `G:\My Drive\myApps`

Build the Android APK and copy it to `G:\My Drive\myApps` for distribution and installation on Android devices.
