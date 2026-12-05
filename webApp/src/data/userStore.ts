import { useCallback, useEffect, useState } from 'react';
import {
  type BookmarkItem,
  DEFAULT_ARCHIVE,
  DEFAULT_SETTINGS,
  type HighlightColorKey,
  type HighlightItem,
  type HighlightStyleKey,
  type MarginNoteItem,
  type ReaderSettings,
  type WebUserArchive,
  verseIdOf,
} from './models';

const STORAGE_KEY = 'bsbapp_web_archive_v1';

function normalizeArchive(raw: unknown): WebUserArchive {
  if (!raw || typeof raw !== 'object') return DEFAULT_ARCHIVE;
  const obj = raw as Partial<WebUserArchive>;
  const rawSettings = (obj.settings ?? {}) as Partial<ReaderSettings> & { readingMode?: string };
  // Map legacy CODEX mode seamlessly to crisp native PAGINATED mode
  const readingMode =
    rawSettings.readingMode === 'SCROLL'
      ? 'SCROLL'
      : rawSettings.readingMode === 'PAGINATED' || rawSettings.readingMode === 'CODEX'
        ? 'PAGINATED'
        : DEFAULT_SETTINGS.readingMode;

  return {
    version: 3,
    settings: {
      ...DEFAULT_SETTINGS,
      ...rawSettings,
      readingMode,
      windowWidthPercent:
        typeof rawSettings.windowWidthPercent === 'number' &&
        Number.isFinite(rawSettings.windowWidthPercent)
          ? Math.max(40, Math.min(100, Math.round(rawSettings.windowWidthPercent)))
          : DEFAULT_SETTINGS.windowWidthPercent,
      parallaxEnabled:
        typeof rawSettings.parallaxEnabled === 'boolean'
          ? rawSettings.parallaxEnabled
          : DEFAULT_SETTINGS.parallaxEnabled,
      codexZoom:
        typeof rawSettings.codexZoom === 'number' && Number.isFinite(rawSettings.codexZoom)
          ? Math.max(0.85, Math.min(1.85, rawSettings.codexZoom))
          : DEFAULT_SETTINGS.codexZoom,
      ambientAtmosphere:
        typeof rawSettings.ambientAtmosphere === 'boolean'
          ? rawSettings.ambientAtmosphere
          : DEFAULT_SETTINGS.ambientAtmosphere,
      pageTurnAnimations:
        typeof rawSettings.pageTurnAnimations === 'boolean'
          ? rawSettings.pageTurnAnimations
          : DEFAULT_SETTINGS.pageTurnAnimations,
      pickerTestamentFilter:
        rawSettings.pickerTestamentFilter === 'OT' || rawSettings.pickerTestamentFilter === 'NT'
          ? rawSettings.pickerTestamentFilter
          : 'ALL',
      searchScope:
        rawSettings.searchScope === 'OT' ||
        rawSettings.searchScope === 'NT' ||
        rawSettings.searchScope === 'CURRENT_BOOK'
          ? rawSettings.searchScope
          : 'ALL',
      archiveTab:
        rawSettings.archiveTab === 'NOTES' ||
        rawSettings.archiveTab === 'BOOKMARKS' ||
        rawSettings.archiveTab === 'HISTORY'
          ? rawSettings.archiveTab
          : 'HIGHLIGHTS',
      lastRead: {
        ...DEFAULT_SETTINGS.lastRead,
        ...(rawSettings.lastRead ?? {}),
      },
    },
    highlights: Array.isArray(obj.highlights) ? obj.highlights : [],
    notes: Array.isArray(obj.notes) ? obj.notes : [],
    bookmarks: Array.isArray(obj.bookmarks) ? obj.bookmarks : [],
    history: Array.isArray(obj.history) ? obj.history : [],
    visitedChaptersByBook:
      obj.visitedChaptersByBook && typeof obj.visitedChaptersByBook === 'object'
        ? obj.visitedChaptersByBook
        : {},
  };
}

function loadArchive(): WebUserArchive {
  try {
    const raw = localStorage.getItem(STORAGE_KEY);
    if (!raw) return DEFAULT_ARCHIVE;
    return normalizeArchive(JSON.parse(raw));
  } catch {
    return DEFAULT_ARCHIVE;
  }
}

function saveArchive(archive: WebUserArchive): void {
  try {
    localStorage.setItem(STORAGE_KEY, JSON.stringify(archive));
  } catch {
    // ignore quota errors
  }
}

