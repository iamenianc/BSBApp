import {
  type BlockEntity,
  type BookContent,
  type HighlightItem,
  POETRY_STYLES,
  type ReaderSettings,
  highlightWordRangeForVerse,
} from '../data/models';
import { resolveSegmentCharRange } from '../data/wordAnchor';
import type { BsbPalette, FontMeta } from '../theme/palettes';

export interface CodexPageLine {
  kind: 'book-title' | 'chapter-num' | 'heading' | 'text' | 'spacer';
  text?: string;
  runs?: StyledRun[];
  indentPx?: number;
  align?: 'left' | 'right' | 'center' | 'justify';
  fontSizePx: number;
  lineHeightPx: number;
  isLastLineOfPara?: boolean;
  verseNumber?: number;
}

export interface StyledRun {
  text: string;
  italic?: boolean;
  bold?: boolean;
  smallCaps?: boolean;
  redLetter?: boolean;
  superscript?: boolean;
  highlightWash?: string;
  highlightUnderline?: string;
  isVerseNum?: boolean;
}

export interface CodexPageData {
  pageIndex: number;
  bookName: string;
  bookShortName: string;
  chapterNumber: number;
  firstVerse: number | null;
  lastVerse: number | null;
  lines: CodexPageLine[];
}

export const PAGE_TEX_W = 1024;
export const PAGE_TEX_H = 1360;

interface CharStyle {
  italic: boolean;
  bold: boolean;
  smallCaps: boolean;
  redLetter: boolean;
  highlightWash?: string;
  highlightUnderline?: string;
}

function buildBlockRuns(
  bookContent: BookContent,
  block: BlockEntity,
  settings: ReaderSettings,
  palette: BsbPalette,
  chapterHighlights: HighlightItem[],
): StyledRun[] {
  const text = block.text;
  if (!text) return [];
  const len = text.length;
  const styles: CharStyle[] = Array.from({ length: len }, () => ({
    italic: false,
    bold: false,
    smallCaps: false,
    redLetter: false,
  }));

  const spans = bookContent.spansByBlock.get(block.id) ?? [];
  for (const sp of spans) {
    const s = Math.max(0, Math.min(sp.startChar, len));
    const e = Math.max(s, Math.min(sp.endChar, len));
    for (let i = s; i < e; i++) {
      if (sp.style === 'wj' && settings.redLetterEnabled) styles[i].redLetter = true;
      else if (sp.style === 'nd') styles[i].smallCaps = true;
      else if (sp.style === 'add' || sp.style === 'qs' || sp.style === 'it' || sp.style === 'tl') {
        styles[i].italic = true;
      } else if (sp.style === 'bd') styles[i].bold = true;
    }
  }

  const segs = bookContent.segmentsByBlock.get(block.id) ?? [];
  const verseStartAtChar = new Map<number, number>();
  for (const seg of segs) {
    if (seg.segmentIndex === 0 && seg.startChar >= 0 && seg.startChar <= len) {
      verseStartAtChar.set(seg.startChar, seg.verseNumber);
    }
    if (chapterHighlights.length > 0) {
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
          if (hl.styleKey === 'UNDERLINE') styles[i].highlightUnderline = pigment.pen;
          else styles[i].highlightWash = pigment.wash;
        }
      }
    }
  }

  const runs: StyledRun[] = [];
  let curStart = 0;
  const flush = (end: number) => {
    if (end <= curStart) return;
    const st = styles[curStart];
    runs.push({
      text: text.slice(curStart, end),
      italic: st.italic,
      bold: st.bold,
      smallCaps: st.smallCaps,
      redLetter: st.redLetter,
      highlightWash: st.highlightWash,
      highlightUnderline: st.highlightUnderline,
    });
  };

  for (let i = 0; i < len; i++) {
    const vNum = settings.showVerseNumbers ? verseStartAtChar.get(i) : undefined;
    if (vNum !== undefined) {
      flush(i);
      runs.push({ text: `${vNum} `, superscript: true, isVerseNum: true });
      curStart = i;
    } else if (i > curStart) {
      const a = styles[i - 1];
      const b = styles[i];
      if (
        a.italic !== b.italic ||
        a.bold !== b.bold ||
        a.smallCaps !== b.smallCaps ||
        a.redLetter !== b.redLetter ||
        a.highlightWash !== b.highlightWash ||
        a.highlightUnderline !== b.highlightUnderline
      ) {
        flush(i);
        curStart = i;
      }
    }
  }
  flush(len);
  return runs;
}

