export interface WordToken {
  wordIndex: number;
  startChar: number;
  endChar: number;
  text: string;
}

const WORD_REGEX = /\S+/g;

export function tokenizeWords(text: string): WordToken[] {
  const result: WordToken[] = [];
  let idx = 0;
  WORD_REGEX.lastIndex = 0;
  let match: RegExpExecArray | null;
  while ((match = WORD_REGEX.exec(text)) !== null) {
    result.push({
      wordIndex: idx++,
      startChar: match.index,
      endChar: match.index + match[0].length,
      text: match[0],
    });
  }
  return result;
}

export function buildWordAnchor(
  text: string,
  startWordIdx: number,
  endWordIdx: number,
): { startWordIdx: number; endWordIdx: number; exactQuote: string } {
  const tokens = tokenizeWords(text);
  if (tokens.length === 0) {
    return { startWordIdx: 0, endWordIdx: 0, exactQuote: '' };
  }
  const sIdx = Math.max(0, Math.min(startWordIdx, tokens.length - 1));
  const eIdx = Math.max(sIdx, Math.min(endWordIdx, tokens.length - 1));
  return {
    startWordIdx: sIdx,
    endWordIdx: eIdx,
    exactQuote: text.slice(tokens[sIdx].startChar, tokens[eIdx].endChar),
  };
}

export function resolveSegmentCharRange(
  segmentText: string,
  segmentWordOffset: number,
  startWordIdx: number,
  endWordIdx: number,
): [number, number] | null {
  if (!segmentText) return null;
  const tokens = tokenizeWords(segmentText);
  if (tokens.length === 0) return null;
  const segFirstWord = segmentWordOffset;
  const segLastWord = segmentWordOffset + tokens.length - 1;
  const ovStart = Math.max(startWordIdx, segFirstWord);
  const ovEnd = Math.min(endWordIdx, segLastWord);
  if (ovStart > ovEnd) return null;
  const localStart = Math.max(0, Math.min(ovStart - segFirstWord, tokens.length - 1));
  const localEnd = Math.max(localStart, Math.min(ovEnd - segFirstWord, tokens.length - 1));
  return [tokens[localStart].startChar, tokens[localEnd].endChar];
}
