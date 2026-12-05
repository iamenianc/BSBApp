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
import { IconClose } from './Icons';

function useMediaMatches(query: string): boolean {
  const [matches, setMatches] = useState(() =>
    typeof window !== 'undefined' ? window.matchMedia(query).matches : false,
  );
  useEffect(() => {
    const mq = window.matchMedia(query);
    setMatches(mq.matches);
    const onChange = (e: MediaQueryListEvent) => setMatches(e.matches);
    mq.addEventListener('change', onChange);
    return () => mq.removeEventListener('change', onChange);
  }, [query]);
  return matches;
}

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

/* ---------------- Books & Chapters Dialog (Clean Editorial Index — No 3D Books) ---------------- */

interface BooksDialogProps {
  open: boolean;
  books: BookEntity[];
  currentBookId: number;
  currentChapter: number;
  canonOrder: CanonOrder;
  filterTestament: TestamentFilter;
  visitedChaptersByBook: Record<number, number[]>;
  onChangeFilterTestament: (filter: TestamentFilter) => void;
  onChangeCanonOrder: (order: CanonOrder) => void;
  onSelectPassage: (bookId: number, chapter: number, verse?: number) => void;
  onQuickJump: (query: string) => void;
  onClose: () => void;
}

export function BooksDialog({
  open,
  books,
  currentBookId,
  currentChapter,
  canonOrder,
  filterTestament,
  visitedChaptersByBook,
  onChangeFilterTestament,
  onChangeCanonOrder,
  onSelectPassage,
  onQuickJump,
  onClose,
}: BooksDialogProps) {
  const [jumpQuery, setJumpQuery] = useState('');
  const [selectedBookId, setSelectedBookId] = useState<number>(currentBookId);

  useEffect(() => {
    if (open) setSelectedBookId(currentBookId);
  }, [open, currentBookId]);

  const filteredBooks = useMemo(() => {
    if (filterTestament === 'ALL') return books;
    return books.filter((b) => b.testament === filterTestament);
  }, [books, filterTestament]);

  const activeBook =
    books.find((b) => b.id === selectedBookId) ?? filteredBooks[0] ?? books[0] ?? null;

  return (
    <ModalDialog open={open} title="Books & Chapters" onClose={onClose} wide>
      <div className="picker-bar">
        <form
          className="quick-jump-form"
          onSubmit={(e) => {
            e.preventDefault();
            if (jumpQuery.trim()) {
              onQuickJump(jumpQuery.trim());
              setJumpQuery('');
            }
          }}
        >
          <input
            type="search"
            className="editorial-input"
            autoFocus
            placeholder="Jump to reference (e.g. John 3:16, Ps 23)…"
            value={jumpQuery}
            onChange={(e) => setJumpQuery(e.target.value)}
          />
          <button type="submit" className="editorial-btn editorial-btn--primary">
            Go
          </button>
        </form>

        <div className="picker-bar__filters">
          <div className="segmented-group" role="group" aria-label="Testament filter">
            {(['ALL', 'OT', 'NT'] as const).map((t) => (
              <button
                key={t}
                type="button"
                className={`editorial-btn editorial-btn--compact ${filterTestament === t ? 'is-active' : ''}`}
                onClick={() => onChangeFilterTestament(t)}
              >
                {t}
              </button>
            ))}
          </div>

          <button
            type="button"
            className="editorial-btn editorial-btn--compact"
            title={
              canonOrder === 'PROTESTANT'
                ? 'Using Protestant 66-book order — click for Tanakh order'
                : 'Using Jewish Tanakh order — click for Protestant order'
            }
            onClick={() =>
              onChangeCanonOrder(canonOrder === 'PROTESTANT' ? 'TANAKH' : 'PROTESTANT')
            }
          >
            {canonOrder === 'PROTESTANT' ? 'Protestant' : 'Tanakh'}
          </button>
        </div>
      </div>

      <div className="picker-split">
        <div className="picker-books-list">
          {filteredBooks.map((book) => {
            const isSelected = activeBook?.id === book.id;
            const visited = visitedChaptersByBook[book.id]?.length ?? 0;
            return (
              <button
                key={book.id}
                type="button"
                className={`picker-book-row ${isSelected ? 'is-selected' : ''}`}
                onClick={() => setSelectedBookId(book.id)}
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
                const isCurrent = activeBook.id === currentBookId && ch === currentChapter;
                const isVisited = visitedChaptersByBook[activeBook.id]?.includes(ch) ?? false;
                return (
                  <button
                    key={ch}
                    type="button"
                    className={`chapter-cell ${isCurrent ? 'is-current' : ''} ${isVisited ? 'is-visited' : ''}`}
                    onClick={() => {
                      onSelectPassage(activeBook.id, ch, 1);
                      onClose();
                    }}
                  >
                    {ch}
                  </button>
                );
              })}
            </div>
          </div>
        )}
      </div>
    </ModalDialog>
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
          placeholder={
          scope === 'CURRENT_BOOK'
            ? `Search words or "exact phrases" in ${currentBookShortName}…`
            : scope === 'OT'
              ? 'Search words or "exact phrases" in the Old Testament…'
              : scope === 'NT'
                ? 'Search words or "exact phrases" in the New Testament…'
                : 'Search words or "exact phrases" across all 66 books…'
        }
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
            : scope === 'CURRENT_BOOK'
              ? `Type at least 2 characters to search ${currentBookShortName} offline.`
              : scope === 'OT'
                ? 'Type at least 2 characters to search the Old Testament offline.'
                : scope === 'NT'
                  ? 'Type at least 2 characters to search the New Testament offline.'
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
  const isTouch = useMediaMatches('(pointer: coarse)');
  const selectWordVerb = isTouch ? 'Tap' : 'Click';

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
            <p className="empty-state">
              No highlights yet. {selectWordVerb} any word while reading to highlight.
            </p>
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
            <p className="empty-state">
              No margin notes yet. {selectWordVerb} any word and choose Note to write one.
            </p>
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
            <p className="empty-state">
              No bookmarks saved yet. {selectWordVerb} any word and choose Bookmark to save a verse.
            </p>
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
  const isPaginated = settings.readingMode === 'PAGINATED';
  const isTouch = useMediaMatches('(pointer: coarse)');
  const reducedMotion = useMediaMatches('(prefers-reduced-motion: reduce)');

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
              <span className="theme-tile__dot" style={{ borderColor: t.hairline }}>
                <span style={{ backgroundColor: t.desk }} />
                <span style={{ backgroundColor: t.accent }} />
              </span>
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
          <span>
            {isPaginated ? 'Page Margins' : 'Column Margins'} ({Math.round(settings.marginScale * 100)}%)
          </span>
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
          <span>{isPaginated ? 'Justify prose columns' : 'Justify prose paragraphs'}</span>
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
            checked={settings.pageTurnAnimations}
            onChange={(e) => onUpdate((s) => ({ ...s, pageTurnAnimations: e.target.checked }))}
          />
          <span>
            {isPaginated
              ? '3D transition animations (page turn, sweep & chapter ripple)'
              : '3D transition animations (chapter turn, sweep & ripple)'}
          </span>
        </label>

        <label className="toggle-row">
          <input
            type="checkbox"
            checked={settings.ambientAtmosphere}
            onChange={(e) => onUpdate((s) => ({ ...s, ambientAtmosphere: e.target.checked }))}
          />
          <span>Ambient rag-paper light &amp; subtle atmosphere</span>
        </label>

        <label className="toggle-row">
          <input
            type="checkbox"
            checked={settings.parallaxEnabled}
            onChange={(e) => onUpdate((s) => ({ ...s, parallaxEnabled: e.target.checked }))}
          />
          <span>
            {isTouch
              ? '3D depth parallax on scroll & motion'
              : '3D depth parallax with pointer & scroll'}
          </span>
        </label>

        {reducedMotion && (
          <p className="settings-note">
            Your system’s Reduced Motion preference is active, so 3D motion and parallax are paused.
          </p>
        )}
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
        <h2 className="settings-label">
          {isTouch
            ? isPaginated
              ? 'Touch Controls (Pages)'
              : 'Touch Controls (Scroll)'
            : isPaginated
              ? 'Controls & Shortcuts (Pages)'
              : 'Controls & Shortcuts (Scroll)'}
        </h2>
        {isTouch ? (
          <p className="shortcuts-hint">
            {isPaginated
              ? 'Swipe left or right (or tap page edges) to turn pages · Pinch to resize text · Tap any word to highlight, note, bookmark, or copy.'
              : 'Scroll vertically to read · Use Previous / Next at the end of a chapter · Pinch to resize text · Tap any word to highlight, note, bookmark, or copy.'}
          </p>
        ) : isPaginated ? (
          <p className="shortcuts-hint">
            <code>←</code> / <code>→</code>, <code>Space</code>, or wheel turns pages ·{' '}
            <code>[</code> / <code>]</code> chapters · <code>+</code> / <code>-</code> /{' '}
            <code>0</code> text size · <code>/</code> or <code>Ctrl+K</code> search ·{' '}
            <code>B</code> books · <code>A</code> archive · <code>M</code> switch to Scroll ·{' '}
            <code>T</code> settings.
          </p>
        ) : (
          <p className="shortcuts-hint">
            Scroll vertically to read · <code>←</code> / <code>→</code> or <code>[</code> /{' '}
            <code>]</code> steps chapters · <code>+</code> / <code>-</code> / <code>0</code> text
            size · <code>/</code> or <code>Ctrl+K</code> search · <code>B</code> books ·{' '}
            <code>A</code> archive · <code>M</code> switch to Pages · <code>T</code> settings.
          </p>
        )}
      </div>
    </ModalDialog>
  );
}