function measureFont(
  font: FontMeta,
  sizePx: number,
  run?: StyledRun,
): string {
  const style = run?.italic ? 'italic' : 'normal';
  const weight = run?.bold ? '600' : '400';
  const sz = run?.superscript ? Math.round(sizePx * 0.62) : run?.smallCaps ? Math.round(sizePx * 0.84) : sizePx;
  return `${style} ${weight} ${sz}px ${font.cssFamily}`;
}

interface WordChunk {
  text: string;
  run: StyledRun;
  width: number;
  isSpace: boolean;
}

function wrapRunsToLines(
  ctx: CanvasRenderingContext2D,
  runs: StyledRun[],
  maxWidth: number,
  font: FontMeta,
  fontSizePx: number,
): StyledRun[][] {
  const chunks: WordChunk[] = [];
  for (const run of runs) {
    const display = run.smallCaps ? run.text.toUpperCase() : run.text;
    ctx.font = measureFont(font, fontSizePx, run);
    if (run.isVerseNum) {
      chunks.push({ text: display, run, width: ctx.measureText(display).width, isSpace: false });
      continue;
    }
    const tokens = display.split(/(\s+)/);
    for (const tok of tokens) {
      if (!tok) continue;
      chunks.push({
        text: tok,
        run,
        width: ctx.measureText(tok).width,
        isSpace: /^\s+$/.test(tok),
      });
    }
  }

  const lines: StyledRun[][] = [];
  let curLine: WordChunk[] = [];
  let curWidth = 0;

  const commit = () => {
    while (curLine.length > 0 && curLine[curLine.length - 1].isSpace) {
      curLine.pop();
    }
    if (curLine.length === 0) return;
    lines.push(curLine.map((c) => ({ ...c.run, text: c.text })));
    curLine = [];
    curWidth = 0;
  };

  for (const ch of chunks) {
    if (curLine.length === 0 && ch.isSpace) continue;
    if (curWidth + ch.width > maxWidth && curLine.length > 0 && !ch.isSpace) {
      commit();
    }
    curLine.push(ch);
    curWidth += ch.width;
  }
  commit();
  return lines;
}

