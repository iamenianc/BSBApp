import { useEffect, useId, useMemo, useRef, useState } from 'react';
import { bibleRepo } from '../data/bibleRepository';
import type {
  ArchiveTab,
  BookContent,
  BookEntity,
  CanonOrder,
  ChapterNumeralStyle,
  CopyFormat,
  ReaderSettings,
  ReadingMode,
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
  const titleId = useId();

  useEffect(() => {
    const el = ref.current;
    if (!el) return;
    if (open && !el.open) {
      el.showModal();
      const autoTarget = el.querySelector<HTMLElement>('[data-autofocus], [autofocus]');
      if (autoTarget) {
        requestAnimationFrame(() => autoTarget.focus());
      }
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

const TANAKH_SECTION_LABELS: Record<string, string> = {
  Torah: 'TORAH (LAW)',
  Prophets: "NEVI'IM (PROPHETS)",
  Writings: 'KETUVIM (WRITINGS)',
  NT: 'NEW TESTAMENT',
};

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
  const [parsedJump, setParsedJump] = useState<{ book: BookEntity; chapter: number; verse: number } | null>(null);
  const [selectedBookId, setSelectedBookId] = useState<number>(currentBookId);
  const [tanakhFilter, setTanakhFilter] = useState<string>('ALL');
  const [twoColBooks, setTwoColBooks] = useState(false);
  const [paneTab, setPaneTab] = useState<'CHAPTERS' | 'SECTIONS'>('CHAPTERS');
  const [pickVerseMode, setPickVerseMode] = useState(false);
  const [verseGridChapter, setVerseGridChapter] = useState<number | null>(null);
  const [selectedBookContent, setSelectedBookContent] = useState<BookContent | null>(null);

  useEffect(() => {
    if (open) {
      setSelectedBookId(currentBookId);
      setVerseGridChapter(null);
      setPaneTab('CHAPTERS');
    }
  }, [open, currentBookId]);

  useEffect(() => {
    if (!open) return;
    const trimmed = jumpQuery.trim();
    if (!trimmed) {
      setParsedJump(null);
      return;
    }
    let cancelled = false;
    bibleRepo.parseReference(trimmed).then((res) => {
      if (!cancelled) setParsedJump(res);
    });
    return () => {
      cancelled = true;
    };
  }, [open, jumpQuery]);

  useEffect(() => {
    if (!open || !selectedBookId) return;
    let cancelled = false;
    bibleRepo.getBookContent(selectedBookId).then((bc) => {
      if (!cancelled) setSelectedBookContent(bc);
    });
    return () => {
      cancelled = true;
    };
  }, [open, selectedBookId]);

  const filteredBooks = useMemo(() => {
    let base = books;
    if (canonOrder === 'TANAKH' && tanakhFilter !== 'ALL') {
      base = base.filter((b) =>
        tanakhFilter === 'NT' ? b.testament === 'NT' : b.tanakhSection === tanakhFilter,
      );
    } else if (canonOrder === 'PROTESTANT' && filterTestament !== 'ALL') {
      base = base.filter((b) => b.testament === filterTestament);
    }
    const q = jumpQuery.trim().toLowerCase();
    if (q) {
      const bookWord = q.replace(/\s+\d.*$/, '').trim();
      if (bookWord) {
        base = base.filter(
          (b) =>
            b.name.toLowerCase().includes(bookWord) ||
            b.shortName.toLowerCase().includes(bookWord) ||
            b.code.toLowerCase() === bookWord,
        );
      }
    }
    return base;
  }, [books, canonOrder, tanakhFilter, filterTestament, jumpQuery]);

  const activeBook =
    books.find((b) => b.id === selectedBookId) ?? filteredBooks[0] ?? books[0] ?? null;

  const bookSections = useMemo(
    () => (selectedBookContent && selectedBookContent.book.id === activeBook?.id ? bibleRepo.getBookSections(selectedBookContent) : []),
    [selectedBookContent, activeBook?.id],
  );

  const groupedBooks = useMemo(() => {
    const groups: Array<{ label: string; items: BookEntity[] }> = [];
    for (const b of filteredBooks) {
      const label =
        canonOrder === 'TANAKH'
          ? b.testament === 'NT'
            ? 'NEW TESTAMENT'
            : TANAKH_SECTION_LABELS[b.tanakhSection] ?? b.tanakhSection.toUpperCase()
          : b.testament === 'OT'
            ? 'OLD TESTAMENT'
            : 'NEW TESTAMENT';
      const last = groups[groups.length - 1];
      if (last && last.label === label) last.items.push(b);
      else groups.push({ label, items: [b] });
    }
    return groups;
  }, [filteredBooks, canonOrder]);

  const verseGridMaxVerse = useMemo(() => {
    if (!verseGridChapter || !selectedBookContent || selectedBookContent.book.id !== activeBook?.id) return 0;
    return selectedBookContent.maxVerseForChapter(verseGridChapter);
  }, [verseGridChapter, selectedBookContent, activeBook?.id]);

  return (
    <ModalDialog open={open} title="Books & Passages" onClose={onClose} wide>
      <div className="picker-bar">
        <form
          className="quick-jump-form"
          onSubmit={(e) => {
            e.preventDefault();
            if (parsedJump) {
              onSelectPassage(parsedJump.book.id, parsedJump.chapter, parsedJump.verse);
              setJumpQuery('');
              onClose();
            } else if (jumpQuery.trim()) {
              onQuickJump(jumpQuery.trim());
              setJumpQuery('');
            }
          }}
        >
          <input
            type="search"
            className="editorial-input"
            aria-label="Quick jump to Bible reference"
            data-autofocus="true"
            autoFocus
            placeholder="Quick jump (e.g. 1co 13 4, ps 23, jn 3:16)…"
            value={jumpQuery}
            onChange={(e) => setJumpQuery(e.target.value)}
          />
          <button type="submit" className="editorial-btn editorial-btn--primary">
            Go
          </button>
        </form>

        <div className="picker-bar__filters">
          {canonOrder === 'TANAKH' ? (
            <div className="segmented-group" role="group" aria-label="Tanakh section filter">
              {(
                [
                  ['ALL', 'All'],
                  ['Torah', 'Torah'],
                  ['Prophets', 'Prophets'],
                  ['Writings', 'Writings'],
                  ['NT', 'NT'],
                ] as const
              ).map(([key, label]) => (
                <button
                  key={key}
                  type="button"
                  aria-pressed={tanakhFilter === key}
                  className={`editorial-btn editorial-btn--compact ${tanakhFilter === key ? 'is-active' : ''}`}
                  onClick={() => setTanakhFilter(key)}
                >
                  {label}
                </button>
              ))}
            </div>
          ) : (
            <div className="segmented-group" role="group" aria-label="Testament filter">
              {(['ALL', 'OT', 'NT'] as const).map((t) => (
                <button
                  key={t}
                  type="button"
                  aria-pressed={filterTestament === t}
                  className={`editorial-btn editorial-btn--compact ${filterTestament === t ? 'is-active' : ''}`}
                  onClick={() => onChangeFilterTestament(t)}
                >
                  {t}
                </button>
              ))}
            </div>
          )}

          <button
            type="button"
            aria-pressed={twoColBooks}
            className={`editorial-btn editorial-btn--compact ${twoColBooks ? 'is-active' : ''}`}
            onClick={() => setTwoColBooks((v) => !v)}
            title="Toggle List or 2-Column Book Grid"
          >
            {twoColBooks ? '2-Col' : 'List'}
          </button>

          <button
            type="button"
            aria-pressed={canonOrder === 'TANAKH'}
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

      {parsedJump && (
        <button
          type="button"
          className="picker-quick-preview"
          onClick={() => {
            onSelectPassage(parsedJump.book.id, parsedJump.chapter, parsedJump.verse);
            setJumpQuery('');
            onClose();
          }}
        >
          <span>
            Jump to {parsedJump.book.name} {parsedJump.chapter}
            {parsedJump.verse > 1 ? `:${parsedJump.verse}` : ''}
          </span>
          <span>Go →</span>
        </button>
      )}

      <div className="picker-split">
        <div className={`picker-books-list ${twoColBooks ? 'is-two-col' : ''}`}>
          {groupedBooks.map((group) => (
            <div key={group.label} className="picker-book-group">
              <div className="picker-group-label">{group.label}</div>
              <div className={twoColBooks ? 'picker-book-grid' : undefined}>
                {group.items.map((book) => {
                  const isSelected = activeBook?.id === book.id;
                  const visited = visitedChaptersByBook[book.id]?.length ?? 0;
                  return (
                    <button
                      key={book.id}
                      type="button"
                      className={`picker-book-row ${isSelected ? 'is-selected' : ''}`}
                      onClick={() => {
                        setSelectedBookId(book.id);
                        setVerseGridChapter(null);
                      }}
                    >
                      <span className="picker-book-row__name">{book.name}</span>
                      <span className="picker-book-row__meta">
                        {visited > 0
                          ? `${visited}/${book.chapterCount}`
                          : twoColBooks
                            ? `${book.chapterCount}`
                            : `${book.chapterCount} ch`}
                      </span>
                    </button>
                  );
                })}
              </div>
            </div>
          ))}
        </div>

        {activeBook && (
          <div className="picker-chapters-pane">
            <div className="picker-chapters-pane__head">
              <div>
                <h2>
                  {activeBook.name}
                  {verseGridChapter != null ? ` ${verseGridChapter}` : ''}
                </h2>
                <span>
                  {activeBook.genre} · {activeBook.chapterCount} chapters · {activeBook.verseCount} verses
                </span>
              </div>
              {verseGridChapter != null ? (
                <button
                  type="button"
                  className="editorial-btn editorial-btn--compact"
                  onClick={() => setVerseGridChapter(null)}
                >
                  ← Chapters
                </button>
              ) : (
                <button
                  type="button"
                  className={`editorial-btn editorial-btn--compact ${pickVerseMode ? 'is-active' : ''}`}
                  onClick={() => setPickVerseMode((v) => !v)}
                >
                  Pick Verse
                </button>
              )}
            </div>

            {verseGridChapter == null && (
              <div className="picker-pane-tabs">
                <button
                  type="button"
                  className={`picker-pane-tab ${paneTab === 'CHAPTERS' ? 'is-active' : ''}`}
                  onClick={() => setPaneTab('CHAPTERS')}
                >
                  Chapters
                </button>
                <button
                  type="button"
                  className={`picker-pane-tab ${paneTab === 'SECTIONS' ? 'is-active' : ''}`}
                  onClick={() => setPaneTab('SECTIONS')}
                >
                  Sections ({bookSections.length})
                </button>
              </div>
            )}

            {verseGridChapter != null ? (
              <div className="chapter-grid">
                {Array.from({ length: Math.max(1, verseGridMaxVerse) }, (_, i) => i + 1).map((v) => (
                  <button
                    key={v}
                    type="button"
                    className="chapter-cell"
                    onClick={() => {
                      onSelectPassage(activeBook.id, verseGridChapter, v);
                      onClose();
                    }}
                  >
                    {v}
                  </button>
                ))}
              </div>
            ) : paneTab === 'SECTIONS' ? (
              <div className="picker-sections-list">
                {bookSections.length === 0 ? (
                  <p className="empty-state">No editorial section headings in {activeBook.name}.</p>
                ) : (
                  bookSections.map((sec) => (
                    <button
                      key={sec.blockId}
                      type="button"
                      className="picker-section-row"
                      onClick={() => {
                        onSelectPassage(activeBook.id, sec.chapterNumber, sec.verseNumber);
                        onClose();
                      }}
                    >
                      <span className="picker-section-row__ref">
                        {sec.chapterNumber}:{sec.verseNumber}
                      </span>
                      <span className="picker-section-row__title">{sec.title}</span>
                    </button>
                  ))
                )}
              </div>
            ) : (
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
                        if (pickVerseMode) {
                          setVerseGridChapter(ch);
                        } else {
                          onSelectPassage(activeBook.id, ch, 1);
                          onClose();
                        }
                      }}
                    >
                      {ch}
                    </button>
                  );
                })}
              </div>
            )}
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

const SEARCH_GENRES = ['Law', 'History', 'Wisdom', 'Prophets', 'Gospels', 'Epistles'] as const;

function highlightMatchedText(text: string, terms: string[]): React.ReactNode {
  const cleanTerms = terms.map((t) => t.trim()).filter((t) => t.length >= 2);
  if (cleanTerms.length === 0) return text;
  const escaped = cleanTerms.map((t) => t.replace(/[.*+?^${}()|[\]\\]/g, '\\$&'));
  const re = new RegExp(`(${escaped.join('|')})`, 'gi');
  const parts = text.split(re);
  return parts.map((part, idx) =>
    idx % 2 === 1 ? (
      <mark key={idx} className="search-hit-mark">
        {part}
      </mark>
    ) : (
      part
    ),
  );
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
  const [elapsedMs, setElapsedMs] = useState<number | null>(null);
  const [matchedTerms, setMatchedTerms] = useState<string[]>([]);
  const [caseSensitiveLord, setCaseSensitiveLord] = useState(false);
  const [genreFilter, setGenreFilter] = useState<string | null>(null);
  const [genresOpen, setGenresOpen] = useState(false);
  const [searching, setSearching] = useState(false);

  useEffect(() => {
    if (!open) return;
    const trimmed = query.trim();
    if (trimmed.length < 2) {
      setResults([]);
      setElapsedMs(null);
      setMatchedTerms([]);
      return;
    }
    let cancelled = false;
    setSearching(true);
    const timer = window.setTimeout(async () => {
      try {
        const res = await bibleRepo.searchDetailed(
          trimmed,
          scope,
          currentBookId,
          { caseSensitiveLord, genre: genreFilter },
          150,
        );
        if (!cancelled) {
          setResults(res.items);
          setElapsedMs(res.elapsedMs);
          setMatchedTerms(res.terms);
        }
      } finally {
        if (!cancelled) setSearching(false);
      }
    }, 120);
    return () => {
      cancelled = true;
      window.clearTimeout(timer);
    };
  }, [open, query, scope, currentBookId, caseSensitiveLord, genreFilter]);

  return (
    <ModalDialog open={open} title="Search Scripture" onClose={onClose} wide>
      <div className="search-controls">
        <input
          type="search"
          className="editorial-input"
          aria-label="Search scripture"
          data-autofocus="true"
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
        <div className="search-scope-row">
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
                aria-pressed={scope === key}
                className={`editorial-btn editorial-btn--compact ${scope === key ? 'is-active' : ''}`}
                onClick={() => onChangeScope(key)}
              >
                {label}
              </button>
            ))}
          </div>

          <button
            type="button"
            aria-pressed={caseSensitiveLord}
            className={`editorial-btn editorial-btn--compact ${caseSensitiveLord ? 'is-active' : ''}`}
            onClick={() => setCaseSensitiveLord((v) => !v)}
            title="Match uppercase LORD (YHWH) vs Lord"
          >
            LORD Case
          </button>

          <button
            type="button"
            className={`editorial-btn editorial-btn--compact ${genresOpen || genreFilter ? 'is-active' : ''}`}
            onClick={() => setGenresOpen((v) => !v)}
          >
            {genreFilter ? `Genre: ${genreFilter}` : 'Genre'}
          </button>
        </div>
        {genresOpen && (
          <div className="search-genre-row">
            {SEARCH_GENRES.map((g) => (
              <button
                key={g}
                type="button"
                className={`editorial-btn editorial-btn--compact ${genreFilter === g ? 'is-active' : ''}`}
                onClick={() => setGenreFilter((cur) => (cur === g ? null : g))}
              >
                {g}
              </button>
            ))}
          </div>
        )}
      </div>

      <div className="search-meta search-meta--split">
        <span>
          {searching
            ? 'Searching…'
            : query.trim().length >= 2
              ? `${results.length}${results.length === 150 ? '+' : ''} matches`
              : scope === 'CURRENT_BOOK'
                ? `Type at least 2 characters to search ${currentBookShortName} offline.`
                : scope === 'OT'
                  ? 'Type at least 2 characters to search the Old Testament offline.'
                  : scope === 'NT'
                    ? 'Type at least 2 characters to search the New Testament offline.'
                    : 'Type at least 2 characters to search the offline BSB corpus.'}
        </span>
        {!searching && elapsedMs != null && query.trim().length >= 2 && (
          <span className="search-meta__timing">{elapsedMs} ms offline</span>
        )}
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
            <span className="search-result-row__text">
              {highlightMatchedText(item.text, matchedTerms)}
            </span>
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
  onRemoveBookmark: (verseId: number) => void;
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
  onRemoveBookmark,
  onClose,
}: ArchiveDialogProps) {
  const isTouch = useMediaMatches('(pointer: coarse)');
  const selectWordVerb = isTouch ? 'Tap' : 'Click';

  return (
    <ModalDialog open={open} title="Study Archive" onClose={onClose} wide>
      <div
        className="segmented-group archive-tabs"
        role="tablist"
        aria-label="Study archive sections"
        onKeyDown={(e) => {
          if (e.key !== 'ArrowRight' && e.key !== 'ArrowLeft') return;
          const order: ArchiveTab[] = ['HIGHLIGHTS', 'NOTES', 'BOOKMARKS', 'HISTORY'];
          const idx = order.indexOf(tab);
          const next =
            order[(idx + (e.key === 'ArrowRight' ? 1 : -1) + order.length) % order.length];
          e.preventDefault();
          onChangeTab(next);
          const btns = e.currentTarget.querySelectorAll<HTMLButtonElement>('[role="tab"]');
          btns[order.indexOf(next)]?.focus();
        }}
      >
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
            tabIndex={tab === key ? 0 : -1}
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
                <button
                  type="button"
                  className="editorial-btn editorial-btn--compact"
                  onClick={() => onRemoveBookmark(b.verseId)}
                >
                  Remove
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
  const [activeTab, setActiveTab] = useState<'TYPE' | 'PAPER' | 'READING'>('TYPE');
  const isPaginated = settings.readingMode === 'PAGINATED';
  const isTouch = useMediaMatches('(pointer: coarse)');
  const reducedMotion = useMediaMatches('(prefers-reduced-motion: reduce)');
  const isLargePrint = settings.fontSizeSp >= 24;

  return (
    <ModalDialog open={open} title="Display & Typography" onClose={onClose} wide>
      <div
        className="display-sheet-tabs"
        role="tablist"
        aria-label="Display settings sections"
        onKeyDown={(e) => {
          if (e.key !== 'ArrowRight' && e.key !== 'ArrowLeft') return;
          const order = ['TYPE', 'PAPER', 'READING'] as const;
          const idx = order.indexOf(activeTab);
          const next =
            order[(idx + (e.key === 'ArrowRight' ? 1 : -1) + order.length) % order.length];
          e.preventDefault();
          setActiveTab(next);
          const btns = e.currentTarget.querySelectorAll<HTMLButtonElement>('[role="tab"]');
          btns[order.indexOf(next)]?.focus();
        }}
      >
        {(
          [
            ['TYPE', 'Type'],
            ['PAPER', 'Paper'],
            ['READING', 'Reading'],
          ] as const
        ).map(([tabKey, label]) => (
          <button
            key={tabKey}
            type="button"
            role="tab"
            tabIndex={activeTab === tabKey ? 0 : -1}
            aria-selected={activeTab === tabKey}
            className={`display-sheet-tab ${activeTab === tabKey ? 'is-active' : ''}`}
            onClick={() => setActiveTab(tabKey)}
          >
            {label}
          </button>
        ))}
      </div>

      {activeTab === 'TYPE' && (
        <>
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
            <div className="slider-control">
              <div className="slider-control__head">
                <span>
                  Type Size
                  {isLargePrint && <em className="large-print-tag">Large-Print</em>}
                </span>
                <span className="slider-control__val">{settings.fontSizeSp} sp</span>
              </div>
              <div className="slider-control__track">
                <button
                  type="button"
                  className="editorial-btn editorial-btn--compact stepper-btn"
                  aria-label="Decrease type size"
                  onClick={() =>
                    onUpdate((s) => ({ ...s, fontSizeSp: Math.max(11, s.fontSizeSp - 1) }))
                  }
                >
                  −
                </button>
                <input
                  type="range"
                  min={11}
                  max={38}
                  step={1}
                  value={settings.fontSizeSp}
                  onChange={(e) => onUpdate((s) => ({ ...s, fontSizeSp: Number(e.target.value) }))}
                />
                <button
                  type="button"
                  className="editorial-btn editorial-btn--compact stepper-btn"
                  aria-label="Increase type size"
                  onClick={() =>
                    onUpdate((s) => ({ ...s, fontSizeSp: Math.min(38, s.fontSizeSp + 1) }))
                  }
                >
                  +
                </button>
              </div>
            </div>

            <div className="slider-control">
              <div className="slider-control__head">
                <span>Line Spacing</span>
                <span className="slider-control__val">{settings.lineHeightMultiplier.toFixed(2)}×</span>
              </div>
              <div className="slider-control__track">
                <button
                  type="button"
                  className="editorial-btn editorial-btn--compact stepper-btn"
                  aria-label="Decrease line spacing"
                  onClick={() =>
                    onUpdate((s) => ({
                      ...s,
                      lineHeightMultiplier: Math.max(1.15, Number((s.lineHeightMultiplier - 0.05).toFixed(2))),
                    }))
                  }
                >
                  −
                </button>
                <input
                  type="range"
                  min={1.15}
                  max={2.25}
                  step={0.05}
                  value={settings.lineHeightMultiplier}
                  onChange={(e) =>
                    onUpdate((s) => ({ ...s, lineHeightMultiplier: Number(e.target.value) }))
                  }
                />
                <button
                  type="button"
                  className="editorial-btn editorial-btn--compact stepper-btn"
                  aria-label="Increase line spacing"
                  onClick={() =>
                    onUpdate((s) => ({
                      ...s,
                      lineHeightMultiplier: Math.min(2.25, Number((s.lineHeightMultiplier + 0.05).toFixed(2))),
                    }))
                  }
                >
                  +
                </button>
              </div>
            </div>

            <div className="slider-control">
              <div className="slider-control__head">
                <span>{isPaginated ? 'Page Margins' : 'Column Margins'}</span>
                <span className="slider-control__val">{Math.round(settings.marginScale * 100)}%</span>
              </div>
              <div className="slider-control__track">
                <button
                  type="button"
                  className="editorial-btn editorial-btn--compact stepper-btn"
                  aria-label="Decrease margins"
                  onClick={() =>
                    onUpdate((s) => ({
                      ...s,
                      marginScale: Math.max(0.25, Number((s.marginScale - 0.1).toFixed(2))),
                    }))
                  }
                >
                  −
                </button>
                <input
                  type="range"
                  min={0.25}
                  max={2.25}
                  step={0.05}
                  value={settings.marginScale}
                  onChange={(e) => onUpdate((s) => ({ ...s, marginScale: Number(e.target.value) }))}
                />
                <button
                  type="button"
                  className="editorial-btn editorial-btn--compact stepper-btn"
                  aria-label="Increase margins"
                  onClick={() =>
                    onUpdate((s) => ({
                      ...s,
                      marginScale: Math.min(2.25, Number((s.marginScale + 0.1).toFixed(2))),
                    }))
                  }
                >
                  +
                </button>
              </div>
            </div>

            <div className="slider-control">
              <div className="slider-control__head">
                <span>Window Width</span>
                <span className="slider-control__val">{settings.windowWidthPercent}%</span>
              </div>
              <div className="slider-control__track">
                <button
                  type="button"
                  className="editorial-btn editorial-btn--compact stepper-btn"
                  aria-label="Decrease window width"
                  onClick={() =>
                    onUpdate((s) => ({
                      ...s,
                      windowWidthPercent: Math.max(40, s.windowWidthPercent - 5),
                    }))
                  }
                >
                  −
                </button>
                <input
                  type="range"
                  aria-label="Window Width percentage"
                  min={40}
                  max={100}
                  step={5}
                  value={settings.windowWidthPercent}
                  onChange={(e) =>
                    onUpdate((s) => ({ ...s, windowWidthPercent: Number(e.target.value) }))
                  }
                />
                <button
                  type="button"
                  className="editorial-btn editorial-btn--compact stepper-btn"
                  aria-label="Increase window width"
                  onClick={() =>
                    onUpdate((s) => ({
                      ...s,
                      windowWidthPercent: Math.min(100, s.windowWidthPercent + 5),
                    }))
                  }
                >
                  +
                </button>
              </div>
            </div>
          </div>

          <div className="settings-section settings-toggles">
            <label className="toggle-row">
              <input
                type="checkbox"
                checked={settings.justifyText}
                onChange={(e) => onUpdate((s) => ({ ...s, justifyText: e.target.checked }))}
              />
              <span>{isPaginated ? 'Justify prose columns' : 'Justify prose paragraphs'}</span>
            </label>
          </div>
        </>
      )}

      {activeTab === 'PAPER' && (
        <>
          <div className="settings-section">
            <h2 className="settings-label">Paper Palette</h2>
            <div className="theme-grid">
              {THEME_LIST.map((t) => (
                <button
                  key={t.theme}
                  type="button"
                  className={`theme-tile ${!settings.followSystemTheme && settings.theme === t.theme ? 'is-active' : ''}`}
                  style={{
                    backgroundColor: t.paper,
                    color: t.ink,
                    borderColor: !settings.followSystemTheme && settings.theme === t.theme ? t.accent : t.hairline,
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

          <div className="settings-section settings-toggles">
            <label className="toggle-row">
              <input
                type="checkbox"
                checked={settings.followSystemTheme}
                onChange={(e) => onUpdate((s) => ({ ...s, followSystemTheme: e.target.checked }))}
              />
              <span>Follow system light / dark</span>
            </label>

            {settings.followSystemTheme && (
              <div className="preferred-theme-pair">
                <div>
                  <h3 className="settings-label">Preferred Light Paper</h3>
                  <div className="segmented-group">
                    {THEME_LIST.filter((t) => !t.isDark).map((opt) => (
                      <button
                        key={opt.theme}
                        type="button"
                        className={`editorial-btn editorial-btn--compact ${settings.preferredLightTheme === opt.theme ? 'is-active' : ''}`}
                        onClick={() =>
                          onUpdate((s) => ({ ...s, preferredLightTheme: opt.theme }))
                        }
                      >
                        {opt.shortLabel}
                      </button>
                    ))}
                  </div>
                </div>
                <div>
                  <h3 className="settings-label">Preferred Dark Paper</h3>
                  <div className="segmented-group">
                    {THEME_LIST.filter((t) => t.isDark).map((opt) => (
                      <button
                        key={opt.theme}
                        type="button"
                        className={`editorial-btn editorial-btn--compact ${settings.preferredDarkTheme === opt.theme ? 'is-active' : ''}`}
                        onClick={() =>
                          onUpdate((s) => ({ ...s, preferredDarkTheme: opt.theme }))
                        }
                      >
                        {opt.shortLabel}
                      </button>
                    ))}
                  </div>
                </div>
              </div>
            )}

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
        </>
      )}

      {activeTab === 'READING' && (
        <>
          <div className="settings-section">
            <h2 className="settings-label">Reading Mode</h2>
            <div className="segmented-group">
              {(
                [
                  ['SCROLL', 'Continuous Scroll'],
                  ['PAGINATED', 'Paginated Pages'],
                ] as Array<[ReadingMode, string]>
              ).map(([mode, label]) => (
                <button
                  key={mode}
                  type="button"
                  className={`editorial-btn editorial-btn--compact ${settings.readingMode === mode ? 'is-active' : ''}`}
                  onClick={() => onUpdate((s) => ({ ...s, readingMode: mode }))}
                >
                  {label}
                </button>
              ))}
            </div>
          </div>

          <div className="settings-section">
            <h2 className="settings-label">Chapter Numerals</h2>
            <div className="segmented-group">
              {(
                [
                  ['MARGIN', 'Margin'],
                  ['DROP', 'Drop Cap'],
                ] as Array<[ChapterNumeralStyle, string]>
              ).map(([st, label]) => (
                <button
                  key={st}
                  type="button"
                  className={`editorial-btn editorial-btn--compact ${settings.chapterNumeralStyle === st ? 'is-active' : ''}`}
                  onClick={() => onUpdate((s) => ({ ...s, chapterNumeralStyle: st }))}
                >
                  {label}
                </button>
              ))}
            </div>
          </div>

          <div className="settings-section settings-toggles">
            <label className="toggle-row">
              <input
                type="checkbox"
                checked={settings.showVerseNumbers}
                onChange={(e) => onUpdate((s) => ({ ...s, showVerseNumbers: e.target.checked }))}
              />
              <span>Inline Verse Numbers</span>
            </label>

            <label className="toggle-row">
              <input
                type="checkbox"
                checked={settings.showSectionHeadings}
                onChange={(e) => onUpdate((s) => ({ ...s, showSectionHeadings: e.target.checked }))}
              />
              <span>Editorial Section Headings</span>
            </label>

            <label className="toggle-row">
              <input
                type="checkbox"
                checked={settings.redLetterEnabled}
                onChange={(e) => onUpdate((s) => ({ ...s, redLetterEnabled: e.target.checked }))}
              />
              <span>Words of Jesus (Red-Letter)</span>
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
                  : 'Scroll continuously across chapters & books · Pinch to resize text · Tap any word to highlight, note, bookmark, or copy.'}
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
                Scroll continuously across chapters &amp; books · <code>←</code> / <code>→</code> or{' '}
                <code>[</code> / <code>]</code> steps chapters · <code>+</code> / <code>-</code> /{' '}
                <code>0</code> text size · <code>/</code> or <code>Ctrl+K</code> search ·{' '}
                <code>B</code> books · <code>A</code> archive · <code>M</code> switch to Pages ·{' '}
                <code>T</code> settings.
              </p>
            )}
          </div>
        </>
      )}
    </ModalDialog>
  );
}
