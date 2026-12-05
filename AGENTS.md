# AGENTS.md — BSBApp

**BSBApp** is a strictly offline Android reader for the Berean Standard Bible (BSB). Stack: Kotlin 2.4, AGP 9.5 (Gradle 9.6, built-in Kotlin), Jetpack Compose, Material 3, Navigation 3, Koin, Preferences DataStore, Room (`user.db`), and `BundledSQLiteDriver` with FTS5 (`bsb.db.gzip`).

## Context & References

- `docs/tech-stack.md` — Read before architectural or storage changes (`bsb.db.gzip` vs. `user.db`, SDK targets: `compileSdk 36`, `targetSdk 35`, `minSdk 26`, JDK 17).
- `docs/usx-reference/` — Official USX 3.1 docs and RELAX NG schema (`schema/usx.rng`) for scripture parsing.
- `README.md` — Project overview and distribution notes.

## Repository Map

- `bsb_usx.zip` — Source USX 3.1 scripture files (66 books).
- `tools/` — `build_bible_db.py` builds `app/src/main/assets/bsb.db.gzip` from `bsb_usx.zip`; `verify_bible_db.py` validates verse counts, omitted verses, and FTS5 queries.
- `app/src/main/java/com/bsbapp/` — `data/` (`bible`, `user`, `prefs`, `repository`), `di/`, and `ui/` (`reader`, `picker`, `search`, `library`, `settings`, `navigation`, `theme`).
- `app/src/test/` & `app/src/androidTest/` — Unit and instrumented tests.
- `webApp/` — Web app (React, TypeScript, Vite, Three.js), deployed to GitHub Pages (`https://iamenianc.github.io/BSBApp/`) via `.github/workflows/deploy-web.yml`.

## Commands & Invariants

- **Strict offline invariant:** Never add network permissions, HTTP clients, or remote calls.
- **Database separation:** Keep `bsb.db.gzip` read-only and separate from `BBCCCVVV`-keyed `user.db`.
- **No pills or chips:** Never use pill/capsule shapes or chip components anywhere in the UI.
- **Scripture DB:** Regenerate and verify with `python tools/build_bible_db.py` and `python tools/verify_bible_db.py`.
- **Test & build:** Run `./gradlew testDebugUnitTest` for unit tests and `./gradlew assembleRelease` for release builds.
- **Deploy (Android):** Run `./gradlew deployReleaseApk` when finishing a body of work to copy `BSBApp.apk` to Google Drive (`G:\My Drive\myApps`).
- **Deploy (Web App):** Web app deployment is via GitHub Pages at `https://iamenianc.github.io/BSBApp/`. Verify locally with `npm --prefix webApp run build` (`webApp/dist/`), then push changes under `webApp/` to `main` (or run `gh workflow run deploy-web.yml`) to trigger `.github/workflows/deploy-web.yml` and verify the live site. Do not deploy manually to AWS Lightsail, Amplify, or S3/CloudFront.
- **Device & UI verification:** Use `android-cli` (`android`) for emulator control, APK installation, and UI/layout inspection; target the `galaxyflip` emulator by default.
- **Session naming:** Rename the current conversation session (via `ConversationService/UpdateConversation` using the `conversations` skill) to reflect the latest completed job.
