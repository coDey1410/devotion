#!/usr/bin/env python3
"""Converts the Berean Standard Bible JSON (bible.helloao.org, public domain) to assets/bible.db.

Usage: python3 tools/build_bible_db.py [--source FILE] [--schema FILE] [--out FILE]

Tables come from the schema JSON that Room exports, so Room's createFromAsset validation passes.
"""
import argparse
import json
import re
import sqlite3
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SOURCE = ROOT / "tools/source/bsb_complete.json"
INTROS = ROOT / "tools/book_intros.json"
SCHEMA = ROOT / "app/schemas/com.bibletounlock.app.data.bible.BibleDatabase/1.json"
OUT = ROOT / "app/src/main/assets/bible.db"

OLD_TESTAMENT_BOOKS = 39
# Refrains such as "Selah" and "declares the LORD." follow a poem line as plain strings.
REFRAIN_INDENT = 2
REFRAIN_MAX_CHARS = 60
# Whitespace slips in the source, keyed by (book, chapter, verse).
SPACING_FIXES = {
    ("NUM", 6, 23): ("sons:This", "sons: This"),
    ("JER", 22, 24): ("evenif", "even if"),
    ("JER", 29, 19): ("LORD,which", "LORD, which"),
}

CLOSING = tuple(",.;:?!)]”’")
OPENING = tuple("([“‘")


def clean(text):
    text = re.sub(r"([(\[“‘]) ", r"\1", " ".join(text.split()))
    return re.sub(r" +([,.;:?!)\]”])", r"\1", text)


def clean_note(text):
    """Footnotes often lack the space before a cross reference: "Feast of Weeks(see Exodus 34:22)"."""
    return re.sub(r"([a-z](?:[.,;?!][”’]?)?)(?=\((?:see|son)\b|(?<=[^a-z])(?:[A-Z]|see |cited ))", r"\1 ", clean(text))


def separator(before, after, spaced_dash):
    """The space, if any, that belongs between two adjacent source fragments."""
    if not before or not after or before.endswith(OPENING) or after.startswith(CLOSING):
        return ""
    if after.startswith("—"):
        return " " if spaced_dash else ""
    return " "


def count_words(text):
    return sum(1 for token in text.split() if any(c.isalnum() for c in token))


class ChapterBuilder:
    """Turns one chapter's source items into display blocks, footnotes and plain verse text."""

    def __init__(self, book_id, chapter):
        self.book_id = book_id
        self.chapter = chapter
        self.blocks = []
        self.verses = []
        self.open = None  # block that following text may still join
        self.space_pending = False

    def build(self, content):
        for item in content:
            kind = item["type"]
            if kind == "heading":
                self.title("HEADING", " ".join(item["content"]))
            elif kind == "hebrew_subtitle":
                self.title("SUBTITLE", " ".join(item["content"]))
            elif kind == "line_break":
                self.line_break(item)
            elif kind == "verse":
                self.verse(item)
            else:
                raise ValueError(f"unknown item {kind} in {self.book_id} {self.chapter}")
        return self

    def title(self, block_type, text):
        self.space_pending = False
        self.new_block(block_type)["segments"].append({"t": clean(text)})
        self.open = None

    def line_break(self, item):
        self.open = None
        if "paragraph" not in item and self.blocks and self.blocks[-1]["type"] not in ("HEADING", "SUBTITLE"):
            self.space_pending = True

    def new_block(self, block_type, indent=0):
        previous = self.blocks[-1]["type"] if self.blocks else None
        if previous == block_type == "PARAGRAPH":
            self.space_pending = False  # list items, not stanzas
        elif block_type == "DESCRIPTIVE" and previous == "POETRY" or previous == "DESCRIPTIVE" and block_type == "POETRY":
            self.space_pending = True  # the source is inconsistent here
        self.open = {"type": block_type, "indent": indent, "space": self.space_pending, "segments": []}
        self.space_pending = False
        self.blocks.append(self.open)
        return self.open

    def verse(self, item):
        number = item["number"]
        fragments = [self.fragment(x, number) for x in item["content"]]
        texts = [f["text"] for f in fragments if "text" in f]
        spaced_dash = not any(re.search(r"\w—", t) for t in texts)
        self.number, self.spaced_dash = number, spaced_dash
        self.started = False
        plain = ""
        after_poem = False
        speaking = False  # inside words of Jesus whose quotation has not closed yet
        for f in fragments:
            if "noteId" in f:
                self.note(f["noteId"])
                continue
            if "lineBreak" in f:
                self.line_break(f)
                after_poem = False
                continue
            if "heading" in f:
                self.title("HEADING", f["heading"])
                after_poem = False
                continue
            text = f["text"]
            descriptive = f.get("descriptive", False)
            if not (descriptive and self.book_id == "PSA"):
                plain += separator(plain, text, spaced_dash) + text

            if descriptive:
                block = self.open if self.open and self.open["type"] == "DESCRIPTIVE" else self.new_block("DESCRIPTIVE")
                self.append(block, text, False, starts=False)
                continue
            if "poem" in f:
                block = self.poem_line(f["poem"])
                after_poem = True
            elif after_poem:
                if len(text) > REFRAIN_MAX_CHARS:
                    raise ValueError(f"long refrain in {self.book_id} {self.chapter}:{number}: {text}")
                block = self.new_block("POETRY", REFRAIN_INDENT)
                self.open = None
            elif self.open and self.open["type"] == "PARAGRAPH":
                block = self.open
            else:
                block = self.new_block("PARAGRAPH")
            speaking = self.append_speech(block, text, f.get("wordsOfJesus", False), speaking)
        if not self.started:
            raise ValueError(f"no text in {self.book_id} {self.chapter}:{number}")
        self.verses.append((number, plain))

    def fragment(self, item, number):
        f = {"text": item} if isinstance(item, str) else dict(item)
        if "text" in f:
            f["text"] = clean(f["text"])
            wrong, right = SPACING_FIXES.get((self.book_id, self.chapter, number), ("", ""))
            if wrong:
                f["text"] = f["text"].replace(wrong, right)
        elif not ({"noteId", "lineBreak", "heading"} & f.keys()):
            raise ValueError(f"unknown fragment {item} in {self.book_id} {self.chapter}:{number}")
        return f

    def poem_line(self, indent):
        """A footnote or a change of speaker splits one printed line into several same-level fragments."""
        line = self.open
        if line and line["type"] == "POETRY" and line["indent"] == indent and line["segments"][-1]["v"] == self.number:
            return line
        # Between lines of the same level the source uses a break only to separate the lines.
        previous = self.blocks[-1] if self.blocks else None
        if previous and previous["type"] == "POETRY" and previous["indent"] == indent:
            self.space_pending = False
        return self.new_block("POETRY", indent)

    def append_speech(self, block, text, marked, speaking):
        """Adds text and returns whether Jesus is still speaking afterwards.

        The source often marks only the first words of a saying ("“Let" + "it be so now,” Jesus
        replied."), so the marking is carried on, within the verse, to the closing quote.
        """
        if marked:
            self.append(block, text, True)
            return not text.endswith("”")
        if not speaking:
            self.append(block, text, False)
            return False
        end = text.find("”") + 1
        if end == 0:
            self.append(block, text, True)
            return True
        self.append(block, text[:end], True)
        rest = text[end:]
        if rest:
            self.append(block, rest.lstrip(), False, sep=" " if rest[0] == " " else "")
        return False

    def append(self, block, text, words_of_jesus, starts=True, sep=None):
        segments = block["segments"]
        starts = starts and not self.started
        self.started = self.started or starts
        if sep is None:
            sep = separator("".join(s["t"] for s in segments), text, self.spaced_dash)
        previous = segments[-1] if segments else None
        if previous and "n" not in previous:
            if not starts and previous["v"] == self.number and previous.get("j", False) == words_of_jesus:
                previous["t"] += sep + text
                return
            previous["t"] += sep
        elif previous and sep:
            if starts:
                # Keeps the space between the footnote marker and the next verse number.
                segments.append({"v": previous["v"], "t": sep})
            else:
                text = sep + text
        segment = {"v": self.number}
        if starts:
            segment["s"] = True
        segment["t"] = text
        if words_of_jesus:
            segment["j"] = True
        segments.append(segment)

    def note(self, note_id):
        segments = self.blocks[-1]["segments"]
        if "n" in segments[-1]:
            segments.append({"v": self.number, "t": ""})
        segments[-1]["n"] = note_id