export function paginateChapterForCodex(
  bookContent: BookContent,
  chapterNumber: number,
  settings: ReaderSettings,
  palette: BsbPalette,
  font: FontMeta,
  highlights: HighlightItem[],
): CodexPageData[] {
  const measureCanvas = document.createElement('canvas');
  measureCanvas.width = PAGE_TEX_W;
  measureCanvas.height = PAGE_TEX_H;
  const ctx = measureCanvas.getContext('2d');
  if (!ctx) return [];

  const scale = 1.62;
  const bodySize = Math.round(Math.max(15, Math.min(28, settings.fontSizeSp)) * scale);
  const lineH = Math.round(bodySize * settings.lineHeightMultiplier);
  const marginX = Math.round(78 + settings.marginScale * 36);
  const topY = 128;
  const bottomY = PAGE_TEX_H - 104;
  const maxContentH = bottomY - topY;
  const baseWidth = PAGE_TEX_W - marginX * 2;

  const chapterHighlights = highlights.filter(
    (h) => h.bookId === bookContent.book.id && h.chapterNumber === chapterNumber,
  );

  const allLines: CodexPageLine[] = [];

  if (chapterNumber === 1) {
    allLines.push({
      kind: 'book-title',
      text: (bookContent.book.mt1 || bookContent.book.name).toUpperCase(),
      fontSizePx: Math.round(bodySize * 1.15),
      lineHeightPx: Math.round(bodySize * 1.9),
      align: 'center',
    });
  }

  allLines.push({
    kind: 'chapter-num',
    text: `${chapterNumber}`,
    fontSizePx: Math.round(bodySize * 2.1),
    lineHeightPx: Math.round(bodySize * 2.45),
    align: 'left',
  });

  const blocks = bookContent.blocksForChapter(chapterNumber);
  for (const block of blocks) {
    if (block.isParallelRef) {
      if (!settings.showSectionHeadings) continue;
      const refSize = Math.round(bodySize * 0.78);
      const refRuns: StyledRun[] = [{ text: block.text, italic: true, bold: false }];
      const wrapped = wrapRunsToLines(ctx, refRuns, baseWidth, font, refSize);
      for (const wLine of wrapped) {
        allLines.push({
          kind: 'heading',
          runs: wLine,
          fontSizePx: refSize,
          lineHeightPx: Math.round(refSize * 1.35),
          align: 'left',
          verseNumber: block.startVerse ?? undefined,
        });
      }
      continue;
    }

    if (block.isHeading) {
      if (!settings.showSectionHeadings) continue;
      const headSize = Math.round(bodySize * 0.92);
      const headRuns: StyledRun[] = [{ text: block.text, italic: true, bold: false }];
      const wrapped = wrapRunsToLines(ctx, headRuns, baseWidth, font, headSize);
      allLines.push({ kind: 'spacer', fontSizePx: headSize, lineHeightPx: Math.round(lineH * 0.55) });
      for (const wLine of wrapped) {
        allLines.push({
          kind: 'heading',
          runs: wLine,
          fontSizePx: headSize,
          lineHeightPx: Math.round(headSize * 1.4),
          align: 'left',
          verseNumber: block.startVerse ?? undefined,
        });
      }
      continue;
    }

    if (block.style === 'b') {
      allLines.push({ kind: 'spacer', fontSizePx: bodySize, lineHeightPx: Math.round(lineH * 0.5) });
      continue;
    }

    const isPoetry = POETRY_STYLES.has(block.style);
    const indentPx =
      block.style === 'q2' || block.style === 'li2'
        ? Math.round(bodySize * 2.4)
        : block.style === 'q1' || block.style === 'li1'
          ? Math.round(bodySize * 1.2)
          : 0;
    const availW = Math.max(220, baseWidth - indentPx);
    const runs = buildBlockRuns(bookContent, block, settings, palette, chapterHighlights);
    if (runs.length === 0) continue;

    const wrapped = wrapRunsToLines(ctx, runs, availW, font, bodySize);
    wrapped.forEach((wLine, idx) => {
      const isLast = idx === wrapped.length - 1;
      allLines.push({
        kind: 'text',
        runs: wLine,
        indentPx,
        align:
          block.style === 'qr'
            ? 'right'
            : !isPoetry && settings.justifyText && !isLast
              ? 'justify'
              : 'left',
        fontSizePx: bodySize,
        lineHeightPx: lineH,
        isLastLineOfPara: isLast,
        verseNumber: idx === 0 ? (block.startVerse ?? undefined) : (block.endVerse ?? block.startVerse ?? undefined),
      });
    });

    if (!isPoetry) {
      allLines.push({ kind: 'spacer', fontSizePx: bodySize, lineHeightPx: Math.round(lineH * 0.36) });
    }
  }

  const pages: CodexPageData[] = [];
  let curLines: CodexPageLine[] = [];
  let curY = 0;

  const pushPage = () => {
    let firstV: number | null = null;
    let lastV: number | null = null;
    for (const l of curLines) {
      if (l.verseNumber != null) {
        if (firstV == null) firstV = l.verseNumber;
        lastV = l.verseNumber;
      }
    }
    pages.push({
      pageIndex: pages.length,
      bookName: bookContent.book.name,
      bookShortName: bookContent.book.shortName,
      chapterNumber,
      firstVerse: firstV,
      lastVerse: lastV,
      lines: curLines,
    });
    curLines = [];
    curY = 0;
  };

  for (const line of allLines) {
    if (curLines.length === 0 && line.kind === 'spacer') continue;
    if (curY + line.lineHeightPx > maxContentH && curLines.length > 0) {
      pushPage();
      if (line.kind === 'spacer') continue;
    }
    curLines.push(line);
    curY += line.lineHeightPx;
  }
  if (curLines.length > 0) pushPage();

  if (pages.length === 0) {
    pages.push({
      pageIndex: 0,
      bookName: bookContent.book.name,
      bookShortName: bookContent.book.shortName,
      chapterNumber,
      firstVerse: 1,
      lastVerse: 1,
      lines: [],
    });
  }

  return pages;
}

