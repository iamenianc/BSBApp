import {
  type BlockEntity,
  type BookBundle,
  type BookContent,
  type BookEntity,
  type BookSectionItem,
  type CanonOrder,
  type CrossRefEntity,
  type CrossRefPreview,
  type FootnoteEntity,
  type InlineSpanEntity,
  type OmittedVerseEntity,
  POETRY_STYLES,
  type SearchResultItem,
  type SearchScopeFilter,
  type SearchVerseRow,
  type VerseSegmentEntity,
  verseKey,
} from './models';
import { buildWordAnchor, tokenizeWords } from './wordAnchor';

const REF_REGEX = /^([1-3]?\s*[A-Za-z. ]+?)\s+(\d+)(?:[:.](\d+))?$/;
const TERM_REGEX = /"([^"]+)"|(\S+)/g;

const BOOK_ALIASES: Record<string, string> = {
  gn: 'GEN', gen: 'GEN', ex: 'EXO', lv: 'LEV', nm: 'NUM', dt: 'DEU',
  ps: 'PSA', psa: 'PSA', psalm: 'PSA', psalms: 'PSA', prv: 'PRO',
  mt: 'MAT', mk: 'MRK', lk: 'LUK', jn: 'JHN', joh: 'JHN',
  rm: 'ROM', '1co': '1CO', '2co': '2CO', '1cor': '1CO', '2cor': '2CO',
  php: 'PHP', phil: 'PHP', rv: 'REV', rev: 'REV',
  'song of songs': 'SNG', sos: 'SNG',
};

function normalizePunctuation(input: string): string {
  return input
    .replace(/\u2018|\u2019/g, "'")
    .replace(/\u201C|\u201D/g, '"')
    .replace(/\u2013|\u2014/g, '-');
}

function extractSearchTerms(normalized: string): string[] {
  const out: string[] = [];
  TERM_REGEX.lastIndex = 0;
  let m: RegExpExecArray | null;
  while ((m = TERM_REGEX.exec(normalized)) !== null) {
    const phrase = (m[1] ?? '').trim();
    const word = (m[2] ?? '').trim().replace(/\*$/, '');
    if (phrase) out.push(phrase);
    else if (word) out.push(word);
  }
  return out;
}

