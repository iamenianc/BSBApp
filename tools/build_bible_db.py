#!/usr/bin/env python3
"""Build-time USX 3.1 -> SQLite (bsb.db) compiler for BSBApp.

Reads bsb_usx.zip (66 USX 3.1 files for the Berean Standard Bible),
normalizes structure for book-craft rendering and Room + BundledSQLiteDriver
consumption, and builds FTS5 full-text indices (verse-level and overlapping
multi-verse window level) with unicode61 remove_diacritics 2 tokenization.
"""

from __future__ import annotations

import gzip
import hashlib
import json
import os
import re
import shutil
import sqlite3
import sys
import xml.etree.ElementTree as ET
import zipfile
from dataclasses import dataclass, field
from pathlib import Path
from typing import Optional

BSB_DB_VERSION = 2
BSB_EDITION_DATE = "2024 Berean Standard Bible (CC0 Public Domain)"

# Canonical 66 books: (protestant_order, code, display_name, short_name, testament, genre, tanakh_order, tanakh_section)
CANON_BOOKS = [
    (1,  "GEN", "Genesis",         "Gen",    "OT", "Pentateuch",      1,  "Torah"),
    (2,  "EXO", "Exodus",          "Exod",   "OT", "Pentateuch",      2,  "Torah"),
    (3,  "LEV", "Leviticus",       "Lev",    "OT", "Pentateuch",      3,  "Torah"),
    (4,  "NUM", "Numbers",         "Num",    "OT", "Pentateuch",      4,  "Torah"),
    (5,  "DEU", "Deuteronomy",     "Deut",   "OT", "Pentateuch",      5,  "Torah"),
    (6,  "JOS", "Joshua",          "Josh",   "OT", "History",         6,  "Nevi'im"),
    (7,  "JDG", "Judges",          "Judg",   "OT", "History",         7,  "Nevi'im"),
    (8,  "RUT", "Ruth",            "Ruth",   "OT", "History",         31, "Ketuvim"),
    (9,  "1SA", "1 Samuel",        "1 Sam",  "OT", "History",         8,  "Nevi'im"),
    (10, "2SA", "2 Samuel",        "2 Sam",  "OT", "History",         9,  "Nevi'im"),
    (11, "1KI", "1 Kings",         "1 Kgs",  "OT", "History",         10, "Nevi'im"),
    (12, "2KI", "2 Kings",         "2 Kgs",  "OT", "History",         11, "Nevi'im"),
    (13, "1CH", "1 Chronicles",    "1 Chr",  "OT", "History",         38, "Ketuvim"),
    (14, "2CH", "2 Chronicles",    "2 Chr",  "OT", "History",         39, "Ketuvim"),
    (15, "EZR", "Ezra",            "Ezra",   "OT", "History",         36, "Ketuvim"),
    (16, "NEH", "Nehemiah",        "Neh",    "OT", "History",         37, "Ketuvim"),
    (17, "EST", "Esther",          "Esth",   "OT", "History",         34, "Ketuvim"),
    (18, "JOB", "Job",             "Job",    "OT", "Poetry & Wisdom", 29, "Ketuvim"),
    (19, "PSA", "Psalms",          "Ps",     "OT", "Poetry & Wisdom", 27, "Ketuvim"),
    (20, "PRO", "Proverbs",        "Prov",   "OT", "Poetry & Wisdom", 28, "Ketuvim"),
    (21, "ECC", "Ecclesiastes",    "Eccl",   "OT", "Poetry & Wisdom", 33, "Ketuvim"),
    (22, "SNG", "Song of Solomon", "Song",   "OT", "Poetry & Wisdom", 30, "Ketuvim"),
    (23, "ISA", "Isaiah",          "Isa",    "OT", "Major Prophets",  12, "Nevi'im"),
    (24, "JER", "Jeremiah",        "Jer",    "OT", "Major Prophets",  13, "Nevi'im"),
    (25, "LAM", "Lamentations",    "Lam",    "OT", "Major Prophets",  32, "Ketuvim"),
    (26, "EZK", "Ezekiel",         "Ezek",   "OT", "Major Prophets",  14, "Nevi'im"),
    (27, "DAN", "Daniel",          "Dan",    "OT", "Major Prophets",  35, "Ketuvim"),
    (28, "HOS", "Hosea",           "Hos",    "OT", "Minor Prophets",  15, "Nevi'im"),
    (29, "JOL", "Joel",            "Joel",   "OT", "Minor Prophets",  16, "Nevi'im"),
    (30, "AMO", "Amos",            "Amos",   "OT", "Minor Prophets",  17, "Nevi'im"),
    (31, "OBA", "Obadiah",         "Obad",   "OT", "Minor Prophets",  18, "Nevi'im"),
    (32, "JON", "Jonah",           "Jonah",  "OT", "Minor Prophets",  19, "Nevi'im"),
    (33, "MIC", "Micah",           "Mic",    "OT", "Minor Prophets",  20, "Nevi'im"),
    (34, "NAM", "Nahum",           "Nah",    "OT", "Minor Prophets",  21, "Nevi'im"),
    (35, "HAB", "Habakkuk",        "Hab",    "OT", "Minor Prophets",  22, "Nevi'im"),
    (36, "ZEP", "Zephaniah",       "Zeph",   "OT", "Minor Prophets",  23, "Nevi'im"),
    (37, "HAG", "Haggai",          "Hag",    "OT", "Minor Prophets",  24, "Nevi'im"),
    (38, "ZEC", "Zechariah",       "Zech",   "OT", "Minor Prophets",  25, "Nevi'im"),
    (39, "MAL", "Malachi",         "Mal",    "OT", "Minor Prophets",  26, "Nevi'im"),
    (40, "MAT", "Matthew",         "Matt",   "NT", "Gospels",         40, "New Testament"),
    (41, "MRK", "Mark",            "Mark",   "NT", "Gospels",         41, "New Testament"),
    (42, "LUK", "Luke",            "Luke",   "NT", "Gospels",         42, "New Testament"),
    (43, "JHN", "John",            "John",   "NT", "Gospels",         43, "New Testament"),
    (44, "ACT", "Acts",            "Acts",   "NT", "Acts",            44, "New Testament"),
    (45, "ROM", "Romans",          "Rom",    "NT", "Epistles",        45, "New Testament"),
    (46, "1CO", "1 Corinthians",   "1 Cor",  "NT", "Epistles",        46, "New Testament"),
    (47, "2CO", "2 Corinthians",   "2 Cor",  "NT", "Epistles",        47, "New Testament"),
    (48, "GAL", "Galatians",       "Gal",    "NT", "Epistles",        48, "New Testament"),
    (49, "EPH", "Ephesians",       "Eph",    "NT", "Epistles",        49, "New Testament"),
    (50, "PHP", "Philippians",     "Phil",   "NT", "Epistles",        50, "New Testament"),
    (51, "COL", "Colossians",      "Col",    "NT", "Epistles",        51, "New Testament"),
    (52, "1TH", "1 Thessalonians", "1 Thess","NT", "Epistles",        52, "New Testament"),
    (53, "2TH", "2 Thessalonians", "2 Thess","NT", "Epistles",        53, "New Testament"),
    (54, "1TI", "1 Timothy",       "1 Tim",  "NT", "Epistles",        54, "New Testament"),
    (55, "2TI", "2 Timothy",       "2 Tim",  "NT", "Epistles",        55, "New Testament"),
    (56, "TIT", "Titus",           "Titus",  "NT", "Epistles",        56, "New Testament"),
    (57, "PHM", "Philemon",        "Phlm",   "NT", "Epistles",        57, "New Testament"),
    (58, "HEB", "Hebrews",         "Heb",    "NT", "Epistles",        58, "New Testament"),
    (59, "JAS", "James",           "Jas",    "NT", "Epistles",        59, "New Testament"),
    (60, "1PE", "1 Peter",         "1 Pet",  "NT", "Epistles",        60, "New Testament"),
    (61, "2PE", "2 Peter",         "2 Pet",  "NT", "Epistles",        61, "New Testament"),
    (62, "1JN", "1 John",          "1 John", "NT", "Epistles",        62, "New Testament"),
    (63, "2JN", "2 John",          "2 John", "NT", "Epistles",        63, "New Testament"),
    (64, "3JN", "3 John",          "3 John", "NT", "Epistles",        64, "New Testament"),
    (65, "JUD", "Jude",            "Jude",   "NT", "Epistles",        65, "New Testament"),
    (66, "REV", "Revelation",      "Rev",    "NT", "Revelation",      66, "New Testament"),
]

