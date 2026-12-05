export function verseIdOf(bookId: number, chapter: number, verse: number): number {
  return bookId * 1_000_000 + chapter * 1_000 + verse;
}

export interface BookEntity {
  id: number;
  code: string;
  name: string;
  shortName: string;
  toc1: string;
  toc2: string;
  toc3: string;
  mt1: string;
  mt2: string;
  testament: 'OT' | 'NT' | string;
  genre: string;
  protestantOrder: number;
  tanakhOrder: number;
  tanakhSection: string;
  chapterCount: number;
  verseCount: number;
}

export interface ChapterEntity {
  id: number;
  bookId: number;
  chapterNumber: number;
  verseCount: number;
  continuesFromPrev: number;
  firstBlockId: number;
}

export interface BlockEntity {
  id: number;
  bookId: number;
  chapterNumber: number;
  blockIndex: number;
  style: string;
  text: string;
  startVerse?: number | null;
  endVerse?: number | null;
  continuesFromPrevChapter: number;
  isHeading: number;
  isParallelRef: number;
  hasFootnotes: number;
  hasCrossRefs: number;
}

export interface VerseSegmentEntity {
  id: number;
  bookId: number;
  chapterNumber: number;
  verseNumber: number;
  blockId: number;
  segmentIndex: number;
  startChar: number;
  endChar: number;
}

export interface InlineSpanEntity {
  id: number;
  blockId: number;
  verseNumber?: number | null;
  startChar: number;
  endChar: number;
  style: string;
}

export interface FootnoteSpanItem {
  t: string;
  s: string;
  refId?: number | null;
}

export interface FootnoteEntity {
  id: number;
  bookId: number;
  chapterNumber: number;
  verseNumber: number;
  blockId: number;
  anchorChar: number;
  caller: string;
  refLabel: string;
  bodyPlain: string;
  bodySpansJson: string;
  omittedVerseNumber?: number | null;
}

export interface CrossRefEntity {
  id: number;
  sourceBookId: number;
  sourceChapter: number;
  sourceVerse: number;
  sourceBlockId: number;
  sourceType: string;
  footnoteId?: number | null;
  displayText: string;
  rawLoc: string;
  targetBookId?: number | null;
  targetStartChapter?: number | null;
  targetStartVerse?: number | null;
  targetEndChapter?: number | null;
  targetEndVerse?: number | null;
}

export interface OmittedVerseEntity {
  id: number;
  bookId: number;
  chapterNumber: number;
  verseNumber: number;
  anchorVerse: number;
  footnoteId: number;
}

export interface BookBundle {
  book: BookEntity;
  chapters: ChapterEntity[];
  blocks: BlockEntity[];
  segments: VerseSegmentEntity[];
  spans: InlineSpanEntity[];
  footnotes: FootnoteEntity[];
  crossRefs: CrossRefEntity[];
  omittedVerses: OmittedVerseEntity[];
}

export interface BookSectionItem {
  blockId: number;
  chapterNumber: number;
  verseNumber: number;
  title: string;
}

export interface BookContent {
  book: BookEntity;
  chapters: ChapterEntity[];
  blocks: BlockEntity[];
  segmentsByBlock: Map<number, VerseSegmentEntity[]>;
  spansByBlock: Map<number, InlineSpanEntity[]>;
  footnotesByBlock: Map<number, FootnoteEntity[]>;
  footnotesByVerse: Map<string, FootnoteEntity[]>;
  crossRefsByBlock: Map<number, CrossRefEntity[]>;
  crossRefsByVerse: Map<string, CrossRefEntity[]>;
  omittedByVerse: Map<string, OmittedVerseEntity>;
  firstContentBlockIdByVerse: Map<string, number>;
  lastContentBlockIdByVerse: Map<string, number>;
  segmentWordOffset: Map<string, number>;
  blocksForChapter: (chapter: number) => BlockEntity[];
  verseText: (chapter: number, verse: number) => string;
  wordCountForVerse: (chapter: number, verse: number) => number;
  maxVerseForChapter: (chapter: number) => number;
  extractWordRangeQuote: (
    chapter: number,
    startVerse: number,
    startWordIdx: number,
    endVerse: number,
    endWordIdx: number,
  ) => string;
  wordOffsetForSegment: (seg: VerseSegmentEntity) => number;
}

export interface SearchVerseRow {
  bookId: number;
  chapter: number;
  verse: number;
  firstBlockId: number;
  text: string;
}

export interface SearchResultItem {
  bookId: number;
  bookName: string;
  shortName: string;
  chapterNumber: number;
  verseNumber: number;
  firstBlockId: number;
  text: string;
  referenceLabel: string;
}

export interface CrossRefPreview {
  crossRef: CrossRefEntity;
  targetBookName: string;
  previewText: string;
}

export interface JumpReturnPoint {
  bookId: number;
  bookShortName: string;
  chapterNumber: number;
  verseNumber: number;
  label: string;
}

export type ReadingTheme =
  | 'WARM_CREAM'
  | 'MUTED_STONE'
  | 'SAGE_GREEN'
  | 'SOFT_CHARCOAL'
  | 'DARK_BLUE'
  | 'AMOLED_DARK'
  | 'HIGH_CONTRAST_LIGHT'
  | 'HIGH_CONTRAST_DARK';

export type FontChoice =
  | 'LITERATA'
  | 'EB_GARAMOND'
  | 'SOURCE_SERIF_4'
  | 'SPECTRAL'
  | 'ALEGREYA'
  | 'ATKINSON_HYPERLEGIBLE';

