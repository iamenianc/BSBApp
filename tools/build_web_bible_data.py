#!/usr/bin/env python3
"""Generate static JSON scripture assets for the BSBApp Compose Multiplatform Web app.

Reads app/src/main/assets/bsb.db.gzip and emits:
  - webApp/src/wasmJsMain/resources/bible/books.json
  - webApp/src/wasmJsMain/resources/bible/books/<bookId>.json (66 files)
  - webApp/src/wasmJsMain/resources/bible/search_verses.json (compact verse corpus)
"""

from __future__ import annotations

import gzip
import json
import os
import sqlite3
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
DB_GZIP = ROOT / "app" / "src" / "main" / "assets" / "bsb.db.gzip"
OUT_DIR = ROOT / "webApp" / "src" / "wasmJsMain" / "resources" / "bible"
BOOKS_DIR = OUT_DIR / "books"


def main() -> None:
    if not DB_GZIP.exists():
        raise FileNotFoundError(f"Missing {DB_GZIP}. Run tools/build_bible_db.py first.")

    OUT_DIR.mkdir(parents=True, exist_ok=True)
    BOOKS_DIR.mkdir(parents=True, exist_ok=True)

    with tempfile.NamedTemporaryFile(delete=False, suffix=".db") as tmp:
        tmp_path = Path(tmp.name)
        with gzip.open(DB_GZIP, "rb") as gz:
            tmp.write(gz.read())

    try:
        conn = sqlite3.connect(str(tmp_path))
        conn.row_factory = sqlite3.Row

        books = []
        for r in conn.execute("SELECT * FROM books ORDER BY protestant_order ASC"):
            books.append({
                "id": r["id"],
                "code": r["code"],
                "name": r["name"],
                "shortName": r["short_name"],
                "toc1": r["toc1"],
                "toc2": r["toc2"],
                "toc3": r["toc3"],
                "mt1": r["mt1"],
                "mt2": r["mt2"],
                "testament": r["testament"],
                "genre": r["genre"],
                "protestantOrder": r["protestant_order"],
                "tanakhOrder": r["tanakh_order"],
                "tanakhSection": r["tanakh_section"],
                "chapterCount": r["chapter_count"],
                "verseCount": r["verse_count"],
            })

        (OUT_DIR / "books.json").write_text(
            json.dumps(books, ensure_ascii=False, separators=(",", ":")),
            encoding="utf-8",
        )

        for book in books:
            bid = book["id"]
            chapters = [
                {
                    "id": r["id"],
                    "bookId": r["book_id"],
                    "chapterNumber": r["chapter_number"],
                    "verseCount": r["verse_count"],
                    "continuesFromPrev": r["continues_from_prev"],
                    "firstBlockId": r["first_block_id"],
                }
                for r in conn.execute(
                    "SELECT * FROM chapters WHERE book_id = ? ORDER BY chapter_number ASC",
                    (bid,),
                )
            ]

            blocks = [
                {
                    "id": r["id"],
                    "bookId": r["book_id"],
                    "chapterNumber": r["chapter_number"],
                    "blockIndex": r["block_index"],
                    "style": r["style"],
                    "text": r["text"],
                    "startVerse": r["start_verse"],
                    "endVerse": r["end_verse"],
                    "continuesFromPrevChapter": r["continues_from_prev_chapter"],
                    "isHeading": r["is_heading"],
                    "isParallelRef": r["is_parallel_ref"],
                    "hasFootnotes": r["has_footnotes"],
                    "hasCrossRefs": r["has_cross_refs"],
                }
                for r in conn.execute(
                    "SELECT * FROM blocks WHERE book_id = ? ORDER BY chapter_number ASC, block_index ASC",
                    (bid,),
                )
            ]

            segments = [
                {
                    "id": r["id"],
                    "bookId": r["book_id"],
                    "chapterNumber": r["chapter_number"],
                    "verseNumber": r["verse_number"],
                    "blockId": r["block_id"],
                    "segmentIndex": r["segment_index"],
                    "startChar": r["start_char"],
                    "endChar": r["end_char"],
                }
                for r in conn.execute(
                    "SELECT * FROM verse_segments WHERE book_id = ? ORDER BY block_id ASC, start_char ASC",
                    (bid,),
                )
            ]

            spans = [
                {
                    "id": r["id"],
                    "blockId": r["block_id"],
                    "verseNumber": r["verse_number"],
                    "startChar": r["start_char"],
                    "endChar": r["end_char"],
                    "style": r["style"],
                }
                for r in conn.execute(
                    """
                    SELECT s.* FROM inline_spans s
                    JOIN blocks b ON b.id = s.block_id
                    WHERE b.book_id = ?
                    ORDER BY s.block_id ASC, s.start_char ASC
                    """,
                    (bid,),
                )
            ]

            footnotes = [
                {
                    "id": r["id"],
                    "bookId": r["book_id"],
                    "chapterNumber": r["chapter_number"],
                    "verseNumber": r["verse_number"],
                    "blockId": r["block_id"],
                    "anchorChar": r["anchor_char"],
                    "caller": r["caller"],
                    "refLabel": r["ref_label"],
                    "bodyPlain": r["body_plain"],
                    "bodySpansJson": r["body_spans_json"],
                    "omittedVerseNumber": r["omitted_verse_number"],
                }
                for r in conn.execute(
                    "SELECT * FROM footnotes WHERE book_id = ? ORDER BY block_id ASC, anchor_char ASC",
                    (bid,),
                )
            ]

            cross_refs = [
                {
                    "id": r["id"],
                    "sourceBookId": r["source_book_id"],
                    "sourceChapter": r["source_chapter"],
                    "sourceVerse": r["source_verse"],
                    "sourceBlockId": r["source_block_id"],
                    "sourceType": r["source_type"],
                    "footnoteId": r["footnote_id"],
                    "displayText": r["display_text"],
                    "rawLoc": r["raw_loc"],
                    "targetBookId": r["target_book_id"],
                    "targetStartChapter": r["target_start_chapter"],
                    "targetStartVerse": r["target_start_verse"],
                    "targetEndChapter": r["target_end_chapter"],
                    "targetEndVerse": r["target_end_verse"],
                }
                for r in conn.execute(
                    "SELECT * FROM cross_refs WHERE source_book_id = ? ORDER BY source_block_id ASC, id ASC",
                    (bid,),
                )
            ]

            omitted_verses = [
                {
                    "id": r["id"],
                    "bookId": r["book_id"],
                    "chapterNumber": r["chapter_number"],
                    "verseNumber": r["verse_number"],
                    "anchorVerse": r["anchor_verse"],
                    "footnoteId": r["footnote_id"],
                }
                for r in conn.execute(
                    "SELECT * FROM omitted_verses WHERE book_id = ? ORDER BY chapter_number ASC, verse_number ASC",
                    (bid,),
                )
            ]

            bundle = {
                "book": book,
                "chapters": chapters,
                "blocks": blocks,
                "segments": segments,
                "spans": spans,
                "footnotes": footnotes,
                "crossRefs": cross_refs,
                "omittedVerses": omitted_verses,
            }
            (BOOKS_DIR / f"{bid}.json").write_text(
                json.dumps(bundle, ensure_ascii=False, separators=(",", ":")),
                encoding="utf-8",
            )

        # Compact search corpus: list of [bookId, chapter, verse, firstBlockId, text]
        search_rows = [
            {
                "b": r["book_id"],
                "c": r["chapter_number"],
                "v": r["verse_number"],
                "k": r["first_block_id"],
                "t": r["text"],
            }
            for r in conn.execute(
                "SELECT book_id, chapter_number, verse_number, first_block_id, text FROM verses ORDER BY id ASC"
            )
        ]
        (OUT_DIR / "search_verses.json").write_text(
            json.dumps(search_rows, ensure_ascii=False, separators=(",", ":")),
            encoding="utf-8",
        )

        conn.close()
        print(f"Generated web scripture data: {len(books)} books, {len(search_rows)} verses -> {OUT_DIR}")
    finally:
        if tmp_path.exists():
            os.unlink(tmp_path)


if __name__ == "__main__":
    main()
