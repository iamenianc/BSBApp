import { useEffect, useMemo, useRef, useState } from 'react';
import { bibleRepo } from '../data/bibleRepository';
import {
  type ActiveTextSelection,
  type BlockEntity,
  type BookContent,
  type CrossRefPreview,
  type FootnoteEntity,
  type HighlightColorKey,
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

interface ScrollReaderProps {
  bookContent: BookContent;
  chapterNumber: number;
  targetVerse: number | null;
  initialScrollRatio?: number;
  scrollNonce: number;
  settings: ReaderSettings;
  palette: BsbPalette;
  archive: WebUserArchive;
  activeSelection: ActiveTextSelection | null;
  onSelectVerseWord: (verse: number, wordIdx: number) => void;
  onSelectWholeVerse: () => void;
  onClearSelection: () => void;
  onApplyHighlight: (color: HighlightColorKey, style: HighlightStyleKey) => void;
  onRemoveHighlight: (id: number) => void;
  onSaveNote: (body: string) => void;
  onToggleBookmark: () => void;
  onCopySelection: () => void;
  onPrevChapter: () => void;
  onNextChapter: () => void;
  onJumpTo: (bookId: number, chapter: number, verse?: number) => void;
  onScrollProgress: (ratio: number) => void;
  onAdjustFontSize: (delta: number) => void;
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
  verseNumber?: number;
  wordIndex?: number;
}

export function ScrollReader({
  bookContent,
  chapterNumber,
  targetVerse,
  initialScrollRatio = 0,
  scrollNonce,
  settings,
  palette,
  archive,
  activeSelection,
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
  onJumpTo,
  onScrollProgress,
  onAdjustFontSize,
}: ScrollReaderProps) {
  const scrollerRef = useRef<HTMLDivElement | null>(null);
  const pinchStartDistRef = useRef<number | null>(null);
  const wheelAccumRef = useRef(0);
  const [noteOpen, setNoteOpen] = useState(false);
  const [noteDraft, setNoteDraft] = useState('');
  const [activeFootnote, setActiveFootnote] = useState<FootnoteEntity | null>(null);
  const [xrefPreviews, setXrefPreviews] = useState<CrossRefPreview[]>([]);
  const [highlightStyle, setHighlightStyle] = useState<HighlightStyleKey>(settings.lastHighlightStyle);

  useEffect(() => {
    setHighlightStyle(settings.lastHighlightStyle);
  }, [settings.lastHighlightStyle]);

  const blocks = useMemo(
    () => bookContent.blocksForChapter(chapterNumber),
    [bookContent, chapterNumber],
  );

  const chapterHighlights = useMemo(
    () =>
      archive.highlights.filter(
        (h) => h.bookId === bookContent.book.id && h.chapterNumber === chapterNumber,
      ),
    [archive.highlights, bookContent.book.id, chapterNumber],
  );

  const notesByVerse = useMemo(() => {
    const map = new Map<number, string>();
    for (const n of archive.notes) {
      if (n.bookId === bookContent.book.id && n.chapterNumber === chapterNumber) {
        map.set(n.verseNumber, n.body);
      }
    }
    return map;
  }, [archive.notes, bookContent.book.id, chapterNumber]);

  const bookmarkedVerses = useMemo(() => {
    const set = new Set<number>();
    for (const b of archive.bookmarks) {
      if (b.bookId === bookContent.book.id && b.chapterNumber === chapterNumber) {
        set.add(b.verseNumber);
      }
    }
    return set;
  }, [archive.bookmarks, bookContent.book.id, chapterNumber]);

  // Scroll to target verse, restored scroll ratio, or top on navigation
  useEffect(() => {
    const el = scrollerRef.current;
    if (!el) return;
    if (targetVerse && targetVerse > 1) {
      const targetEl = el.querySelector(`[data-verse="${targetVerse}"]`);
      if (targetEl) {
        targetEl.scrollIntoView({ behavior: 'smooth', block: 'center' });
        return;
      }
    }
    if (initialScrollRatio > 0.01) {
      requestAnimationFrame(() => {
        const max = Math.max(0, el.scrollHeight - el.clientHeight);
        el.scrollTo({ top: Math.round(max * initialScrollRatio), behavior: 'auto' });
      });
      return;
    }
    el.scrollTo({ top: 0, behavior: 'auto' });
    // Only run on navigation changes, not live scroll updates
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [bookContent.book.id, chapterNumber, targetVerse, scrollNonce]);

  // Load cross-references for active selection
  useEffect(() => {
    setNoteOpen(false);
    if (!activeSelection) {
      setXrefPreviews([]);
      return;
    }
    const existingNote = notesByVerse.get(activeSelection.startVerse) ?? '';
    setNoteDraft(existingNote);

    const xrefs =
      bookContent.crossRefsByVerse.get(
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
  }, [activeSelection, bookContent, notesByVerse]);

  const handleScroll = () => {
    const el = scrollerRef.current;
    if (!el) return;
    const max = Math.max(1, el.scrollHeight - el.clientHeight);
    onScrollProgress(el.scrollTop / max);
  };

  // Pinch-to-scale typography (2-finger mobile touch & desktop Ctrl+Wheel / trackpad pinch)
  useEffect(() => {
    const el = scrollerRef.current;
    if (!el) return;
    const onWheel = (e: WheelEvent) => {
      if (!e.ctrlKey && !e.metaKey) return;
      e.preventDefault();
      wheelAccumRef.current += -e.deltaY;
      if (Math.abs(wheelAccumRef.current) >= 40) {
        onAdjustFontSize(wheelAccumRef.current > 0 ? 1 : -1);
        wheelAccumRef.current = 0;
      }
    };
    const onTouchStart = (e: TouchEvent) => {
      if (e.touches.length === 2) {
        const dx = e.touches[0].clientX - e.touches[1].clientX;
        const dy = e.touches[0].clientY - e.touches[1].clientY;
        pinchStartDistRef.current = Math.hypot(dx, dy);
      }
    };
    const onTouchMove = (e: TouchEvent) => {
      if (e.touches.length === 2 && pinchStartDistRef.current != null) {
        const dx = e.touches[0].clientX - e.touches[1].clientX;
        const dy = e.touches[0].clientY - e.touches[1].clientY;
        const dist = Math.hypot(dx, dy);
        const diff = dist - pinchStartDistRef.current;
        if (Math.abs(diff) >= 26) {
          e.preventDefault();
          onAdjustFontSize(diff > 0 ? 1 : -1);
          pinchStartDistRef.current = dist;
        }
      }
    };
    const onTouchEnd = () => {
      pinchStartDistRef.current = null;
    };
    el.addEventListener('wheel', onWheel, { passive: false });
    el.addEventListener('touchstart', onTouchStart, { passive: true });
    el.addEventListener('touchmove', onTouchMove, { passive: false });
    el.addEventListener('touchend', onTouchEnd, { passive: true });
    return () => {
      el.removeEventListener('wheel', onWheel);
      el.removeEventListener('touchstart', onTouchStart);
      el.removeEventListener('touchmove', onTouchMove);
      el.removeEventListener('touchend', onTouchEnd);
    };
  }, [onAdjustFontSize]);

  const renderBlockContent = (block: BlockEntity) => {
    const text = block.text;
    const len = text.length;
    const spans = bookContent.spansByBlock.get(block.id) ?? [];
    const segs = bookContent.segmentsByBlock.get(block.id) ?? [];
    const footnotes = bookContent.footnotesByBlock.get(block.id) ?? [];

    // Character style flags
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
      const wordOffset = bookContent.wordOffsetForSegment(seg);

      for (const hl of chapterHighlights) {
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
        activeSelection.bookId === bookContent.book.id &&
        activeSelection.chapterNumber === chapterNumber &&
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
    if (segs.length === 0) {
      return text;
    }

    let cursor = 0;
    for (const seg of segs) {
      const segStart = Math.max(cursor, Math.min(seg.startChar, len));
      const segEnd = Math.max(segStart, Math.min(seg.endChar, len));
      if (segStart > cursor) {
        nodes.push(<span key={`pre-${seg.id}`}>{text.slice(cursor, segStart)}</span>);
      }

      const isStartOfVerse = seg.segmentIndex === 0;
      const hasNote = isStartOfVerse && notesByVerse.has(seg.verseNumber);
      const isBookmarked = isStartOfVerse && bookmarkedVerses.has(seg.verseNumber);

      if (isStartOfVerse && (settings.showVerseNumbers || hasNote || isBookmarked)) {
        nodes.push(
          <span
            key={`vnum-${seg.id}`}
            data-verse={seg.verseNumber}
            className="verse-marker"
            onClick={() => onSelectVerseWord(seg.verseNumber, 0)}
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
      const wordOffset = bookContent.wordOffsetForSegment(seg);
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
          verseNumber: seg.verseNumber,
          wordIndex: wordOffset + tok.wordIndex,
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
            onClick={() => onSelectVerseWord(seg.verseNumber, wordOffset + tok.wordIndex)}
          >
            {piece.text}
          </span>,
        );

        // Footnote caller attached at end of token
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

  const maxColWidthPx = Math.round(740 - settings.marginScale * 110);
  const isSelBookmarked = activeSelection
    ? archive.bookmarks.some(
        (b) =>
          b.verseId ===
          verseIdOf(activeSelection.bookId, activeSelection.chapterNumber, activeSelection.startVerse),
      )
    : false;

  return (
    <div ref={scrollerRef} className="scroll-reader" onScroll={handleScroll}>
      <article
        className="scroll-reader__column"
        style={{
          maxWidth: `${Math.max(460, maxColWidthPx)}px`,
          fontSize: `${settings.fontSizeSp}px`,
          lineHeight: settings.lineHeightMultiplier,
        }}
      >
        {chapterNumber === 1 && (
          <header className="book-masthead">
            <h1 className="book-masthead__title">
              {(bookContent.book.mt1 || bookContent.book.name).toUpperCase()}
            </h1>
            {bookContent.book.mt2 &&
              bookContent.book.mt2.toLowerCase() !==
                (bookContent.book.mt1 || bookContent.book.name).toLowerCase() && (
                <p className="book-masthead__sub">{bookContent.book.mt2}</p>
              )}
            <div className="book-masthead__rule" />
          </header>
        )}

        <div className="chapter-heading">
          <span className="chapter-heading__numeral">{chapterNumber}</span>
        </div>

        <div className={`scripture-blocks ${settings.justifyText ? 'is-justified' : ''}`}>
          {blocks.map((block) => {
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
                {renderBlockContent(block)}
              </p>
            );
          })}
        </div>

        <footer className="chapter-footer-nav">
          <button type="button" className="editorial-btn" onClick={onPrevChapter}>
            <IconChevronLeft size={16} />
            <span>Previous</span>
          </button>
          <span className="chapter-footer-nav__label">
            {bookContent.book.shortName} {chapterNumber} / {bookContent.book.chapterCount}
          </span>
          <button type="button" className="editorial-btn" onClick={onNextChapter}>
            <span>Next</span>
            <IconChevronRight size={16} />
          </button>
        </footer>
      </article>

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

      {/* Selection / Annotation action bar */}
      {activeSelection && (
        <aside className="floating-card selection-bar" aria-label="Verse actions">
          <div className="floating-card__head">
            <div className="selection-bar__meta">
              <span className="floating-card__ref">{activeSelection.referenceLabel}</span>
              <button
                type="button"
                className="text-action"
                onClick={onSelectWholeVerse}
              >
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
                onClick={() =>
                  setHighlightStyle((s) => (s === 'WASH' ? 'UNDERLINE' : 'WASH'))
                }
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
    </div>
  );
}