CODE_TO_BOOK_ID = {b[1]: b[0] for b in CANON_BOOKS}
NAME_TO_BOOK_ID = {}
for b in CANON_BOOKS:
    NAME_TO_BOOK_ID[b[2].lower()] = b[0]
    NAME_TO_BOOK_ID[b[3].lower()] = b[0]
    NAME_TO_BOOK_ID[b[1].lower()] = b[0]
NAME_TO_BOOK_ID["psalm"] = 19
NAME_TO_BOOK_ID["song of songs"] = 22

SINGLE_CHAPTER_CODES = {"OBA", "PHM", "2JN", "3JN", "JUD"}

HEADER_PARA_STYLES = {"h", "toc1", "toc2", "toc3", "mt1", "mt2", "mt3", "imt", "ip", "is1"}
HEADING_PARA_STYLES = {"s1", "s2", "s3"}
PROSE_PARA_STYLES = {"p", "m", "mi", "pi", "pmo", "nb"}
POETRY_PARA_STYLES = {"q1", "q2", "q3", "qr", "qa", "qc"}

PUNCT_NORM_TABLE = str.maketrans({
    "\u2018": "'",
    "\u2019": "'",
    "\u201C": '"',
    "\u201D": '"',
    "\u2013": "-",
    "\u2014": "-",
})

DIVINE_NAME_RE = re.compile(r"\b(LORD|GOD)\b")


def normalize_for_fts(text: str) -> str:
    """Normalize typographic punctuation to ASCII per Design Rule 19."""
    return re.sub(r"\s+", " ", text.translate(PUNCT_NORM_TABLE)).strip()


def parse_ref_target(raw_loc: str, display_text: str) -> tuple[Optional[int], Optional[int], Optional[int], Optional[int], Optional[int]]:
    """Parse USX <ref loc="..."> (with fallback to display_text) into canonical coordinates.

    Returns (target_book_id, start_ch, start_v, end_ch, end_v).
    Non-canonical citations (e.g., 1 Enoch, Jasher, 1 Esdras) return all Nones.
    """
    loc = (raw_loc or "").strip()
    disp = (display_text or "").strip()

    # Standard USX: "GEN 5:1-32", "1CH 15:29-16:3", "GEN 5:32"
    m = re.match(r"^([1-3A-Z]{3})\s+(\d+):(\d+)(?:-(\d+):(\d+)|-(\d+))?$", loc)
    if m:
        code = m.group(1)
        bid = CODE_TO_BOOK_ID.get(code)
        if bid is not None:
            sc = int(m.group(2))
            sv = int(m.group(3))
            if m.group(4) and m.group(5):
                ec, ev = int(m.group(4)), int(m.group(5))
            elif m.group(6):
                ec, ev = sc, int(m.group(6))
            else:
                ec, ev = sc, sv
            return bid, sc, sv, ec, ev

    # Single-chapter book in USX: "JUD 3-16", "JUD 18", "2JN 1-3", "OBA 1-14", "PHM 1-3"
    m_sc = re.match(r"^([1-3A-Z]{3})\s+(\d+)(?:-(\d+))?$", loc)
    if m_sc:
        code = m_sc.group(1)
        bid = CODE_TO_BOOK_ID.get(code)
        if bid is not None:
            if code in SINGLE_CHAPTER_CODES:
                sv = int(m_sc.group(2))
                ev = int(m_sc.group(3)) if m_sc.group(3) else sv
                return bid, 1, sv, 1, ev
            else:
                sc = int(m_sc.group(2))
                ec = int(m_sc.group(3)) if m_sc.group(3) else sc
                return bid, sc, 1, ec, 1

    # Fallback: parse canonical display text (e.g. "Song of Solomon 1:1–17", "Genesis 4–9", "Joshua–Malachi")
    disp_norm = disp.replace("\u2013", "-").replace("\u2014", "-").strip()

    # Book Ch:V(-Ch:V | -V)
    m_disp = re.match(r"^([1-3]?\s*[A-Za-z][A-Za-z ]+?)\s+(\d+):(\d+)(?:-(\d+):(\d+)|-(\d+))?$", disp_norm)
    if m_disp:
        bname = re.sub(r"\s+", " ", m_disp.group(1).strip()).lower()
        bid = NAME_TO_BOOK_ID.get(bname)
        if bid is not None:
            sc = int(m_disp.group(2))
            sv = int(m_disp.group(3))
            if m_disp.group(4) and m_disp.group(5):
                ec, ev = int(m_disp.group(4)), int(m_disp.group(5))
            elif m_disp.group(6):
                ec, ev = sc, int(m_disp.group(6))
            else:
                ec, ev = sc, sv
            return bid, sc, sv, ec, ev

    # Book Ch-Ch (e.g., "Genesis 4-9", "Exodus 2-15")
    m_ch = re.match(r"^([1-3]?\s*[A-Za-z][A-Za-z ]+?)\s+(\d+)(?:-(\d+))?$", disp_norm)
    if m_ch:
        bname = re.sub(r"\s+", " ", m_ch.group(1).strip()).lower()
        bid = NAME_TO_BOOK_ID.get(bname)
        if bid is not None:
            sc = int(m_ch.group(2))
            ec = int(m_ch.group(3)) if m_ch.group(3) else sc
            return bid, sc, 1, ec, 1

    # Book-Book (e.g., "Joshua-Malachi") -> land on start book chapter 1 verse 1
    m_bb = re.match(r"^([1-3]?\s*[A-Za-z ]+?)-([1-3]?\s*[A-Za-z ]+?)$", disp_norm)
    if m_bb:
        bname = re.sub(r"\s+", " ", m_bb.group(1).strip()).lower()
        bid = NAME_TO_BOOK_ID.get(bname)
        if bid is not None:
            return bid, 1, 1, 1, 1

    return None, None, None, None, None