export function renderCodexPageCanvas(
  page: CodexPageData | null,
  side: 'left' | 'right',
  palette: BsbPalette,
  font: FontMeta,
  settings: ReaderSettings,
  totalPages: number,
): HTMLCanvasElement {
  const canvas = document.createElement('canvas');
  canvas.width = PAGE_TEX_W;
  canvas.height = PAGE_TEX_H;
  const ctx = canvas.getContext('2d');
  if (!ctx) return canvas;

  // Base archival paper fill
  ctx.fillStyle = palette.paper;
  ctx.fillRect(0, 0, PAGE_TEX_W, PAGE_TEX_H);

  // Subtle tactile paper fiber grain (deterministic, gentle)
  ctx.save();
  ctx.globalAlpha = palette.isDark ? 0.025 : 0.035;
  ctx.fillStyle = palette.ink;
  let seed = (page?.pageIndex ?? 7) * 9301 + (side === 'left' ? 49297 : 1337);
  for (let i = 0; i < 950; i++) {
    seed = (seed * 16807) % 2147483647;
    const x = seed % PAGE_TEX_W;
    seed = (seed * 16807) % 2147483647;
    const y = seed % PAGE_TEX_H;
    ctx.fillRect(x, y, 2, 1);
  }
  ctx.restore();

  // Gutter shading gradient (inner edge near spine)
  const gutterW = 140;
  const gutterGrad =
    side === 'left'
      ? ctx.createLinearGradient(PAGE_TEX_W - gutterW, 0, PAGE_TEX_W, 0)
      : ctx.createLinearGradient(0, 0, gutterW, 0);
  if (side === 'left') {
    gutterGrad.addColorStop(0, 'rgba(0,0,0,0)');
    gutterGrad.addColorStop(0.65, palette.isDark ? 'rgba(0,0,0,0.22)' : 'rgba(42,30,18,0.06)');
    gutterGrad.addColorStop(1, palette.isDark ? 'rgba(0,0,0,0.52)' : 'rgba(35,24,14,0.18)');
    ctx.fillStyle = gutterGrad;
    ctx.fillRect(PAGE_TEX_W - gutterW, 0, gutterW, PAGE_TEX_H);
  } else {
    gutterGrad.addColorStop(0, palette.isDark ? 'rgba(0,0,0,0.52)' : 'rgba(35,24,14,0.18)');
    gutterGrad.addColorStop(0.35, palette.isDark ? 'rgba(0,0,0,0.22)' : 'rgba(42,30,18,0.06)');
    gutterGrad.addColorStop(1, 'rgba(0,0,0,0)');
    ctx.fillStyle = gutterGrad;
    ctx.fillRect(0, 0, gutterW, PAGE_TEX_H);
  }

  // Subtle outer page border hairline
  ctx.strokeStyle = palette.hairline;
  ctx.lineWidth = 1;
  ctx.globalAlpha = 0.45;
  ctx.strokeRect(10, 10, PAGE_TEX_W - 20, PAGE_TEX_H - 20);
  ctx.globalAlpha = 1;

  if (!page) {
    // End-of-chapter colophon ornament on blank verso/recto
    ctx.fillStyle = palette.inkMuted;
    ctx.font = `italic 400 22px ${font.cssFamily}`;
    ctx.textAlign = 'center';
    ctx.fillText('—  ✦  —', PAGE_TEX_W / 2, PAGE_TEX_H / 2);
    return canvas;
  }

  const marginX = Math.round(78 + settings.marginScale * 36);
  const innerBias = side === 'left' ? -14 : 14;
  const leftX = marginX + innerBias;
  const contentW = PAGE_TEX_W - marginX * 2;

  // Running header
  ctx.fillStyle = palette.inkMuted;
  ctx.font = `500 18px ${font.cssFamily}`;
  ctx.textBaseline = 'alphabetic';
  if (side === 'left') {
    ctx.textAlign = 'left';
    ctx.fillText(page.bookName.toUpperCase(), leftX, 74);
  } else {
    ctx.textAlign = 'right';
    const rangeStr =
      page.firstVerse != null && page.lastVerse != null
        ? `${page.bookShortName} ${page.chapterNumber}:${page.firstVerse}${page.lastVerse > page.firstVerse ? `–${page.lastVerse}` : ''}`
        : `${page.bookShortName} ${page.chapterNumber}`;
    ctx.fillText(rangeStr.toUpperCase(), leftX + contentW, 74);
  }

  // Thin editorial rule under header
  ctx.strokeStyle = palette.hairline;
  ctx.lineWidth = 1;
  ctx.beginPath();
  ctx.moveTo(leftX, 90);
  ctx.lineTo(leftX + contentW, 90);
  ctx.stroke();

  // Render typeset lines
  let y = 132;
  for (const line of page.lines) {
    if (line.kind === 'spacer') {
      y += line.lineHeightPx;
      continue;
    }

    if (line.kind === 'book-title' && line.text) {
      ctx.fillStyle = palette.ink;
      ctx.font = `600 ${line.fontSizePx}px ${font.cssFamily}`;
      ctx.textAlign = 'center';
      ctx.fillText(line.text, leftX + contentW / 2, y + line.fontSizePx);
      ctx.strokeStyle = palette.accent;
      ctx.lineWidth = 1.5;
      ctx.beginPath();
      ctx.moveTo(leftX + contentW * 0.38, y + line.fontSizePx + 16);
      ctx.lineTo(leftX + contentW * 0.62, y + line.fontSizePx + 16);
      ctx.stroke();
      y += line.lineHeightPx;
      continue;
    }

    if (line.kind === 'chapter-num' && line.text) {
      ctx.fillStyle = palette.accent;
      ctx.font = `400 ${line.fontSizePx}px ${font.cssFamily}`;
      ctx.textAlign = 'left';
      ctx.fillText(line.text, leftX, y + line.fontSizePx * 0.88);
      y += line.lineHeightPx;
      continue;
    }

    if (line.runs && line.runs.length > 0) {
      const baseX = leftX + (line.indentPx ?? 0);
      const lineW = contentW - (line.indentPx ?? 0);
      const baselineY = y + line.fontSizePx;

      // Measure total width for right / justify alignment
      let totalW = 0;
      let spaceCount = 0;
      const runWidths = line.runs.map((r) => {
        ctx.font = measureFont(font, line.fontSizePx, r);
        const w = ctx.measureText(r.text).width;
        totalW += w;
        if (/^\s+$/.test(r.text)) spaceCount++;
        return w;
      });

      const extraPerSpace =
        line.align === 'justify' && spaceCount > 0 && totalW < lineW && lineW - totalW < lineW * 0.28
          ? (lineW - totalW) / spaceCount
          : 0;

      let cursorX = line.align === 'right' ? baseX + Math.max(0, lineW - totalW) : baseX;

      line.runs.forEach((r, idx) => {
        const w = runWidths[idx] + (/^\s+$/.test(r.text) ? extraPerSpace : 0);
        if (r.highlightWash) {
          ctx.fillStyle = r.highlightWash;
          ctx.fillRect(cursorX, baselineY - line.fontSizePx * 0.88, w, line.fontSizePx * 1.16);
        }
        if (r.highlightUnderline) {
          ctx.strokeStyle = r.highlightUnderline;
          ctx.lineWidth = 2.5;
          ctx.beginPath();
          ctx.moveTo(cursorX, baselineY + 5);
          ctx.lineTo(cursorX + w, baselineY + 5);
          ctx.stroke();
        }

        ctx.font = measureFont(font, line.fontSizePx, r);
        ctx.textAlign = 'left';
        if (line.kind === 'heading') {
          ctx.fillStyle = palette.inkSecondary;
        } else if (r.isVerseNum) {
          ctx.fillStyle = palette.inkMuted;
        } else if (r.redLetter) {
          ctx.fillStyle = palette.accent;
        } else {
          ctx.fillStyle = palette.ink;
        }

        const drawY = r.superscript ? baselineY - line.fontSizePx * 0.34 : baselineY;
        ctx.fillText(r.text, cursorX, drawY);
        cursorX += w;
      });

      y += line.lineHeightPx;
    }
  }

  // Footer folio
  ctx.fillStyle = palette.inkMuted;
  ctx.font = `400 17px ${font.cssFamily}`;
  ctx.textAlign = 'center';
  ctx.fillText(`${page.pageIndex + 1} / ${totalPages}`, leftX + contentW / 2, PAGE_TEX_H - 46);

  return canvas;
}
