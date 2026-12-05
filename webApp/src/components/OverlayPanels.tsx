import { useEffect, useMemo, useRef, useState } from 'react';
import { bibleRepo } from '../data/bibleRepository';
import type {
  ArchiveTab,
  BookEntity,
  CanonOrder,
  CopyFormat,
  ReaderSettings,
  SearchResultItem,
  SearchScopeFilter,
  TestamentFilter,
  WebUserArchive,
} from '../data/models';
import { FONT_LIST, THEME_LIST } from '../theme/palettes';
import type { CanonBookHover } from '../three/CodexScene';
import { IconClose } from './Icons';

/* ---------------- Native Modal Dialog Wrapper (Modern Web Guidance) ---------------- */

interface ModalDialogProps {
  open: boolean;
  title: string;
  onClose: () => void;
  wide?: boolean;
  children: React.ReactNode;
}

export function ModalDialog({ open, title, onClose, wide, children }: ModalDialogProps) {
  const ref = useRef<HTMLDialogElement | null>(null);
  const titleId = useMemo(() => `dlg-${title.toLowerCase().replace(/[^a-z0-9]+/g, '-')}`, [title]);

  useEffect(() => {
    const el = ref.current;
    if (!el) return;
    if (open && !el.open) {
      el.showModal();
    } else if (!open && el.open) {
      el.close();
    }
  }, [open]);

  // Light-dismiss fallback for browsers without native closedby="any"
  useEffect(() => {
    const el = ref.current;
    if (!el || 'closedBy' in HTMLDialogElement.prototype) return;
    let pressedOutside = false;
    const isOutside = (e: PointerEvent) => {
      const r = el.getBoundingClientRect();
      return e.clientX < r.left || e.clientX > r.right || e.clientY < r.top || e.clientY > r.bottom;
    };
    const onDown = (e: PointerEvent) => {
      pressedOutside = isOutside(e);
    };
    const onUp = (e: PointerEvent) => {
      if (pressedOutside && isOutside(e)) el.close();
    };
    el.addEventListener('pointerdown', onDown);
    el.addEventListener('pointerup', onUp);
    return () => {
      el.removeEventListener('pointerdown', onDown);
      el.removeEventListener('pointerup', onUp);
    };
  }, []);

  return (
    <dialog
      ref={ref}
      className={`editorial-dialog ${wide ? 'editorial-dialog--wide' : ''}`}
      aria-labelledby={titleId}
      {...({ closedby: 'any' } as Record<string, string>)}
      onClose={() => {
        if (ref.current) ref.current.returnValue = '';
        onClose();
      }}
    >
      <header className="editorial-dialog__header">
        <h1 id={titleId} className="editorial-dialog__title">
          {title}
        </h1>
        <form method="dialog">
          <button type="submit" className="icon-btn" aria-label={`Close ${title}`}>
            <IconClose size={18} />
          </button>
        </form>
      </header>
      <div className="editorial-dialog__body">{children}</div>
    </dialog>
  );
}

/* ---------------- Books & Chapters Picker (Paired with Live 3D Canon Shelf) ---------------- */

interface BooksPickerPanelProps {
  books: BookEntity[];
  currentBookId: number;
  currentChapter: number;
  canonOrder: CanonOrder;
  testamentFilter: TestamentFilter;
  visitedChaptersByBook: Record<number, number[]>;
  hoveredCanon: CanonBookHover | null;
  selectedBookForChapters: BookEntity | null;
  onSelectBookForChapters: (book: BookEntity | null) => void;
  onChangeCanonOrder: (order: CanonOrder) => void;
  onChangeTestamentFilter: (filter: TestamentFilter) => void;
  onSelectPassage: (bookId: number, chapter: number, verse?: number) => void;
  onQuickJump: (query: string) => void;
  onClose: () => void;
}