@dataclass
class PendingFootnote:
    id: int
    book_id: int
    chapter_number: int
    verse_number: int
    block_id: int
    anchor_char: int
    caller: str
    ref_label: str
    body_plain: str
    body_spans_json: str
    fv_numbers: list[int] = field(default_factory=list)
    omitted_verse_number: Optional[int] = None


def parse_note_element(
    note_el: ET.Element,
    book_id: int,
    chapter_number: int,
    verse_number: int,
    block_id: int,
    anchor_char: int,
    footnote_id: int,
    next_xref_id_ref: list[int],
    cross_refs_out: list[tuple],
) -> PendingFootnote:
    """Parse <note style='f'> preserving fr, ft, fqa, fv and nested <ref>."""
    caller = note_el.attrib.get("caller", "+")
    ref_label = ""
    spans = []
    plain_parts = []
    fv_numbers: list[int] = []

    def append_span(kind: str, text: str, xref_id: Optional[int] = None):
        if not text:
            return
        entry = {"t": kind, "s": text}
        if xref_id is not None:
            entry["refId"] = xref_id
        spans.append(entry)
        plain_parts.append(text)

    def walk_note(el: ET.Element, active_style: str):
        if el.text:
            append_span(active_style, el.text)
        for child in el:
            if child.tag == "char":
                cstyle = child.attrib.get("style", "ft")
                if cstyle == "fr":
                    fr_txt = "".join(child.itertext()).strip()
                    nonlocal ref_label
                    ref_label = fr_txt
                    # Keep fr in metadata; body spans focus on footnote content
                elif cstyle == "fv":
                    fv_txt = "".join(child.itertext()).strip()
                    if fv_txt.isdigit():
                        fv_numbers.append(int(fv_txt))
                    append_span("fv", fv_txt + " ")
                else:
                    walk_note(child, cstyle)
            elif child.tag == "ref":
                loc = child.attrib.get("loc", "")
                rtxt = "".join(child.itertext())
                tb, tsc, tsv, tec, tev = parse_ref_target(loc, rtxt)
                xid = next_xref_id_ref[0]
                next_xref_id_ref[0] += 1
                cross_refs_out.append((
                    xid,
                    book_id,
                    chapter_number,
                    verse_number,
                    block_id,
                    "footnote",
                    footnote_id,
                    rtxt.strip(),
                    loc,
                    tb,
                    tsc,
                    tsv,
                    tec,
                    tev,
                ))
                append_span("ref", rtxt, xref_id=xid)
            else:
                walk_note(child, active_style)
            if child.tail:
                append_span(active_style, child.tail)

    walk_note(note_el, "ft")
    body_plain = re.sub(r"\s+", " ", "".join(plain_parts)).strip()
    return PendingFootnote(
        id=footnote_id,
        book_id=book_id,
        chapter_number=chapter_number,
        verse_number=verse_number,
        block_id=block_id,
        anchor_char=anchor_char,
        caller=caller,
        ref_label=ref_label or f"{chapter_number}:{verse_number}",
        body_plain=body_plain,
        body_spans_json=json.dumps(spans, ensure_ascii=False, separators=(",", ":")),
        fv_numbers=fv_numbers,
    )


def ends_with_sentence_punctuation(text: str) -> bool:
    """Check whether a paragraph ends a complete sentence (Rule 8).

    Detects missing terminal punctuation AND BSB's explicit [’’] chapter-end
    continuation quote markers.
    """
    t = text.strip()
    if not t:
        return True
    # Explicit BSB multi-chapter continuation quote marker
    if t.endswith("[’’]") or t.endswith("['']"):
        return False
    stripped = t.rstrip("”’\"')]} ")
    if not stripped:
        return True
    return stripped[-1] in ".!?"


