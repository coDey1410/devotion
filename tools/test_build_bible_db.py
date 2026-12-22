#!/usr/bin/env python3
"""Run with: python3 tools/test_build_bible_db.py"""
import json
import re
import sqlite3
import sys
import tempfile
import unittest
from collections import Counter
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import build_bible_db as builder  # noqa: E402

DAILY_VERSES_KT = builder.ROOT / "app/src/main/java/com/bibletounlock/app/data/repo/DailyVerses.kt"
BLOCK_TYPES = {"HEADING", "SUBTITLE", "DESCRIPTIVE", "PARAGRAPH", "POETRY"}


def squash(text):
    return "".join(text.split())


def source_fragments(content):
    """Every piece of text in a chapter, in reading order."""
    for item in content:
        if item["type"] in ("heading", "hebrew_subtitle"):
            yield from item["content"]
        elif item["type"] == "verse":
            for part in item["content"]:
                if isinstance(part, str):
                    yield part
                else:
                    yield part.get("text") or part.get("heading") or ""


class BibleDbTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.dir = tempfile.TemporaryDirectory()
        cls.path = builder.build(out=Path(cls.dir.name) / "bible.db")
        cls.db = sqlite3.connect(cls.path)
        cls.schema = json.loads(builder.SCHEMA.read_text(encoding="utf-8"))["database"]
        cls.books = json.loads(builder.SOURCE.read_text(encoding="utf-8"))["books"]
        cls.blocks = {}
        query = "SELECT book_id, chapter, type, indent, space_before, segments_json FROM blocks ORDER BY book_id, chapter, ordinal"
        for book, chapter, kind, indent, space, segments in cls.db.execute(query):
            cls.blocks.setdefault((book, chapter), []).append((kind, indent, space, json.loads(segments)))

    @classmethod
    def tearDownClass(cls):
        cls.db.close()
        cls.dir.cleanup()

    def chapters(self):
        for book in self.books:
            for entry in book["chapters"]:
                yield (book["id"], entry["chapter"]["number"]), entry["chapter"]

    def scalar(self, sql):
        return self.db.execute(sql).fetchone()[0]

    def verse(self, *ref):
        return self.db.execute("SELECT text FROM verses WHERE book_id=? AND chapter=? AND verse=?", ref).fetchone()[0]

    def test_counts(self):
        self.assertEqual(66, self.scalar("SELECT COUNT(*) FROM books"))
        self.assertEqual(39, self.scalar("SELECT COUNT(*) FROM books WHERE testament='OT'"))
        self.assertEqual(1189, self.scalar("SELECT COUNT(*) FROM chapters"))
        self.assertEqual(1189, self.scalar("SELECT SUM(chapter_count) FROM books"))
        self.assertEqual(31086, self.scalar("SELECT COUNT(*) FROM verses"))
        self.assertEqual(31086, self.scalar("SELECT SUM(verse_count) FROM chapters"))
        self.assertEqual(0, self.scalar("SELECT COUNT(*) FROM chapters WHERE word_count < 20"))

    def test_schema_matches_room(self):
        actual = dict(self.db.execute("SELECT name, sql FROM sqlite_master WHERE sql IS NOT NULL"))
        expected = {}
        for entity in self.schema["entities"]:
            table = entity["tableName"]
            expected[table] = entity["createSql"].replace("${TABLE_NAME}", table)
            for index in entity.get("indices", []):
                expected[index["name"]] = index["createSql"].replace("${TABLE_NAME}", table)
        expected["room_master_table"] = self.schema["setupQueries"][0]
        self.assertEqual({k: v.replace(" IF NOT EXISTS", "") for k, v in expected.items()}, actual)
        self.assertEqual(self.schema["identityHash"], self.scalar("SELECT identity_hash FROM room_master_table WHERE id=42"))
        self.assertEqual(self.schema["version"], self.scalar("PRAGMA user_version"))

    def test_file_is_sound(self):
        self.assertEqual("ok", self.scalar("PRAGMA integrity_check"))
        self.assertEqual("delete", self.scalar("PRAGMA journal_mode"))
        self.assertEqual(0, self.scalar("PRAGMA freelist_count"))

    def test_build_is_deterministic(self):
        again = builder.build(out=Path(self.dir.name) / "again.db")
        self.assertEqual(self.path.read_bytes(), again.read_bytes())

    def test_every_source_fragment_survives_in_order(self):
        for key, source in self.chapters():
            expected = squash("".join(source_fragments(source["content"])))
            actual = squash("".join(s["t"] for b in self.blocks[key] for s in b[3]))
            self.assertEqual(expected, actual, key)

    def test_each_verse_starts_once_and_runs_in_order(self):
        for key, source in self.chapters():
            numbers = [i["number"] for i in source["content"] if i["type"] == "verse"]
            body = [(b[0], s) for b in self.blocks[key] for s in b[3] if b[0] not in ("HEADING", "SUBTITLE")]
            self.assertEqual(numbers, [s["v"] for _, s in body if s.get("s")], key)
            self.assertFalse([s for kind, s in body if kind == "DESCRIPTIVE" and s.get("s")], key)
            order = [s["v"] for _, s in body]
            self.assertEqual(sorted(order), order, key)

    def test_footnotes_resolve(self):
        notes = {}
        for book, chapter, note in self.db.execute("SELECT book_id, chapter, note_id FROM footnotes"):
            notes.setdefault((book, chapter), []).append(note)
        self.assertEqual(4854, sum(map(len, notes.values())))
        for key, blocks in self.blocks.items():
            markers = [s["n"] for b in blocks for s in b[3] if "n" in s]
            self.assertEqual(Counter(notes.get(key, [])), Counter(markers), key)

        for book, chapter, text in self.db.execute("SELECT book_id, chapter, text FROM footnotes"):
            self.assertIsNone(re.search(r"  |[a-z]\(see|[a-z][.;?!][”’]?[A-Z]|[a-z],see", text), f"{book} {chapter} {text}")

    def test_block_shape_and_spacing(self):
        allowed = {"v", "s", "t", "j", "n"}
        for key, blocks in self.blocks.items():
            for kind, indent, _, segments in blocks:
                text = "".join(s["t"] for s in segments)
                where = f"{key} {text!r}"
                self.assertIn(kind, BLOCK_TYPES)
                self.assertEqual(kind == "POETRY", indent > 0, where)
                self.assertTrue(text, where)
                self.assertEqual(text.strip(), text, where)
                self.assertNotIn("  ", text, where)
                self.assertIsNone(re.search(r" [,.;:?!)\]”]|[(\[“‘] ", text), where)
                self.assertIsNone(re.search(r"[a-z][.,;:?!][”’]*[A-Za-z“]", text), where)
                for s in segments:
                    self.assertLessEqual(set(s), allowed)
                    self.assertFalse([k for k, v in s.items() if k != "t" and not v and k != "n"], where)

    def test_verse_text_matches_blocks(self):
        for key, blocks in self.blocks.items():
            by_verse = {}
            for kind, _, _, segments in blocks:
                if kind in ("HEADING", "SUBTITLE") or (kind == "DESCRIPTIVE" and key[0] == "PSA"):
                    continue
                for s in segments:
                    by_verse[s["v"]] = by_verse.get(s["v"], "") + s["t"]
            rows = dict(self.db.execute("SELECT verse, text FROM verses WHERE book_id=? AND chapter=?", key))
            self.assertEqual({v: squash(t) for v, t in by_verse.items()}, {v: squash(t) for v, t in rows.items()}, key)
        self.assertEqual(0, self.scalar("SELECT COUNT(*) FROM verses WHERE text LIKE '%  %' OR text != TRIM(text)"))

    def test_known_passages(self):
        self.assertEqual("In the beginning God created the heavens and the earth.", self.verse("GEN", 1, 1))
        self.assertEqual("The LORD is my shepherd; I shall not want.", self.verse("PSA", 23, 1))
        self.assertIn("“Let it be so now,” Jesus replied. “It is fitting", self.verse("MAT", 3, 15))
        first = [s for b in self.blocks[("MAT", 3)] for s in b[3] if s.get("s") and s["v"] == 15][0]
        self.assertEqual("“Let it be so now,” ", first["t"])
        self.assertTrue(first["j"])
        self.assertIn("“even if you, Coniah son", self.verse("JER", 22, 24))
        selah = [b for b in self.blocks[("PSA", 3)] if b[3][0]["t"] == "Selah"]
        self.assertEqual([("POETRY", 2)] * 3, [b[:2] for b in selah])

    def test_two_notes_in_a_row_get_an_empty_segment(self):
        content = [{"type": "verse", "number": 1, "content": ["One", {"noteId": 0}, {"noteId": 1}, "two."]}]
        block = builder.ChapterBuilder("GEN", 1).build(content).blocks[0]
        self.assertEqual(
            [{"v": 1, "s": True, "t": "One", "n": 0}, {"v": 1, "t": "", "n": 1}, {"v": 1, "t": " two."}],
            block["segments"],
        )

    def test_intros(self):
        rows = self.db.execute("SELECT id, intro_who, intro_what, intro_why FROM books").fetchall()
        for book, *intros in rows:
            for text in intros:
                self.assertTrue(0 < len(text) <= 140, f"{book}: {len(text)} {text}")
                self.assertTrue(text.endswith("."), f"{book}: {text}")

    def test_daily_verses_exist_and_read_alone(self):
        source = DAILY_VERSES_KT.read_text(encoding="utf-8")
        refs = [(b, int(c), int(v)) for b, c, v in re.findall(r'VerseRef\("(\w{3})", (\d+), (\d+)\)', source)]
        self.assertGreaterEqual(len(refs), 55)
        self.assertEqual(len(refs), len(set(refs)))
        for ref in refs:
            text = self.verse(*ref)
            self.assertLessEqual(len(text), 260, ref)
            self.assertIn(text.rstrip("”’")[-1], ".!?", ref)
            self.assertEqual(text.count("“"), text.count("”"), ref)

    def test_shipped_asset_is_current(self):
        self.assertEqual(self.path.read_bytes(), builder.OUT.read_bytes(), "run tools/build_bible_db.py")


if __name__ == "__main__":
    unittest.main()
