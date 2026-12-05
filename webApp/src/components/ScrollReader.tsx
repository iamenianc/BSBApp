import { useCallback, useEffect, useLayoutEffect, useMemo, useRef, useState } from 'react';
import { bibleRepo } from '../data/bibleRepository';
import {
  type ActiveTextSelection,
  type BlockEntity,
  type BookContent,
  type CrossRefPreview,
  type FootnoteEntity,
  type HighlightColorKey,
  type HighlightItem,
  type HighlightStyleKey,
  POETRY_STYLES,
  type ReaderSettings,
  type WebUserArchive,
  highlightWordRangeForVerse,
  verseIdOf,
  verseKey,
} from '../data/models';
import { resolveSegmentCharRange, tokenizeWords } from '../data/wordAnchor';
import type { BsbPalette } from '../theme/palettes';
import { IconArchive, IconChevronLeft, IconChevronRight, IconClose, IconCopy, IconNote } from './Icons';

export interface ReaderNavHandle {
  nextPage: () => void;
  prevPage: () => void;
}

interface ScrollReaderProps {
  bookContent: BookContent;
  loadedBooks: BookContent[];
  chapterNumber: number;
  targetVerse: number | null;
  scrollNonce: number;
  landingEdge: 'restore' | 'start' | 'end';
  chapterEnterDir: 1 | -1 | 0;
  chapterAnimNonce: number;
  hasPrevChapter: boolean;
  hasNextChapter: boolean;
  initialPageIndex: number;
  initialScrollRatio: number;
  settings: ReaderSettings;
  palette: BsbPalette;
  archive: WebUserArchive;
  activeSelection: ActiveTextSelection | null;
  navRef?: React.MutableRefObject<ReaderNavHandle | null>;
  onSelectVerseWord: (bookId: number, chapter: number, verse: number, wordIdx: number) => void;
  onSelectWholeVerse: () => void;
  onClearSelection: () => void;
  onApplyHighlight: (color: HighlightColorKey, style: HighlightStyleKey) => void;
  onRemoveHighlight: (id: number) => void;
  onSaveNote: (body: string) => void;
  onToggleBookmark: () => void;
  onCopySelection: () => void;
  onPrevChapter: () => void;
  onNextChapter: () => void;
  onEnsureNextBook: () => void;
  onEnsurePrevBook: () => void;
  onActiveScrollChapter: (bookId: number, chapter: number, scrollRatio: number) => void;
  onJumpTo: (bookId: number, chapter: number, verse?: number) => void;
  onScrollProgress: (ratio: number) => void;
  onPersistPosition: (pageIndex: number, scrollRatio: number) => void;
  onPageTurnAnimation: (dir: 1 | -1) => void;
  onStepFontSize: (nextSize: number) => void;
}

interface RenderPiece {
  key: string;
  text: string;
  italic: boolean;
  bold: boolean;
  smallCaps: boolean;
  redLetter: boolean;
  highlightWash?: string;
  highlightUnderline?: string;
  selected: boolean;
}

const COLUMN_GAP = 56;
const SCROLL_K_NORMAL = 3.0;
const SCROLL_K_CHAPTER_EXTRA = 7.5;

function getChapterEndDampIntensity(el: HTMLElement, dir: 1 | -1, stepHintPx = 0): number {
  const elRect = el.getBoundingClientRect();
  const vpH = el.clientHeight;
  if (vpH <= 0) return 0;
  const zonePx = Math.max(48, Math.min(136, vpH * 0.24));
  const chapters = el.querySelectorAll<HTMLElement>('.scroll-chapter-section');
  if (chapters.length <= 1) return 0;

  let maxIntensity = 0;
  if (dir > 0) {
    const zoneTop = vpH - zonePx;
    const lastIdx = chapters.length - 1;
    for (let i = 0; i < lastIdx; i++) {
      const endY = chapters[i].getBoundingClientRect().bottom - elRect.top - stepHintPx * 0.5;
      if (endY >= zoneTop && endY <= vpH) {
        const t = (endY - zoneTop) / zonePx;
        const intensity = Math.sin(Math.PI * t);
        if (intensity > maxIntensity) maxIntensity = intensity;
      }
    }
  } else {
    for (let i = 1; i < chapters.length; i++) {
      const seamY = chapters[i].getBoundingClientRect().top - elRect.top + stepHintPx * 0.5;
      if (seamY >= 0 && seamY <= zonePx) {
        const t = seamY / zonePx;
        const intensity = Math.sin(Math.PI * t);
        if (intensity > maxIntensity) maxIntensity = intensity;
      }
    }
  }
  return maxIntensity;
}

function isMobilePortraitViewport(): boolean {
  if (typeof window === 'undefined') return false;
  const portrait =
    window.matchMedia('(orientation: portrait)').matches || window.innerHeight > window.innerWidth;
  if (!portrait) return false;
  const coarse = window.matchMedia('(pointer: coarse)').matches;
  return coarse ? window.innerWidth <= 900 : window.innerWidth <= 640;
}