def create_schema(conn: sqlite3.Connection) -> None:
    cur = conn.cursor()
    cur.executescript(
        """
        PRAGMA page_size = 4096;
        PRAGMA journal_mode = DELETE;
        PRAGMA synchronous = OFF;

        CREATE TABLE db_meta (
            meta_key TEXT PRIMARY KEY NOT NULL,
            meta_value TEXT NOT NULL
        );

        CREATE TABLE books (
            id INTEGER PRIMARY KEY NOT NULL,
            code TEXT NOT NULL,
            name TEXT NOT NULL,
            short_name TEXT NOT NULL,
            toc1 TEXT NOT NULL,
            toc2 TEXT NOT NULL,
            toc3 TEXT NOT NULL,
            mt1 TEXT NOT NULL,
            mt2 TEXT NOT NULL,
            testament TEXT NOT NULL,
            genre TEXT NOT NULL,
            protestant_order INTEGER NOT NULL,
            tanakh_order INTEGER NOT NULL,
            tanakh_section TEXT NOT NULL,
            chapter_count INTEGER NOT NULL,
            verse_count INTEGER NOT NULL
        );
        CREATE UNIQUE INDEX idx_books_code ON books(code);

        CREATE TABLE chapters (
            id INTEGER PRIMARY KEY NOT NULL,
            book_id INTEGER NOT NULL,
            chapter_number INTEGER NOT NULL,
            verse_count INTEGER NOT NULL,
            continues_from_prev INTEGER NOT NULL,
            first_block_id INTEGER NOT NULL
        );
        CREATE INDEX idx_chapters_book ON chapters(book_id, chapter_number);

        CREATE TABLE blocks (
            id INTEGER PRIMARY KEY NOT NULL,
            book_id INTEGER NOT NULL,
            chapter_number INTEGER NOT NULL,
            block_index INTEGER NOT NULL,
            style TEXT NOT NULL,
            text TEXT NOT NULL,
            start_verse INTEGER,
            end_verse INTEGER,
            continues_from_prev_chapter INTEGER NOT NULL,
            is_heading INTEGER NOT NULL,
            is_parallel_ref INTEGER NOT NULL,
            has_footnotes INTEGER NOT NULL,
            has_cross_refs INTEGER NOT NULL
        );
        CREATE INDEX idx_blocks_book_order ON blocks(book_id, block_index);
        CREATE INDEX idx_blocks_book_chapter ON blocks(book_id, chapter_number, block_index);
        CREATE INDEX idx_blocks_headings ON blocks(book_id, is_heading);

        CREATE TABLE verse_segments (
            id INTEGER PRIMARY KEY NOT NULL,
            book_id INTEGER NOT NULL,
            chapter_number INTEGER NOT NULL,
            verse_number INTEGER NOT NULL,
            block_id INTEGER NOT NULL,
            segment_index INTEGER NOT NULL,
            start_char INTEGER NOT NULL,
            end_char INTEGER NOT NULL
        );
        CREATE INDEX idx_vseg_block ON verse_segments(block_id);
        CREATE INDEX idx_vseg_book_ch ON verse_segments(book_id, chapter_number, verse_number);

        CREATE TABLE verses (
            id INTEGER PRIMARY KEY NOT NULL,
            book_id INTEGER NOT NULL,
            chapter_number INTEGER NOT NULL,
            verse_number INTEGER NOT NULL,
            first_block_id INTEGER NOT NULL,
            text TEXT NOT NULL
        );
        CREATE INDEX idx_verses_book_ch ON verses(book_id, chapter_number, verse_number);

        CREATE TABLE omitted_verses (
            id INTEGER PRIMARY KEY NOT NULL,
            book_id INTEGER NOT NULL,
            chapter_number INTEGER NOT NULL,
            verse_number INTEGER NOT NULL,
            anchor_verse INTEGER NOT NULL,
            footnote_id INTEGER NOT NULL
        );
        CREATE INDEX idx_omitted_lookup ON omitted_verses(book_id, chapter_number, verse_number);

        CREATE TABLE inline_spans (
            id INTEGER PRIMARY KEY NOT NULL,
            block_id INTEGER NOT NULL,
            verse_number INTEGER,
            start_char INTEGER NOT NULL,
            end_char INTEGER NOT NULL,
            style TEXT NOT NULL
        );
        CREATE INDEX idx_spans_block ON inline_spans(block_id);

        CREATE TABLE footnotes (
            id INTEGER PRIMARY KEY NOT NULL,
            book_id INTEGER NOT NULL,
            chapter_number INTEGER NOT NULL,
            verse_number INTEGER NOT NULL,
            block_id INTEGER NOT NULL,
            anchor_char INTEGER NOT NULL,
            caller TEXT NOT NULL,
            ref_label TEXT NOT NULL,
            body_plain TEXT NOT NULL,
            body_spans_json TEXT NOT NULL,
            omitted_verse_number INTEGER
        );
        CREATE INDEX idx_footnotes_book_ch ON footnotes(book_id, chapter_number, verse_number);
        CREATE INDEX idx_footnotes_block ON footnotes(block_id);

        CREATE TABLE cross_refs (
            id INTEGER PRIMARY KEY NOT NULL,
            source_book_id INTEGER NOT NULL,
            source_chapter INTEGER NOT NULL,
            source_verse INTEGER NOT NULL,
            source_block_id INTEGER NOT NULL,
            source_type TEXT NOT NULL,
            footnote_id INTEGER,
            display_text TEXT NOT NULL,
            raw_loc TEXT NOT NULL,
            target_book_id INTEGER,
            target_start_chapter INTEGER,
            target_start_verse INTEGER,
            target_end_chapter INTEGER,
            target_end_verse INTEGER
        );
        CREATE INDEX idx_xrefs_source ON cross_refs(source_book_id, source_chapter, source_verse);
        CREATE INDEX idx_xrefs_block ON cross_refs(source_block_id);
        CREATE INDEX idx_xrefs_footnote ON cross_refs(footnote_id);

        CREATE TABLE search_windows (
            id INTEGER PRIMARY KEY NOT NULL,
            book_id INTEGER NOT NULL,
            chapter_number INTEGER NOT NULL,
            start_verse INTEGER NOT NULL,
            end_verse INTEGER NOT NULL,
            first_block_id INTEGER NOT NULL
        );
        CREATE INDEX idx_sw_book_ch ON search_windows(book_id, chapter_number, start_verse);

        CREATE VIRTUAL TABLE verses_fts USING fts5(
            normalized_text,
            content='',
            tokenize="unicode61 remove_diacritics 2"
        );

        CREATE VIRTUAL TABLE search_windows_fts USING fts5(
            normalized_text,
            content='',
            tokenize="unicode61 remove_diacritics 2"
        );
        """
    )


