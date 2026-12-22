package com.bibletounlock.app.ui.notes

import com.bibletounlock.app.domain.Annotation
import com.bibletounlock.app.domain.HighlightColor
import com.bibletounlock.app.domain.VerseRef
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Test

class MarkdownExportTest {
    private val labels = ExportLabels("Bible notes", "Note", "Highlight", "Last edited", mapOf(HighlightColor.SAGE to "Sage"))

    @Test fun `builds a readable file`() {
        val entry = NoteEntry(
            Annotation(VerseRef("MRK", 4, 9), HighlightColor.SAGE, "Slow down\nand *listen*", 0), "Mark 4:9", "“He who has ears”",
        )
        assertEquals(
            "# Bible notes\n\n## Mark 4:9\n\n> “He who has ears”\n\n**Note:**\n\nSlow down\\\nand \\*listen\\*\n\n" +
                "- Highlight: Sage\n- Last edited: 1970-01-01\n",
            MarkdownExport.build(listOf(entry), labels, ZoneOffset.UTC),
        )
    }

    @Test fun `omits missing colour and note`() {
        val entry = NoteEntry(Annotation(VerseRef("MRK", 4, 9), null, " ", 0), "Mark 4:9", "Text")
        assertEquals(
            "# Bible notes\n\n## Mark 4:9\n\n> Text\n\n- Last edited: 1970-01-01\n",
            MarkdownExport.build(listOf(entry), labels, ZoneOffset.UTC),
        )
    }

    @Test fun `escapes markup`() {
        assertEquals("\\# not a heading", MarkdownExport.escape("# not a heading"))
        assertEquals("\\- not a list", MarkdownExport.escape("    - not a list"))
        assertEquals("1\\. first", MarkdownExport.escape("1. first"))
        assertEquals("\\[a\\](b) \\<b\\> \\_x\\_ \\`c\\` \\\\ \\&amp;", MarkdownExport.escape("[a](b) <b> _x_ `c` \\ &amp;"))
        assertEquals("Mark 4:9 - well-known.", MarkdownExport.escape("Mark 4:9 - well-known."))
    }

    @Test fun `keeps paragraphs and line breaks`() {
        assertEquals("a\\\nb\n\nc", MarkdownExport.escape("a\r\nb\n\nc"))
    }
}