export function BooksPickerPanel({
  books,
  currentBookId,
  currentChapter,
  canonOrder,
  testamentFilter,
  visitedChaptersByBook,
  hoveredCanon,
  selectedBookForChapters,
  onSelectBookForChapters,
  onChangeCanonOrder,
  onChangeTestamentFilter,
  onSelectPassage,
  onQuickJump,
  onClose,
}: BooksPickerPanelProps) {
  const [jumpQuery, setJumpQuery] = useState('');

  const filteredBooks = useMemo(() => {
    if (testamentFilter === 'ALL') return books;
    return books.filter((b) => b.testament === testamentFilter);
  }, [books, testamentFilter]);

  const activeBook =
    selectedBookForChapters ?? books.find((b) => b.id === currentBookId) ?? books[0] ?? null;

  return (
    <div className="canon-picker-overlay">
      {/* Hover tooltip from Three.js 3D Canon Shelf */}
      {hoveredCanon && (
        <div
          className="canon-tooltip"
          style={{
            left: `${Math.min(window.innerWidth - 220, hoveredCanon.screenX + 14)}px`,
            top: `${Math.max(60, hoveredCanon.screenY - 38)}px`,
          }}
        >
          <strong>{hoveredCanon.book.name}</strong>
          <span>
            {hoveredCanon.book.chapterCount} ch · {hoveredCanon.book.genre}
          </span>
        </div>
      )}

      {/* Architectural bottom/side drawer leaving top 3D Canon Shelf completely unobstructed */}
      <section className="picker-drawer" aria-label="Books and Chapters">
        <header className="picker-drawer__bar">
          <form
            className="quick-jump-form"
            onSubmit={(e) => {
              e.preventDefault();
              if (jumpQuery.trim()) onQuickJump(jumpQuery.trim());
            }}
          >
            <input
              type="search"
              className="editorial-input"
              placeholder="Jump to reference (e.g. John 3:16, Ps 23)…"
              value={jumpQuery}
              onChange={(e) => setJumpQuery(e.target.value)}
            />
            <button type="submit" className="editorial-btn editorial-btn--primary">
              Go
            </button>
          </form>

          <div className="segmented-group" role="group" aria-label="Testament filter">
            {(['ALL', 'OT', 'NT'] as const).map((t) => (
              <button
                key={t}
                type="button"
                className={`editorial-btn editorial-btn--compact ${testamentFilter === t ? 'is-active' : ''}`}
                onClick={() => onChangeTestamentFilter(t)}
              >
                {t}
              </button>
            ))}
          </div>

          <button
            type="button"
            className="editorial-btn editorial-btn--compact"
            onClick={() =>
              onChangeCanonOrder(canonOrder === 'PROTESTANT' ? 'TANAKH' : 'PROTESTANT')
            }
          >
            {canonOrder === 'PROTESTANT' ? 'Protestant Order' : 'Tanakh Order'}
          </button>

          <button type="button" className="icon-btn" aria-label="Close Books" onClick={onClose}>
            <IconClose size={18} />
          </button>
        </header>

        <div className="picker-drawer__split">
          <div className="picker-books-list">
            {filteredBooks.map((book) => {
              const isSelected = activeBook?.id === book.id;
              const visited = visitedChaptersByBook[book.id]?.length ?? 0;
              return (
                <button
                  key={book.id}
                  type="button"
                  className={`picker-book-row ${isSelected ? 'is-selected' : ''}`}
                  onClick={() => onSelectBookForChapters(book)}
                >
                  <span className="picker-book-row__name">{book.name}</span>
                  <span className="picker-book-row__meta">
                    {visited > 0 ? `${visited}/${book.chapterCount}` : `${book.chapterCount} ch`}
                  </span>
                </button>
              );
            })}
          </div>

          {activeBook && (
            <div className="picker-chapters-pane">
              <div className="picker-chapters-pane__head">
                <h2>{activeBook.name}</h2>
                <span>
                  {activeBook.testament} · {activeBook.genre}
                </span>
              </div>
              <div className="chapter-grid">
                {Array.from({ length: activeBook.chapterCount }, (_, i) => i + 1).map((ch) => {
                  const isCurrent =
                    activeBook.id === currentBookId && ch === currentChapter;
                  const isVisited =
                    visitedChaptersByBook[activeBook.id]?.includes(ch) ?? false;
                  return (
                    <button
                      key={ch}
                      type="button"
                      className={`chapter-cell ${isCurrent ? 'is-current' : ''} ${isVisited ? 'is-visited' : ''}`}
                      onClick={() => onSelectPassage(activeBook.id, ch, 1)}
                    >
                      {ch}
                    </button>
                  );
                })}
              </div>
            </div>
          )}
        </div>
      </section>
    </div>
  );
}

