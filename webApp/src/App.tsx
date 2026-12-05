import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { CodexOverlay } from './components/CodexOverlay';
import {
  IconArchive,
  IconBooks,
  IconCodex,
  IconReturn,
  IconScroll,
  IconSearch,
  IconType,
} from './components/Icons';
import {
  ArchiveDialog,
  BooksPickerPanel,
  DisplaySettingsDialog,
  SearchDialog,
} from './components/OverlayPanels';
import { ScrollReader } from './components/ScrollReader';
import { bibleRepo } from './data/bibleRepository';
import {
  type ActiveTextSelection,
  type BookContent,
  type BookEntity,
  type HighlightColorKey,
  type HighlightItem,
  type HighlightStyleKey,
  type JumpReturnPoint,
  type MarginNoteItem,
  verseKey,
} from './data/models';
import { useUserArchive } from './data/userStore';
import { FONTS, PALETTES, applyPaletteToDocument } from './theme/palettes';
import type { CanonBookHover, CodexSpreadTextures, StageMode } from './three/CodexScene';
import { ThreeStage, type ThreeStageHandle } from './three/ThreeStage';
import {
  type CodexPageData,
  paginateChapterForCodex,
  renderCodexPageCanvas,
} from './three/pageRenderer';

type UndoAction =
  | { kind: 'highlight'; label: string; item: HighlightItem }
  | { kind: 'note'; label: string; item: MarginNoteItem };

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
    updateReadingPosition,
    upsertHighlight,
    removeHighlight,
    restoreHighlight,
    saveNote,
    removeNote,
    restoreNote,
    toggleBookmark,
    exportJson,
    importJson,
    exportMarkdown,
  } = useUserArchive();

  const settings = archive.settings;
  const stageRef = useRef<ThreeStageHandle | null>(null);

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

  // Fonts readiness for crisp CanvasTexture rendering
  const [fontsLoadedNonce, setFontsLoadedNonce] = useState(0);
  useEffect(() => {
    let active = true;
    document.fonts.ready.then(() => {
      if (active) setFontsLoadedNonce((n) => n + 1);
    });
    return () => {
      active = false;
    };
  }, [settings.fontChoice]);

  // Core navigation state
  const [books, setBooks] = useState<BookEntity[]>([]);
  const [bookContent, setBookContent] = useState<BookContent | null>(null);
  const [currentChapter, setCurrentChapter] = useState(settings.lastRead.chapterNumber);
  const [targetVerse, setTargetVerse] = useState<number | null>(settings.lastRead.verseNumber);
  const [scrollNonce, setScrollNonce] = useState(1);
  const [loading, setLoading] = useState(true);
  const [backStack, setBackStack] = useState<JumpReturnPoint[]>([]);

  // Overlays
  const [pickerOpen, setPickerOpen] = useState(false);
  const [selectedBookForChapters, setSelectedBookForChapters] = useState<BookEntity | null>(null);
  const [hoveredCanon, setHoveredCanon] = useState<CanonBookHover | null>(null);
  const [searchOpen, setSearchOpen] = useState(false);
  const [archiveOpen, setArchiveOpen] = useState(false);
  const [settingsOpen, setSettingsOpen] = useState(false);

  // Reader interaction state (restored from persisted lastRead)
  const [activeSelection, setActiveSelection] = useState<ActiveTextSelection | null>(null);
  const [spreadIndex, setSpreadIndex] = useState(() => settings.lastRead.spreadIndex ?? 0);
  const [portraitSide, setPortraitSide] = useState<'left' | 'right'>(
    () => settings.lastRead.portraitSide ?? 'left',
  );
  const scrollSaveTimerRef = useRef<number | null>(null);
  const [isPortrait, setIsPortrait] = useState(() => window.innerWidth / Math.max(1, window.innerHeight) < 0.85);
  useEffect(() => {
    const onResize = () => setIsPortrait(window.innerWidth / Math.max(1, window.innerHeight) < 0.85);
    window.addEventListener('resize', onResize);
    return () => window.removeEventListener('resize', onResize);
  }, []);
  const [toast, setToast] = useState<string | null>(null);
  const [pendingUndo, setPendingUndo] = useState<UndoAction | null>(null);

  const setCodexZoom = useCallback(
    (nextZoom: number) => {
      const clamped = Math.round(Math.max(0.85, Math.min(1.85, nextZoom)) * 100) / 100;
      updateSettings((s) => ({ ...s, codexZoom: clamped }));
      if (clamped <= 1.02) stageRef.current?.resetCodexPan();
    },
    [updateSettings],
  );

  const stepFontSize = useCallback(
    (delta: number) => {
      updateSettings((s) => {
        const next = Math.max(14, Math.min(30, s.fontSizeSp + delta));
        setToast(`Type size ${next}px`);
        return { ...s, fontSizeSp: next };
      });
    },
    [updateSettings],
  );

  useEffect(() => {
    if (!toast && !pendingUndo) return;
    const t = window.setTimeout(() => {
      setToast(null);
      setPendingUndo(null);
    }, 4200);
    return () => window.clearTimeout(t);
  }, [toast, pendingUndo]);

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

  // Initial startup (check URL hash #JHN/3/16 or saved lastRead)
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
        setBookContent(loaded);
        setCurrentChapter(Math.max(1, Math.min(startChapter, loaded.book.chapterCount)));
        setTargetVerse(startVerse);
        if (hash) {
          setSpreadIndex(0);
          setPortraitSide('left');
        }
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
    async (bookId: number, chapter: number, verse?: number, pushReturn = true) => {
      if (pushReturn && bookContent && (bookContent.book.id !== bookId || currentChapter !== chapter)) {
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
      setSelectedBookForChapters(null);

      const loaded =
        bookContent?.book.id === bookId ? bookContent : await bibleRepo.getBookContent(bookId);
      const clampedCh = Math.max(1, Math.min(chapter, loaded.book.chapterCount));
      let resolvedVerse = verse ?? null;

      if (resolvedVerse != null) {
        const omitted = loaded.omittedByVerse.get(verseKey(clampedCh, resolvedVerse));
        if (omitted) {
          resolvedVerse = omitted.anchorVerse;
          setToast(
            `${loaded.book.shortName} ${clampedCh}:${verse} is omitted in early manuscripts (see v.${omitted.anchorVerse})`,
          );
        }
      }

      setBookContent(loaded);
      setCurrentChapter(clampedCh);
      setTargetVerse(resolvedVerse);
      setSpreadIndex(0);
      setPortraitSide('left');
      stageRef.current?.resetCodexPan();
      setScrollNonce((n) => n + 1);
      recordVisit(loaded.book.id, loaded.book.name, clampedCh, resolvedVerse ?? 1);
    },
    [bookContent, currentChapter, activeSelection, recordVisit],
  );

  const stepChapter = useCallback(
    (delta: number) => {
      if (!bookContent) return;
      const nextCh = currentChapter + delta;
      if (nextCh >= 1 && nextCh <= bookContent.book.chapterCount) {
        navigateTo(bookContent.book.id, nextCh, 1, false);
        return;
      }
      const idx = books.findIndex((b) => b.id === bookContent.book.id);
      if (delta > 0 && idx >= 0 && idx + 1 < books.length) {
        navigateTo(books[idx + 1].id, 1, 1, false);
      } else if (delta < 0 && idx > 0) {
        const prev = books[idx - 1];
        navigateTo(prev.id, prev.chapterCount, 1, false);
      }
    },
    [bookContent, currentChapter, books, navigateTo],
  );

  // Paginate current chapter for 3D Codex
  const codexPages: CodexPageData[] = useMemo(() => {
    if (!bookContent) return [];
    // Include fontsLoadedNonce so pages re-measure once webfont finishes loading
    void fontsLoadedNonce;
    return paginateChapterForCodex(
      bookContent,
      currentChapter,
      settings,
      palette,
      font,
      archive.highlights,
    );
  }, [bookContent, currentChapter, settings, palette, font, archive.highlights, fontsLoadedNonce]);

  const spreadCount = Math.max(1, Math.ceil(codexPages.length / 2));
  const clampedSpreadIdx = Math.min(spreadIndex, spreadCount - 1);

  const renderSpreadCanvases = useCallback(
    (sIdx: number) => {
      const leftPage = codexPages[sIdx * 2] ?? null;
      const rightPage = codexPages[sIdx * 2 + 1] ?? null;
      return {
        left: renderCodexPageCanvas(leftPage, 'left', palette, font, settings, codexPages.length),
        right: renderCodexPageCanvas(rightPage, 'right', palette, font, settings, codexPages.length),
      };
    },
    [codexPages, palette, font, settings],
  );

  const spreadTextures: CodexSpreadTextures | null = useMemo(() => {
    if (codexPages.length === 0) return null;
    const cur = renderSpreadCanvases(clampedSpreadIdx);
    const next = clampedSpreadIdx + 1 < spreadCount ? renderSpreadCanvases(clampedSpreadIdx + 1) : null;
    return {
      left: cur.left,
      right: cur.right,
      nextLeft: next?.left,
      nextRight: next?.right,
    };
  }, [codexPages.length, clampedSpreadIdx, spreadCount, renderSpreadCanvases]);

  const handleNextSpread = useCallback(() => {
    stageRef.current?.resetCodexPan();
    if (isPortrait && portraitSide === 'left' && codexPages[clampedSpreadIdx * 2 + 1]) {
      setPortraitSide('right');
      return;
    }
    if (clampedSpreadIdx + 1 < spreadCount) {
      const cur = renderSpreadCanvases(clampedSpreadIdx);
      const next = renderSpreadCanvases(clampedSpreadIdx + 1);
      if (stageRef.current) {
        stageRef.current.triggerPageTurn(
          1,
          cur.right,
          next.left,
          cur.left,
          next.right,
          () => {
            setSpreadIndex((i) => Math.min(spreadCount - 1, i + 1));
            setPortraitSide('left');
          },
        );
      } else {
        setSpreadIndex((i) => Math.min(spreadCount - 1, i + 1));
        setPortraitSide('left');
      }
    } else {
      stepChapter(1);
    }
  }, [isPortrait, portraitSide, codexPages, clampedSpreadIdx, spreadCount, renderSpreadCanvases, stepChapter]);

  const handlePrevSpread = useCallback(() => {
    stageRef.current?.resetCodexPan();
    if (isPortrait && portraitSide === 'right') {
      setPortraitSide('left');
      return;
    }
    if (clampedSpreadIdx > 0) {
      const cur = renderSpreadCanvases(clampedSpreadIdx);
      const prev = renderSpreadCanvases(clampedSpreadIdx - 1);
      if (stageRef.current) {
        stageRef.current.triggerPageTurn(
          -1,
          prev.right,
          cur.left,
          prev.left,
          cur.right,
          () => {
            setSpreadIndex((i) => Math.max(0, i - 1));
            setPortraitSide(isPortrait ? 'right' : 'left');
          },
        );
      } else {
        setSpreadIndex((i) => Math.max(0, i - 1));
        setPortraitSide(isPortrait ? 'right' : 'left');
      }
    } else {
      stepChapter(-1);
    }
  }, [isPortrait, portraitSide, clampedSpreadIdx, renderSpreadCanvases, stepChapter]);

  // Persist exact Codex spread & portrait page side whenever user turns pages
  useEffect(() => {
    if (loading) return;
    updateReadingPosition({ spreadIndex, portraitSide });
  }, [loading, spreadIndex, portraitSide, updateReadingPosition]);

  // Overall progress through the 66-book Bible (drives 3D left/right page stack thickness)
  const bookProgress = useMemo(() => {
    if (!bookContent || books.length === 0) return 0.1;
    let totalChapters = 0;
    let chaptersBefore = 0;
    for (const b of books) {
      if (b.id === bookContent.book.id) {
        chaptersBefore = totalChapters + (currentChapter - 1);
      }
      totalChapters += b.chapterCount;
    }
    return totalChapters > 0 ? chaptersBefore / totalChapters : 0.1;
  }, [books, bookContent, currentChapter]);

  const activePageIdx = clampedSpreadIdx * 2 + (isPortrait && portraitSide === 'right' ? 1 : 0);

  const verseRangeLabel = useMemo(() => {
    if (!bookContent) return '';
    if (isPortrait) {
      const p = codexPages[activePageIdx];
      if (p?.firstVerse != null && p?.lastVerse != null) {
        return `${bookContent.book.shortName} ${currentChapter}:${p.firstVerse}${p.lastVerse > p.firstVerse ? `–${p.lastVerse}` : ''}`;
      }
      return `${bookContent.book.shortName} ${currentChapter}`;
    }
    const left = codexPages[clampedSpreadIdx * 2];
    const right = codexPages[clampedSpreadIdx * 2 + 1];
    const first = left?.firstVerse ?? right?.firstVerse;
    const last = right?.lastVerse ?? left?.lastVerse;
    if (first != null && last != null) {
      return `${bookContent.book.shortName} ${currentChapter}:${first}${last > first ? `–${last}` : ''}`;
    }
    return `${bookContent.book.shortName} ${currentChapter}`;
  }, [codexPages, clampedSpreadIdx, activePageIdx, isPortrait, bookContent, currentChapter]);

  const codexPositionLabel = isPortrait
    ? `Page ${Math.min(codexPages.length, activePageIdx + 1)} / ${Math.max(1, codexPages.length)}`
    : `Spread ${clampedSpreadIdx + 1} / ${spreadCount}`;

  // Comprehensive desktop keyboard navigation
  useEffect(() => {
    const onKeyDown = (e: KeyboardEvent) => {
      const target = e.target as HTMLElement | null;
      const tag = target?.tagName;
      const isEditable = tag === 'INPUT' || tag === 'TEXTAREA' || target?.isContentEditable;

      // Global Cmd/Ctrl + K for Search
      if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'k') {
        e.preventDefault();
        setPickerOpen(false);
        setArchiveOpen(false);
        setSettingsOpen(false);
        setSearchOpen((v) => !v);
        return;
      }

      if (isEditable) return;
      if (searchOpen || archiveOpen || settingsOpen) return;

      if (e.key === 'Escape') {
        if (activeSelection) setActiveSelection(null);
        else if (pickerOpen) setPickerOpen(false);
        return;
      }

      if (e.altKey && e.key === 'ArrowLeft' && backStack.length > 0) {
        e.preventDefault();
        const last = backStack[backStack.length - 1];
        setBackStack((prev) => prev.slice(0, -1));
        navigateTo(last.bookId, last.chapterNumber, last.verseNumber, false);
        return;
      }

      if (e.ctrlKey || e.metaKey || e.altKey) return;

      switch (e.key) {
        case '/':
          if (!pickerOpen) {
            e.preventDefault();
            setSearchOpen(true);
          }
          break;
        case 'g':
        case 'b':
          e.preventDefault();
          setPickerOpen((v) => !v);
          break;
        case 'm':
          e.preventDefault();
          setPickerOpen(false);
          updateSettings((s) => ({
            ...s,
            readingMode: s.readingMode === 'CODEX' ? 'SCROLL' : 'CODEX',
          }));
          break;
        case 'a':
          e.preventDefault();
          setArchiveOpen(true);
          break;
        case 't':
          e.preventDefault();
          setSettingsOpen(true);
          break;
        case '[':
          if (!pickerOpen) {
            e.preventDefault();
            stepChapter(-1);
          }
          break;
        case ']':
          if (!pickerOpen) {
            e.preventDefault();
            stepChapter(1);
          }
          break;
        case 'ArrowRight':
          if (!pickerOpen) {
            e.preventDefault();
            if (settings.readingMode === 'CODEX') handleNextSpread();
            else stepChapter(1);
          }
          break;
        case 'ArrowLeft':
          if (!pickerOpen) {
            e.preventDefault();
            if (settings.readingMode === 'CODEX') handlePrevSpread();
            else stepChapter(-1);
          }
          break;
        case 'PageDown':
          if (!pickerOpen && settings.readingMode === 'CODEX') {
            e.preventDefault();
            handleNextSpread();
          }
          break;
        case 'PageUp':
          if (!pickerOpen && settings.readingMode === 'CODEX') {
            e.preventDefault();
            handlePrevSpread();
          }
          break;
        case ' ':
          if (!pickerOpen && settings.readingMode === 'CODEX') {
            e.preventDefault();
            if (e.shiftKey) handlePrevSpread();
            else handleNextSpread();
          }
          break;
        case '+':
        case '=':
          if (!pickerOpen) {
            e.preventDefault();
            if (settings.readingMode === 'CODEX') setCodexZoom(settings.codexZoom + 0.15);
            else stepFontSize(1);
          }
          break;
        case '-':
          if (!pickerOpen) {
            e.preventDefault();
            if (settings.readingMode === 'CODEX') setCodexZoom(settings.codexZoom - 0.15);
            else stepFontSize(-1);
          }
          break;
        case '0':
          if (!pickerOpen) {
            e.preventDefault();
            if (settings.readingMode === 'CODEX') setCodexZoom(1.0);
            else updateSettings((s) => ({ ...s, fontSizeSp: 19 }));
          }
          break;
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [
    searchOpen,
    archiveOpen,
    settingsOpen,
    activeSelection,
    pickerOpen,
    backStack,
    settings.readingMode,
    settings.codexZoom,
    handleNextSpread,
    handlePrevSpread,
    stepChapter,
    navigateTo,
    updateSettings,
    setCodexZoom,
    stepFontSize,
  ]);

  // Word selection in Scroll Reader
  const handleSelectVerseWord = useCallback(
    (verse: number, wordIdx: number) => {
      if (!bookContent) return;
      if (
        activeSelection &&
        activeSelection.bookId === bookContent.book.id &&
        activeSelection.chapterNumber === currentChapter &&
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
          h.bookId === bookContent.book.id &&
          h.chapterNumber === currentChapter &&
          verse >= h.verseNumber &&
          verse <= Math.max(h.verseNumber, h.endVerse) &&
          wordIdx >= (verse === h.verseNumber ? h.startWordIdx : 0) &&
          wordIdx <= (verse === Math.max(h.verseNumber, h.endVerse) ? h.endWordIdx : 100_000),
      );

      const sv = existingHl ? existingHl.verseNumber : verse;
      const ev = existingHl ? Math.max(existingHl.verseNumber, existingHl.endVerse) : verse;
      const sw = existingHl ? existingHl.startWordIdx : wordIdx;
      const ew = existingHl
        ? Math.min(existingHl.endWordIdx, Math.max(0, bookContent.wordCountForVerse(currentChapter, ev) - 1))
        : wordIdx;

      const exactQuote = bookContent.extractWordRangeQuote(currentChapter, sv, sw, ev, ew);
      setActiveSelection({
        bookId: bookContent.book.id,
        bookName: bookContent.book.name,
        bookShortName: bookContent.book.shortName,
        chapterNumber: currentChapter,
        startVerse: sv,
        endVerse: ev,
        startWordIdx: sw,
        endWordIdx: ew,
        exactQuote,
        referenceLabel:
          ev > sv
            ? `${bookContent.book.shortName} ${currentChapter}:${sv}–${ev}`
            : `${bookContent.book.shortName} ${currentChapter}:${sv}`,
        existingHighlightId: existingHl?.id,
      });
    },
    [bookContent, currentChapter, activeSelection, archive.highlights],
  );

  const handleSelectWholeVerse = useCallback(() => {
    if (!bookContent || !activeSelection) return;
    const lastWord = Math.max(
      0,
      bookContent.wordCountForVerse(activeSelection.chapterNumber, activeSelection.endVerse) - 1,
    );
    const exactQuote = bookContent.extractWordRangeQuote(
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

  const stageMode: StageMode = pickerOpen
    ? 'CANON'
    : settings.readingMode === 'CODEX'
      ? 'CODEX'
      : 'SCROLL';

  return (
    <div className="app-shell">
      {/* Unified Three.js WebGL Stage (3D Codex / Atmospheric Rag Paper / 3D Canon Shelf) */}
      <ThreeStage
        mode={stageMode}
        palette={palette}
        spreadTextures={spreadTextures}
        bookProgress={bookProgress}
        books={books}
        currentBookId={bookContent?.book.id ?? 1}
        visitedChaptersByBook={archive.visitedChaptersByBook}
        tiltEnabled={settings.parallaxEnabled}
        codexZoom={settings.codexZoom}
        ambientAtmosphere={settings.ambientAtmosphere}
        pageTurnAnimations={settings.pageTurnAnimations}
        portraitFocusSide={portraitSide}
        onCanonHover={setHoveredCanon}
        onCanonSelect={(book) => setSelectedBookForChapters(book)}
        stageRef={stageRef}
      />

      {/* Minimal Architectural Header */}
      <header className="top-bar">
        <div className="top-bar__left">
          <button
            type="button"
            className="passage-trigger"
            onClick={() => setPickerOpen((v) => !v)}
            aria-expanded={pickerOpen}
          >
            <IconBooks size={16} />
            <span>{bookContent?.book.name ?? 'Berean Standard Bible'}</span>
            {bookContent && <span className="passage-trigger__chapter">{currentChapter}</span>}
          </button>

          {backStack.length > 0 && (
            <button
              type="button"
              className="editorial-btn editorial-btn--compact"
              title={`Return to ${backStack[backStack.length - 1].label}`}
              onClick={() => {
                const last = backStack[backStack.length - 1];
                setBackStack((prev) => prev.slice(0, -1));
                navigateTo(last.bookId, last.chapterNumber, last.verseNumber, false);
              }}
            >
              <IconReturn size={14} />
              <span>{backStack[backStack.length - 1].label}</span>
            </button>
          )}
        </div>

        <div className="top-bar__right">
          <div className="segmented-group" role="group" aria-label="Reading mode">
            <button
              type="button"
              className={`editorial-btn editorial-btn--compact ${settings.readingMode === 'CODEX' ? 'is-active' : ''}`}
              onClick={() => {
                setPickerOpen(false);
                updateSettings((s) => ({ ...s, readingMode: 'CODEX' }));
              }}
              title="3D Open Codex"
            >
              <IconCodex size={15} />
              <span>Codex</span>
            </button>
            <button
              type="button"
              className={`editorial-btn editorial-btn--compact ${settings.readingMode === 'SCROLL' ? 'is-active' : ''}`}
              onClick={() => {
                setPickerOpen(false);
                updateSettings((s) => ({ ...s, readingMode: 'SCROLL' }));
              }}
              title="Continuous Editorial Scroll"
            >
              <IconScroll size={15} />
              <span>Scroll</span>
            </button>
          </div>

          <button
            type="button"
            className="icon-btn"
            aria-label="Search Scripture"
            title="Search (/)"
            onClick={() => setSearchOpen(true)}
          >
            <IconSearch size={18} />
          </button>

          <button
            type="button"
            className="icon-btn"
            aria-label="Study Archive"
            title="Highlights, Notes & Bookmarks"
            onClick={() => setArchiveOpen(true)}
          >
            <IconArchive size={18} />
          </button>

          <button
            type="button"
            className="icon-btn"
            aria-label="Typography and Settings"
            title="Typography & Settings"
            onClick={() => setSettingsOpen(true)}
          >
            <IconType size={18} />
          </button>
        </div>
      </header>

      {/* Main Workspace */}
      <main className="stage-main">
        {loading && <div className="loading-banner">Opening Berean Standard Bible…</div>}

        {!loading && pickerOpen && (
          <BooksPickerPanel
            books={books}
            currentBookId={bookContent?.book.id ?? 1}
            currentChapter={currentChapter}
            canonOrder={settings.canonOrder}
            testamentFilter={settings.pickerTestamentFilter}
            visitedChaptersByBook={archive.visitedChaptersByBook}
            hoveredCanon={hoveredCanon}
            selectedBookForChapters={selectedBookForChapters}
            onSelectBookForChapters={setSelectedBookForChapters}
            onChangeCanonOrder={(order) => updateSettings((s) => ({ ...s, canonOrder: order }))}
            onChangeTestamentFilter={(f) => updateSettings((s) => ({ ...s, pickerTestamentFilter: f }))}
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
        )}

        {!loading && !pickerOpen && bookContent && settings.readingMode === 'CODEX' && (
          <CodexOverlay
            bookName={bookContent.book.name}
            bookShortName={bookContent.book.shortName}
            chapterNumber={currentChapter}
            positionLabel={codexPositionLabel}
            verseRangeLabel={verseRangeLabel}
            tiltEnabled={settings.parallaxEnabled}
            codexZoom={settings.codexZoom}
            onChangeZoom={setCodexZoom}
            onPanDelta={(dx, dy) => stageRef.current?.panCodexBy(dx, dy)}
            onPrevSpread={handlePrevSpread}
            onNextSpread={handleNextSpread}
            onToggleTilt={() =>
              updateSettings((s) => ({ ...s, parallaxEnabled: !s.parallaxEnabled }))
            }
            onSwitchToScroll={() => updateSettings((s) => ({ ...s, readingMode: 'SCROLL' }))}
          />
        )}

        {!loading && !pickerOpen && bookContent && settings.readingMode === 'SCROLL' && (
          <ScrollReader
            bookContent={bookContent}
            chapterNumber={currentChapter}
            targetVerse={targetVerse}
            initialScrollRatio={settings.lastRead.scrollRatio ?? 0}
            scrollNonce={scrollNonce}
            settings={settings}
            palette={palette}
            archive={archive}
            activeSelection={activeSelection}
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
            onToggleBookmark={() => {
              if (!activeSelection) return;
              toggleBookmark(
                activeSelection.bookId,
                activeSelection.bookName,
                activeSelection.chapterNumber,
                activeSelection.startVerse,
              );
            }}
            onCopySelection={handleCopySelection}
            onPrevChapter={() => stepChapter(-1)}
            onNextChapter={() => stepChapter(1)}
            onJumpTo={(bId, ch, v) => navigateTo(bId, ch, v, true)}
            onScrollProgress={(ratio) => {
              stageRef.current?.setScrollFactor(ratio);
              if (scrollSaveTimerRef.current != null) window.clearTimeout(scrollSaveTimerRef.current);
              scrollSaveTimerRef.current = window.setTimeout(() => {
                updateReadingPosition({ scrollRatio: Number(ratio.toFixed(3)) });
              }, 220);
            }}
            onAdjustFontSize={stepFontSize}
          />
        )}
      </main>

      {/* Native <dialog> Modals */}
      <SearchDialog
        open={searchOpen}
        currentBookId={bookContent?.book.id ?? 1}
        currentBookShortName={bookContent?.book.shortName ?? 'Book'}
        scope={settings.searchScope}
        onChangeScope={(scope) => updateSettings((s) => ({ ...s, searchScope: scope }))}
        onOpenResult={(bId, ch, v) => {
          updateSettings((s) => ({ ...s, readingMode: 'SCROLL' }));
          navigateTo(bId, ch, v, true);
        }}
        onClose={() => setSearchOpen(false)}
      />

      <ArchiveDialog
        open={archiveOpen}
        archive={archive}
        tab={settings.archiveTab}
        onChangeTab={(archiveTab) => updateSettings((s) => ({ ...s, archiveTab }))}
        onJumpTo={(bId, ch, v) => navigateTo(bId, ch, v, true)}
        onRemoveHighlight={(id) => {
          const removed = removeHighlight(id);
          if (removed) setPendingUndo({ kind: 'highlight', label: 'Removed highlight', item: removed });
        }}
        onRemoveNote={(vid) => {
          const removed = removeNote(vid);
          if (removed) setPendingUndo({ kind: 'note', label: 'Removed margin note', item: removed });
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
        <div className="toast-bar" role="status" aria-live="polite">
          <span>{pendingUndo ? pendingUndo.label : toast}</span>
          {pendingUndo && (
            <button
              type="button"
              className="toast-bar__undo"
              onClick={() => {
                if (pendingUndo.kind === 'highlight') restoreHighlight(pendingUndo.item);
                else restoreNote(pendingUndo.item);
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