def create_schema(db, schema):
    for entity in schema["entities"]:
        for sql in [entity["createSql"], *(i["createSql"] for i in entity.get("indices", []))]:
            db.execute(sql.replace("${TABLE_NAME}", entity["tableName"]))
    for sql in schema["setupQueries"]:
        db.execute(sql)
    db.execute(f"PRAGMA user_version = {int(schema['version'])}")


def insert(db, table, rows):
    db.executemany(f"INSERT INTO {table} VALUES ({','.join('?' * len(rows[0]))})", rows)


def compact_json(segments):
    return json.dumps(segments, ensure_ascii=False, separators=(",", ":"))


def write_book(db, book, intro):
    book_id = book["id"]
    order = book["order"]
    insert(db, "books", [(
        book_id, book["name"], order, "OT" if order <= OLD_TESTAMENT_BOOKS else "NT",
        len(book["chapters"]), intro["who"], intro["what"], intro["why"],
    )])
    for entry in book["chapters"]:
        source = entry["chapter"]
        number = source["number"]
        built = ChapterBuilder(book_id, number).build(source["content"])
        words = sum(count_words(text) for _, text in built.verses)
        insert(db, "chapters", [(book_id, number, len(built.verses), words)])
        insert(db, "blocks", [
            (book_id, number, i, b["type"], b["indent"], int(b["space"]), compact_json(b["segments"]))
            for i, b in enumerate(built.blocks)
        ])
        insert(db, "verses", [(book_id, number, verse, text) for verse, text in built.verses])
        if source["footnotes"]:
            insert(db, "footnotes", [
                (book_id, number, n["noteId"], n["reference"]["verse"], clean_note(n["text"]))
                for n in source["footnotes"]
            ])


def build(source=SOURCE, schema=SCHEMA, out=OUT, intros=INTROS):
    out = Path(out)
    out.parent.mkdir(parents=True, exist_ok=True)
    out.unlink(missing_ok=True)
    books = json.loads(Path(source).read_text(encoding="utf-8"))["books"]
    intro_texts = json.loads(Path(intros).read_text(encoding="utf-8"))
    db = sqlite3.connect(out, isolation_level=None)
    try:
        db.execute("PRAGMA page_size = 4096")
        db.execute("PRAGMA journal_mode = DELETE")
        db.execute("BEGIN")
        create_schema(db, json.loads(Path(schema).read_text(encoding="utf-8"))["database"])
        for book in sorted(books, key=lambda b: b["order"]):
            write_book(db, book, intro_texts[book["id"]])
        db.execute("COMMIT")
        db.execute("VACUUM")
    finally:
        db.close()
    return out


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--source", default=SOURCE)
    parser.add_argument("--schema", default=SCHEMA)
    parser.add_argument("--out", default=OUT)
    args = parser.parse_args()
    path = build(args.source, args.schema, args.out)
    print(f"{path}: {path.stat().st_size / 1e6:.1f} MB")
