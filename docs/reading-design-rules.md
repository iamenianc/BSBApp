# BSBApp Reading & Design Rules

Unified typographic, layout, interaction, and architectural rules tailored to **BSBApp**—an offline-first Android reader built around the bundled Berean Standard Bible (`bsb_usx.zip` → `assets/bsb.db.gzip`) and local user storage (`user.db` + DataStore).

---

## I. Typography & USX Genre Structure

### 1. High-Craft Book Typography & Accessible Type Options
- Default to a resilient serif typeface with balanced x-height, crisp italics, and generous counters designed for long-form reading, while offering an accessible **humanist sans-serif / high-legibility typeface** option (e.g., *Atkinson Hyperlegible*) in typography settings for readers with dyslexia or low vision.
- Preserve full OpenType feature tables (`smcp`/`c2sc` true small caps for the Divine Name `LORD`, old-style numerals, and proper ligatures) plus Latin Extended diacritics used in BSB (`ē`, `ō`). When subsetting font assets for APK size, never strip OpenType small-caps, numeral, or extended Latin tables.
- Pair the primary serif with a **matching Hebrew serif fallback** covering `א`–`ת` so Psalm 119 acrostic headings (`qa`) never fall back to a jarring system sans-serif.
- Pair a `1.5–1.65` line height with restrained paragraph spacing for effortless multi-hour reading.
- Include a quiet **Colophon / About** view in Settings noting the BSB Public Domain (CC0) edition date, `bsb.db` build version, and required SIL Open Font License (OFL) / open-source font copyright notices.

### 2. Strict Typographic Measure & Adaptive Accessibility Scaling
- Target a **60–75 character** line measure at default reading sizes (`16–20sp`).
- On phones in portrait, render a single column framed by balanced margins. On unfolded foldables, tablets, and landscape displays, either center a single generous column or render a two-page book spread with subtle spine-gutter shading.
- **Graceful Degradation Thresholds:** When effective type size (user preference × Android `fontScale`, such as `150%–200%` accessibility scaling) reaches `≥ 24sp`, relax the measure to **35–45 characters**, collapse two-page spreads to a single column, and suspend drop chapter numerals and strict cross-spread baseline-grid snapping so large print never clips or leaves awkward gaps.

### 3. Even Typographic Texture, Hyphenation & Optical Margins
- Balance column width, word spacing, and line breaks so pages read as calm, uniform blocks of type without distracting rivers: enable full hyphenation (`HyphenationFrequency.FullFast` on API 33+, falling back to `Full` or clean ragged-right alignment on API 26–32 and narrow columns `< 45` characters) alongside tuned `JustificationMode.InterWord`.
- Because neither Android `StaticLayout` nor Jetpack Compose `Text` natively supports hanging punctuation or optical margin protrusion, treat prose edges via balanced line breaking by default and implement true optical protrusion only via custom line-by-line `TextLayoutResult` / Canvas shaping where warranted.

### 4. Consistent Vertical Rhythm & Active Whitespace
- Anchor prose, poetic stanzas, and marginal indicators to a shared vertical baseline grid so lines align horizontally across opposing pages in two-page spreads (suspended automatically above the Rule 2 large-print threshold).
- Enforce explicit `LineHeightStyle` alignment and `includeFontPadding = false` (with measured cap-height/baseline offsets for drop chapter numerals) so OEM font metric variations never break vertical rhythm.
- Use generous, classically proportioned margins as active framing, strictly honoring Android display cutouts, rounded corners, and system gesture bars (`WindowInsets`).

