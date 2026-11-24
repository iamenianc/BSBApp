#!/usr/bin/env python3
"""Unit tests for tools/build_bible_db.py USX 3.1 compiler helpers."""

from __future__ import annotations

import json
import sys
import unittest
import xml.etree.ElementTree as ET
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import build_bible_db as compiler  # noqa: E402


class TestBuildBibleDb(unittest.TestCase):

    def test_canon_books_metadata_invariants(self):
        self.assertEqual(len(compiler.CANON_BOOKS), 66)
        protestant_orders = [b[0] for b in compiler.CANON_BOOKS]
        tanakh_orders = sorted(b[6] for b in compiler.CANON_BOOKS)
        self.assertEqual(protestant_orders, list(range(1, 67)))
        self.assertEqual(tanakh_orders, list(range(1, 67)))
        # Verify all 5 single-chapter codes are present in CANON_BOOKS
        codes = {b[1] for b in compiler.CANON_BOOKS}
        self.assertTrue(compiler.SINGLE_CHAPTER_CODES.issubset(codes))

    def test_normalize_for_fts(self):
        self.assertEqual(
            compiler.normalize_for_fts("  Paul\u2019s \u201cword\u201d \u2013 a\u2014b  "),
            'Paul\'s "word" - a-b',
        )
        self.assertEqual(compiler.normalize_for_fts("line1\n\t  line2"), "line1 line2")

    def test_ends_with_sentence_punctuation(self):
        self.assertTrue(compiler.ends_with_sentence_punctuation("In the beginning."))
        self.assertTrue(compiler.ends_with_sentence_punctuation('He said, "Amen!"'))
        self.assertTrue(compiler.ends_with_sentence_punctuation("Who is this?\u201d"))
        self.assertTrue(compiler.ends_with_sentence_punctuation("   "))
        # Missing terminal punctuation indicates mid-sentence chapter continuation
        self.assertFalse(compiler.ends_with_sentence_punctuation("Now after these things,"))
        self.assertFalse(compiler.ends_with_sentence_punctuation("and the LORD spoke to Moses"))
        # Explicit BSB multi-chapter continuation quote markers
        self.assertFalse(compiler.ends_with_sentence_punctuation("he spoke thus. [\u2019\u2019]"))
        self.assertFalse(compiler.ends_with_sentence_punctuation("he spoke thus. ['']"))

    def test_parse_ref_target_usx_and_display_fallbacks(self):
        # Standard USX single verse, verse range, cross-chapter range
        self.assertEqual(compiler.parse_ref_target("GEN 5:32", "Genesis 5:32"), (1, 5, 32, 5, 32))
        self.assertEqual(compiler.parse_ref_target("GEN 5:1-32", "Genesis 5:1-32"), (1, 5, 1, 5, 32))
        self.assertEqual(compiler.parse_ref_target("1CH 15:29-16:3", ""), (13, 15, 29, 16, 3))

        # Single-chapter USX loc ("JUD 3-16" -> chapter 1, verses 3..16)
        self.assertEqual(compiler.parse_ref_target("JUD 3-16", ""), (65, 1, 3, 1, 16))
        self.assertEqual(compiler.parse_ref_target("PHM 18", ""), (57, 1, 18, 1, 18))
        # Multi-chapter chapter-only loc ("PSA 23" -> chapter 23, verse 1)
        self.assertEqual(compiler.parse_ref_target("PSA 23", ""), (19, 23, 1, 23, 1))

        # Display-text fallbacks (en-dash, chapter range, book-to-book range)
        self.assertEqual(
            compiler.parse_ref_target("", "Song of Solomon 1:1\u201317"),
            (22, 1, 1, 1, 17),
        )
        self.assertEqual(compiler.parse_ref_target("", "Genesis 4\u20139"), (1, 4, 1, 9, 1))
        self.assertEqual(compiler.parse_ref_target("", "Joshua\u2013Malachi"), (6, 1, 1, 1, 1))

        # Non-canonical extra-biblical sources return all Nones
        self.assertEqual(compiler.parse_ref_target("", "1 Enoch 1:9"), (None, None, None, None, None))
        self.assertEqual(compiler.parse_ref_target("1EN 1:9", "1 Enoch 1:9"), (None, None, None, None, None))

    def test_parse_note_element_extracts_fr_fv_fqa_and_refs(self):
        xml = """
        <note caller="+" style="f">
            <char style="fr">17:20 </char>
            <char style="ft">Some manuscripts include </char>
            <char style="fv">21</char>
            <char style="fqa">But this kind never comes out </char>
            <char style="ft">see </char>
            <ref loc="MRK 9:29">Mark 9:29</ref>
            <char style="ft">.</char>
        </note>
        """
        note_el = ET.fromstring(xml)
        xrefs: list[tuple] = []
        next_xref_id = [100]

        pfn = compiler.parse_note_element(
            note_el=note_el,
            book_id=40,
            chapter_number=17,
            verse_number=20,
            block_id=500,
            anchor_char=42,
            footnote_id=7,
            next_xref_id_ref=next_xref_id,
            cross_refs_out=xrefs,
        )

        self.assertEqual(pfn.ref_label, "17:20")
        self.assertEqual(pfn.fv_numbers, [21])
        self.assertIn("21 But this kind never comes out", pfn.body_plain)
        self.assertEqual(len(xrefs), 1)
        self.assertEqual(xrefs[0][0], 100)  # xref_id
        self.assertEqual(xrefs[0][9:14], (41, 9, 29, 9, 29))  # MRK 9:29

        spans = json.loads(pfn.body_spans_json)
        ref_spans = [s for s in spans if s["t"] == "ref"]
        self.assertEqual(len(ref_spans), 1)
        self.assertEqual(ref_spans[0]["refId"], 100)
        self.assertEqual(ref_spans[0]["s"], "Mark 9:29")


if __name__ == "__main__":
    unittest.main()
