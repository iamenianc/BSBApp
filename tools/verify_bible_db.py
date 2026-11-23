#!/usr/bin/env python3
"""Comprehensive integrity & FTS5 search verification suite for bsb.db."""

from __future__ import annotations

import gzip
import shutil
import sqlite3
import sys
import tempfile
import time
from pathlib import Path


def assert_eq(label: str, actual, expected):
    if actual != expected:
        raise AssertionError(f"{label}: expected {expected!r}, got {actual!r}")


def main() -> int:
    repo_root = Path(__file__).resolve().parent.parent
    gz_path = repo_root / "app" / "src" / "main" / "assets" / "bsb.db.gzip"
    if not gz_path.exists():
        raise FileNotFoundError(f"Missing gzipped database: {gz_path}")
    raw_uncompressed = repo_root / "app" / "src" / "main" / "assets" / "bsb.db"
    assert not raw_uncompressed.exists(), "Uncompressed bsb.db should not remain in assets alongside bsb.db.gzip"

    with tempfile.TemporaryDirectory() as tmpdir:
        db_path = Path(tmpdir) / "bsb.db"
        with gzip.open(gz_path, "rb") as f_in, open(db_path, "wb") as f_out:
            shutil.copyfileobj(f_in, f_out, length=128 * 1024)
        return verify_sqlite(db_path, gz_path.stat().st_size)


def verify_sqlite(db_path: Path, gz_bytes: int) -> int:
    conn = sqlite3.connect(str(db_path))
    try:
        return _verify_conn(conn, gz_bytes)
    finally:
        conn.close()