export function useUserArchive() {
  const [archive, setArchive] = useState<WebUserArchive>(() => loadArchive());

  useEffect(() => {
    saveArchive(archive);
  }, [archive]);

  const updateSettings = useCallback((updater: (prev: ReaderSettings) => ReaderSettings) => {
    setArchive((cur) => ({
      ...cur,
      settings: updater(cur.settings),
    }));
  }, []);

  const recordVisit = useCallback((bookId: number, bookName: string, chapterNumber: number, verseNumber = 1) => {
    setArchive((cur) => {
      const existing = cur.visitedChaptersByBook[bookId] ?? [];
      const nextVisited = existing.includes(chapterNumber) ? existing : [...existing, chapterNumber];
      const nextHistory = [
        {
          bookId,
          bookName,
          chapterNumber,
          verseNumber,
          visitedAt: Date.now(),
        },
        ...cur.history.filter((h) => !(h.bookId === bookId && h.chapterNumber === chapterNumber)),
      ].slice(0, 40);

      return {
        ...cur,
        settings: {
          ...cur.settings,
          lastRead: {
            bookId,
            bookName,
            chapterNumber,
            verseNumber,
            spreadIndex: 0,
            portraitSide: 'left',
            scrollRatio: 0,
          },
        },
        history: nextHistory,
        visitedChaptersByBook: {
          ...cur.visitedChaptersByBook,
          [bookId]: nextVisited,
        },
      };
    });
  }, []);

  const updateReadingPosition = useCallback(
    (patch: { spreadIndex?: number; portraitSide?: 'left' | 'right'; scrollRatio?: number }) => {
      setArchive((cur) => ({
        ...cur,
        settings: {
          ...cur.settings,
          lastRead: {
            ...cur.settings.lastRead,
            ...patch,
          },
        },
      }));
    },
    [],
  );

  const upsertHighlight = useCallback(
    (params: {
      bookId: number;
      bookName: string;
      chapterNumber: number;
      startVerse: number;
      endVerse: number;
      startWordIdx: number;
      endWordIdx: number;
      colorKey: HighlightColorKey;
      styleKey: HighlightStyleKey;
      exactQuote: string;
      existingHighlightId?: number;
    }): HighlightItem | null => {
      let removed: HighlightItem | null = null;
      setArchive((cur) => {
        const existing =
          (params.existingHighlightId != null
            ? cur.highlights.find((h) => h.id === params.existingHighlightId)
            : undefined) ??
          cur.highlights.find(
            (h) =>
              h.bookId === params.bookId &&
              h.chapterNumber === params.chapterNumber &&
              h.verseNumber === params.startVerse &&
              h.endVerse === params.endVerse &&
              h.startWordIdx === params.startWordIdx &&
              h.endWordIdx === params.endWordIdx,
          );

        if (existing && existing.colorKey === params.colorKey && existing.styleKey === params.styleKey) {
          removed = existing;
          return {
            ...cur,
            highlights: cur.highlights.filter((h) => h.id !== existing.id),
          };
        }

        const next: HighlightItem = {
          id: existing?.id ?? Date.now(),
          verseId: verseIdOf(params.bookId, params.chapterNumber, params.startVerse),
          bookId: params.bookId,
          bookName: params.bookName,
          chapterNumber: params.chapterNumber,
          verseNumber: params.startVerse,
          endVerse: params.endVerse,
          startWordIdx: params.startWordIdx,
          endWordIdx: params.endWordIdx,
          colorKey: params.colorKey,
          styleKey: params.styleKey,
          snippet: params.exactQuote.slice(0, 260),
          createdAt: existing?.createdAt ?? Date.now(),
        };

        const remaining = existing
          ? cur.highlights.filter((h) => h.id !== existing.id)
          : cur.highlights;
        return { ...cur, highlights: [...remaining, next] };
      });
      return removed;
    },
    [],
  );

  const removeHighlight = useCallback((id: number): HighlightItem | null => {
    let removed: HighlightItem | null = null;
    setArchive((cur) => {
      removed = cur.highlights.find((h) => h.id === id) ?? null;
      if (!removed) return cur;
      return { ...cur, highlights: cur.highlights.filter((h) => h.id !== id) };
    });
    return removed;
  }, []);

  const restoreHighlight = useCallback((item: HighlightItem) => {
    setArchive((cur) => ({
      ...cur,
      highlights: [...cur.highlights.filter((h) => h.id !== item.id), item],
    }));
  }, []);

  const saveNote = useCallback(
    (bookId: number, bookName: string, chapterNumber: number, verseNumber: number, body: string): MarginNoteItem | null => {
      const vid = verseIdOf(bookId, chapterNumber, verseNumber);
      const trimmed = body.trim();
      let removed: MarginNoteItem | null = null;
      setArchive((cur) => {
        const existing = cur.notes.find((n) => n.verseId === vid) ?? null;
        if (!trimmed) {
          removed = existing;
          return { ...cur, notes: cur.notes.filter((n) => n.verseId !== vid) };
        }
        const next: MarginNoteItem = {
          verseId: vid,
          bookId,
          bookName,
          chapterNumber,
          verseNumber,
          body: trimmed,
          updatedAt: Date.now(),
        };
        return { ...cur, notes: [...cur.notes.filter((n) => n.verseId !== vid), next] };
      });
      return removed;
    },
    [],
  );

  const removeNote = useCallback((verseId: number): MarginNoteItem | null => {
    let removed: MarginNoteItem | null = null;
    setArchive((cur) => {
      removed = cur.notes.find((n) => n.verseId === verseId) ?? null;
      if (!removed) return cur;
      return { ...cur, notes: cur.notes.filter((n) => n.verseId !== verseId) };
    });
    return removed;
  }, []);

  const restoreNote = useCallback((item: MarginNoteItem) => {
    setArchive((cur) => ({
      ...cur,
      notes: [...cur.notes.filter((n) => n.verseId !== item.verseId), item],
    }));
  }, []);

  const toggleBookmark = useCallback(
    (bookId: number, bookName: string, chapterNumber: number, verseNumber: number) => {
      const vid = verseIdOf(bookId, chapterNumber, verseNumber);
      setArchive((cur) => {
        const exists = cur.bookmarks.some((b) => b.verseId === vid);
        if (exists) {
          return { ...cur, bookmarks: cur.bookmarks.filter((b) => b.verseId !== vid) };
        }
        return {
          ...cur,
          bookmarks: [
            ...cur.bookmarks,
            {
              verseId: vid,
              bookId,
              bookName,
              chapterNumber,
              verseNumber,
              label: `${bookName} ${chapterNumber}:${verseNumber}`,
              createdAt: Date.now(),
            },
          ],
        };
      });
    },
    [],
  );

  const removeBookmark = useCallback((verseId: number): BookmarkItem | null => {
    let removed: BookmarkItem | null = null;
    setArchive((cur) => {
      removed = cur.bookmarks.find((b) => b.verseId === verseId) ?? null;
      if (!removed) return cur;
      return { ...cur, bookmarks: cur.bookmarks.filter((b) => b.verseId !== verseId) };
    });
    return removed;
  }, []);

  const restoreBookmark = useCallback((item: BookmarkItem) => {
    setArchive((cur) => ({
      ...cur,
      bookmarks: [...cur.bookmarks.filter((b) => b.verseId !== item.verseId), item],
    }));
  }, []);

  const exportJson = useCallback(() => JSON.stringify(archive, null, 2), [archive]);

  const importJson = useCallback((raw: string): boolean => {
    try {
      const parsed = normalizeArchive(JSON.parse(raw));
      setArchive(parsed);
      return true;
    } catch {
      return false;
    }
  }, []);

  const exportMarkdown = useCallback(() => {
    const lines: string[] = ['# BSBApp Study Archive', ''];
    if (archive.notes.length > 0) {
      lines.push('## Margin Notes');
      for (const n of archive.notes) {
        lines.push(`- **${n.bookName} ${n.chapterNumber}:${n.verseNumber}** — ${n.body}`);
      }
      lines.push('');
    }
    if (archive.highlights.length > 0) {
      lines.push('## Highlights');
      for (const h of archive.highlights) {
        const range = h.endVerse > h.verseNumber ? `${h.verseNumber}–${h.endVerse}` : `${h.verseNumber}`;
        lines.push(`- **${h.bookName} ${h.chapterNumber}:${range}** [${h.colorKey}] — ${h.snippet}`);
      }
      lines.push('');
    }
    if (archive.bookmarks.length > 0) {
      lines.push('## Bookmarks');
      for (const b of archive.bookmarks) {
        lines.push(`- ${b.label}`);
      }
    }
    return lines.join('\n');
  }, [archive]);

  return {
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
    removeBookmark,
    restoreBookmark,
    exportJson,
    importJson,
    exportMarkdown,
  };
}
