# AGENTS.md — BSBApp

**BSBApp** is an offline-first Android Bible reader for the Berean Standard Bible (BSB), built with Kotlin 2.x, Jetpack Compose, Material 3, Navigation 3, Koin, Preferences DataStore, Room (`user.db`), and `BundledSQLiteDriver` with FTS5 (`bsb.db.gzip`).

## Read First

- `docs/reading-design-rules.md` — Authoritative typography, USX genre rendering, pagination, accessibility, annotation, and offline UX rules. Read before UI or reader changes.
- `docs/tech-stack.md` — Architecture, storage design (`bsb.db.gzip` vs. `user.db`), SDK targets (`compileSdk 36`, `targetSdk 35`, `minSdk 26`, JDK 17), and deployment flow.
- `docs/usx-reference/` — Official USX 3.1 docs and RELAX NG schemas (`schema/usx.rng`).
- `README.md` — Overview and distribution.

## Repository Layout

- `bsb_usx.zip` — Source USX 3.1 scripture files (66 books).
- `tools/` — `build_bible_db.py` compiles `bsb_usx.zip` into `app/src/main/assets/bsb.db.gzip`; `verify_bible_db.py` validates counts, omitted verses, and FTS5 queries.
- `app/src/main/java/com/bsbapp/` — `data/` (`bible`, `user`, `prefs`, `repository`), `di/`, and `ui/` (`reader`, `picker`, `search`, `library`, `settings`, `navigation`, `theme`).
- `app/src/test/` & `app/src/androidTest/` — Unit and instrumented tests.

## Workflows & Invariants

- Regenerate/verify scripture DB: `python tools/build_bible_db.py` and `python tools/verify_bible_db.py`.
- Test/build/deploy: `./gradlew testDebugUnitTest`, `./gradlew assembleRelease`, or `./gradlew deployReleaseApk` (copies `BSBApp.apk` to `G:\My Drive\myApps`).
- Keep `bsb.db.gzip` read-only and separate from `BBCCCVVV`-keyed `user.db`; stay strictly offline with no network calls.