### 5. Literary Genre Typesetting from USX Styles
Map rendering directly to `bsb_usx.zip` paragraph styles (`<para>`) and inline styles (`<char>`) rather than flattening verses into uniform blocks:
- **Narrative & Epistolary Prose (`p`):** Continuous paragraphs with classic first-line indents instead of verse-by-verse line breaks.
- **Poetry & Wisdom (`q1`, `q2`, `b`, `qr`, `qa`):** Deliberate line breaks, hanging indents for parallel stanzas, right-aligned refrains (`qr`), acrostic headers (`qa` with Hebrew serif fallback), and extra vertical breathing room at stanza breaks (`b`).
- **Divisions, Superscriptions, Lists, & Block Letters (`ms`, `mr`, `d`, `li1`, `li2`, `pmo`, `pc`):** Subtle spatial shifts and indents to preserve Psalm book divisions (`ms`/`mr`), Psalm titles (`d`), legal codes/genealogies (`li1`/`li2`), and embedded letters/hymns (`pmo`/`pc`).
- **Additional USX Compatibility:** `bsb_usx.zip` emits only `<para>` styles `h`, `toc1`–`toc3`, `mt1`–`mt2`, `ms`, `mr`, `s1`, `s2`, `r`, `d`, `qa`, `p`, `q1`, `q2`, `b`, `qr`, `li1`, `li2`, `pmo`, `pc` and `<char>` styles `wj`, `fr`, `ft`, `fqa`, `fv` (no `\nb`, `\add`, `\tl`, `\qs`, `\m`/`\mi`/`\pi`, or USX tables). Still, map those tags gracefully in the USX compiler if a future edition introduces them (`\add`/`\tl` italic, `\qs` right-aligned, `\m`/`\mi`/`\pi` flush or indented continuation, `\nb` no-break paragraph, and clean table rows `tr`/`th`/`tc`).

---

## II. Textual Flow, Boundaries & References

### 6. Clean Body Canvas, Disambiguated Peek & Accessibility Semantics
- Strip inline superscript verse numbers, footnote markers, cross-reference letters, and editorial section headings (`s1`, `s2`, `r`) from the default reading canvas so narrative and arguments flow uninterrupted.
- **Gesture Disambiguation (No Long-Press Collision):** Reserve **long-press + drag** exclusively for Android text selection (Rule 17). Reveal exact verse coordinates via a **single tap on a word/verse span** in the center reading zone (summoning a momentary floating/margin coordinate pill alongside chrome, auto-dismissed on scroll or timeout), via a **verse-coordinate badge inside the selection action bar**, or via hardware-keyboard shortcut.
- Indicate available USX footnotes (`<note style="f">`) and cross-references (`<ref>`) through subtle, non-intrusive margin ticks or quiet underline cues—never inline superscript clutter.
- **TalkBack & Screen-Reader Semantics:** Hiding verse numbers, `s1`/`s2` headings, and footnote cues visually MUST NOT strip them from the Android Accessibility Tree (`Semantics`). Expose `s1`/`s2` pericope titles as `heading()` landmarks, preserve logical verse boundaries, and attach custom `AccessibilityAction`s (*"Peek verse reference"*, *"Open footnote/cross-reference"*, *"Highlight or add note"*) so TalkBack and Switch Access users navigate structurally without relying on visual gestures.

### 7. Anchored Marginal & Inline Reference Views & Textual Variants
- Open footnotes and cross-references in a quiet inline expansion or anchored bottom/margin sheet so checking context never forces a disruptive page jump or loses the reader's place.
- **Multi-Passage Cross-References:** When a `<para style="r">` or footnote contains multiple targets or ranges (e.g., `Genesis 5:1–32; Genesis 10:1–32`), list each target as a selectable item in the anchored sheet, render a truncated inline preview (first few verses with a `"Show more"` expansion for long ranges), and offer a one-tap **"Jump to passage"** action that pushes the reader's current spot onto the navigation back-stack (Rule 16).
- **Omitted & Disputed Verses:** `bsb_usx.zip` omits 16 traditional verses from the main stream (e.g., Matthew 17:21, Acts 8:37, Romans 16:24) and preserves them inside `<note style="f">` via `<char style="fv">` on the preceding verse, while disputed passages in the main text (e.g., Mark 16:9–20, John 7:53–8:11) carry manuscript notes on the preceding verse. Jumping directly to an omitted verse number lands on its anchor verse and automatically opens/focuses the corresponding footnote; main-stream disputed passages rely on subtle margin footnote cues rather than intrusive inline UI chrome; verse-bridge labels (e.g., `1–2`), if encountered in future sources, display their full range cleanly in peek pills and jump targets.