def _verify_conn(conn: sqlite3.Connection, gz_bytes: int) -> int:
    cur = conn.cursor()

    # Verify BBCCCVVV verse IDs (Genesis 1:1 = 1001001, Revelation 22:21 = 66022021)
    assert_eq("gen_1_1_id", cur.execute("SELECT id FROM verses WHERE book_id=1 AND chapter_number=1 AND verse_number=1").fetchone()[0], 1001001)
    assert_eq("rev_22_21_id", cur.execute("SELECT id FROM verses WHERE book_id=66 AND chapter_number=22 AND verse_number=21").fetchone()[0], 66022021)

    # 1. Exact corpus counts
    assert_eq("books", cur.execute("SELECT COUNT(*) FROM books").fetchone()[0], 66)
    assert_eq("chapters", cur.execute("SELECT COUNT(*) FROM chapters").fetchone()[0], 1189)
    assert_eq("verses", cur.execute("SELECT COUNT(*) FROM verses").fetchone()[0], 31086)
    assert_eq("footnotes", cur.execute("SELECT COUNT(*) FROM footnotes").fetchone()[0], 4854)
    assert_eq("cross_refs", cur.execute("SELECT COUNT(*) FROM cross_refs").fetchone()[0], 3283)
    assert_eq("omitted_verses", cur.execute("SELECT COUNT(*) FROM omitted_verses").fetchone()[0], 16)

    # 2. Tanakh canonical order integrity (39 unique OT positions 1..39 + 27 NT 40..66)
    tanakh_orders = [r[0] for r in cur.execute("SELECT tanakh_order FROM books ORDER BY tanakh_order")]
    assert_eq("tanakh_order_bijection", tanakh_orders, list(range(1, 67)))
    first_tanakh = cur.execute("SELECT code FROM books ORDER BY tanakh_order LIMIT 5").fetchall()
    assert_eq("torah_books", [r[0] for r in first_tanakh], ["GEN", "EXO", "LEV", "NUM", "DEU"])
    last_ot_tanakh = cur.execute("SELECT code FROM books WHERE testament='OT' ORDER BY tanakh_order DESC LIMIT 1").fetchone()[0]
    assert_eq("last_ot_tanakh", last_ot_tanakh, "2CH")

    # 3. Omitted verse resolution (Rule 7): Matthew 17:21, Acts 8:37, Romans 16:24
    for code, ch, omitted_v, expected_anchor in [("MAT", 17, 21, 20), ("ACT", 8, 37, 36), ("ROM", 16, 24, 23)]:
        row = cur.execute(
            """
            SELECT o.anchor_verse, f.body_plain
            FROM omitted_verses o
            JOIN books b ON b.id = o.book_id
            JOIN footnotes f ON f.id = o.footnote_id
            WHERE b.code = ? AND o.chapter_number = ? AND o.verse_number = ?
            """,
            (code, ch, omitted_v),
        ).fetchone()
        assert row is not None, f"Missing omitted verse mapping for {code} {ch}:{omitted_v}"
        assert_eq(f"anchor_{code}_{ch}_{omitted_v}", row[0], expected_anchor)
        assert len(row[1]) > 15, f"Footnote body too short for {code} {ch}:{omitted_v}"

    # 4. Psalm 119 Hebrew acrostics (22 Hebrew letters) & Psalm Book I-V divisions
    qa_count = cur.execute("SELECT COUNT(*) FROM blocks WHERE style='qa'").fetchone()[0]
    assert_eq("psalm_119_qa_blocks", qa_count, 44)
    hebrew_letters = cur.execute(
        "SELECT text FROM blocks WHERE style='qa' AND UNICODE(text) BETWEEN 1488 AND 1514"
    ).fetchall()
    assert_eq("psalm_119_hebrew_letters", len(hebrew_letters), 22)
    ms_count = cur.execute("SELECT COUNT(*) FROM blocks WHERE style='ms'").fetchone()[0]
    assert_eq("psalm_book_divisions", ms_count, 5)

    # 5. Inline spans: wj (Words of Jesus) and nd (Divine Name LORD/GOD)
    wj_count = cur.execute("SELECT COUNT(*) FROM inline_spans WHERE style='wj'").fetchone()[0]
    nd_count = cur.execute("SELECT COUNT(*) FROM inline_spans WHERE style='nd'").fetchone()[0]
    assert wj_count >= 1420, f"Expected >= 1420 wj spans, got {wj_count}"
    assert nd_count >= 6750, f"Expected >= 6750 nd spans, got {nd_count}"

    # 6. Cross-ref parsing: canonical vs extra-biblical (1 Enoch / Jasher)
    song_xref = cur.execute(
        "SELECT target_book_id, target_start_chapter, target_start_verse, target_end_verse "
        "FROM cross_refs WHERE display_text LIKE 'Song of Solomon 1:1%' LIMIT 1"
    ).fetchone()
    assert_eq("song_fallback_ref", song_xref, (22, 1, 1, 17))
    enoch_xref = cur.execute(
        "SELECT target_book_id FROM cross_refs WHERE display_text LIKE '1 Enoch%' LIMIT 1"
    ).fetchone()
    assert_eq("enoch_noncanonical", enoch_xref, (None,))

    # 7. FTS5 search tests & latency (< 100ms per Rule 19)
    # 7a. Curly apostrophe normalization ("don't", "Paul's")
    t0 = time.perf_counter()
    apostrophe_hits = cur.execute(
        "SELECT COUNT(*) FROM verses_fts WHERE verses_fts MATCH '\"Paul''s\"'"
    ).fetchone()[0]
    dt_ms = (time.perf_counter() - t0) * 1000
    assert apostrophe_hits > 0, "Expected ASCII apostrophe query to match curly-apostrophe BSB text"
    assert dt_ms < 100, f"FTS5 query took {dt_ms:.1f}ms (> 100ms)"

    # 7b. Cross-verse phrase search via search_windows_fts (Genesis 1:1 -> 1:2)
    t0 = time.perf_counter()
    cross_verse_hits = cur.execute(
        """
        SELECT sw.book_id, sw.chapter_number, sw.start_verse, sw.end_verse
        FROM search_windows_fts f
        JOIN search_windows sw ON sw.id = f.rowid
        WHERE search_windows_fts MATCH '"heavens and the earth. Now the earth"'
        """
    ).fetchall()
    dt_cross_ms = (time.perf_counter() - t0) * 1000
    assert (1, 1, 1, 2) in cross_verse_hits, f"Cross-verse phrase missed! Got {cross_verse_hits}"
    assert dt_cross_ms < 100, f"Cross-verse FTS5 query took {dt_cross_ms:.1f}ms"

    # 7c. Case-sensitive LORD vs Lord distinction
    lord_all = cur.execute(
        "SELECT COUNT(*) FROM verses_fts WHERE verses_fts MATCH 'lord'"
    ).fetchone()[0]
    lord_upper = cur.execute(
        """
        SELECT COUNT(*) FROM verses v
        JOIN verses_fts f ON f.rowid = v.id
        WHERE verses_fts MATCH 'lord' AND GLOB('*LORD*', v.text)
        """
    ).fetchone()[0]
    assert lord_all > lord_upper > 5000, f"Expected LORD distinction: all={lord_all}, upper={lord_upper}"

    # 7d. Diacritics preservation (Latin Extended ē/ō in footnotes) and unicode61 diacritic-insensitive FTS
    macron_note = cur.execute(
        "SELECT body_plain FROM footnotes WHERE body_plain LIKE '%ē%' OR body_plain LIKE '%ō%' LIMIT 1"
    ).fetchone()
    assert macron_note is not None, "Expected Latin Extended macron (ē/ō) preserved in BSB footnotes"

    # 8. Mid-sentence chapter continuations (Rule 8)
    cont_count = cur.execute("SELECT COUNT(*) FROM chapters WHERE continues_from_prev = 1").fetchone()[0]
    assert cont_count > 20, f"Expected mid-sentence chapter continuations, got {cont_count}"

    # 9. Pericope heading start_verse backfill (e.g. Luke 15:11 Prodigal Son must not land on v1!)
    null_hdg = cur.execute("SELECT COUNT(*) FROM blocks WHERE is_heading = 1 AND start_verse IS NULL").fetchone()[0]
    assert_eq("null_heading_start_verse", null_hdg, 0)
    prodigal_v = cur.execute(
        """
        SELECT bl.start_verse FROM blocks bl
        JOIN books b ON b.id = bl.book_id
        WHERE b.code = 'LUK' AND bl.chapter_number = 15 AND bl.is_heading = 1 AND bl.text LIKE '%Prodigal%'
        LIMIT 1
        """
    ).fetchone()
    assert prodigal_v is not None and prodigal_v[0] == 11, f"Expected Luke 15 Prodigal Son heading at v11, got {prodigal_v}"

    # 10. Multi-block poetic verse segment_index increments per verse across blocks (e.g. Psalm 23:1)
    psa23_1_segs = [
        r[0] for r in cur.execute(
            """
            SELECT vs.segment_index FROM verse_segments vs
            JOIN books b ON b.id = vs.book_id
            WHERE b.code = 'PSA' AND vs.chapter_number = 23 AND vs.verse_number = 1
            ORDER BY vs.id ASC
            """
        ).fetchall()
    ]
    assert psa23_1_segs == list(range(len(psa23_1_segs))) and len(psa23_1_segs) >= 2, (
        f"Expected monotonic multi-block segment_index for Psalm 23:1, got {psa23_1_segs}"
    )

    print(f"ALL bsb.db.gz ({gz_bytes / (1024 * 1024):.2f} MB) INTEGRITY & FTS5 CHECKS PASSED!")
    print(f"  wj_spans={wj_count:,d}, nd_spans={nd_count:,d}, mid_sentence_chapters={cont_count}")
    print(f"  apostrophe_hits={apostrophe_hits} ({dt_ms:.2f}ms), cross_verse_hits={len(cross_verse_hits)} ({dt_cross_ms:.2f}ms)")
    print(f"  lord_all={lord_all:,d}, LORD_exact={lord_upper:,d}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
