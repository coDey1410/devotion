package com.bibletounlock.app.ui.notes

import com.bibletounlock.app.domain.Annotation
import com.bibletounlock.app.domain.HighlightColor
import java.time.Instant
import java.time.ZoneId

data class NoteEntry(val annotation: Annotation, val reference: String, val text: String)

data class ExportLabels(
    val heading: String,
    val note: String,
    val highlight: String,
    val lastEdited: String,
    val colors: Map<HighlightColor, String>,
)

object MarkdownExport {
    private val inlineSpecials = Regex("[\\\\`*_\\[\\]<>#~|&]")
    private val lineStartMarker = Regex("^([-+=])")
    private val orderedList = Regex("^(\\d+)([.)])")

    fun build(entries: List<NoteEntry>, labels: ExportLabels, zone: ZoneId): String = buildString {
        append("# ").append(escape(labels.heading)).append('\n')
        entries.forEach { entry ->
            val annotation = entry.annotation
            append("\n## ").append(escape(entry.reference)).append("\n\n")
            if (entry.text.isNotBlank()) append(quote(entry.text)).append("\n\n")
            annotation.note?.takeIf { it.isNotBlank() }?.let {
                append("**").append(escape(labels.note)).append(":**\n\n").append(escape(it.trim())).append("\n\n")
            }
            annotation.color?.let {
                append("- ").append(escape(labels.highlight)).append(": ")
                append(escape(labels.colors[it] ?: it.name)).append('\n')
            }
            val date = Instant.ofEpochMilli(annotation.updatedAt).atZone(zone).toLocalDate()
            append("- ").append(escape(labels.lastEdited)).append(": ").append(date).append('\n')
        }
    }

    /** Makes [text] render literally, keeping its line breaks. */
    fun escape(text: String): String {
        val lines = text.replace("\r\n", "\n").replace('\r', '\n').split('\n').map(::escapeLine)
        return buildString {
            lines.forEachIndexed { index, line ->
                append(line)
                if (index == lines.lastIndex) return@forEachIndexed
                // A trailing backslash is a hard line break, but only between two lines of text.
                if (line.isNotEmpty() && lines[index + 1].isNotEmpty()) append('\\')
                append('\n')
            }
        }
    }

    private fun quote(text: String) = escape(text).lines().joinToString("\n") { "> $it".trimEnd() }

    private fun escapeLine(line: String): String =
        // Leading spaces could turn a line into a code block.
        line.trim()
            .replace(inlineSpecials) { "\\" + it.value }
            .replace(lineStartMarker) { "\\" + it.value }
            .replace(orderedList) { it.groupValues[1] + "\\" + it.groupValues[2] }
}