/* ---------------- Search Scripture Dialog ---------------- */

interface SearchDialogProps {
  open: boolean;
  currentBookId: number;
  currentBookShortName: string;
  scope: SearchScopeFilter;
  onChangeScope: (scope: SearchScopeFilter) => void;
  onOpenResult: (bookId: number, chapter: number, verse: number) => void;
  onClose: () => void;
}

export function SearchDialog({
  open,
  currentBookId,
  currentBookShortName,
  scope,
  onChangeScope,
  onOpenResult,
  onClose,
}: SearchDialogProps) {
  const [query, setQuery] = useState('');
  const [results, setResults] = useState<SearchResultItem[]>([]);
  const [searching, setSearching] = useState(false);

  useEffect(() => {
    if (!open) return;
    const trimmed = query.trim();
    if (trimmed.length < 2) {
      setResults([]);
      return;
    }
    let cancelled = false;
    setSearching(true);
    const timer = window.setTimeout(async () => {
      try {
        const hits = await bibleRepo.search(trimmed, scope, currentBookId, 120);
        if (!cancelled) setResults(hits);
      } finally {
        if (!cancelled) setSearching(false);
      }
    }, 140);
    return () => {
      cancelled = true;
      window.clearTimeout(timer);
    };
  }, [open, query, scope, currentBookId]);

  return (
    <ModalDialog open={open} title="Search Scripture" onClose={onClose} wide>
      <div className="search-controls">
        <input
          type="search"
          className="editorial-input"
          autoFocus
          placeholder='Search words or "exact phrases" across all 66 books…'
          value={query}
          onChange={(e) => setQuery(e.target.value)}
        />
        <div className="segmented-group" role="group" aria-label="Search scope">
          {(
            [
              ['ALL', 'All'],
              ['OT', 'OT'],
              ['NT', 'NT'],
              ['CURRENT_BOOK', currentBookShortName],
            ] as Array<[SearchScopeFilter, string]>
          ).map(([key, label]) => (
            <button
              key={key}
              type="button"
              className={`editorial-btn editorial-btn--compact ${scope === key ? 'is-active' : ''}`}
              onClick={() => onChangeScope(key)}
            >
              {label}
            </button>
          ))}
        </div>
      </div>

      <div className="search-meta">
        {searching
          ? 'Searching…'
          : query.trim().length >= 2
            ? `${results.length}${results.length === 120 ? '+' : ''} matching verses`
            : 'Type at least 2 characters to search the offline BSB corpus.'}
      </div>

      <div className="search-results">
        {results.map((item) => (
          <button
            key={`${item.bookId}-${item.chapterNumber}-${item.verseNumber}`}
            type="button"
            className="search-result-row"
            onClick={() => {
              onOpenResult(item.bookId, item.chapterNumber, item.verseNumber);
              onClose();
            }}
          >
            <span className="search-result-row__ref">{item.referenceLabel}</span>
            <span className="search-result-row__text">{item.text}</span>
          </button>
        ))}
      </div>
    </ModalDialog>
  );
}

/* ---------------- Study Archive Dialog ---------------- */

interface ArchiveDialogProps {
  open: boolean;
  archive: WebUserArchive;
  tab: ArchiveTab;
  onChangeTab: (tab: ArchiveTab) => void;
  onJumpTo: (bookId: number, chapter: number, verse?: number) => void;
  onRemoveHighlight: (id: number) => void;
  onRemoveNote: (verseId: number) => void;
  onClose: () => void;
}