function createBookContent(bundle: BookBundle): BookContent {
  const segmentsByBlock = new Map<number, VerseSegmentEntity[]>();
  for (const s of bundle.segments) {
    const list = segmentsByBlock.get(s.blockId);
    if (list) list.push(s);
    else segmentsByBlock.set(s.blockId, [s]);
  }

  const spansByBlock = new Map<number, InlineSpanEntity[]>();
  for (const s of bundle.spans) {
    const list = spansByBlock.get(s.blockId);
    if (list) list.push(s);
    else spansByBlock.set(s.blockId, [s]);
  }

  const footnotesByBlock = new Map<number, FootnoteEntity[]>();
  const footnotesByVerse = new Map<string, FootnoteEntity[]>();
  for (const f of bundle.footnotes) {
    const bList = footnotesByBlock.get(f.blockId);
    if (bList) bList.push(f);
    else footnotesByBlock.set(f.blockId, [f]);

    const vk = verseKey(f.chapterNumber, f.verseNumber);
    const vList = footnotesByVerse.get(vk);
    if (vList) vList.push(f);
    else footnotesByVerse.set(vk, [f]);
  }

  const crossRefsByBlock = new Map<number, CrossRefEntity[]>();
  const crossRefsByVerse = new Map<string, CrossRefEntity[]>();
  for (const c of bundle.crossRefs) {
    const bList = crossRefsByBlock.get(c.sourceBlockId);
    if (bList) bList.push(c);
    else crossRefsByBlock.set(c.sourceBlockId, [c]);

    const vk = verseKey(c.sourceChapter, c.sourceVerse);
    const vList = crossRefsByVerse.get(vk);
    if (vList) vList.push(c);
    else crossRefsByVerse.set(vk, [c]);
  }

  const omittedByVerse = new Map<string, OmittedVerseEntity>();
  for (const o of bundle.omittedVerses) {
    omittedByVerse.set(verseKey(o.chapterNumber, o.verseNumber), o);
  }

  const blocksByChapter = new Map<number, BlockEntity[]>();
  const firstContentBlockIdByVerse = new Map<string, number>();
  const lastContentBlockIdByVerse = new Map<string, number>();
  for (const b of bundle.blocks) {
    const list = blocksByChapter.get(b.chapterNumber);
    if (list) list.push(b);
    else blocksByChapter.set(b.chapterNumber, [b]);

    if (b.isHeading === 0 && b.isParallelRef === 0 && b.style !== 'b') {
      const segs = segmentsByBlock.get(b.id);
      if (segs && segs.length > 0) {
        for (const seg of segs) {
          const vk = verseKey(b.chapterNumber, seg.verseNumber);
          if (!firstContentBlockIdByVerse.has(vk)) firstContentBlockIdByVerse.set(vk, b.id);
          lastContentBlockIdByVerse.set(vk, b.id);
        }
      } else if (b.startVerse != null) {
        const ev = b.endVerse ?? b.startVerse;
        for (let v = b.startVerse; v <= ev; v++) {
          const vk = verseKey(b.chapterNumber, v);
          if (!firstContentBlockIdByVerse.has(vk)) firstContentBlockIdByVerse.set(vk, b.id);
          lastContentBlockIdByVerse.set(vk, b.id);
        }
      }
    }
  }

  // Compute cumulative whole-verse word offsets across multi-line poetic segments
  const byVerse = new Map<string, Array<{ b: BlockEntity; seg: VerseSegmentEntity }>>();
  for (const b of bundle.blocks) {
    const segs = segmentsByBlock.get(b.id);
    if (!segs) continue;
    for (const seg of segs) {
      const vk = verseKey(seg.chapterNumber, seg.verseNumber);
      const list = byVerse.get(vk);
      if (list) list.push({ b, seg });
      else byVerse.set(vk, [{ b, seg }]);
    }
  }

  const segmentWordOffset = new Map<string, number>();
  for (const list of byVerse.values()) {
    list.sort((a, b) => a.seg.segmentIndex - b.seg.segmentIndex);
    let cumWords = 0;
    for (const { b, seg } of list) {
      segmentWordOffset.set(`${seg.chapterNumber}:${seg.verseNumber}:${seg.segmentIndex}`, cumWords);
      const segText = b.text.slice(
        Math.max(0, Math.min(seg.startChar, b.text.length)),
        Math.max(0, Math.min(seg.endChar, b.text.length)),
      );
      cumWords += tokenizeWords(segText).length;
    }
  }

  const verseText = (chapter: number, verse: number): string => {
    const chBlocks = blocksByChapter.get(chapter) ?? [];
    let out = '';
    let first = true;
    for (const b of chBlocks) {
      const segs = segmentsByBlock.get(b.id);
      if (!segs) continue;
      for (const seg of segs) {
        if (seg.verseNumber === verse) {
          const piece = b.text.slice(
            Math.max(0, Math.min(seg.startChar, b.text.length)),
            Math.max(0, Math.min(seg.endChar, b.text.length)),
          );
          if (!first) out += POETRY_STYLES.has(b.style) ? '\n' : ' ';
          out += piece;
          first = false;
        }
      }
    }
    return out;
  };

  const wordCountForVerse = (chapter: number, verse: number): number =>
    tokenizeWords(verseText(chapter, verse)).length;

  const maxVerseForChapter = (chapter: number): number => {
    const chBlocks = blocksByChapter.get(chapter) ?? [];
    let maxV = 0;
    for (const b of chBlocks) {
      const ev = b.endVerse ?? b.startVerse ?? 0;
      if (ev > maxV) maxV = ev;
    }
    if (maxV > 0) return maxV;
    return Math.max(1, bundle.chapters.find((c) => c.chapterNumber === chapter)?.verseCount ?? 1);
  };

  const extractWordRangeQuote = (
    chapter: number,
    startVerse: number,
    startWordIdx: number,
    endVerse: number,
    endWordIdx: number,
  ): string => {
    if (startVerse === endVerse) {
      return buildWordAnchor(verseText(chapter, startVerse), startWordIdx, endWordIdx).exactQuote;
    }
    const parts: string[] = [];
    for (let v = startVerse; v <= endVerse; v++) {
      const vText = verseText(chapter, v);
      const tokens = tokenizeWords(vText);
      if (tokens.length === 0) continue;
      const s = v === startVerse ? Math.max(0, Math.min(startWordIdx, tokens.length - 1)) : 0;
      const e = v === endVerse ? Math.max(s, Math.min(endWordIdx, tokens.length - 1)) : tokens.length - 1;
      parts.push(vText.slice(tokens[s].startChar, tokens[e].endChar));
    }
    return parts.join(' ');
  };

  return {
    book: bundle.book,
    chapters: bundle.chapters,
    blocks: bundle.blocks,
    segmentsByBlock,
    spansByBlock,
    footnotesByBlock,
    footnotesByVerse,
    crossRefsByBlock,
    crossRefsByVerse,
    omittedByVerse,
    firstContentBlockIdByVerse,
    lastContentBlockIdByVerse,
    segmentWordOffset,
    blocksForChapter: (ch) => blocksByChapter.get(ch) ?? [],
    verseText,
    wordCountForVerse,
    maxVerseForChapter,
    extractWordRangeQuote,
    wordOffsetForSegment: (seg) =>
      segmentWordOffset.get(`${seg.chapterNumber}:${seg.verseNumber}:${seg.segmentIndex}`) ?? 0,
  };
}