def build_database(zip_path: Path, output_db: Path) -> dict[str, int]:
    if not zip_path.exists():
        raise FileNotFoundError(f"USX archive not found: {zip_path}")

    zip_sha256 = hashlib.sha256(zip_path.read_bytes()).hexdigest()

    output_db.parent.mkdir(parents=True, exist_ok=True)
    tmp_db = output_db.with_suffix(".db.tmp")
    if tmp_db.exists():
        tmp_db.unlink()

    conn = sqlite3.connect(str(tmp_db))
    create_schema(conn)
    cur = conn.cursor()

    next_block_id = 1
    next_vseg_id = 1
    next_span_id = 1
    next_footnote_id = 1
    next_xref_id_ref = [1]
    next_omitted_id = 1
    next_sw_id = 1

    books_rows = []
    chapters_rows = []
    blocks_rows = []
    vseg_rows = []
    verses_rows = []
    verses_fts_rows = []
    omitted_rows = []
    spans_rows = []
    footnotes_list: list[PendingFootnote] = []
    cross_refs_rows = []
    sw_rows = []
    sw_fts_rows = []

    with zipfile.ZipFile(zip_path, "r") as zf:
        for (
            book_id,
            code,
            display_name,
            short_name,
            testament,
            genre,
            tanakh_order,
            tanakh_section,
        ) in CANON_BOOKS:
            usx_name = f"bsb_usx/{code}.usx"
            root = ET.fromstring(zf.read(usx_name))

            headers = {"h": "", "toc1": "", "toc2": "", "toc3": "", "mt1": "", "mt2": ""}
            current_chapter = 0
            current_verse = 0
            block_index_in_book = 0

            # Per-book tracking
            book_blocks_start = len(blocks_rows)
            verse_segment_counts: dict[tuple[int, int], int] = {}
            chapter_first_block: dict[int, int] = {}
            chapter_continues: dict[int, int] = {}
            chapter_verse_nums: dict[int, list[int]] = {}
            # (ch, v) -> list of (block_id, style, text_piece)
            verse_pieces: dict[tuple[int, int], list[tuple[int, str, str]]] = {}
            # (ch, v) -> list of PendingFootnote
            footnotes_by_verse: dict[tuple[int, int], list[PendingFootnote]] = {}

            # Track previous chapter's trailing prose block for Rule 8
            last_content_style: Optional[str] = None
            last_content_text: str = ""
            pending_chapter_continuation = False

            # Pending <para style="r"> parallel refs to attach to the next verse-bearing block
            pending_parallel_refs: list[tuple[str, str]] = []

            for child in root:
                if child.tag == "book":
                    continue

                if child.tag == "chapter":
                    new_ch = int(child.attrib["number"])
                    if current_chapter > 0 and last_content_style in PROSE_PARA_STYLES:
                        continues = 0 if ends_with_sentence_punctuation(last_content_text) else 1
                    else:
                        continues = 0
                    current_chapter = new_ch
                    current_verse = 0
                    chapter_continues[current_chapter] = continues
                    chapter_verse_nums.setdefault(current_chapter, [])
                    pending_chapter_continuation = continues == 1
                    continue

                if child.tag == "table":
                    # Future-proof USX table support (Rule 5)
                    for row_el in child.findall("row"):
                        cells = ["".join(c.itertext()).strip() for c in row_el.findall("cell")]
                        row_text = " | ".join(c for c in cells if c)
                        if not row_text or current_chapter == 0:
                            continue
                        bid = next_block_id
                        next_block_id += 1
                        chapter_first_block.setdefault(current_chapter, bid)
                        blocks_rows.append((
                            bid, book_id, current_chapter, block_index_in_book,
                            "table_row", row_text, current_verse or None, current_verse or None,
                            0, 0, 0, 0, 0
                        ))
                        block_index_in_book += 1
                    continue

                if child.tag != "para":
                    continue

                style = child.attrib.get("style", "p")
                if style in HEADER_PARA_STYLES:
                    txt = "".join(child.itertext()).strip()
                    if style in headers and txt:
                        headers[style] = txt
                    continue

                if current_chapter == 0:
                    continue

                # Parallel reference block <para style="r">
                if style == "r":
                    for ref_el in child.findall("ref"):
                        loc = ref_el.attrib.get("loc", "")
                        rtxt = "".join(ref_el.itertext()).strip()
                        if rtxt:
                            pending_parallel_refs.append((loc, rtxt))
                    # Also record raw block as parallel_ref for structural completeness
                    raw_r_text = "".join(child.itertext()).strip()
                    bid = next_block_id
                    next_block_id += 1
                    chapter_first_block.setdefault(current_chapter, bid)
                    blocks_rows.append((
                        bid, book_id, current_chapter, block_index_in_book,
                        "r", raw_r_text, None, None, 0, 0, 1, 0, 1 if pending_parallel_refs else 0
                    ))
                    block_index_in_book += 1
                    continue

                # Empty stanza break <para style="b" />
                if style == "b":
                    bid = next_block_id
                    next_block_id += 1
                    chapter_first_block.setdefault(current_chapter, bid)
                    blocks_rows.append((
                        bid, book_id, current_chapter, block_index_in_book,
                        "b", "", current_verse or None, current_verse or None,
                        0, 0, 0, 0, 0
                    ))
                    block_index_in_book += 1
                    continue

                # Editorial headings s1 / s2 / s3
                if style in HEADING_PARA_STYLES:
                    htxt = re.sub(r"\s+", " ", "".join(child.itertext())).strip()
                    bid = next_block_id
                    next_block_id += 1
                    chapter_first_block.setdefault(current_chapter, bid)
                    blocks_rows.append((
                        bid, book_id, current_chapter, block_index_in_book,
                        style, htxt, None, None, 0, 1, 0, 0, 0
                    ))
                    block_index_in_book += 1
                    # A new editorial heading resets mid-sentence continuation assumption
                    last_content_style = style
                    last_content_text = ""
                    continue

                # Content paragraphs (p, q1, q2, qr, qa, d, li1, li2, pmo, pc, ms, mr, m, mi, pi, nb)
                bid = next_block_id
                next_block_id += 1
                chapter_first_block.setdefault(current_chapter, bid)

                buf: list[str] = []
                cur_len = 0
                block_verse_segs: list[tuple[int, int, int]] = []  # (vnum, start_char, end_char)
                active_seg_verse: Optional[int] = None
                active_seg_start: int = 0
                block_spans: list[tuple[Optional[int], int, int, str]] = []
                block_footnotes: list[PendingFootnote] = []
                block_has_xrefs = False

                def append_text(s: str):
                    nonlocal cur_len, active_seg_verse, active_seg_start
                    if not s:
                        return
                    # Normalize internal newlines/tabs to single spaces
                    cleaned = re.sub(r"[\r\n\t]+", " ", s)
                    # Collapse leading whitespace at start of block
                    if cur_len == 0:
                        cleaned = cleaned.lstrip()
                        if not cleaned:
                            return
                    # Avoid double spaces when joining across stripped notes/verses
                    if cur_len > 0 and buf and buf[-1].endswith(" ") and cleaned.startswith(" "):
                        cleaned = cleaned.lstrip()
                        if not cleaned:
                            return
                    if active_seg_verse is None and current_verse > 0:
                        active_seg_verse = current_verse
                        active_seg_start = cur_len
                    buf.append(cleaned)
                    cur_len += len(cleaned)

                def close_active_seg():
                    nonlocal active_seg_verse
                    if active_seg_verse is not None:
                        if cur_len > active_seg_start:
                            block_verse_segs.append((active_seg_verse, active_seg_start, cur_len))
                        active_seg_verse = None

                def walk_para(el: ET.Element, inherited_char_style: Optional[str] = None):
                    nonlocal cur_len, current_verse, active_seg_verse, active_seg_start, next_footnote_id, block_has_xrefs

                    if el.text:
                        s_start = cur_len
                        append_text(el.text)
                        if inherited_char_style and cur_len > s_start:
                            block_spans.append((current_verse or None, s_start, cur_len, inherited_char_style))

                    for sub in el:
                        if sub.tag == "verse":
                            close_active_seg()
                            v_str = sub.attrib.get("number", "").strip()
                            # Handle potential verse bridges like "1-2" gracefully
                            v_match = re.match(r"^(\d+)", v_str)
                            if v_match:
                                vnum = int(v_match.group(1))
                                current_verse = vnum
                                chapter_verse_nums[current_chapter].append(vnum)
                                # Ensure a single space separates adjacent verses in the same paragraph
                                if cur_len > 0 and buf and not buf[-1].endswith(" "):
                                    buf.append(" ")
                                    cur_len += 1
                                active_seg_verse = current_verse
                                active_seg_start = cur_len

                        elif sub.tag == "note":
                            fn_id = next_footnote_id
                            next_footnote_id += 1
                            xref_before = len(cross_refs_rows)
                            pfn = parse_note_element(
                                sub,
                                book_id=book_id,
                                chapter_number=current_chapter,
                                verse_number=current_verse or 1,
                                block_id=bid,
                                anchor_char=cur_len,
                                footnote_id=fn_id,
                                next_xref_id_ref=next_xref_id_ref,
                                cross_refs_out=cross_refs_rows,
                            )
                            block_footnotes.append(pfn)
                            footnotes_list.append(pfn)
                            footnotes_by_verse.setdefault((current_chapter, pfn.verse_number), []).append(pfn)
                            if len(cross_refs_rows) > xref_before:
                                block_has_xrefs = True

                        elif sub.tag == "char":
                            cstyle = sub.attrib.get("style", "")
                            # Walk inside char so nested <verse> and <note> inside <char style="wj"> work cleanly!
                            span_style = cstyle if cstyle in ("wj", "add", "tl", "qs", "nd") else inherited_char_style
                            walk_para(sub, inherited_char_style=span_style)

                        elif sub.tag == "ref":
                            # Rare inline ref directly inside para
                            loc = sub.attrib.get("loc", "")
                            rtxt = "".join(sub.itertext())
                            tb, tsc, tsv, tec, tev = parse_ref_target(loc, rtxt)
                            xid = next_xref_id_ref[0]
                            next_xref_id_ref[0] += 1
                            cross_refs_rows.append((
                                xid, book_id, current_chapter, current_verse or 1,
                                bid, "inline", None, rtxt.strip(), loc,
                                tb, tsc, tsv, tec, tev
                            ))
                            block_has_xrefs = True
                            s_start = cur_len
                            append_text(rtxt)
                            if inherited_char_style and cur_len > s_start:
                                block_spans.append((current_verse or None, s_start, cur_len, inherited_char_style))

                        if sub.tail:
                            t_start = cur_len
                            append_text(sub.tail)
                            if inherited_char_style and cur_len > t_start:
                                block_spans.append((current_verse or None, t_start, cur_len, inherited_char_style))

                walk_para(child)
                close_active_seg()

                raw_block_text = "".join(buf)
                block_text = raw_block_text.rstrip()
                final_len = len(block_text)

                # Attach any pending parallel references from preceding <para style="r">
                if pending_parallel_refs and (block_verse_segs or style in ("p", "q1", "q2", "d", "pmo", "li1")):
                    anchor_v = block_verse_segs[0][0] if block_verse_segs else (current_verse or 1)
                    for loc, rtxt in pending_parallel_refs:
                        tb, tsc, tsv, tec, tev = parse_ref_target(loc, rtxt)
                        xid = next_xref_id_ref[0]
                        next_xref_id_ref[0] += 1
                        cross_refs_rows.append((
                            xid, book_id, current_chapter, anchor_v,
                            bid, "parallel", None, rtxt, loc,
                            tb, tsc, tsv, tec, tev
                        ))
                    block_has_xrefs = True
                    pending_parallel_refs.clear()

                # Clamp and save verse segments (segment_index monotonic per verse across blocks!)
                start_v: Optional[int] = None
                end_v: Optional[int] = None
                for vn, sc, ec in block_verse_segs:
                    sc_c = min(sc, final_len)
                    ec_c = min(ec, final_len)
                    # Trim trailing whitespace from segment end
                    while ec_c > sc_c and block_text[ec_c - 1].isspace():
                        ec_c -= 1
                    while sc_c < ec_c and block_text[sc_c].isspace():
                        sc_c += 1
                    if ec_c > sc_c:
                        vkey = (current_chapter, vn)
                        v_seg_idx = verse_segment_counts.get(vkey, 0)
                        verse_segment_counts[vkey] = v_seg_idx + 1
                        vseg_rows.append((next_vseg_id, book_id, current_chapter, vn, bid, v_seg_idx, sc_c, ec_c))
                        next_vseg_id += 1
                        if start_v is None:
                            start_v = vn
                        end_v = vn
                        verse_pieces.setdefault(vkey, []).append((bid, style, block_text[sc_c:ec_c]))

                # Clamp footnote anchor chars
                for pfn in block_footnotes:
                    if pfn.anchor_char > final_len:
                        pfn.anchor_char = final_len

                # Merge contiguous inline spans of identical style and add Divine Name 'nd' spans
                merged_spans: list[tuple[Optional[int], int, int, str]] = []
                for vn, sc, ec, sp_style in block_spans:
                    sc_c = min(sc, final_len)
                    ec_c = min(ec, final_len)
                    if ec_c <= sc_c:
                        continue
                    if merged_spans and merged_spans[-1][3] == sp_style and merged_spans[-1][2] == sc_c:
                        prev = merged_spans[-1]
                        merged_spans[-1] = (prev[0], prev[1], ec_c, sp_style)
                    else:
                        merged_spans.append((vn, sc_c, ec_c, sp_style))

                for vn, sc, ec, sp_style in merged_spans:
                    spans_rows.append((next_span_id, bid, vn, sc, ec, sp_style))
                    next_span_id += 1

                # Tag LORD and GOD Divine Name small-caps ('nd') outside all-caps 'pc' inscriptions
                if style != "pc":
                    for m in DIVINE_NAME_RE.finditer(block_text):
                        # Find matching verse for this offset
                        m_start, m_end = m.start(), m.end()
                        v_for_nd = start_v
                        for vn, sc, ec in block_verse_segs:
                            if sc <= m_start < ec:
                                v_for_nd = vn
                                break
                        spans_rows.append((next_span_id, bid, v_for_nd, m_start, m_end, "nd"))
                        next_span_id += 1

                continues_flag = 0
                if pending_chapter_continuation and style in PROSE_PARA_STYLES:
                    continues_flag = 1
                    pending_chapter_continuation = False
                elif style in ("d", "ms", "mr", "qa", "q1", "q2", "pc", "li1"):
                    pending_chapter_continuation = False

                blocks_rows.append((
                    bid,
                    book_id,
                    current_chapter,
                    block_index_in_book,
                    style,
                    block_text,
                    start_v,
                    end_v,
                    continues_flag,
                    0,
                    0,
                    1 if block_footnotes else 0,
                    1 if block_has_xrefs else 0,
                ))
                block_index_in_book += 1

                if style in PROSE_PARA_STYLES or style in POETRY_PARA_STYLES or style in ("li1", "li2", "pc"):
                    last_content_style = style
                    last_content_text = block_text

            # Backfill start_verse / end_verse on s1/s2/s3 pericope headings from the next verse-bearing block in same chapter
            next_verse_in_ch: dict[int, int] = {}
            for b_idx in range(len(blocks_rows) - 1, book_blocks_start - 1, -1):
                row = blocks_rows[b_idx]
                ch_num = row[2]
                sv = row[6]
                is_hdg = row[9]
                if sv is not None:
                    next_verse_in_ch[ch_num] = sv
                elif is_hdg == 1:
                    resolved_v = next_verse_in_ch.get(ch_num, 1)
                    blocks_rows[b_idx] = (
                        row[0], row[1], row[2], row[3], row[4], row[5],
                        resolved_v, resolved_v,
                        row[8], row[9], row[10], row[11], row[12],
                    )

            # Build per-book chapters, verses, omitted_verses, and overlapping search_windows
            book_verse_count = 0
            for ch_num in sorted(chapter_verse_nums.keys()):
                vnums = chapter_verse_nums[ch_num]
                vset = set(vnums)
                max_v = max(vnums) if vnums else 0
                book_verse_count += len(vnums)

                ch_id = book_id * 1000 + ch_num
                chapters_rows.append((
                    ch_id,
                    book_id,
                    ch_num,
                    len(vnums),
                    chapter_continues.get(ch_num, 0),
                    chapter_first_block.get(ch_num, 0),
                ))

                # Detect omitted traditional verses & bind to exact anchor footnote (Rule 7)
                for candidate_v in range(1, max_v + 1):
                    if candidate_v not in vset:
                        anchor_v = candidate_v - 1
                        while anchor_v > 0 and anchor_v not in vset:
                            anchor_v -= 1
                        matched_fn: Optional[PendingFootnote] = None
                        for fn in footnotes_by_verse.get((ch_num, anchor_v), []):
                            if candidate_v in fn.fv_numbers:
                                matched_fn = fn
                                break
                        if matched_fn is None:
                            # Fallback to any footnote on anchor verse
                            anchor_fns = footnotes_by_verse.get((ch_num, anchor_v), [])
                            if anchor_fns:
                                matched_fn = anchor_fns[-1]
                        if matched_fn is not None:
                            matched_fn.omitted_verse_number = candidate_v
                            omitted_rows.append((
                                next_omitted_id,
                                book_id,
                                ch_num,
                                candidate_v,
                                anchor_v,
                                matched_fn.id,
                            ))
                            next_omitted_id += 1

                # Materialize canonical verse rows for this chapter
                ch_verse_entries: list[tuple[int, int, str]] = []  # (vnum, first_block_id, plain_text)
                for vn in sorted(vset):
                    pieces = verse_pieces.get((ch_num, vn), [])
                    if not pieces:
                        continue
                    first_bid = pieces[0][0]
                    plain_text = " ".join(p[2] for p in pieces if p[2]).strip()
                    # Preserve poetic line breaks in display_text
                    disp_lines = []
                    for idx_p, (_, pstyle, ptxt) in enumerate(pieces):
                        if idx_p == 0:
                            disp_lines.append(ptxt)
                        elif pstyle in ("q1", "q2", "qr", "li1", "li2", "d"):
                            disp_lines.append("\n" + ptxt)
                        else:
                            disp_lines.append(" " + ptxt)
                    display_text = "".join(disp_lines).strip()
                    norm_text = normalize_for_fts(plain_text)

                    vid = book_id * 1_000_000 + ch_num * 1000 + vn
                    verses_rows.append((
                        vid,
                        book_id,
                        ch_num,
                        vn,
                        first_bid,
                        display_text,
                    ))
                    verses_fts_rows.append((vid, norm_text))
                    ch_verse_entries.append((vn, first_bid, plain_text))

                # Build overlapping 2-verse search windows so cross-verse phrase searches never miss (Rule 19)
                for i in range(len(ch_verse_entries)):
                    v1, fb1, t1 = ch_verse_entries[i]
                    if i + 1 < len(ch_verse_entries):
                        v2, _, t2 = ch_verse_entries[i + 1]
                        combined = f"{t1} {t2}"
                        sw_rows.append((
                            next_sw_id,
                            book_id,
                            ch_num,
                            v1,
                            v2,
                            fb1,
                        ))
                        sw_fts_rows.append((next_sw_id, normalize_for_fts(combined)))
                        next_sw_id += 1
                    elif len(ch_verse_entries) == 1:
                        sw_rows.append((
                            next_sw_id,
                            book_id,
                            ch_num,
                            v1,
                            v1,
                            fb1,
                        ))
                        sw_fts_rows.append((next_sw_id, normalize_for_fts(t1)))
                        next_sw_id += 1

            books_rows.append((
                book_id,
                code,
                display_name,
                short_name,
                headers["toc1"] or display_name,
                headers["toc2"] or display_name,
                headers["toc3"] or short_name,
                headers["mt1"],
                headers["mt2"] or display_name,
                testament,
                genre,
                book_id,
                tanakh_order,
                tanakh_section,
                len(chapter_verse_nums),
                book_verse_count,
            ))

    # Insert all rows in bulk
    cur.executemany(
        "INSERT INTO books VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
        books_rows,
    )
    cur.executemany(
        "INSERT INTO chapters VALUES (?,?,?,?,?,?)",
        chapters_rows,
    )
    cur.executemany(
        "INSERT INTO blocks VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)",
        blocks_rows,
    )
    cur.executemany(
        "INSERT INTO verse_segments VALUES (?,?,?,?,?,?,?,?)",
        vseg_rows,
    )
    cur.executemany(
        "INSERT INTO verses VALUES (?,?,?,?,?,?)",
        verses_rows,
    )
    cur.executemany(
        "INSERT INTO omitted_verses VALUES (?,?,?,?,?,?)",
        omitted_rows,
    )
    cur.executemany(
        "INSERT INTO inline_spans VALUES (?,?,?,?,?,?)",
        spans_rows,
    )
    cur.executemany(
        "INSERT INTO footnotes VALUES (?,?,?,?,?,?,?,?,?,?,?)",
        [
            (
                f.id, f.book_id, f.chapter_number, f.verse_number,
                f.block_id, f.anchor_char, f.caller, f.ref_label,
                f.body_plain, f.body_spans_json, f.omitted_verse_number
            )
            for f in footnotes_list
        ],
    )
    cur.executemany(
        "INSERT INTO cross_refs VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
        cross_refs_rows,
    )
    cur.executemany(
        "INSERT INTO search_windows VALUES (?,?,?,?,?,?)",
        sw_rows,
    )

    # Populate and optimize contentless FTS5 inverted indices (compact + zero text duplication)
    cur.executemany(
        "INSERT INTO verses_fts(rowid, normalized_text) VALUES (?,?)",
        verses_fts_rows,
    )
    cur.execute("INSERT INTO verses_fts(verses_fts) VALUES('optimize')")
    cur.executemany(
        "INSERT INTO search_windows_fts(rowid, normalized_text) VALUES (?,?)",
        sw_fts_rows,
    )
    cur.execute("INSERT INTO search_windows_fts(search_windows_fts) VALUES('optimize')")

    stats = {
        "books": len(books_rows),
        "chapters": len(chapters_rows),
        "blocks": len(blocks_rows),
        "verses": len(verses_rows),
        "verse_segments": len(vseg_rows),
        "omitted_verses": len(omitted_rows),
        "inline_spans": len(spans_rows),
        "footnotes": len(footnotes_list),
        "cross_refs": len(cross_refs_rows),
        "search_windows": len(sw_rows),
    }

    meta_rows = [
        ("db_version", str(BSB_DB_VERSION)),
        ("edition_date", BSB_EDITION_DATE),
        ("source_sha256", zip_sha256),
        ("book_count", str(stats["books"])),
        ("chapter_count", str(stats["chapters"])),
        ("verse_count", str(stats["verses"])),
        ("footnote_count", str(stats["footnotes"])),
        ("cross_ref_count", str(stats["cross_refs"])),
    ]
    cur.executemany("INSERT INTO db_meta VALUES (?,?)", meta_rows)

    conn.commit()
    cur.execute("ANALYZE")
    cur.execute("VACUUM")
    conn.close()

    if output_db.exists():
        output_db.unlink()
    tmp_db.replace(output_db)
    return stats