export function ScrollReader({
  bookContent,
  loadedBooks,
  chapterNumber,
  targetVerse,
  scrollNonce,
  landingEdge,
  chapterEnterDir,
  chapterAnimNonce,
  hasPrevChapter,
  hasNextChapter,
  initialPageIndex,
  initialScrollRatio,
  settings,
  palette,
  archive,
  activeSelection,
  navRef,
  onSelectVerseWord,
  onSelectWholeVerse,
  onClearSelection,
  onApplyHighlight,
  onRemoveHighlight,
  onSaveNote,
  onToggleBookmark,
  onCopySelection,
  onPrevChapter,
  onNextChapter,
  onEnsureNextBook,
  onEnsurePrevBook,
  onActiveScrollChapter,
  onJumpTo,
  onScrollProgress,
  onPersistPosition,
  onPageTurnAnimation,
  onStepFontSize,
}: ScrollReaderProps) {
  const isPaginated = settings.readingMode === 'PAGINATED';
  const effectiveLoadedBooks = useMemo(
    () => (loadedBooks.length > 0 ? loadedBooks : [bookContent]),
    [loadedBooks, bookContent],
  );
  const scrollerRef = useRef<HTMLDivElement | null>(null);
  const scrollColRef = useRef<HTMLElement | null>(null);
  const sheetRef = useRef<HTMLDivElement | null>(null);
  const pagStageRef = useRef<HTMLDivElement | null>(null);
  const pagViewportRef = useRef<HTMLDivElement | null>(null);
  const pagFlowRef = useRef<HTMLDivElement | null>(null);
  const pagSheenRef = useRef<HTMLDivElement | null>(null);
  const sheetAnimRef = useRef<Animation | null>(null);
  const sheenAnimRef = useRef<Animation | null>(null);
  const touchFlingRafRef = useRef<number | null>(null);

  const fontSizeRef = useRef(settings.fontSizeSp);
  fontSizeRef.current = settings.fontSizeSp;
  const onEnsureNextBookRef = useRef(onEnsureNextBook);
  onEnsureNextBookRef.current = onEnsureNextBook;
  const onEnsurePrevBookRef = useRef(onEnsurePrevBook);
  onEnsurePrevBookRef.current = onEnsurePrevBook;
  const onActiveScrollChapterRef = useRef(onActiveScrollChapter);
  onActiveScrollChapterRef.current = onActiveScrollChapter;

  const [noteOpen, setNoteOpen] = useState(false);
  const [noteDraft, setNoteDraft] = useState('');
  const [activeFootnote, setActiveFootnote] = useState<FootnoteEntity | null>(null);
  const [xrefPreviews, setXrefPreviews] = useState<CrossRefPreview[]>([]);
  const [highlightStyle, setHighlightStyle] = useState<HighlightStyleKey>(settings.lastHighlightStyle);

  // Paginated layout state
  const [pageIndex, setPageIndex] = useState(initialPageIndex);
  const [pageCount, setPageCount] = useState(1);
  const [colWidth, setColWidth] = useState(420);
  const [colGap, setColGap] = useState(COLUMN_GAP);
  const [pageStep, setPageStep] = useState(900 + COLUMN_GAP);
  const [isTwoCol, setIsTwoCol] = useState(() => !isMobilePortraitViewport());

  const pageIndexRef = useRef(pageIndex);
  pageIndexRef.current = pageIndex;
  const pageCountRef = useRef(pageCount);
  pageCountRef.current = pageCount;

  const wheelCooldownRef = useRef(0);
  const scrollSaveTimerRef = useRef<number | null>(null);
  const restoredScrollKeyRef = useRef('');
  const pendingLandingRef = useRef<{ key: string; edge: 'restore' | 'start' | 'end' } | null>(null);
  const prevSectionOffsetsRef = useRef<Map<number, number>>(new Map());
  const handledScrollNonceRef = useRef<number>(-1);
  const lastReportedChapterRef = useRef<{ bookId: number; chapter: number }>({
    bookId: bookContent.book.id,
    chapter: chapterNumber,
  });

  const checkInfiniteBounds = useCallback((el: HTMLElement) => {
    const nearBottom = el.scrollHeight - (el.scrollTop + el.clientHeight) < Math.max(700, el.clientHeight * 1.5);
    const nearTop = el.scrollTop < Math.max(600, el.clientHeight * 1.3);
    if (nearBottom) onEnsureNextBookRef.current();
    if (nearTop) onEnsurePrevBookRef.current();
  }, []);

  useEffect(() => {
    setHighlightStyle(settings.lastHighlightStyle);
  }, [settings.lastHighlightStyle]);

  const computePaginationMetrics = useCallback(() => {
    const vp = pagViewportRef.current;
    const flow = pagFlowRef.current;
    if (!vp || !flow) return null;
    const rawW = vp.clientWidth;
    if (rawW <= 0) return null;
    const twoCol = !isMobilePortraitViewport();
    const gap = rawW < 640 ? 28 : COLUMN_GAP;
    const cw = twoCol ? Math.max(120, Math.floor((rawW - gap) / 2)) : rawW;
    const spanW = twoCol ? cw * 2 + gap : cw;
    const step = spanW + gap;
    // Measure actual multi-column flow width using exact integer column span
    flow.style.width = `${spanW}px`;
    flow.style.columnWidth = `${cw}px`;
    flow.style.columnGap = `${gap}px`;
    const total = Math.max(1, Math.ceil((flow.scrollWidth + gap - 2) / step));
    return { cw, gap, spanW, step, twoCol, total };
  }, []);

  // Measure Paginated viewport & total pages
  const measurePagination = useCallback(() => {
    if (!isPaginated) return;
    const metrics = computePaginationMetrics();
    if (!metrics) return;
    setIsTwoCol(metrics.twoCol);
    setColWidth(metrics.cw);
    setColGap(metrics.gap);
    setPageStep(metrics.step);
    setPageCount(metrics.total);
    pageCountRef.current = metrics.total;

    // Resolve deferred 'end' landing once fonts/metrics finish settling
    const chapterKey = `${bookContent.book.id}:${chapterNumber}:${scrollNonce}`;
    if (pendingLandingRef.current?.key === chapterKey && pendingLandingRef.current.edge === 'end') {
      const last = Math.max(0, metrics.total - 1);
      const flow = pagFlowRef.current;
      if (flow) flow.style.transition = 'none';
      setPageIndex(last);
      pageIndexRef.current = last;
      onPersistPosition(last, 1);
      requestAnimationFrame(() => {
        if (pagFlowRef.current) pagFlowRef.current.style.transition = '';
      });
    } else {
      setPageIndex((cur) => Math.max(0, Math.min(cur, metrics.total - 1)));
    }
  }, [isPaginated, computePaginationMetrics, bookContent.book.id, chapterNumber, scrollNonce, onPersistPosition]);

  useEffect(() => {
    if (!isPaginated) return;
    const vp = pagViewportRef.current;
    if (!vp) return;
    const ro = new ResizeObserver(() => measurePagination());
    ro.observe(vp);
    const raf = requestAnimationFrame(measurePagination);
    document.fonts.ready.then(() => {
      requestAnimationFrame(() => {
        measurePagination();
        pendingLandingRef.current = null;
      });
    });
    return () => {
      cancelAnimationFrame(raf);
      ro.disconnect();
    };
  }, [
    isPaginated,
    measurePagination,
    bookContent.book.id,
    chapterNumber,
    settings.fontSizeSp,
    settings.lineHeightMultiplier,
    settings.marginScale,
    settings.fontChoice,
    settings.showSectionHeadings,
    settings.showVerseNumbers,
    settings.justifyText,
  ]);

  const triggerTurn3D = useCallback(
    (dir: 1 | -1, kind: 'page' | 'chapter') => {
      if (!settings.pageTurnAnimations) return;
      if (window.matchMedia('(prefers-reduced-motion: reduce)').matches) return;

      const target = isPaginated ? sheetRef.current : scrollColRef.current;
      if (target && typeof target.animate === 'function') {
        sheetAnimRef.current?.cancel();
        if (kind === 'page') {
          const tilt = -dir * 8.5;
          const shiftX = -dir * 12;
          const anim = target.animate(
            [
              { transform: 'perspective(1500px) rotateY(0deg) translate3d(0, 0, 0) scale(1)' },
              {
                transform: `perspective(1500px) rotateY(${tilt}deg) translate3d(${shiftX}px, 0, -28px) scale(0.99)`,
                offset: 0.34,
              },
              { transform: 'perspective(1500px) rotateY(0deg) translate3d(0, 0, 0) scale(1)' },
            ],
            {
              duration: 360,
              easing: 'cubic-bezier(0.22, 1, 0.36, 1)',
            },
          );
          sheetAnimRef.current = anim;
          anim.onfinish = () => {
            if (sheetAnimRef.current === anim) sheetAnimRef.current = null;
          };
          anim.oncancel = () => {
            if (sheetAnimRef.current === anim) sheetAnimRef.current = null;
          };
        } else {
          const startX = dir * 68;
          const startRot = -dir * 13;
          const anim = target.animate(
            [
              {
                opacity: 0.35,
                transform: `perspective(1500px) translate3d(${startX}px, 0, -90px) rotateY(${startRot}deg) scale(0.97)`,
              },
              {
                opacity: 1,
                transform: 'perspective(1500px) translate3d(0, 0, 0) rotateY(0deg) scale(1)',
              },
            ],
            {
              duration: 420,
              easing: 'cubic-bezier(0.22, 1, 0.36, 1)',
            },
          );
          sheetAnimRef.current = anim;
          anim.onfinish = () => {
            if (sheetAnimRef.current === anim) sheetAnimRef.current = null;
          };
          anim.oncancel = () => {
            if (sheetAnimRef.current === anim) sheetAnimRef.current = null;
          };
        }
      }

      const sheen = pagSheenRef.current;
      if (isPaginated && sheen && typeof sheen.animate === 'function') {
        sheenAnimRef.current?.cancel();
        const fromX = dir > 0 ? '95%' : '-95%';
        const toX = dir > 0 ? '-95%' : '95%';
        const anim = sheen.animate(
          [
            { opacity: 0, transform: `translate3d(${fromX}, 0, 0)` },
            { opacity: 1, transform: 'translate3d(0, 0, 0)', offset: 0.35 },
            { opacity: 0, transform: `translate3d(${toX}, 0, 0)` },
          ],
          {
            duration: kind === 'chapter' ? 420 : 340,
            easing: 'cubic-bezier(0.22, 1, 0.36, 1)',
          },
        );
        sheenAnimRef.current = anim;
        anim.onfinish = () => {
          if (sheenAnimRef.current === anim) sheenAnimRef.current = null;
        };
        anim.oncancel = () => {
          if (sheenAnimRef.current === anim) sheenAnimRef.current = null;
        };
      }
    },
    [isPaginated, settings.pageTurnAnimations],
  );

  // Trigger directional 3D entrance animation only on explicit chapter/book navigation
  useLayoutEffect(() => {
    if (chapterAnimNonce === 0 || chapterEnterDir === 0) return;
    triggerTurn3D(chapterEnterDir, 'chapter');
  }, [chapterAnimNonce, chapterEnterDir, triggerTurn3D]);

  // Synchronously position before paint on explicit navigation or mode switch (never on natural scroll!)
  useLayoutEffect(() => {
    const chapterKey = `${bookContent.book.id}:${chapterNumber}:${scrollNonce}`;

    if (isPaginated) {
      handledScrollNonceRef.current = -1;
      const flow = pagFlowRef.current;
      if (flow) flow.style.transition = 'none';
      pendingLandingRef.current = { key: chapterKey, edge: landingEdge };

      const metrics = computePaginationMetrics();
      const total = metrics?.total ?? pageCountRef.current;
      const step = metrics?.step ?? pageStep;
      if (metrics) {
        setIsTwoCol(metrics.twoCol);
        setColWidth(metrics.cw);
        setColGap(metrics.gap);
        setPageStep(metrics.step);
        setPageCount(total);
        pageCountRef.current = total;
      }

      if (targetVerse && targetVerse > 1) {
        const el = flow?.querySelector(`[data-verse="${targetVerse}"]`) as HTMLElement | null;
        const targetPg = el ? Math.max(0, Math.min(total - 1, Math.floor(el.offsetLeft / Math.max(1, step)))) : 0;
        setPageIndex(targetPg);
        pageIndexRef.current = targetPg;
        pendingLandingRef.current = null;
      } else if (landingEdge === 'end') {
        const last = Math.max(0, total - 1);
        setPageIndex(last);
        pageIndexRef.current = last;
        onPersistPosition(last, 1);
      } else if (landingEdge === 'restore') {
        const clamped = Math.max(0, Math.min(total - 1, initialPageIndex));
        setPageIndex(clamped);
        pageIndexRef.current = clamped;
        pendingLandingRef.current = null;
      } else {
        setPageIndex(0);
        pageIndexRef.current = 0;
        pendingLandingRef.current = null;
      }

      let r2 = 0;
      const r1 = requestAnimationFrame(() => {
        r2 = requestAnimationFrame(() => {
          if (pagFlowRef.current) pagFlowRef.current.style.transition = '';
        });
      });
      return () => {
        cancelAnimationFrame(r1);
        if (r2) cancelAnimationFrame(r2);
      };
    }

    // Continuous scroll mode: only jump programmatically on explicit scrollNonce changes or mode entry
    const el = scrollerRef.current;
    if (!el) return;
    if (handledScrollNonceRef.current === scrollNonce && restoredScrollKeyRef.current !== '') {
      return;
    }
    handledScrollNonceRef.current = scrollNonce;
    lastReportedChapterRef.current = { bookId: bookContent.book.id, chapter: chapterNumber };

    const chSel = `[data-scroll-chapter="${bookContent.book.id}:${chapterNumber}"]`;
    const chEl = el.querySelector(chSel) as HTMLElement | null;

    if (targetVerse && targetVerse > 1 && chEl) {
      const targetEl = chEl.querySelector(`[data-verse="${targetVerse}"]`);
      if (targetEl) {
        targetEl.scrollIntoView({ behavior: 'auto', block: 'center' });
        restoredScrollKeyRef.current = chapterKey;
        checkInfiniteBounds(el);
        return;
      }
    }

    if (chEl) {
      const elRect = el.getBoundingClientRect();
      const chTop = chEl.getBoundingClientRect().top - elRect.top + el.scrollTop;
      if (landingEdge === 'restore' && restoredScrollKeyRef.current !== chapterKey && initialScrollRatio > 0.01) {
        el.scrollTo({ top: chTop + chEl.offsetHeight * initialScrollRatio, behavior: 'auto' });
      } else if (chapterNumber === 1 && bookContent.book.id === effectiveLoadedBooks[0]?.book.id) {
        el.scrollTo({ top: 0, behavior: 'auto' });
      } else {
        el.scrollTo({ top: Math.max(0, chTop - 24), behavior: 'auto' });
      }
    } else {
      el.scrollTo({ top: 0, behavior: 'auto' });
    }
    restoredScrollKeyRef.current = chapterKey;
    checkInfiniteBounds(el);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [scrollNonce, isPaginated, targetVerse, bookContent.book.id, chapterNumber]);

  // Preserve exact scroll position when books are prepended or evicted above the viewport
  useLayoutEffect(() => {
    if (isPaginated) {
      prevSectionOffsetsRef.current.clear();
      return;
    }
    const el = scrollerRef.current;
    if (!el) return;
    const sections = el.querySelectorAll<HTMLElement>('.scroll-book-section[data-book-id]');
    const prevOffsets = prevSectionOffsetsRef.current;
    if (prevOffsets.size > 0) {
      for (const sec of sections) {
        const bId = Number(sec.dataset.bookId);
        const oldTop = prevOffsets.get(bId);
        if (oldTop != null && sec.offsetTop !== oldTop) {
          el.scrollTop += sec.offsetTop - oldTop;
          break;
        }
      }
    }
    const nextOffsets = new Map<number, number>();
    for (const sec of sections) {
      nextOffsets.set(Number(sec.dataset.bookId), sec.offsetTop);
    }
    prevSectionOffsetsRef.current = nextOffsets;
    checkInfiniteBounds(el);
  }, [effectiveLoadedBooks, isPaginated, checkInfiniteBounds]);

  const goNextPage = useCallback(() => {
    pendingLandingRef.current = null;
    if (!isPaginated) {
      if (hasNextChapter) onNextChapter();
      return;
    }
    const cur = pageIndexRef.current;
    const total = pageCountRef.current;
    if (cur + 1 < total) {
      const next = cur + 1;
      pageIndexRef.current = next;
      setPageIndex(next);
      triggerTurn3D(1, 'page');
      onPageTurnAnimation(1);
      onPersistPosition(next, next / Math.max(1, total - 1));
    } else if (hasNextChapter) {
      onNextChapter();
    }
  }, [isPaginated, hasNextChapter, triggerTurn3D, onPageTurnAnimation, onPersistPosition, onNextChapter]);

  const goPrevPage = useCallback(() => {
    pendingLandingRef.current = null;
    if (!isPaginated) {
      if (hasPrevChapter) onPrevChapter();
      return;
    }
    const cur = pageIndexRef.current;
    const total = pageCountRef.current;
    if (cur > 0) {
      const prev = cur - 1;
      pageIndexRef.current = prev;
      setPageIndex(prev);
      triggerTurn3D(-1, 'page');
      onPageTurnAnimation(-1);
      onPersistPosition(prev, prev / Math.max(1, total - 1));
    } else if (hasPrevChapter) {
      onPrevChapter();
    }
  }, [isPaginated, hasPrevChapter, triggerTurn3D, onPageTurnAnimation, onPersistPosition, onPrevChapter]);

  useEffect(() => {
    if (navRef) {
      navRef.current = { nextPage: goNextPage, prevPage: goPrevPage };
    }
    return () => {
      if (navRef) navRef.current = null;
    };
  }, [navRef, goNextPage, goPrevPage]);

  // Unified Wheel + Pinch + Horizontal Swipe + Chapter-End Deceleration across the stage
  useEffect(() => {
    const el = isPaginated ? pagStageRef.current : scrollerRef.current;
    if (!el) return;

    let pinchStartDist: number | null = null;
    let pinchStartFont = fontSizeRef.current;
    let swipeStart: { x: number; y: number } | null = null;
    let touchPan: {
      startX: number;
      startY: number;
      lastY: number;
      panning: boolean;
      samples: Array<{ y: number; t: number }>;
    } | null = null;

    const stopTouchFling = () => {
      if (touchFlingRafRef.current != null) {
        cancelAnimationFrame(touchFlingRafRef.current);
        touchFlingRafRef.current = null;
      }
    };

    const startTouchFling = (initialVelocity: number) => {
      stopTouchFling();
      let velocity = initialVelocity;
      let lastTime = performance.now();
      const step = (now: number) => {
        const dt = Math.min(0.05, Math.max(0.001, (now - lastTime) / 1000));
        lastTime = now;
        const speed = Math.abs(velocity);
        if (speed < 18) {
          touchFlingRafRef.current = null;
          return;
        }
        const dir: 1 | -1 = velocity > 0 ? 1 : -1;
        const intensity = getChapterEndDampIntensity(el, dir);
        const k = SCROLL_K_NORMAL + SCROLL_K_CHAPTER_EXTRA * intensity;
        const factor = Math.exp(-k * dt);
        const dist = (velocity / k) * (1 - factor);
        const prevTop = el.scrollTop;
        el.scrollTop = prevTop + dist;
        if (Math.abs(el.scrollTop - prevTop) < 0.25 && Math.abs(dist) > 0.5) {
          touchFlingRafRef.current = null;
          return;
        }
        velocity *= factor;
        touchFlingRafRef.current = requestAnimationFrame(step);
      };
      touchFlingRafRef.current = requestAnimationFrame(step);
    };

    const onWheel = (e: WheelEvent) => {
      if (e.ctrlKey || e.metaKey) {
        e.preventDefault();
        const delta = e.deltaY < 0 ? 1 : -1;
        onStepFontSize(fontSizeRef.current + delta);
        return;
      }
      if (isPaginated) {
        const mag = Math.abs(e.deltaX) > Math.abs(e.deltaY) ? e.deltaX : e.deltaY;
        if (Math.abs(mag) < 16) return;
        e.preventDefault();
        const now = performance.now();
        if (now - wheelCooldownRef.current < 340) return;
        wheelCooldownRef.current = now;
        if (mag > 0) goNextPage();
        else goPrevPage();
        return;
      }

      stopTouchFling();
      if (Math.abs(e.deltaY) >= Math.abs(e.deltaX) && e.deltaY !== 0) {
        const unit = e.deltaMode === 1 ? 18 : e.deltaMode === 2 ? el.clientHeight : 1;
        const rawDelta = e.deltaY * unit;
        const dir: 1 | -1 = rawDelta > 0 ? 1 : -1;
        const intensity = getChapterEndDampIntensity(el, dir, Math.abs(rawDelta));
        if (intensity > 0.001) {
          e.preventDefault();
          const scale = 1 - 0.68 * intensity;
          el.scrollTop += rawDelta * scale;
        }
      }
    };

    const onTouchStart = (e: TouchEvent) => {
      stopTouchFling();
      if (e.touches.length === 2) {
        pinchStartDist = Math.hypot(
          e.touches[0].clientX - e.touches[1].clientX,
          e.touches[0].clientY - e.touches[1].clientY,
        );
        pinchStartFont = fontSizeRef.current;
        swipeStart = null;
        touchPan = null;
      } else if (e.touches.length === 1 && isPaginated) {
        pinchStartDist = null;
        swipeStart = { x: e.touches[0].clientX, y: e.touches[0].clientY };
        touchPan = null;
      } else if (e.touches.length === 1 && !isPaginated) {
        pinchStartDist = null;
        swipeStart = null;
        const t = e.touches[0];
        touchPan = {
          startX: t.clientX,
          startY: t.clientY,
          lastY: t.clientY,
          panning: false,
          samples: [{ y: t.clientY, t: performance.now() }],
        };
      }
    };

    const onTouchMove = (e: TouchEvent) => {
      if (e.touches.length === 2 && pinchStartDist != null) {
        e.preventDefault();
        const dist = Math.hypot(
          e.touches[0].clientX - e.touches[1].clientX,
          e.touches[0].clientY - e.touches[1].clientY,
        );
        const ratio = dist / Math.max(10, pinchStartDist);
        onStepFontSize(Math.round(pinchStartFont * ratio));
        return;
      }
      if (e.touches.length === 1 && !isPaginated && touchPan) {
        if (window.getSelection()?.toString()) {
          touchPan = null;
          return;
        }
        const t = e.touches[0];
        const dx = t.clientX - touchPan.startX;
        const dyTotal = t.clientY - touchPan.startY;
        if (!touchPan.panning) {
          if (Math.abs(dyTotal) > 6 && Math.abs(dyTotal) > Math.abs(dx)) {
            touchPan.panning = true;
          } else if (Math.abs(dx) > 10) {
            touchPan = null;
            return;
          } else {
            return;
          }
        }
        if (e.cancelable) e.preventDefault();
        const dy = touchPan.lastY - t.clientY;
        touchPan.lastY = t.clientY;
        el.scrollTop += dy;
        const now = performance.now();
        touchPan.samples.push({ y: t.clientY, t: now });
        while (touchPan.samples.length > 2 && now - touchPan.samples[0].t > 110) {
          touchPan.samples.shift();
        }
      }
    };

    const onTouchEnd = (e: TouchEvent) => {
      if (e.touches.length < 2) pinchStartDist = null;
      if (isPaginated && e.touches.length === 0 && swipeStart) {
        const t = e.changedTouches[0];
        const dx = t.clientX - swipeStart.x;
        const dy = t.clientY - swipeStart.y;
        swipeStart = null;
        if (Math.abs(dx) > 44 && Math.abs(dx) > Math.abs(dy) * 1.3) {
          if (dx < 0) goNextPage();
          else goPrevPage();
        }
        return;
      }
      if (!isPaginated && e.touches.length === 0 && touchPan) {
        const pan = touchPan;
        touchPan = null;
        if (pan.panning && !window.matchMedia('(prefers-reduced-motion: reduce)').matches) {
          const now = performance.now();
          const recent = pan.samples.filter((s) => now - s.t <= 110);
          if (recent.length >= 2) {
            const dt = (recent[recent.length - 1].t - recent[0].t) / 1000;
            if (dt > 0.008) {
              const velocity = (recent[0].y - recent[recent.length - 1].y) / dt;
              if (Math.abs(velocity) > 120) {
                startTouchFling(velocity);
              }
            }
          }
        }
      }
    };

    el.addEventListener('wheel', onWheel, { passive: false });
    el.addEventListener('touchstart', onTouchStart, { passive: true });
    el.addEventListener('touchmove', onTouchMove, { passive: false });
    el.addEventListener('touchend', onTouchEnd, { passive: true });
    el.addEventListener('touchcancel', onTouchEnd, { passive: true });
    return () => {
      stopTouchFling();
      el.removeEventListener('wheel', onWheel);
      el.removeEventListener('touchstart', onTouchStart);
      el.removeEventListener('touchmove', onTouchMove);
      el.removeEventListener('touchend', onTouchEnd);
      el.removeEventListener('touchcancel', onTouchEnd);
    };
  }, [isPaginated, onStepFontSize, goNextPage, goPrevPage]);

  const blocks = useMemo(
    () => bookContent.blocksForChapter(chapterNumber),
    [bookContent, chapterNumber],
  );

  const highlightsByBookChapter = useMemo(() => {
    const map = new Map<string, HighlightItem[]>();
    for (const h of archive.highlights) {
      const key = `${h.bookId}:${h.chapterNumber}`;
      const list = map.get(key);
      if (list) list.push(h);
      else map.set(key, [h]);
    }
    return map;
  }, [archive.highlights]);

  const notesByKey = useMemo(() => {
    const map = new Map<string, string>();
    for (const n of archive.notes) {
      map.set(`${n.bookId}:${n.chapterNumber}:${n.verseNumber}`, n.body);
    }
    return map;
  }, [archive.notes]);

  const bookmarkedKeys = useMemo(() => {
    const set = new Set<string>();
    for (const b of archive.bookmarks) {
      set.add(`${b.bookId}:${b.chapterNumber}:${b.verseNumber}`);
    }
    return set;
  }, [archive.bookmarks]);

  // Load cross-references for active selection
  useEffect(() => {
    setNoteOpen(false);
    if (!activeSelection) {
      setXrefPreviews([]);
      return;
    }
    setNoteDraft(
      notesByKey.get(`${activeSelection.bookId}:${activeSelection.chapterNumber}:${activeSelection.startVerse}`) ?? '',
    );
    const selBook =
      effectiveLoadedBooks.find((b) => b.book.id === activeSelection.bookId) ?? bookContent;
    const xrefs =
      selBook.crossRefsByVerse.get(
        verseKey(activeSelection.chapterNumber, activeSelection.startVerse),
      ) ?? [];
    if (xrefs.length === 0) {
      setXrefPreviews([]);
      return;
    }
    let cancelled = false;
    bibleRepo.getCrossRefPreviews(xrefs.slice(0, 6)).then((previews) => {
      if (!cancelled) setXrefPreviews(previews);
    });
    return () => {
      cancelled = true;
    };
  }, [activeSelection, effectiveLoadedBooks, bookContent, notesByKey]);

  const handleScroll = () => {
    const el = scrollerRef.current;
    if (!el) return;
    checkInfiniteBounds(el);

    const elRect = el.getBoundingClientRect();
    const anchorY = elRect.top + Math.min(110, el.clientHeight * 0.22);
    const chapters = el.querySelectorAll<HTMLElement>('.scroll-chapter-section');
    let activeChEl: HTMLElement | null = chapters[0] ?? null;
    for (const chEl of chapters) {
      const rect = chEl.getBoundingClientRect();
      if (rect.top <= anchorY) {
        activeChEl = chEl;
      } else {
        break;
      }
    }

    let ratio = 0;
    if (activeChEl) {
      const chRect = activeChEl.getBoundingClientRect();
      ratio = Math.max(0, Math.min(1, (anchorY - chRect.top) / Math.max(1, chRect.height)));
      const bId = Number(activeChEl.dataset.bookId);
      const chNum = Number(activeChEl.dataset.chapter);
      if (
        Number.isFinite(bId) &&
        Number.isFinite(chNum) &&
        (lastReportedChapterRef.current.bookId !== bId ||
          lastReportedChapterRef.current.chapter !== chNum)
      ) {
        lastReportedChapterRef.current = { bookId: bId, chapter: chNum };
        onActiveScrollChapterRef.current(bId, chNum, Number(ratio.toFixed(4)));
      }
    } else {
      const max = Math.max(1, el.scrollHeight - el.clientHeight);
      ratio = Math.max(0, Math.min(1, el.scrollTop / max));
    }

    onScrollProgress(ratio);
    if (scrollSaveTimerRef.current) window.clearTimeout(scrollSaveTimerRef.current);
    scrollSaveTimerRef.current = window.setTimeout(() => {
      onPersistPosition(0, Number(ratio.toFixed(4)));
    }, 220);
  };

  const renderBlockContent = (block: BlockEntity, bc: BookContent = bookContent) => {
    const text = block.text;
    const len = text.length;
    const spans = bc.spansByBlock.get(block.id) ?? [];
    const segs = bc.segmentsByBlock.get(block.id) ?? [];
    const footnotes = bc.footnotesByBlock.get(block.id) ?? [];
    const blockHighlights = highlightsByBookChapter.get(`${bc.book.id}:${block.chapterNumber}`) ?? [];

    const italic = new Uint8Array(len);
    const bold = new Uint8Array(len);
    const smallCaps = new Uint8Array(len);
    const redLetter = new Uint8Array(len);

    for (const sp of spans) {
      const s = Math.max(0, Math.min(sp.startChar, len));
      const e = Math.max(s, Math.min(sp.endChar, len));
      for (let i = s; i < e; i++) {
        if (sp.style === 'wj' && settings.redLetterEnabled) redLetter[i] = 1;
        else if (sp.style === 'nd') smallCaps[i] = 1;
        else if (sp.style === 'add' || sp.style === 'qs' || sp.style === 'it' || sp.style === 'tl') italic[i] = 1;
        else if (sp.style === 'bd') bold[i] = 1;
      }
    }

    const washArr: Array<string | undefined> = new Array(len);
    const underArr: Array<string | undefined> = new Array(len);
    const selArr = new Uint8Array(len);

    for (const seg of segs) {
      const segText = text.slice(
        Math.max(0, Math.min(seg.startChar, len)),
        Math.max(0, Math.min(seg.endChar, len)),
      );
      const wordOffset = bc.wordOffsetForSegment(seg);

      for (const hl of blockHighlights) {
        const range = highlightWordRangeForVerse(hl, seg.verseNumber);
        if (!range) continue;
        const charRange = resolveSegmentCharRange(segText, wordOffset, range[0], range[1]);
        if (!charRange) continue;
        const pigment = palette.highlights[hl.colorKey] ?? palette.highlights.OCHRE;
        const absStart = Math.max(0, Math.min(seg.startChar + charRange[0], len));
        const absEnd = Math.max(absStart, Math.min(seg.startChar + charRange[1], len));
        for (let i = absStart; i < absEnd; i++) {
          if (hl.styleKey === 'UNDERLINE') underArr[i] = pigment.pen;
          else washArr[i] = pigment.wash;
        }
      }

      if (
        activeSelection &&
        activeSelection.bookId === bc.book.id &&
        activeSelection.chapterNumber === block.chapterNumber &&
        seg.verseNumber >= activeSelection.startVerse &&
        seg.verseNumber <= activeSelection.endVerse
      ) {
        const sW = seg.verseNumber === activeSelection.startVerse ? activeSelection.startWordIdx : 0;
        const eW = seg.verseNumber === activeSelection.endVerse ? activeSelection.endWordIdx : 100_000;
        const charRange = resolveSegmentCharRange(segText, wordOffset, sW, eW);
        if (charRange) {
          const absStart = Math.max(0, Math.min(seg.startChar + charRange[0], len));
          const absEnd = Math.max(absStart, Math.min(seg.startChar + charRange[1], len));
          for (let i = absStart; i < absEnd; i++) selArr[i] = 1;
        }
      }
    }

    const footnotesByAnchor = new Map<number, FootnoteEntity[]>();
    for (const fn of footnotes) {
      const list = footnotesByAnchor.get(fn.anchorChar);
      if (list) list.push(fn);
      else footnotesByAnchor.set(fn.anchorChar, [fn]);
    }

    const nodes: React.ReactNode[] = [];
    if (segs.length === 0) return text;

    let cursor = 0;
    for (const seg of segs) {
      const segStart = Math.max(cursor, Math.min(seg.startChar, len));
      const segEnd = Math.max(segStart, Math.min(seg.endChar, len));
      if (segStart > cursor) {
        nodes.push(<span key={`pre-${seg.id}`}>{text.slice(cursor, segStart)}</span>);
      }

      const isStartOfVerse = seg.segmentIndex === 0;
      const vKey = `${bc.book.id}:${block.chapterNumber}:${seg.verseNumber}`;
      const hasNote = isStartOfVerse && notesByKey.has(vKey);
      const isBookmarked = isStartOfVerse && bookmarkedKeys.has(vKey);

      if (isStartOfVerse && (settings.showVerseNumbers || hasNote || isBookmarked)) {
        nodes.push(
          <span
            key={`vnum-${seg.id}`}
            data-verse={seg.verseNumber}
            className="verse-marker"
            onClick={() => onSelectVerseWord(bc.book.id, block.chapterNumber, seg.verseNumber, 0)}
          >
            {settings.showVerseNumbers && <sup className="verse-num">{seg.verseNumber}</sup>}
            {isBookmarked && <span className="verse-dot verse-dot--bookmark" title="Bookmarked" />}
            {hasNote && <span className="verse-dot verse-dot--note" title="Has margin note" />}
          </span>,
        );
      } else if (isStartOfVerse) {
        nodes.push(<span key={`vanch-${seg.id}`} data-verse={seg.verseNumber} />);
      }

      const segText = text.slice(segStart, segEnd);
      const wordOffset = bc.wordOffsetForSegment(seg);
      const tokens = tokenizeWords(segText);
      let segCursor = 0;

      for (const tok of tokens) {
        if (tok.startChar > segCursor) {
          nodes.push(<span key={`sp-${seg.id}-${tok.wordIndex}`}>{segText.slice(segCursor, tok.startChar)}</span>);
        }
        const absIdx = segStart + tok.startChar;
        const piece: RenderPiece = {
          key: `w-${seg.id}-${tok.wordIndex}`,
          text: tok.text,
          italic: Boolean(italic[absIdx]),
          bold: Boolean(bold[absIdx]),
          smallCaps: Boolean(smallCaps[absIdx]),
          redLetter: Boolean(redLetter[absIdx]),
          highlightWash: washArr[absIdx],
          highlightUnderline: underArr[absIdx],
          selected: Boolean(selArr[absIdx]),
        };

        const cls = [
          'scripture-word',
          piece.italic ? 'is-italic' : '',
          piece.bold ? 'is-bold' : '',
          piece.smallCaps ? 'is-smallcaps' : '',
          piece.redLetter ? 'is-redletter' : '',
          piece.selected ? 'is-selected' : '',
        ]
          .filter(Boolean)
          .join(' ');

        const inlineStyle: React.CSSProperties = {};
        if (piece.highlightWash && !piece.selected) inlineStyle.backgroundColor = piece.highlightWash;
        if (piece.highlightUnderline) {
          inlineStyle.textDecoration = 'underline';
          inlineStyle.textDecorationColor = piece.highlightUnderline;
          inlineStyle.textUnderlineOffset = '3px';
          inlineStyle.textDecorationThickness = '1.5px';
        }

        nodes.push(
          <span
            key={piece.key}
            className={cls}
            style={inlineStyle}
            onClick={() => onSelectVerseWord(bc.book.id, block.chapterNumber, seg.verseNumber, wordOffset + tok.wordIndex)}
          >
            {piece.text}
          </span>,
        );

        const endAbs = segStart + tok.endChar;
        const fns = footnotesByAnchor.get(endAbs);
        if (fns) {
          for (const fn of fns) {
            nodes.push(
              <button
                key={`fn-${fn.id}`}
                type="button"
                className="footnote-caller"
                title={fn.bodyPlain}
                onClick={(e) => {
                  e.stopPropagation();
                  setActiveFootnote(fn);
                }}
              >
                {fn.caller}
              </button>,
            );
          }
        }
        segCursor = tok.endChar;
      }

      if (segCursor < segText.length) {
        nodes.push(<span key={`tail-${seg.id}`}>{segText.slice(segCursor)}</span>);
      }
      cursor = segEnd;
    }

    if (cursor < len) {
      nodes.push(<span key={`end-${block.id}`}>{text.slice(cursor)}</span>);
    }

    return nodes;
  };

  const renderBlocksList = (blocksList: BlockEntity[], bc: BookContent) => (
    <div className={`scripture-blocks ${settings.justifyText ? 'is-justified' : ''}`}>
      {blocksList.map((block) => {
        if (block.isParallelRef) {
          if (!settings.showSectionHeadings) return null;
          return (
            <p key={block.id} className="scripture-parallel-ref">
              {block.text}
            </p>
          );
        }
        if (block.isHeading) {
          if (!settings.showSectionHeadings) return null;
          return (
            <h2 key={block.id} className="scripture-section-heading">
              {block.text}
            </h2>
          );
        }
        if (block.style === 'b') {
          return <div key={block.id} className="scripture-stanza-break" />;
        }
        const isPoetry = POETRY_STYLES.has(block.style);
        return (
          <p
            key={block.id}
            className={`scripture-block style-${block.style} ${isPoetry ? 'is-poetry' : 'is-prose'}`}
          >
            {renderBlockContent(block, bc)}
          </p>
        );
      })}
    </div>
  );

  const renderBookMasthead = (bc: BookContent) => (
    <header className="book-masthead">
      <h1 className="book-masthead__title">{(bc.book.mt1 || bc.book.name).toUpperCase()}</h1>
      {bc.book.mt2 &&
        bc.book.mt2.toLowerCase() !== (bc.book.mt1 || bc.book.name).toLowerCase() && (
          <p className="book-masthead__sub">{bc.book.mt2}</p>
        )}
      <div className="book-masthead__rule" />
    </header>
  );

  const scriptureBody = (
    <>
      {chapterNumber === 1 && renderBookMasthead(bookContent)}

      <div className="chapter-heading">
        <span className="chapter-heading__numeral">{chapterNumber}</span>
      </div>

      {renderBlocksList(blocks, bookContent)}
    </>
  );

  const maxColWidthPx = Math.round(740 - settings.marginScale * 110);
  const padX = Math.round(22 + settings.marginScale * 26);
  const isSelBookmarked = activeSelection
    ? archive.bookmarks.some(
        (b) =>
          b.verseId ===
          verseIdOf(activeSelection.bookId, activeSelection.chapterNumber, activeSelection.startVerse),
      )
    : false;

  const translateX = pageIndex * pageStep;
  const atBibleStart = pageIndex === 0 && !hasPrevChapter;
  const atBibleEnd = pageIndex >= pageCount - 1 && !hasNextChapter;

  return (
    <>
      {isPaginated ? (
        <div ref={pagStageRef} className="paginated-stage">
          <button
            type="button"
            className="page-edge page-edge--left"
            aria-label="Previous page"
            disabled={atBibleStart}
            onClick={goPrevPage}
          >
            <span className="page-edge__hint">
              <IconChevronLeft size={20} />
            </span>
          </button>

          <div
            ref={sheetRef}
            className="paginated-sheet"
            style={{
              maxWidth: isTwoCol ? `${Math.round(1180 - settings.marginScale * 100)}px` : '680px',
              paddingLeft: `${padX}px`,
              paddingRight: `${padX}px`,
            }}
          >
            <div className="paginated-sheet__header">
              <span>{bookContent.book.name.toUpperCase()}</span>
              <span>
                {bookContent.book.shortName.toUpperCase()} {chapterNumber}
              </span>
            </div>

            <div ref={pagViewportRef} className="paginated-viewport">
              <div
                ref={pagFlowRef}
                className={`paginated-flow ${!settings.pageTurnAnimations ? 'is-instant' : ''}`}
                style={{
                  fontSize: `${settings.fontSizeSp}px`,
                  lineHeight: settings.lineHeightMultiplier,
                  width: `${isTwoCol ? colWidth * 2 + colGap : colWidth}px`,
                  columnWidth: `${colWidth}px`,
                  columnGap: `${colGap}px`,
                  transform: `translate3d(-${translateX}px, 0, 0)`,
                }}
              >
                {scriptureBody}
              </div>
              {isTwoCol && <div className="paginated-center-rule" aria-hidden="true" />}
              <div ref={pagSheenRef} className="paginated-turn-sheen" aria-hidden="true" />
            </div>

            <footer className="paginated-sheet__footer">
              <button
                type="button"
                className="editorial-btn editorial-btn--compact"
                onClick={goPrevPage}
                disabled={atBibleStart}
                aria-label="Previous page"
              >
                <IconChevronLeft size={14} />
              </button>

              <span className="paginated-sheet__folio">
                {bookContent.book.shortName} {chapterNumber} · {isTwoCol ? 'Spread' : 'Page'}{' '}
                {pageIndex + 1} / {pageCount}
              </span>

              <button
                type="button"
                className="editorial-btn editorial-btn--compact"
                onClick={goNextPage}
                disabled={atBibleEnd}
                aria-label="Next page"
              >
                <IconChevronRight size={14} />
              </button>
            </footer>
          </div>

          <button
            type="button"
            className="page-edge page-edge--right"
            aria-label="Next page"
            disabled={atBibleEnd}
            onClick={goNextPage}
          >
            <span className="page-edge__hint">
              <IconChevronRight size={20} />
            </span>
          </button>
        </div>
      ) : (
        <div ref={scrollerRef} className="scroll-reader" onScroll={handleScroll}>
          <article
            ref={scrollColRef}
            className="scroll-reader__column"
            style={{
              maxWidth: `${Math.max(460, maxColWidthPx)}px`,
              fontSize: `${settings.fontSizeSp}px`,
              lineHeight: settings.lineHeightMultiplier,
            }}
          >
            {effectiveLoadedBooks.map((bc) => (
              <section
                key={bc.book.id}
                data-book-id={bc.book.id}
                className="scroll-book-section"
              >
                {renderBookMasthead(bc)}
                {Array.from({ length: bc.book.chapterCount }, (_, idx) => idx + 1).map((ch) => (
                  <div
                    key={`${bc.book.id}:${ch}`}
                    data-scroll-chapter={`${bc.book.id}:${ch}`}
                    data-book-id={bc.book.id}
                    data-chapter={ch}
                    className="scroll-chapter-section"
                  >
                    <div className="chapter-heading">
                      <span className="chapter-heading__numeral">{ch}</span>
                    </div>
                    {renderBlocksList(bc.blocksForChapter(ch), bc)}
                  </div>
                ))}
                <div className="book-end-ornament" aria-hidden="true">
                  <span className="book-end-ornament__rule" />
                  <span className="book-end-ornament__glyph">❦</span>
                  <span className="book-end-ornament__rule" />
                </div>
              </section>
            ))}
          </article>
        </div>
      )}

      {/* Footnote inspector bar */}
      {activeFootnote && (
        <aside className="floating-card footnote-card" aria-label="Footnote">
          <div className="floating-card__head">
            <span className="floating-card__ref">
              Footnote {activeFootnote.caller} · {activeFootnote.refLabel}
            </span>
            <button
              type="button"
              className="icon-btn"
              aria-label="Close footnote"
              onClick={() => setActiveFootnote(null)}
            >
              <IconClose size={16} />
            </button>
          </div>
          <p className="footnote-card__body">{activeFootnote.bodyPlain}</p>
        </aside>
      )}

      {/* Selection / Annotation action bar (works in BOTH Paginated and Scroll modes!) */}
      {activeSelection && (
        <aside className="floating-card selection-bar" aria-label="Verse actions">
          <div className="floating-card__head">
            <div className="selection-bar__meta">
              <span className="floating-card__ref">{activeSelection.referenceLabel}</span>
              <button type="button" className="text-action" onClick={onSelectWholeVerse}>
                Select full verse
              </button>
            </div>
            <button
              type="button"
              className="icon-btn"
              aria-label="Clear selection"
              onClick={onClearSelection}
            >
              <IconClose size={16} />
            </button>
          </div>

          <div className="selection-bar__row">
            <div className="swatch-row" role="group" aria-label="Highlight colors">
              {(['OCHRE', 'SAGE', 'SLATE', 'ROSE'] as HighlightColorKey[]).map((key) => {
                const p = palette.highlights[key];
                return (
                  <button
                    key={key}
                    type="button"
                    className="swatch-btn"
                    title={`Highlight ${p.label}`}
                    aria-label={`Highlight ${p.label}`}
                    style={{ backgroundColor: p.swatch }}
                    onClick={() => onApplyHighlight(key, highlightStyle)}
                  />
                );
              })}
              <button
                type="button"
                className="editorial-btn editorial-btn--compact"
                onClick={() => setHighlightStyle((s) => (s === 'WASH' ? 'UNDERLINE' : 'WASH'))}
              >
                {highlightStyle === 'WASH' ? 'Wash' : 'Underline'}
              </button>
              {activeSelection.existingHighlightId != null && (
                <button
                  type="button"
                  className="editorial-btn editorial-btn--compact"
                  onClick={() => onRemoveHighlight(activeSelection.existingHighlightId!)}
                >
                  Clear
                </button>
              )}
            </div>

            <div className="selection-bar__actions">
              <button
                type="button"
                className={`editorial-btn editorial-btn--compact ${noteOpen ? 'is-active' : ''}`}
                onClick={() => setNoteOpen((v) => !v)}
              >
                <IconNote size={14} />
                <span>Note</span>
              </button>
              <button
                type="button"
                className={`editorial-btn editorial-btn--compact ${isSelBookmarked ? 'is-active' : ''}`}
                onClick={onToggleBookmark}
              >
                <IconArchive size={14} />
                <span>{isSelBookmarked ? 'Saved' : 'Bookmark'}</span>
              </button>
              <button
                type="button"
                className="editorial-btn editorial-btn--compact"
                onClick={onCopySelection}
              >
                <IconCopy size={14} />
                <span>Copy</span>
              </button>
            </div>
          </div>

          {noteOpen && (
            <div className="note-editor">
              <textarea
                className="editorial-textarea"
                rows={3}
                placeholder={`Margin note for ${activeSelection.referenceLabel}…`}
                value={noteDraft}
                onChange={(e) => setNoteDraft(e.target.value)}
              />
              <div className="note-editor__actions">
                <button
                  type="button"
                  className="editorial-btn editorial-btn--primary"
                  onClick={() => {
                    onSaveNote(noteDraft);
                    setNoteOpen(false);
                  }}
                >
                  Save Note
                </button>
              </div>
            </div>
          )}

          {xrefPreviews.length > 0 && (
            <div className="xref-strip">
              <span className="xref-strip__label">Cross-references</span>
              <div className="xref-strip__list">
                {xrefPreviews.map((item) => (
                  <button
                    key={item.crossRef.id}
                    type="button"
                    className="xref-item"
                    onClick={() => {
                      if (item.crossRef.targetBookId && item.crossRef.targetStartChapter) {
                        onJumpTo(
                          item.crossRef.targetBookId,
                          item.crossRef.targetStartChapter,
                          item.crossRef.targetStartVerse ?? 1,
                        );
                      }
                    }}
                  >
                    <strong>{item.crossRef.displayText}</strong>
                    {item.previewText && <span> — {item.previewText.slice(0, 90)}…</span>}
                  </button>
                ))}
              </div>
            </div>
          )}
        </aside>
      )}
    </>
  );
}