class BibleRepository {
  private booksCache: BookEntity[] | null = null;
  private bookContentCache = new Map<number, BookContent>();
  private searchCorpusCache: SearchVerseRow[] | null = null;

  async getBooks(order: CanonOrder = 'PROTESTANT'): Promise<BookEntity[]> {
    if (!this.booksCache) {
      const res = await fetch('./bible/books.json');
      if (!res.ok) throw new Error(`Failed to load books.json (${res.status})`);
      const parsed = (await res.json()) as BookEntity[];
      this.booksCache = parsed;
    }
    if (order === 'TANAKH') {
      return [...this.booksCache].sort((a, b) => a.tanakhOrder - b.tanakhOrder);
    }
    return this.booksCache;
  }

  async getBookContent(bookId: number): Promise<BookContent> {
    const cached = this.bookContentCache.get(bookId);
    if (cached) return cached;
    const res = await fetch(`./bible/books/${bookId}.json`);
    if (!res.ok) throw new Error(`Failed to load book ${bookId} (${res.status})`);
    const bundle = (await res.json()) as BookBundle;
    const content = createBookContent(bundle);
    this.bookContentCache.set(bookId, content);
    return content;
  }

  async getCrossRefPreviews(crossRefs: CrossRefEntity[], maxVersesPerRef = 4): Promise<CrossRefPreview[]> {
    if (crossRefs.length === 0) return [];
    const books = await this.getBooks();
    const map = new Map(books.map((b) => [b.id, b]));
    const results: CrossRefPreview[] = [];
    for (const xref of crossRefs) {
      if (xref.targetBookId == null || xref.targetStartChapter == null) continue;
      const book = map.get(xref.targetBookId);
      if (!book) continue;
      const startV = xref.targetStartVerse ?? 1;
      const endV = Math.min(xref.targetEndVerse ?? startV, startV + maxVersesPerRef - 1);
      let previewText = '';
      try {
        const target = await this.getBookContent(xref.targetBookId);
        const pieces: string[] = [];
        for (let v = startV; v <= endV; v++) {
          const t = target.verseText(xref.targetStartChapter, v);
          if (t) pieces.push(endV > startV ? `${v} ${t}` : t);
        }
        previewText = pieces.join(' ');
      } catch {
        previewText = '';
      }
      results.push({ crossRef: xref, targetBookName: book.name, previewText });
    }
    return results;
  }

  getBookSections(content: BookContent): BookSectionItem[] {
    const out: BookSectionItem[] = [];
    for (const b of content.blocks) {
      if (b.isHeading === 1 && b.isParallelRef === 0 && b.text.trim()) {
        out.push({
          blockId: b.id,
          chapterNumber: b.chapterNumber,
          verseNumber: b.startVerse ?? 1,
          title: b.text.trim(),
        });
      }
    }
    return out;
  }

  private async getSearchCorpus(): Promise<SearchVerseRow[]> {
    if (this.searchCorpusCache) return this.searchCorpusCache;
    const res = await fetch('./bible/search_verses.tsv');
    if (!res.ok) throw new Error(`Failed to load search corpus (${res.status})`);
    const raw = await res.text();
    const lines = raw.split('\n');
    const rows: SearchVerseRow[] = [];
    for (const line of lines) {
      if (!line) continue;
      const parts = line.split('\t');
      if (parts.length < 5) continue;
      const bookId = Number(parts[0]);
      const chapter = Number(parts[1]);
      const verse = Number(parts[2]);
      const firstBlockId = Number(parts[3]);
      if (Number.isNaN(bookId)) continue;
      rows.push({
        bookId,
        chapter,
        verse,
        firstBlockId,
        text: parts.slice(4).join('\t').replace(/\r$/, ''),
      });
    }
    this.searchCorpusCache = rows;
    return rows;
  }