def main() -> int:
    repo_root = Path(__file__).resolve().parent.parent
    zip_path = repo_root / "bsb_usx.zip"
    assets_dir = repo_root / "app" / "src" / "main" / "assets"
    raw_db = assets_dir / "bsb.db"
    gz_db = assets_dir / "bsb.db.gzip"
    stats = build_database(zip_path, raw_db)
    raw_mb = raw_db.stat().st_size / (1024 * 1024)

    # Deterministically gzip bsb.db -> bsb.db.gzip (.gzip prevents Android AAPT2 from stripping/re-inflating .gz!)
    tmp_gz = gz_db.with_suffix(".gzip.tmp")
    with open(raw_db, "rb") as f_in, gzip.GzipFile(filename="bsb.db", mode="wb", fileobj=open(tmp_gz, "wb"), compresslevel=9, mtime=0) as f_out:
        shutil.copyfileobj(f_in, f_out, length=128 * 1024)
    if gz_db.exists():
        gz_db.unlink()
    tmp_gz.replace(gz_db)
    raw_db.unlink()
    legacy_gz = assets_dir / "bsb.db.gz"
    if legacy_gz.exists():
        legacy_gz.unlink()

    gz_mb = gz_db.stat().st_size / (1024 * 1024)
    print(f"Built {gz_db} ({gz_mb:.2f} MB gzipped from {raw_mb:.2f} MB SQLite)")
    for k, v in stats.items():
        print(f"  {k:16s}: {v:,d}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