export function ArchiveDialog({
  open,
  archive,
  tab,
  onChangeTab,
  onJumpTo,
  onRemoveHighlight,
  onRemoveNote,
  onClose,
}: ArchiveDialogProps) {

  return (
    <ModalDialog open={open} title="Study Archive" onClose={onClose} wide>
      <div className="segmented-group archive-tabs" role="tablist">
        {(
          [
            ['HIGHLIGHTS', `Highlights (${archive.highlights.length})`],
            ['NOTES', `Notes (${archive.notes.length})`],
            ['BOOKMARKS', `Bookmarks (${archive.bookmarks.length})`],
            ['HISTORY', `Recent (${archive.history.length})`],
          ] as const
        ).map(([key, label]) => (
          <button
            key={key}
            type="button"
            role="tab"
            aria-selected={tab === key}
            className={`editorial-btn editorial-btn--compact ${tab === key ? 'is-active' : ''}`}
            onClick={() => onChangeTab(key)}
          >
            {label}
          </button>
        ))}
      </div>

      <div className="archive-list">
        {tab === 'HIGHLIGHTS' &&
          (archive.highlights.length === 0 ? (
            <p className="empty-state">No highlights yet. Switch to Scroll mode and click any word to highlight.</p>
          ) : (
            [...archive.highlights].reverse().map((hl) => (
              <div key={hl.id} className="archive-row">
                <button
                  type="button"
                  className="archive-row__main"
                  onClick={() => {
                    onJumpTo(hl.bookId, hl.chapterNumber, hl.verseNumber);
                    onClose();
                  }}
                >
                  <span className="archive-row__ref">
                    {hl.bookName} {hl.chapterNumber}:{hl.verseNumber}
                    {hl.endVerse > hl.verseNumber ? `–${hl.endVerse}` : ''} · {hl.colorKey}
                  </span>
                  <span className="archive-row__snippet">“{hl.snippet}”</span>
                </button>
                <button
                  type="button"
                  className="editorial-btn editorial-btn--compact"
                  onClick={() => onRemoveHighlight(hl.id)}
                >
                  Remove
                </button>
              </div>
            ))
          ))}

        {tab === 'NOTES' &&
          (archive.notes.length === 0 ? (
            <p className="empty-state">No margin notes yet.</p>
          ) : (
            [...archive.notes].reverse().map((n) => (
              <div key={n.verseId} className="archive-row">
                <button
                  type="button"
                  className="archive-row__main"
                  onClick={() => {
                    onJumpTo(n.bookId, n.chapterNumber, n.verseNumber);
                    onClose();
                  }}
                >
                  <span className="archive-row__ref">
                    {n.bookName} {n.chapterNumber}:{n.verseNumber}
                  </span>
                  <span className="archive-row__snippet">{n.body}</span>
                </button>
                <button
                  type="button"
                  className="editorial-btn editorial-btn--compact"
                  onClick={() => onRemoveNote(n.verseId)}
                >
                  Remove
                </button>
              </div>
            ))
          ))}

        {tab === 'BOOKMARKS' &&
          (archive.bookmarks.length === 0 ? (
            <p className="empty-state">No bookmarks saved yet.</p>
          ) : (
            [...archive.bookmarks].reverse().map((b) => (
              <div key={b.verseId} className="archive-row">
                <button
                  type="button"
                  className="archive-row__main"
                  onClick={() => {
                    onJumpTo(b.bookId, b.chapterNumber, b.verseNumber);
                    onClose();
                  }}
                >
                  <span className="archive-row__ref">{b.label}</span>
                </button>
              </div>
            ))
          ))}

        {tab === 'HISTORY' &&
          (archive.history.length === 0 ? (
            <p className="empty-state">Your reading history will appear here.</p>
          ) : (
            archive.history.map((h) => (
              <div key={`${h.bookId}-${h.chapterNumber}-${h.visitedAt}`} className="archive-row">
                <button
                  type="button"
                  className="archive-row__main"
                  onClick={() => {
                    onJumpTo(h.bookId, h.chapterNumber, h.verseNumber);
                    onClose();
                  }}
                >
                  <span className="archive-row__ref">
                    {h.bookName} {h.chapterNumber}:{h.verseNumber}
                  </span>
                </button>
              </div>
            ))
          ))}
      </div>
    </ModalDialog>
  );
}