### 8. Quiet, Structural Chapter Boundaries
- Replace heavy chapter banners with subtle **margin numerals** (default, with an optional **drop numeral** style in display settings) for multi-chapter books outside the Psalms, allowing prose to flow continuously across chapter breaks without splitting mid-argument paragraphs. In `bsb_usx.zip`, `<chapter>` markers always sit between `<para>` elements (including 93 mid-sentence chapter transitions); detect continuation across chapter boundaries via `\nb` if present or missing terminal punctuation on the preceding chapter's final prose paragraph. Single-chapter books omit chapter numerals.
- **No Letter Drop Caps (Strict Ban):** Never render drop caps on the first letter of words anywhere in the app. Drop-cap styling is restricted exclusively to **chapter numerals** (using measured baseline alignment per Rule 4 and falling back to margin numerals at large accessibility type sizes per Rule 2 and on mid-sentence continuations) — and is **never** used in the Psalms.
- **Psalms Chapter Headings:** In the Book of Psalms, introduce every new chapter (Psalm 1–150) with a quiet **small-caps line** (e.g., `PSALM 96`, placed beneath any `BOOK I`–`BOOK V` division header and above any section heading, superscription, or opening stanza) rather than drop or margin numerals.
- Signal scene shifts, Psalm book divisions (`ms`/`mr`), and major section breaks with understated **literary ornaments** rather than UI lines, boxes, or banners.