  async searchDetailed(
    rawQuery: string,
    scope: SearchScopeFilter = 'ALL',
    bookIdFilter?: number,
    options: { caseSensitiveLord?: boolean; genre?: string | null } = {},
    limit = 150,
  ): Promise<{ items: SearchResultItem[]; elapsedMs: number; terms: string[] }> {
    const t0 = performance.now();
    const trimmed = rawQuery.trim();
    if (!trimmed) return { items: [], elapsedMs: 0, terms: [] };

    const books = await this.getBooks();
    const booksMap = new Map(books.map((b) => [b.id, b]));
    const verses = await this.getSearchCorpus();
    const rawTerms = extractSearchTerms(normalizePunctuation(trimmed));
    const lowerTerms = rawTerms.map((t) => t.toLowerCase());
    if (lowerTerms.length === 0) return { items: [], elapsedMs: 0, terms: [] };

    const results: SearchResultItem[] = [];
    for (const row of verses) {
      if (results.length >= limit) break;
      if (scope === 'CURRENT_BOOK' && bookIdFilter != null && row.bookId !== bookIdFilter) continue;
      const book = booksMap.get(row.bookId);
      if (!book) continue;
      if (scope === 'OT' && book.testament !== 'OT') continue;
      if (scope === 'NT' && book.testament !== 'NT') continue;
      if (options.genre && book.genre.toLowerCase() !== options.genre.toLowerCase()) continue;

      const normRaw = normalizePunctuation(row.text);
      const normLower = normRaw.toLowerCase();
      const matched = rawTerms.every((rawTerm, idx) => {
        if (options.caseSensitiveLord && rawTerm === 'LORD') {
          return /\bLORD\b/.test(normRaw);
        }
        return normLower.includes(lowerTerms[idx]);
      });
      if (matched) {
        results.push({
          bookId: row.bookId,
          bookName: book.name,
          shortName: book.shortName,
          chapterNumber: row.chapter,
          verseNumber: row.verse,
          firstBlockId: row.firstBlockId,
          text: row.text,
          referenceLabel: `${book.shortName} ${row.chapter}:${row.verse}`,
        });
      }
    }
    return {
      items: results,
      elapsedMs: Math.max(1, Math.round(performance.now() - t0)),
      terms: rawTerms,
    };
  }

  async search(
    rawQuery: string,
    scope: SearchScopeFilter = 'ALL',
    bookIdFilter?: number,
    limit = 150,
  ): Promise<SearchResultItem[]> {
    const res = await this.searchDetailed(rawQuery, scope, bookIdFilter, {}, limit);
    return res.items;
  }

  async parseReference(input: string): Promise<{ book: BookEntity; chapter: number; verse: number } | null> {
    const trimmed = input.trim();
    if (!trimmed) return null;
    const books = await this.getBooks();
    const match = REF_REGEX.exec(trimmed);
    if (!match) return null;

    const bookPart = match[1].trim().toLowerCase().replace(/\./g, '').replace(/\s+/g, ' ');
    const chapter = Number(match[2]) || 1;
    const verse = Number(match[3]) || 1;

    const aliasCode = BOOK_ALIASES[bookPart];
    const matched =
      (aliasCode ? books.find((b) => b.code === aliasCode) : undefined) ??
      books.find(
        (b) =>
          b.name.toLowerCase() === bookPart ||
          b.shortName.toLowerCase() === bookPart ||
          b.code.toLowerCase() === bookPart ||
          b.name.toLowerCase().replace(/\s+/g, '') === bookPart.replace(/\s+/g, ''),
      ) ??
      books.find(
        (b) =>
          b.name.toLowerCase().startsWith(bookPart) ||
          b.shortName.toLowerCase().startsWith(bookPart),
      );

    if (!matched) return null;
    return {
      book: matched,
      chapter: Math.max(1, Math.min(chapter, matched.chapterCount)),
      verse: Math.max(1, verse),
    };
  }
}

export const bibleRepo = new BibleRepository();