/* ---------------- Display & Settings Dialog ---------------- */

interface DisplaySettingsDialogProps {
  open: boolean;
  settings: ReaderSettings;
  onUpdate: (updater: (prev: ReaderSettings) => ReaderSettings) => void;
  onExportJson: () => void;
  onExportMarkdown: () => void;
  onImportJson: (raw: string) => void;
  onClose: () => void;
}

export function DisplaySettingsDialog({
  open,
  settings,
  onUpdate,
  onExportJson,
  onExportMarkdown,
  onImportJson,
  onClose,
}: DisplaySettingsDialogProps) {
  return (
    <ModalDialog open={open} title="Typography & Settings" onClose={onClose} wide>
      <div className="settings-section">
        <h2 className="settings-label">Reading Palette</h2>
        <div className="theme-grid">
          {THEME_LIST.map((t) => (
            <button
              key={t.theme}
              type="button"
              className={`theme-tile ${settings.theme === t.theme ? 'is-active' : ''}`}
              style={{
                backgroundColor: t.paper,
                color: t.ink,
                borderColor: settings.theme === t.theme ? t.accent : t.hairline,
              }}
              onClick={() =>
                onUpdate((s) => ({
                  ...s,
                  theme: t.theme,
                  followSystemTheme: false,
                  preferredLightTheme: t.isDark ? s.preferredLightTheme : t.theme,
                  preferredDarkTheme: t.isDark ? t.theme : s.preferredDarkTheme,
                }))
              }
            >
              <span className="theme-tile__dot" style={{ backgroundColor: t.accent }} />
              <span>{t.shortLabel}</span>
            </button>
          ))}
        </div>
      </div>

      <div className="settings-section">
        <h2 className="settings-label">Typeface</h2>
        <div className="font-grid">
          {FONT_LIST.map((f) => (
            <button
              key={f.choice}
              type="button"
              className={`font-tile ${settings.fontChoice === f.choice ? 'is-active' : ''}`}
              style={{ fontFamily: f.cssFamily }}
              onClick={() => onUpdate((s) => ({ ...s, fontChoice: f.choice }))}
            >
              <strong>{f.label}</strong>
              <small>{f.subtitle}</small>
            </button>
          ))}
        </div>
      </div>

      <div className="settings-section settings-sliders">
        <label className="slider-row">
          <span>Type Size ({settings.fontSizeSp}px)</span>
          <input
            type="range"
            min={14}
            max={30}
            step={1}
            value={settings.fontSizeSp}
            onChange={(e) => onUpdate((s) => ({ ...s, fontSizeSp: Number(e.target.value) }))}
          />
        </label>

        <label className="slider-row">
          <span>Line Height ({settings.lineHeightMultiplier.toFixed(2)})</span>
          <input
            type="range"
            min={1.25}
            max={2.1}
            step={0.05}
            value={settings.lineHeightMultiplier}
            onChange={(e) =>
              onUpdate((s) => ({ ...s, lineHeightMultiplier: Number(e.target.value) }))
            }
          />
        </label>

        <label className="slider-row">
          <span>Page Margins ({Math.round(settings.marginScale * 100)}%)</span>
          <input
            type="range"
            min={0.2}
            max={1.8}
            step={0.1}
            value={settings.marginScale}
            onChange={(e) => onUpdate((s) => ({ ...s, marginScale: Number(e.target.value) }))}
          />
        </label>
      </div>

      <div className="settings-section settings-toggles">
        <label className="toggle-row">
          <input
            type="checkbox"
            checked={settings.redLetterEnabled}
            onChange={(e) => onUpdate((s) => ({ ...s, redLetterEnabled: e.target.checked }))}
          />
          <span>Words of Christ in red-letter rubric</span>
        </label>

        <label className="toggle-row">
          <input
            type="checkbox"
            checked={settings.showVerseNumbers}
            onChange={(e) => onUpdate((s) => ({ ...s, showVerseNumbers: e.target.checked }))}
          />
          <span>Show inline verse numerals</span>
        </label>

        <label className="toggle-row">
          <input
            type="checkbox"
            checked={settings.showSectionHeadings}
            onChange={(e) => onUpdate((s) => ({ ...s, showSectionHeadings: e.target.checked }))}
          />
          <span>Show editorial section headings</span>
        </label>

        <label className="toggle-row">
          <input
            type="checkbox"
            checked={settings.justifyText}
            onChange={(e) => onUpdate((s) => ({ ...s, justifyText: e.target.checked }))}
          />
          <span>Justify prose columns</span>
        </label>

        <label className="toggle-row">
          <input
            type="checkbox"
            checked={settings.followSystemTheme}
            onChange={(e) => onUpdate((s) => ({ ...s, followSystemTheme: e.target.checked }))}
          />
          <span>Follow system light/dark appearance</span>
        </label>

        <label className="toggle-row">
          <input
            type="checkbox"
            checked={settings.ambientAtmosphere}
            onChange={(e) => onUpdate((s) => ({ ...s, ambientAtmosphere: e.target.checked }))}
          />
          <span>Ambient paper shader &amp; lamp atmosphere</span>
        </label>

        <label className="toggle-row">
          <input
            type="checkbox"
            checked={settings.pageTurnAnimations}
            onChange={(e) => onUpdate((s) => ({ ...s, pageTurnAnimations: e.target.checked }))}
          />
          <span>3D page-turn curl animations</span>
        </label>
      </div>

      <div className="settings-section">
        <h2 className="settings-label">Copy Format</h2>
        <div className="segmented-group">
          {(
            [
              ['WITH_CITATION', 'With Citation'],
              ['PLAIN_PROSE', 'Plain Prose'],
              ['WITH_VERSE_NUMBERS', 'Numbered'],
            ] as Array<[CopyFormat, string]>
          ).map(([fmt, label]) => (
            <button
              key={fmt}
              type="button"
              className={`editorial-btn editorial-btn--compact ${settings.copyFormat === fmt ? 'is-active' : ''}`}
              onClick={() => onUpdate((s) => ({ ...s, copyFormat: fmt }))}
            >
              {label}
            </button>
          ))}
        </div>
      </div>

      <div className="settings-section">
        <h2 className="settings-label">Offline Study Backup</h2>
        <div className="backup-actions">
          <button type="button" className="editorial-btn" onClick={onExportJson}>
            Export JSON
          </button>
          <button type="button" className="editorial-btn" onClick={onExportMarkdown}>
            Export Markdown
          </button>
          <label className="editorial-btn file-import-label">
            <span>Restore JSON</span>
            <input
              type="file"
              accept="application/json,.json"
              hidden
              onChange={(e) => {
                const file = e.target.files?.[0];
                if (!file) return;
                file.text().then((txt) => onImportJson(txt));
                e.target.value = '';
              }}
            />
          </label>
        </div>
      </div>

      <div className="settings-section">
        <h2 className="settings-label">Navigation & Shortcuts</h2>
        <div className="shortcuts-grid">
          <span><kbd>←</kbd> <kbd>→</kbd> / <kbd>Space</kbd> Turn page</span>
          <span><kbd>[</kbd> <kbd>]</kbd> Prev / next chapter</span>
          <span><kbd>+</kbd> <kbd>-</kbd> <kbd>0</kbd> Zoom / type size</span>
          <span><kbd>/</kbd> or <kbd>Ctrl+K</kbd> Search</span>
          <span><kbd>G</kbd> Books & 3D Canon</span>
          <span><kbd>M</kbd> Switch Codex / Scroll</span>
          <span><kbd>A</kbd> Archive · <kbd>T</kbd> Settings</span>
          <span>Touch: Swipe to turn · Pinch or double-tap to zoom</span>
        </div>
      </div>
    </ModalDialog>
  );
}
