import { useCallback, useEffect, useRef, useState } from 'react';
import {
  IconArchive,
  IconBooks,
  IconChevronDown,
  IconCodex,
  IconReturn,
  IconScroll,
  IconSearch,
  IconType,
} from './components/Icons';
import {
  ArchiveDialog,
  BooksDialog,
  DisplaySettingsDialog,
  SearchDialog,
} from './components/OverlayPanels';
import { type ReaderNavHandle, ScrollReader } from './components/ScrollReader';
import { bibleRepo } from './data/bibleRepository';
import {
  type ActiveTextSelection,
  type BookContent,
  type BookEntity,
  type BookmarkItem,
  type HighlightColorKey,
  type HighlightItem,
  type HighlightStyleKey,
  type JumpReturnPoint,
  type MarginNoteItem,
  type OmittedVerseEntity,
  verseKey,
} from './data/models';
import { useUserArchive } from './data/userStore';
import { FONTS, PALETTES, applyPaletteToDocument } from './theme/palettes';
import { ThreeStage, type ThreeStageHandle } from './three/ThreeStage';

type UndoAction =
  | { kind: 'highlight'; label: string; item: HighlightItem }
  | { kind: 'note'; label: string; item: MarginNoteItem }
  | { kind: 'bookmark'; label: string; item: BookmarkItem };

function downloadTextFile(filename: string, content: string, mime: string) {
  const blob = new Blob([content], { type: mime });
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = filename;
  a.click();
  URL.revokeObjectURL(url);
}