### 9. Canonical Arrangements & Optional Book Flyleaves
- Support switching between **Protestant 66-book order** and **Hebrew Tanakh order** (*Torah*, *Nevi'im*, *Ketuvim*) for the 39 Old Testament books (with the 27 New Testament books ordered after or browsable separately).
- If book introductions are included beyond `bsb_usx.zip` headers (`h`, `toc1`–`toc3`, `mt1`–`mt2`), place them on an optional pre-book flyleaf rather than inside the chapter stream.

---

## III. Color, Surface & Editorial Craft

### 10. Paper-Reflectance Palettes & High-Contrast Legibility
- Avoid pure `#FFFFFF` backgrounds and `#000000` ink in default themes to prevent halation and eye strain.
- Provide calibrated themes mimicking natural, uncoated paper: **Warm Archival Cream** (daylight), **Muted Stone Gray** (dim rooms), and **Soft Charcoal / AMOLED** with warm off-white ink (night).
- **High-Contrast & Sunlight Legibility:** Honor Android's system **High Contrast Text** setting and provide an explicit **High-Contrast** theme option meeting WCAG AAA (`≥ 7:1` ink-to-paper contrast) for outdoor sunlight and low-vision readers. Verify that pen-style highlight tints maintain legible ink contrast across all themes.
- Support optional mapping of Android's system Light/Dark mode to the user's preferred Cream/Stone vs. Charcoal/High-Contrast theme, without erratic auto-switching from ambient-light sensor fluctuations.

### 11. Extreme Restraint with Accent Colors & Symbols
- Rely almost entirely on subtle tonal shifts in neutral paper and ink shades. Reserve a single muted accent color (contrast-verified per theme) for structural markers (chapter numerals, Psalm small-caps headings, and optional `wj` red-letter toggles).
- Keep UI icons minimal and monochrome, matching the stroke weight and character of the primary serif typeface.

### 12. Flat Editorial Surfaces, Calm Transitions & E-Ink Support
- Separate menus, overlays, and notes using whitespace, subtle tonal shifts, or delicate hairlines instead of drop shadows, elevated cards, or heavy rounded containers.
- Integrate understated running headers and page numbers directly into the page margins.
- Favor quiet, unhurried fades by default, but strictly honor Android's `Animator duration scale = 0` / reduced-motion setting and provide an explicit **Instant-Cut / E-Ink mode** (zero fade or scroll animations, crisp static redraws) to eliminate ghosting on Android e-ink devices (e.g., Boox, Daylight, Bigme).

---

## IV. Android Navigation, Ergonomics & Reading Flow

### 13. Threshold-Free Direct Launch & Per-Book Progress
- Launch straight to the reader's exact last-read line—bypassing splash screens, home dashboards, "verse of the day" feeds, and modal interruptions.
- **First-Install `bsb.db.gzip` Readiness:** Package the pre-compiled scripture database as `assets/bsb.db.gzip` (`noCompress += "gzip"`) and stream-decompress it lazily once per `BUNDLED_DB_VERSION` to internal app storage via atomic rename on `Dispatchers.IO` without blocking cold-start UI; every subsequent launch verifies the unpacked DB in `< 1ms` and opens straight to the last-read line in **< 100ms**.
- Track **per-book reading progress** (`book_progress` in `user.db`, enabling one-tap *"Continue Ch. X:Y"* per book in the picker) alongside **Bookmarks** and **Recent Passages** in the Study Archive so readers can follow parallel books without dashboards or reading plans.

### 14. Dissolving Chrome & Thumb-Reach Controls
- Automatically fade out (or instant-cut in E-Ink mode) navigation bars, toolbars, and progress indicators as soon as reading or scrolling begins; summon or dismiss them via a deliberate center-zone tap or back gesture.
- Anchor primary interactive triggers (book/chapter picker, integrated chapter scrubber, Study Archive, search, and live `Aa` display/settings) near the **bottom edge** within natural one-handed thumb reach, keeping frequent actions out of top screen corners.

### 15. Hit-Target Priority, Pagination & Fast Reference Entry
- Let readers choose between **spatial pagination** (discrete page turns building spatial memory, with configurable `Left / Right`, `Swipe Only`, or `One-Handed` edge-tap modes plus optional hardware volume-key turning) and **vertical scroll** (chapter-bounded for narrative/epistolary books, continuous multi-chapter scroll for Poetry & Wisdom + Lamentations).
- **Strict Hit-Target Priority & Bezel Protection (Pagination Mode):** Enforce `≥ 48dp` minimum touch targets (via hit slop) and evaluate taps in strict priority order so readers never turn a page by mistake when checking a footnote or verse coordinate:
  1. **Outermost Bezel-Rejection Strip (Dead Zone):** Ignore edge palm/finger touches on thin-bezel phones.
  2. **Interactive Text & Margin Targets:** Footnote/cross-reference cues, existing highlight/note indicators, and text-selection handles always take highest priority.
  3. **Center Reading Zone:** Single tap toggles reader chrome and displays the momentary verse-coordinate peek for the tapped line (never turns pages).
  4. **Left/Right Pagination Tap Zones (inside the bezel strip):** Turn pages only when no higher-priority target is hit. Horizontal swipes work across the full inner reading canvas. Keep brightness adjustment inside the summoned reader sheet rather than overloading page margins.
- **Anchor-First Incremental Reflow:** On font-size changes, orientation shifts, or foldable hinge unfolds, lay out the **current anchored page first** synchronously, then paginate backward and forward through the book asynchronously in memory—preventing frame drops or spinners in long books (Psalms, Isaiah, Genesis).
- **Fast Reference Entry & Hardware Keyboards:** Support smart typed reference parsing directly in the quick-jump / search bar on phones (e.g., `1co 13 4`, `jn 3:16`, `ps 23` → instant `< 100ms` jump without grid drilling), plus `Ctrl+K` command palette and arrow keys when a hardware keyboard is attached.

### 16. Anchored Position, Back-Stack & Separate Overlay Browsing
- Lock the reader's exact line/sentence in place across font-size adjustments, pagination/scroll toggles, and portrait ↔ landscape/foldable reflows.
- Maintain a **navigation back-stack** alongside a transient **"Return to [Book Chapter:Verse]"** pill whenever jumping via search, pericope index, or cross-reference sheet so readers can snap back to their prior place in one tap.
- Present book/pericope indexes (built from `bsb_usx.zip` `s1`/`s2` headings) and FTS5 search results in a clean, dismissible overlay so browsing never overwrites the active reading session.
- Tuck typography, theme, red-letter, e-ink, and canon settings behind progressive disclosure so configuration never competes with the text.

---

## V. Annotations, Focus & Offline-First Architecture

### 17. Quiet, Archival Annotation Tools & Stable Anchoring
- Trigger highlighting and margin notes via standard **long-press + drag** text selection with a compact, unobtrusive selection bar (displaying the exact verse-coordinate badge alongside highlight, note, and copy actions—never oversized floating toolbars obscuring nearby verses).
- Style highlights with subtle pen-style underlines, muted tint washes, or clean margin bars—never neon highlighter blocks—with ink contrast verified across every theme.
- **Copy & Share Formatting:** Because verse numbers are hidden on the canvas, default copy/share output appends a canonical citation (`— Romans 8:1–2 (BSB)`) and preserves poetry line breaks, with compact options for **plain prose only** or **with verse numbers**.
- **Update-Safe Annotation Anchoring:** Never rely solely on fragile chapter-wide character offsets. Anchor highlights and collapsible margin notes in `user.db` to **immutable verse-relative word coordinates** `(book_id, chapter, verse, start_word_idx, end_word_idx)` paired with a short text-quote context (`prefix`, `exact`, `suffix`) for deterministic fuzzy re-anchoring if a future `bsb.db` errata update shifts text.

### 18. Zero Gamification, Nudges, or Interruptions
- Exclude reading streaks, completion percentages, overdue-plan warnings, badges, push-notification nagging, and crowd-sourced "popular highlights."
- Respect Android Focus / Do Not Disturb states, suppress non-essential alerts, and keep the screen gently awake only during active reading touches before yielding to normal system idle timeouts.

### 19. Self-Contained Offline Baseline & FTS5 Search Contract
- Bundle the pre-compiled scripture database (text, footnotes, `<ref>` targets, `wj` spans, and SQLite **FTS5** full-text index) inside `app/src/main/assets/bsb.db.gzip` from first install—requiring zero upfront downloads or network access, lazily unpacked and opened read-only via `BundledSQLiteDriver` (Rule 13).
- Execute keyword/phrase searches (filterable by testament, genre, or book) and parsed passage jumps in **under 100ms** completely offline.
- **FTS5 Tokenization & Indexing Contract:**
  - Configure `unicode61 remove_diacritics 2` and normalize typographic punctuation (`’`/`‘` → `'`, `“`/`”` → `"`, `–`/`—` → `-`) at both index and query time so ASCII queries (`don't`, `Paul's`) match `bsb_usx.zip` curly punctuation.
  - Default to case-insensitive search while providing an optional **case-sensitive / `LORD` Divine Name toggle** so readers distinguishing `LORD` from `Lord` get exact results.
  - Index at the **paragraph or overlapping multi-verse window** level alongside verse-level mapping so phrase searches crossing verse boundaries never silently miss.

### 20. Zero Async UI Noise & Strict Battery Discipline
- Never display loading spinners, skeleton placeholders, "No Internet Connection" banners, offline badges, or cloud-sync indicators; every reading, cross-reference, reflow, and search action behaves identically in airplane mode.
- Render pages as static frames with zero background network polling, analytics pings, or unnecessary recompositions once a page settles.

### 21. User Autonomy, Lossless Backup & Local Portability
- Require no accounts, sign-ins, or proprietary cloud lock-in. Commit all highlights, margin notes, bookmarks, reading history, and per-book progress immediately to local `user.db`.
- **Dual Export & Lossless Restore:** Provide one-tap human-readable export to **Markdown** alongside a **lossless local export/import** (versioned JSON archive `BsbBackupArchive` via Android Storage Access Framework) so exact span anchors, notes, bookmarks, reading progress, and reader preferences migrate intact across devices—without relying solely on Android Auto Backup (which caps at 25 MB and is unavailable when cloud backup is disabled or on de-Googled builds such as GrapheneOS).