export type ReadingMode = 'PAGINATED' | 'SCROLL';
export type CanonOrder = 'PROTESTANT' | 'TANAKH';
export type CopyFormat = 'WITH_CITATION' | 'PLAIN_PROSE' | 'WITH_VERSE_NUMBERS';
export type ChapterNumeralStyle = 'MARGIN' | 'DROP';
export type SearchScopeFilter = 'ALL' | 'OT' | 'NT' | 'CURRENT_BOOK';
export type HighlightColorKey = 'OCHRE' | 'SAGE' | 'SLATE' | 'ROSE';
export type HighlightStyleKey = 'WASH' | 'UNDERLINE' | 'LEFT_BAR';

export type ArchiveTab = 'HIGHLIGHTS' | 'NOTES' | 'BOOKMARKS' | 'HISTORY';
export type TestamentFilter = 'ALL' | 'OT' | 'NT';

export interface LastReadPosition {
  bookId: number;
  bookName: string;
  chapterNumber: number;
  verseNumber: number;
  spreadIndex?: number;
  portraitSide?: 'left' | 'right';
  scrollRatio?: number;
}

export interface ReaderSettings {
  theme: ReadingTheme;
  followSystemTheme: boolean;
  preferredLightTheme: ReadingTheme;
  preferredDarkTheme: ReadingTheme;
  fontChoice: FontChoice;
  fontSizeSp: number;
  lineHeightMultiplier: number;
  marginScale: number;
  windowWidthPercent: number;
  readingMode: ReadingMode;
  redLetterEnabled: boolean;
  justifyText: boolean;
  showVerseNumbers: boolean;
  showSectionHeadings: boolean;
  lastHighlightStyle: HighlightStyleKey;
  canonOrder: CanonOrder;
  copyFormat: CopyFormat;
  chapterNumeralStyle: ChapterNumeralStyle;
  parallaxEnabled: boolean;
  codexZoom: number;
  ambientAtmosphere: boolean;
  pageTurnAnimations: boolean;
  pickerTestamentFilter: TestamentFilter;
  searchScope: SearchScopeFilter;
  archiveTab: ArchiveTab;
  lastRead: LastReadPosition;
}

export interface HighlightItem {
  id: number;
  verseId: number;
  bookId: number;
  bookName: string;
  chapterNumber: number;
  verseNumber: number;
  endVerse: number;
  startWordIdx: number;
  endWordIdx: number;
  colorKey: HighlightColorKey;
  styleKey: HighlightStyleKey;
  snippet: string;
  createdAt: number;
}

export interface MarginNoteItem {
  verseId: number;
  bookId: number;
  bookName: string;
  chapterNumber: number;
  verseNumber: number;
  body: string;
  updatedAt: number;
}

export interface BookmarkItem {
  verseId: number;
  bookId: number;
  bookName: string;
  chapterNumber: number;
  verseNumber: number;
  label: string;
  createdAt: number;
}

export interface ReadingHistoryItem {
  bookId: number;
  bookName: string;
  chapterNumber: number;
  verseNumber: number;
  visitedAt: number;
}

export interface WebUserArchive {
  version: number;
  settings: ReaderSettings;
  highlights: HighlightItem[];
  notes: MarginNoteItem[];
  bookmarks: BookmarkItem[];
  history: ReadingHistoryItem[];
  visitedChaptersByBook: Record<number, number[]>;
}

export interface ActiveTextSelection {
  bookId: number;
  bookName: string;
  bookShortName: string;
  chapterNumber: number;
  startVerse: number;
  endVerse: number;
  startWordIdx: number;
  endWordIdx: number;
  exactQuote: string;
  referenceLabel: string;
  existingHighlightId?: number;
}

export const DEFAULT_SETTINGS: ReaderSettings = {
  theme: 'WARM_CREAM',
  followSystemTheme: false,
  preferredLightTheme: 'WARM_CREAM',
  preferredDarkTheme: 'SOFT_CHARCOAL',
  fontChoice: 'LITERATA',
  fontSizeSp: 19,
  lineHeightMultiplier: 1.62,
  marginScale: 1.0,
  windowWidthPercent: 70,
  readingMode: 'PAGINATED',
  redLetterEnabled: true,
  justifyText: true,
  showVerseNumbers: false,
  showSectionHeadings: false,
  lastHighlightStyle: 'WASH',
  canonOrder: 'PROTESTANT',
  copyFormat: 'WITH_CITATION',
  chapterNumeralStyle: 'MARGIN',
  parallaxEnabled: true,
  codexZoom: 1.0,
  ambientAtmosphere: true,
  pageTurnAnimations: true,
  pickerTestamentFilter: 'ALL',
  searchScope: 'ALL',
  archiveTab: 'HIGHLIGHTS',
  lastRead: {
    bookId: 1,
    bookName: 'Genesis',
    chapterNumber: 1,
    verseNumber: 1,
    spreadIndex: 0,
    portraitSide: 'left',
    scrollRatio: 0,
  },
};

export const DEFAULT_ARCHIVE: WebUserArchive = {
  version: 3,
  settings: DEFAULT_SETTINGS,
  highlights: [],
  notes: [],
  bookmarks: [],
  history: [],
  visitedChaptersByBook: {},
};

export const POETRY_STYLES = new Set(['q1', 'q2', 'qr', 'li1', 'li2']);

export function verseKey(chapter: number, verse: number): string {
  return `${chapter}:${verse}`;
}

export function highlightWordRangeForVerse(
  hl: HighlightItem,
  verse: number,
): [number, number] | null {
  const ev = Math.max(hl.verseNumber, hl.endVerse ?? hl.verseNumber);
  if (verse < hl.verseNumber || verse > ev) return null;
  const s = verse === hl.verseNumber ? hl.startWordIdx : 0;
  const e = verse === ev ? hl.endWordIdx : 100_000;
  return [s, e];
}