export function App() {
  const {
    archive,
    updateSettings,
    recordVisit,
    upsertHighlight,
    removeHighlight,
    restoreHighlight,
    saveNote,
    removeNote,
    restoreNote,
    toggleBookmark,
    removeBookmark,
    restoreBookmark,
    exportJson,
    importJson,
    exportMarkdown,
  } = useUserArchive();

  const settings = archive.settings;
  const stageRef = useRef<ThreeStageHandle | null>(null);
  const readerNavRef = useRef<ReaderNavHandle | null>(null);

  // System dark mode tracking (with change listener per Modern Web Guidance)
  const [systemDark, setSystemDark] = useState<boolean>(() =>
    window.matchMedia('(prefers-color-scheme: dark)').matches,
  );
  useEffect(() => {
    const mq = window.matchMedia('(prefers-color-scheme: dark)');
    const handler = (e: MediaQueryListEvent) => setSystemDark(e.matches);
    mq.addEventListener('change', handler);
    return () => mq.removeEventListener('change', handler);
  }, []);

  const effectiveTheme = settings.followSystemTheme
    ? systemDark
      ? settings.preferredDarkTheme
      : settings.preferredLightTheme
    : settings.theme;
  const palette = PALETTES[effectiveTheme] ?? PALETTES.WARM_CREAM;
  const font = FONTS[settings.fontChoice] ?? FONTS.LITERATA;

  useEffect(() => {
    applyPaletteToDocument(palette, font);
  }, [palette, font]);

  // Core navigation state
  const [books, setBooks] = useState<BookEntity[]>([]);
  const [bookContent, setBookContent] = useState<BookContent | null>(null);
  const [loadedBooks, setLoadedBooks] = useState<BookContent[]>([]);
  const [currentChapter, setCurrentChapter] = useState(settings.lastRead.chapterNumber);
  const [targetVerse, setTargetVerse] = useState<number | null>(settings.lastRead.verseNumber);
  const [scrollNonce, setScrollNonce] = useState(1);
  const [landingEdge, setLandingEdge] = useState<'restore' | 'start' | 'end'>('restore');
  const [chapterEnterDir, setChapterEnterDir] = useState<1 | -1 | 0>(0);
  const [chapterAnimNonce, setChapterAnimNonce] = useState(0);
  const [loading, setLoading] = useState(true);
  const [backStack, setBackStack] = useState<JumpReturnPoint[]>([]);
  const [backMenuOpen, setBackMenuOpen] = useState(false);
  const [omittedNotice, setOmittedNotice] = useState<{
    key: string;
    bookId: number;
    chapterNumber: number;
    anchorVerse: number;
    requestedVerse: number;
    omitted: OmittedVerseEntity;
  } | null>(null);
  const navReqIdRef = useRef(0);
  const loadingBookIdsRef = useRef<Set<number>>(new Set());
  const loadedBooksRef = useRef<BookContent[]>([]);
  loadedBooksRef.current = loadedBooks;

  // Native dialogs
  const [pickerOpen, setPickerOpen] = useState(false);
  const [searchOpen, setSearchOpen] = useState(false);
  const [archiveOpen, setArchiveOpen] = useState(false);
  const [settingsOpen, setSettingsOpen] = useState(false);

  // Reader interaction state
  const [activeSelection, setActiveSelection] = useState<ActiveTextSelection | null>(null);
  const [toast, setToast] = useState<string | null>(null);
  const [pendingUndo, setPendingUndo] = useState<UndoAction | null>(null);
  const [toastPaused, setToastPaused] = useState(false);

  useEffect(() => {
    if ((!toast && !pendingUndo) || toastPaused) return;
    const t = window.setTimeout(() => {
      setToast(null);
      setPendingUndo(null);
    }, 3600);
    return () => window.clearTimeout(t);
  }, [toast, pendingUndo, toastPaused]);

  const handleStepFontSize = useCallback(
    (nextSize: number) => {
      const clamped = Math.max(14, Math.min(30, Math.round(nextSize)));
      updateSettings((s) => (s.fontSizeSp === clamped ? s : { ...s, fontSizeSp: clamped }));
      setToast(`Type size ${clamped}px`);
    },
    [updateSettings],
  );

  // Load books list when canon order changes
  useEffect(() => {
    let cancelled = false;
    bibleRepo.getBooks(settings.canonOrder).then((list) => {
      if (!cancelled) setBooks(list);
    });
    return () => {
      cancelled = true;
    };
  }, [settings.canonOrder]);

  // Initial startup (check URL hash #JHN/3/16 or persisted lastRead)
  useEffect(() => {
    let cancelled = false;
    (async () => {
      setLoading(true);
      try {
        const allBooks = await bibleRepo.getBooks(settings.canonOrder);
        if (cancelled) return;
        setBooks(allBooks);

        let startBookId = settings.lastRead.bookId;
        let startChapter = settings.lastRead.chapterNumber;
        let startVerse: number | null = settings.lastRead.verseNumber;

        const hash = window.location.hash.replace(/^#/, '').trim();
        if (hash) {
          const parts = hash.split('/').filter(Boolean);
          const codeOrName = parts[0]?.toLowerCase();
          const matched = allBooks.find(
            (b) =>
              b.code.toLowerCase() === codeOrName ||
              b.name.toLowerCase().replace(/\s+/g, '') === codeOrName?.replace(/\s+/g, '') ||
              b.shortName.toLowerCase().replace(/\s+/g, '') === codeOrName?.replace(/\s+/g, ''),
          );
          if (matched) {
            startBookId = matched.id;
            startChapter = Math.max(1, Math.min(Number(parts[1]) || 1, matched.chapterCount));
            startVerse = parts[2] ? Number(parts[2]) || null : null;
          }
        }

        const loaded = await bibleRepo.getBookContent(startBookId);
        if (cancelled) return;
        const clampedCh = Math.max(1, Math.min(startChapter, loaded.book.chapterCount));
        let resolvedVerse = startVerse;
        if (resolvedVerse != null) {
          const omitted = loaded.omittedByVerse.get(verseKey(clampedCh, resolvedVerse));
          if (omitted) {
            setOmittedNotice({
              key: `${loaded.book.id}:${clampedCh}:${resolvedVerse}:${Date.now()}`,
              bookId: loaded.book.id,
              chapterNumber: clampedCh,
              anchorVerse: omitted.anchorVerse,
              requestedVerse: resolvedVerse,
              omitted,
            });
            resolvedVerse = omitted.anchorVerse;
          }
        }
        setBookContent(loaded);
        setLoadedBooks([loaded]);
        setCurrentChapter(clampedCh);
        setTargetVerse(resolvedVerse);
      } finally {
        if (!cancelled) setLoading(false);
      }
    })();
    return () => {
      cancelled = true;
    };
    // Run once at startup
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  // Sync document title & URL hash
  useEffect(() => {
    if (!bookContent) return;
    document.title = `${bookContent.book.name} ${currentChapter} — BSB`;
    const nextHash = `#${bookContent.book.code}/${currentChapter}`;
    if (window.location.hash !== nextHash) {
      window.history.replaceState(null, '', nextHash);
    }
  }, [bookContent, currentChapter]);

  const navigateTo = useCallback(
    async (
      bookId: number,
      chapter: number,
      verse?: number,
      pushReturn = true,
      edge: 'start' | 'end' = 'start',
      animDir: 1 | -1 | 0 = 0,
    ) => {
      const reqId = ++navReqIdRef.current;
      const bookChanged = bookContent != null && bookContent.book.id !== bookId;
      if (pushReturn && bookContent && (bookChanged || currentChapter !== chapter)) {
        const pt: JumpReturnPoint = {
          bookId: bookContent.book.id,
          bookShortName: bookContent.book.shortName,
          chapterNumber: currentChapter,
          verseNumber: activeSelection?.startVerse ?? 1,
          label: `${bookContent.book.shortName} ${currentChapter}:${activeSelection?.startVerse ?? 1}`,
        };
        setBackStack((prev) => [...prev, pt].slice(-12));
      }

      setActiveSelection(null);
      setPickerOpen(false);
      setBackMenuOpen(false);

      const loaded =
        loadedBooksRef.current.find((b) => b.book.id === bookId) ??
        (bookContent?.book.id === bookId ? bookContent : await bibleRepo.getBookContent(bookId));
      if (reqId !== navReqIdRef.current) return;

      const clampedCh = Math.max(1, Math.min(chapter, loaded.book.chapterCount));
      let resolvedVerse = verse ?? null;

      if (resolvedVerse != null) {
        const omitted = loaded.omittedByVerse.get(verseKey(clampedCh, resolvedVerse));
        if (omitted) {
          setOmittedNotice({
            key: `${loaded.book.id}:${clampedCh}:${verse}:${Date.now()}`,
            bookId: loaded.book.id,
            chapterNumber: clampedCh,
            anchorVerse: omitted.anchorVerse,
            requestedVerse: verse!,
            omitted,
          });
          resolvedVerse = omitted.anchorVerse;
        } else {
          setOmittedNotice(null);
        }
      } else {
        setOmittedNotice(null);
      }

      let dir: 1 | -1 | 0 = animDir;
      if (dir === 0 && bookContent) {
        if (bookChanged) {
          const curIdx = books.findIndex((b) => b.id === bookContent.book.id);
          const nextIdx = books.findIndex((b) => b.id === bookId);
          if (curIdx >= 0 && nextIdx >= 0 && curIdx !== nextIdx) {
            dir = nextIdx > curIdx ? 1 : -1;
          } else {
            dir = bookId > bookContent.book.id ? 1 : -1;
          }
        } else if (clampedCh !== currentChapter) {
          dir = clampedCh > currentChapter ? 1 : -1;
        }
      }

      if (bookChanged || (bookContent != null && currentChapter !== clampedCh && animDir === 0)) {
        stageRef.current?.triggerBookRipple();
      }
      if (dir !== 0) {
        stageRef.current?.triggerPageSweep(dir);
      }

      setLandingEdge(resolvedVerse && resolvedVerse > 1 ? 'start' : edge);
      setChapterEnterDir(dir);
      if (dir !== 0) {
        setChapterAnimNonce((n) => n + 1);
      }
      setBookContent(loaded);
      setLoadedBooks((prev) => (prev.some((b) => b.book.id === loaded.book.id) ? prev : [loaded]));
      setCurrentChapter(clampedCh);
      setTargetVerse(resolvedVerse);
      setScrollNonce((n) => n + 1);
      recordVisit(loaded.book.id, loaded.book.name, clampedCh, resolvedVerse ?? 1);
      updateSettings((s) => ({
        ...s,
        lastRead: {
          ...s.lastRead,
          bookId: loaded.book.id,
          bookName: loaded.book.name,
          chapterNumber: clampedCh,
          verseNumber: resolvedVerse ?? 1,
          spreadIndex: 0,
          scrollRatio: 0,
        },
      }));
    },
    [bookContent, books, currentChapter, activeSelection, recordVisit, updateSettings],
  );

  // Respond to manual URL hash navigation (#PSA/23, #ACT/8/37, #2PE/1)
  useEffect(() => {
    const onHashChange = () => {
      const hash = window.location.hash.replace(/^#/, '').trim();
      if (!hash || books.length === 0) return;
      const parts = hash.split('/').filter(Boolean);
      const codeOrName = parts[0]?.toLowerCase();
      const matched = books.find(
        (b) =>
          b.code.toLowerCase() === codeOrName ||
          b.name.toLowerCase().replace(/\s+/g, '') === codeOrName?.replace(/\s+/g, '') ||
          b.shortName.toLowerCase().replace(/\s+/g, '') === codeOrName?.replace(/\s+/g, ''),
      );
      if (!matched) return;
      const ch = Math.max(1, Math.min(Number(parts[1]) || 1, matched.chapterCount));
      const v = parts[2] ? Number(parts[2]) || undefined : undefined;
      navigateTo(matched.id, ch, v, false, 'start');
    };
    window.addEventListener('hashchange', onHashChange);
    return () => window.removeEventListener('hashchange', onHashChange);
  }, [books, navigateTo]);

  const curBookIdx = bookContent ? books.findIndex((b) => b.id === bookContent.book.id) : -1;
  const hasPrevBook = curBookIdx > 0;
  const hasNextBook = curBookIdx >= 0 && curBookIdx + 1 < books.length;
  const hasPrevChapter = Boolean(
    bookContent && (currentChapter > 1 || hasPrevBook),
  );
  const hasNextChapter = Boolean(
    bookContent && (currentChapter < bookContent.book.chapterCount || hasNextBook),
  );

  const ensureNextBook = useCallback(() => {
    if (books.length === 0) return;
    const currentList = loadedBooksRef.current;
    const tail = currentList[currentList.length - 1] ?? bookContent;
    if (!tail) return;
    const tailIdx = books.findIndex((b) => b.id === tail.book.id);
    if (tailIdx < 0 || tailIdx + 1 >= books.length) return;
    const nextMeta = books[tailIdx + 1];
    if (
      currentList.some((b) => b.book.id === nextMeta.id) ||
      loadingBookIdsRef.current.has(nextMeta.id)
    ) {
      return;
    }
    loadingBookIdsRef.current.add(nextMeta.id);
    bibleRepo
      .getBookContent(nextMeta.id)
      .then((nextContent) => {
        setLoadedBooks((prev) => {
          if (prev.some((b) => b.book.id === nextContent.book.id)) return prev;
          const appended = [...prev, nextContent];
          return appended.length > 5 ? appended.slice(appended.length - 5) : appended;
        });
      })
      .finally(() => {
        loadingBookIdsRef.current.delete(nextMeta.id);
      });
  }, [books, bookContent]);

  const ensurePrevBook = useCallback(() => {
    if (books.length === 0) return;
    const currentList = loadedBooksRef.current;
    const head = currentList[0] ?? bookContent;
    if (!head) return;
    const headIdx = books.findIndex((b) => b.id === head.book.id);
    if (headIdx <= 0) return;
    const prevMeta = books[headIdx - 1];
    if (
      currentList.some((b) => b.book.id === prevMeta.id) ||
      loadingBookIdsRef.current.has(prevMeta.id)
    ) {
      return;
    }
    loadingBookIdsRef.current.add(prevMeta.id);
    bibleRepo
      .getBookContent(prevMeta.id)
      .then((prevContent) => {
        setLoadedBooks((prev) => {
          if (prev.some((b) => b.book.id === prevContent.book.id)) return prev;
          const prepended = [prevContent, ...prev];
          return prepended.length > 5 ? prepended.slice(0, 5) : prepended;
        });
      })
      .finally(() => {
        loadingBookIdsRef.current.delete(prevMeta.id);
      });
  }, [books, bookContent]);

  const handleActiveScrollChapter = useCallback(
    (bId: number, ch: number, ratio: number) => {
      const targetBook = loadedBooksRef.current.find((b) => b.book.id === bId);
      if (targetBook && bookContent?.book.id !== bId) {
        setBookContent(targetBook);
      }
      setCurrentChapter(ch);
      const bName = targetBook?.book.name ?? bookContent?.book.name ?? '';
      if (bName) {
        recordVisit(bId, bName, ch, 1);
      }
      updateSettings((s) => ({
        ...s,
        lastRead: {
          ...s.lastRead,
          bookId: bId,
          bookName: bName || s.lastRead.bookName,
          chapterNumber: ch,
          scrollRatio: ratio,
        },
      }));
    },
    [bookContent, recordVisit, updateSettings],
  );

  const stepBook = useCallback(
    (delta: 1 | -1, edge?: 'start' | 'end') => {
      if (!bookContent) return;
      const idx = books.findIndex((b) => b.id === bookContent.book.id);
      if (delta > 0 && idx >= 0 && idx + 1 < books.length) {
        navigateTo(books[idx + 1].id, 1, undefined, false, edge ?? 'start', 1);
      } else if (delta < 0 && idx > 0) {
        const prev = books[idx - 1];
        navigateTo(prev.id, 1, undefined, false, edge ?? 'end', -1);
      }
    },
    [bookContent, books, navigateTo],
  );

  const stepChapter = useCallback(
    (delta: 1 | -1, edge?: 'start' | 'end') => {
      if (!bookContent) return;
      const targetEdge = edge ?? (delta < 0 && settings.readingMode === 'PAGINATED' ? 'end' : 'start');
      const nextCh = currentChapter + delta;
      if (nextCh >= 1 && nextCh <= bookContent.book.chapterCount) {
        navigateTo(bookContent.book.id, nextCh, undefined, false, targetEdge, delta);
        return;
      }
      const idx = books.findIndex((b) => b.id === bookContent.book.id);
      if (delta > 0 && idx >= 0 && idx + 1 < books.length) {
        navigateTo(books[idx + 1].id, 1, undefined, false, 'start', 1);
      } else if (delta < 0 && idx > 0) {
        const prev = books[idx - 1];
        navigateTo(prev.id, prev.chapterCount, undefined, false, targetEdge, -1);
      }
    },
    [bookContent, currentChapter, books, settings.readingMode, navigateTo],
  );

  const handlePersistPosition = useCallback(
    (pageIndex: number, scrollRatio: number) => {
      updateSettings((s) => ({
        ...s,
        lastRead: {
          ...s.lastRead,
          spreadIndex: pageIndex,
          scrollRatio,
        },
      }));
    },
    [updateSettings],
  );

  // Comprehensive desktop keyboard navigation & shortcuts
  useEffect(() => {
    const onKeyDown = (e: KeyboardEvent) => {
      if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'k') {
        e.preventDefault();
        setPickerOpen(false);
        setArchiveOpen(false);
        setSettingsOpen(false);
        setSearchOpen(true);
        return;
      }

      if (e.isComposing) return;
      const targetEl = e.target as HTMLElement | null;
      const tag = targetEl?.tagName;
      if (tag === 'INPUT' || tag === 'TEXTAREA' || tag === 'SELECT' || targetEl?.isContentEditable) return;
      if (pickerOpen || searchOpen || archiveOpen || settingsOpen) return;

      const k = e.key;
      const lower = k.toLowerCase();

      if (k === 'Escape') {
        if (activeSelection) setActiveSelection(null);
      } else if (k === '/') {
        e.preventDefault();
        setSearchOpen(true);
      } else if (lower === 'b' || lower === 'g') {
        e.preventDefault();
        setPickerOpen(true);
      } else if (lower === 'm') {
        e.preventDefault();
        updateSettings((s) => ({
          ...s,
          readingMode: s.readingMode === 'PAGINATED' ? 'SCROLL' : 'PAGINATED',
        }));
      } else if (lower === 't') {
        e.preventDefault();
        setSettingsOpen(true);
      } else if (lower === 'a') {
        e.preventDefault();
        setArchiveOpen(true);
      } else if (k === '[') {
        e.preventDefault();
        stepChapter(-1, 'start');
      } else if (k === ']') {
        e.preventDefault();
        stepChapter(1, 'start');
      } else if (k === '+' || k === '=') {
        e.preventDefault();
        handleStepFontSize(settings.fontSizeSp + 1);
      } else if (k === '-') {
        e.preventDefault();
        handleStepFontSize(settings.fontSizeSp - 1);
      } else if (k === '0') {
        e.preventDefault();
        handleStepFontSize(19);
      } else if (
        settings.readingMode === 'PAGINATED' &&
        (k === 'ArrowRight' ||
          k === 'PageDown' ||
          (k === ' ' &&
            !e.shiftKey &&
            tag !== 'BUTTON' &&
            tag !== 'A' &&
            targetEl?.getAttribute('role') !== 'tab'))
      ) {
        e.preventDefault();
        readerNavRef.current?.nextPage();
      } else if (
        settings.readingMode === 'PAGINATED' &&
        (k === 'ArrowLeft' ||
          k === 'PageUp' ||
          (k === ' ' &&
            e.shiftKey &&
            tag !== 'BUTTON' &&
            tag !== 'A' &&
            targetEl?.getAttribute('role') !== 'tab'))
      ) {
        e.preventDefault();
        readerNavRef.current?.prevPage();
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [
    pickerOpen,
    searchOpen,
    archiveOpen,
    settingsOpen,
    activeSelection,
    settings.readingMode,
    settings.fontSizeSp,
    updateSettings,
    handleStepFontSize,
    stepChapter,
  ]);

  // Word selection
  const handleSelectVerseWord = useCallback(
    (targetBookId: number, targetChapter: number, verse: number, wordIdx: number) => {
      const targetBook =
        loadedBooksRef.current.find((b) => b.book.id === targetBookId) ??
        (bookContent?.book.id === targetBookId ? bookContent : null);
      if (!targetBook) return;
      if (
        activeSelection &&
        activeSelection.bookId === targetBook.book.id &&
        activeSelection.chapterNumber === targetChapter &&
        activeSelection.startVerse === verse &&
        activeSelection.endVerse === verse &&
        activeSelection.startWordIdx === wordIdx &&
        activeSelection.endWordIdx === wordIdx
      ) {
        setActiveSelection(null);
        return;
      }

      const existingHl = archive.highlights.find(
        (h) =>
          h.bookId === targetBook.book.id &&
          h.chapterNumber === targetChapter &&
          verse >= h.verseNumber &&
          verse <= Math.max(h.verseNumber, h.endVerse) &&
          wordIdx >= (verse === h.verseNumber ? h.startWordIdx : 0) &&
          wordIdx <= (verse === Math.max(h.verseNumber, h.endVerse) ? h.endWordIdx : 100_000),
      );

      const sv = existingHl ? existingHl.verseNumber : verse;
      const ev = existingHl ? Math.max(existingHl.verseNumber, existingHl.endVerse) : verse;
      const sw = existingHl ? existingHl.startWordIdx : wordIdx;
      const ew = existingHl
        ? Math.min(existingHl.endWordIdx, Math.max(0, targetBook.wordCountForVerse(targetChapter, ev) - 1))
        : wordIdx;

      const exactQuote = targetBook.extractWordRangeQuote(targetChapter, sv, sw, ev, ew);
      setActiveSelection({
        bookId: targetBook.book.id,
        bookName: targetBook.book.name,
        bookShortName: targetBook.book.shortName,
        chapterNumber: targetChapter,
        startVerse: sv,
        endVerse: ev,
        startWordIdx: sw,
        endWordIdx: ew,
        exactQuote,
        referenceLabel:
          ev > sv
            ? `${targetBook.book.shortName} ${targetChapter}:${sv}–${ev}`
            : `${targetBook.book.shortName} ${targetChapter}:${sv}`,
        existingHighlightId: existingHl?.id,
      });
    },
    [bookContent, activeSelection, archive.highlights],
  );

  const handleSelectWholeVerse = useCallback(() => {
    if (!activeSelection) return;
    const targetBook =
      loadedBooksRef.current.find((b) => b.book.id === activeSelection.bookId) ?? bookContent;
    if (!targetBook) return;
    const lastWord = Math.max(
      0,
      targetBook.wordCountForVerse(activeSelection.chapterNumber, activeSelection.endVerse) - 1,
    );
    const exactQuote = targetBook.extractWordRangeQuote(
      activeSelection.chapterNumber,
      activeSelection.startVerse,
      0,
      activeSelection.endVerse,
      lastWord,
    );
    setActiveSelection({
      ...activeSelection,
      startWordIdx: 0,
      endWordIdx: lastWord,
      exactQuote,
    });
  }, [bookContent, activeSelection]);

  const handleApplyHighlight = useCallback(
    (color: HighlightColorKey, style: HighlightStyleKey) => {
      if (!activeSelection) return;
      updateSettings((s) => ({ ...s, lastHighlightStyle: style }));
      const removed = upsertHighlight({
        bookId: activeSelection.bookId,
        bookName: activeSelection.bookName,
        chapterNumber: activeSelection.chapterNumber,
        startVerse: activeSelection.startVerse,
        endVerse: activeSelection.endVerse,
        startWordIdx: activeSelection.startWordIdx,
        endWordIdx: activeSelection.endWordIdx,
        colorKey: color,
        styleKey: style,
        exactQuote: activeSelection.exactQuote,
        existingHighlightId: activeSelection.existingHighlightId,
      });
      setActiveSelection(null);
      if (removed) {
        setPendingUndo({ kind: 'highlight', label: 'Removed highlight', item: removed });
      } else {
        setToast(`Highlighted ${activeSelection.referenceLabel}`);
      }
    },
    [activeSelection, updateSettings, upsertHighlight],
  );

  const handleCopySelection = useCallback(() => {
    if (!activeSelection) return;
    const formatted =
      settings.copyFormat === 'WITH_CITATION'
        ? `"${activeSelection.exactQuote}" — ${activeSelection.referenceLabel} (BSB)`
        : settings.copyFormat === 'WITH_VERSE_NUMBERS'
          ? `${activeSelection.startVerse} ${activeSelection.exactQuote}`
          : activeSelection.exactQuote;
    navigator.clipboard?.writeText(formatted).catch(() => {});
    setToast(`Copied ${activeSelection.referenceLabel}`);
  }, [activeSelection, settings.copyFormat]);

  return (
    <div className="app-shell">
      {/* Pure Three.js Atmospheric Light & 3D Transition Animation Stage (Zero 3D books/pages) */}
      <ThreeStage
        palette={palette}
        atmosphereEnabled={settings.ambientAtmosphere}
        animationsEnabled={settings.pageTurnAnimations}
        parallaxEnabled={settings.parallaxEnabled}
        stageRef={stageRef}
      />

      <a href="#main-content" className="skip-link visually-hidden">
        Skip to content
      </a>

      {/* Minimal Architectural Header */}
      <header className="top-bar">
        <div className="top-bar__left">
          <button
            type="button"
            className="passage-trigger"
            onClick={() => setPickerOpen(true)}
            title="Books & Chapters (B)"
          >
            <IconBooks size={16} />
            <span>{bookContent?.book.name ?? 'Berean Standard Bible'}</span>
            {bookContent && <span className="passage-trigger__chapter">{currentChapter}</span>}
          </button>

          {backStack.length > 0 && (
            <div className="backstack-wrap">
              <button
                type="button"
                className="editorial-btn editorial-btn--compact backstack-trigger"
                title={`Jump history (${backStack.length})`}
                aria-expanded={backMenuOpen}
                onClick={() => setBackMenuOpen((v) => !v)}
              >
                <IconReturn size={14} />
                <span>{backStack[backStack.length - 1].label}</span>
                {backStack.length > 1 && (
                  <span className="backstack-count">{backStack.length}</span>
                )}
                <IconChevronDown size={12} />
              </button>

              {backMenuOpen && (
                <div className="backstack-menu" role="menu" aria-label="Return locations">
                  <div className="backstack-menu__head">
                    <span>Return Stack</span>
                    <button
                      type="button"
                      className="text-action"
                      onClick={() => {
                        setBackStack([]);
                        setBackMenuOpen(false);
                      }}
                    >
                      Clear
                    </button>
                  </div>
                  {backStack
                    .map((pt, origIdx) => ({ pt, origIdx }))
                    .reverse()
                    .map(({ pt, origIdx }) => (
                      <button
                        key={`${pt.bookId}:${pt.chapterNumber}:${pt.verseNumber}:${origIdx}`}
                        type="button"
                        role="menuitem"
                        className="backstack-menu__item"
                        onClick={() => {
                          setBackStack((prev) => prev.slice(0, origIdx));
                          setBackMenuOpen(false);
                          navigateTo(pt.bookId, pt.chapterNumber, pt.verseNumber, false);
                        }}
                      >
                        <IconReturn size={13} />
                        <span>{pt.label}</span>
                      </button>
                    ))}
                </div>
              )}
            </div>
          )}
        </div>

        <div className="top-bar__right">
          <div className="segmented-group" role="group" aria-label="Reading mode">
            <button
              type="button"
              aria-pressed={settings.readingMode === 'PAGINATED'}
              className={`editorial-btn editorial-btn--compact ${settings.readingMode === 'PAGINATED' ? 'is-active' : ''}`}
              onClick={() => updateSettings((s) => ({ ...s, readingMode: 'PAGINATED' }))}
              title="Paginated Pages (M)"
            >
              <IconCodex size={15} />
              <span>Pages</span>
            </button>
            <button
              type="button"
              aria-pressed={settings.readingMode === 'SCROLL'}
              className={`editorial-btn editorial-btn--compact ${settings.readingMode === 'SCROLL' ? 'is-active' : ''}`}
              onClick={() => updateSettings((s) => ({ ...s, readingMode: 'SCROLL' }))}
              title="Continuous Scroll (M)"
            >
              <IconScroll size={15} />
              <span>Scroll</span>
            </button>
          </div>

          <button
            type="button"
            className="icon-btn"
            aria-label="Search Scripture"
            title="Search (/ or Ctrl+K)"
            onClick={() => setSearchOpen(true)}
          >
            <IconSearch size={18} />
          </button>

          <button
            type="button"
            className="icon-btn"
            aria-label="Study Archive"
            title="Study Archive (A)"
            onClick={() => setArchiveOpen(true)}
          >
            <IconArchive size={18} />
          </button>

          <button
            type="button"
            className="icon-btn"
            aria-label="Typography and Settings"
            title="Typography & Settings (T)"
            onClick={() => setSettingsOpen(true)}
          >
            <IconType size={18} />
          </button>
        </div>
      </header>

      {/* Main Crisp Editorial Reading Workspace */}
      <main id="main-content" className="stage-main" tabIndex={-1}>
        {loading && <div className="loading-banner">Opening Berean Standard Bible…</div>}

        {!loading && bookContent && (
          <ScrollReader
            books={books}
            bookContent={bookContent}
            loadedBooks={loadedBooks}
            chapterNumber={currentChapter}
            targetVerse={targetVerse}
            scrollNonce={scrollNonce}
            landingEdge={landingEdge}
            chapterEnterDir={chapterEnterDir}
            chapterAnimNonce={chapterAnimNonce}
            hasPrevChapter={hasPrevChapter}
            hasNextChapter={hasNextChapter}
            hasPrevBook={hasPrevBook}
            hasNextBook={hasNextBook}
            omittedNotice={omittedNotice}
            initialPageIndex={settings.lastRead.spreadIndex ?? 0}
            initialScrollRatio={settings.lastRead.scrollRatio ?? 0}
            settings={settings}
            palette={palette}
            archive={archive}
            activeSelection={activeSelection}
            navRef={readerNavRef}
            onClearOmittedNotice={() => setOmittedNotice(null)}
            onSelectVerseWord={handleSelectVerseWord}
            onSelectWholeVerse={handleSelectWholeVerse}
            onClearSelection={() => setActiveSelection(null)}
            onApplyHighlight={handleApplyHighlight}
            onRemoveHighlight={(id) => {
              const removed = removeHighlight(id);
              setActiveSelection(null);
              if (removed) setPendingUndo({ kind: 'highlight', label: 'Removed highlight', item: removed });
            }}
            onSaveNote={(body) => {
              if (!activeSelection) return;
              const removed = saveNote(
                activeSelection.bookId,
                activeSelection.bookName,
                activeSelection.chapterNumber,
                activeSelection.startVerse,
                body,
              );
              if (removed) setPendingUndo({ kind: 'note', label: 'Removed margin note', item: removed });
              else setToast(`Saved note on ${activeSelection.referenceLabel}`);
            }}
            onSaveNoteForVerse={(bId, bName, ch, v, body) => {
              const removed = saveNote(bId, bName, ch, v, body);
              if (removed) setPendingUndo({ kind: 'note', label: 'Removed margin note', item: removed });
              else setToast(`Saved note on ${bName} ${ch}:${v}`);
            }}
            onToggleBookmark={() => {
              if (!activeSelection) return;
              const wasBookmarked = archive.bookmarks.some(
                (b) =>
                  b.bookId === activeSelection.bookId &&
                  b.chapterNumber === activeSelection.chapterNumber &&
                  b.verseNumber === activeSelection.startVerse,
              );
              toggleBookmark(
                activeSelection.bookId,
                activeSelection.bookName,
                activeSelection.chapterNumber,
                activeSelection.startVerse,
              );
              setToast(
                wasBookmarked
                  ? `Removed bookmark ${activeSelection.referenceLabel}`
                  : `Bookmarked ${activeSelection.referenceLabel}`,
              );
            }}
            onCopySelection={handleCopySelection}
            onUpdateCopyFormat={(fmt) => updateSettings((s) => ({ ...s, copyFormat: fmt }))}
            onPrevChapter={() => stepChapter(-1)}
            onNextChapter={() => stepChapter(1)}
            onPrevBook={() => stepBook(-1, 'end')}
            onNextBook={() => stepBook(1, 'start')}
            onEnsureNextBook={ensureNextBook}
            onEnsurePrevBook={ensurePrevBook}
            onActiveScrollChapter={handleActiveScrollChapter}
            onScrubToPassage={(bId, ch) => navigateTo(bId, ch, undefined, false, 'start')}
            onJumpTo={(bId, ch, v) => navigateTo(bId, ch, v, true)}
            onScrollProgress={(ratio) => stageRef.current?.setScrollFactor(ratio)}
            onPersistPosition={handlePersistPosition}
            onPageTurnAnimation={(dir) => stageRef.current?.triggerPageSweep(dir)}
            onStepFontSize={handleStepFontSize}
          />
        )}
      </main>

      {/* Native <dialog> Modals */}
      <BooksDialog
        open={pickerOpen}
        books={books}
        currentBookId={bookContent?.book.id ?? 1}
        currentChapter={currentChapter}
        canonOrder={settings.canonOrder}
        filterTestament={settings.pickerTestamentFilter}
        visitedChaptersByBook={archive.visitedChaptersByBook}
        onChangeFilterTestament={(filter) =>
          updateSettings((s) => ({ ...s, pickerTestamentFilter: filter }))
        }
        onChangeCanonOrder={(order) => updateSettings((s) => ({ ...s, canonOrder: order }))}
        onSelectPassage={(bId, ch, v) => navigateTo(bId, ch, v, true)}
        onQuickJump={async (q) => {
          const parsed = await bibleRepo.parseReference(q);
          if (parsed) {
            navigateTo(parsed.book.id, parsed.chapter, parsed.verse, true);
          } else {
            setToast(`Could not parse reference “${q}”`);
          }
        }}
        onClose={() => setPickerOpen(false)}
      />

      <SearchDialog
        open={searchOpen}
        currentBookId={bookContent?.book.id ?? 1}
        currentBookShortName={bookContent?.book.shortName ?? 'Book'}
        scope={settings.searchScope}
        onChangeScope={(scope) => updateSettings((s) => ({ ...s, searchScope: scope }))}
        onOpenResult={(bId, ch, v) => navigateTo(bId, ch, v, true)}
        onClose={() => setSearchOpen(false)}
      />

      <ArchiveDialog
        open={archiveOpen}
        archive={archive}
        tab={settings.archiveTab}
        onChangeTab={(tab) => updateSettings((s) => ({ ...s, archiveTab: tab }))}
        onJumpTo={(bId, ch, v) => navigateTo(bId, ch, v, true)}
        onRemoveHighlight={(id) => {
          const removed = removeHighlight(id);
          if (removed) setPendingUndo({ kind: 'highlight', label: 'Removed highlight', item: removed });
        }}
        onRemoveNote={(vid) => {
          const removed = removeNote(vid);
          if (removed) setPendingUndo({ kind: 'note', label: 'Removed margin note', item: removed });
        }}
        onRemoveBookmark={(vid) => {
          const removed = removeBookmark(vid);
          if (removed) setPendingUndo({ kind: 'bookmark', label: 'Removed bookmark', item: removed });
        }}
        onClose={() => setArchiveOpen(false)}
      />

      <DisplaySettingsDialog
        open={settingsOpen}
        settings={settings}
        onUpdate={updateSettings}
        onExportJson={() => {
          downloadTextFile('bsbapp-archive.json', exportJson(), 'application/json');
          setToast('Exported JSON study archive');
        }}
        onExportMarkdown={() => {
          downloadTextFile('bsbapp-notes.md', exportMarkdown(), 'text/markdown');
          setToast('Exported Markdown study archive');
        }}
        onImportJson={(raw) => {
          const ok = importJson(raw);
          setToast(ok ? 'Restored study archive' : 'Invalid backup JSON file');
        }}
        onClose={() => setSettingsOpen(false)}
      />

      {/* Toast & Undo Notification */}
      {(pendingUndo || toast) && (
        <div
          className="toast-bar"
          role="status"
          aria-live="polite"
          onMouseEnter={() => setToastPaused(true)}
          onMouseLeave={() => setToastPaused(false)}
          onFocus={() => setToastPaused(true)}
          onBlur={() => setToastPaused(false)}
        >
          <span>{pendingUndo ? pendingUndo.label : toast}</span>
          {pendingUndo && (
            <button
              type="button"
              className="toast-bar__undo"
              onClick={() => {
                if (pendingUndo.kind === 'highlight') restoreHighlight(pendingUndo.item);
                else if (pendingUndo.kind === 'note') restoreNote(pendingUndo.item);
                else restoreBookmark(pendingUndo.item);
                setPendingUndo(null);
              }}
            >
              Undo
            </button>
          )}
        </div>
      )}
    </div>
  );
}
