package com.bibletounlock.app.ui.notes

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bibletounlock.app.domain.Annotation
import com.bibletounlock.app.domain.AnnotationRepository
import com.bibletounlock.app.domain.BibleRepository
import com.bibletounlock.app.domain.VerseRef
import com.bibletounlock.app.reading.ReadingMemory
import java.io.IOException
import java.io.OutputStream
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface NotesEvent {
    data class Deleted(val entry: NoteEntry) : NotesEvent
    data object SaveFailed : NotesEvent
    data object Exported : NotesEvent
    data object ExportFailed : NotesEvent
}

class NotesViewModel(
    private val annotations: AnnotationRepository,
    private val bible: BibleRepository,
    private val memory: ReadingMemory,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    private val described = mutableMapOf<VerseRef, Pair<String, String>>()

    private val sorted: Flow<List<NoteEntry>> = annotations.all.map { all ->
        all.sortedByDescending { it.updatedAt }.map { describe(it) }
    }

    /** Null until loaded. */
    val entries: StateFlow<List<NoteEntry>?> = sorted.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _events = Channel<NotesEvent>(Channel.BUFFERED)
    val events: Flow<NotesEvent> = _events.receiveAsFlow()

    private suspend fun describe(annotation: Annotation): NoteEntry {
        val ref = annotation.ref
        val (label, text) = described.getOrPut(ref) {
            bible.label(ref.bookId, ref.chapter, ref.verse) to bible.verseText(ref).orEmpty()
        }
        return NoteEntry(annotation, label, text)
    }

    /** The reader opened next starts at this verse. */
    fun prepareToOpen(ref: VerseRef) = memory.requestVerse(ref)

    fun delete(entry: NoteEntry) = change(NotesEvent.Deleted(entry)) { annotations.save(entry.annotation.ref, null, null) }

    fun restore(entry: NoteEntry) = change(null) {
        annotations.save(entry.annotation.ref, entry.annotation.color, entry.annotation.note)
    }

    private fun change(onSuccess: NotesEvent?, block: suspend () -> Unit) {
        viewModelScope.launch {
            val event = try {
                block()
                onSuccess
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                NotesEvent.SaveFailed
            }
            event?.let { _events.send(it) }
        }
    }

    fun export(labels: ExportLabels, zone: ZoneId = ZoneId.systemDefault(), open: () -> OutputStream?) {
        viewModelScope.launch {
            val event = try {
                val markdown = MarkdownExport.build(sorted.first(), labels, zone)
                withContext(io) {
                    val stream = open() ?: throw IOException("No output stream")
                    stream.use { it.write(markdown.toByteArray()) }
                }
                NotesEvent.Exported
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                NotesEvent.ExportFailed
            }
            _events.send(event)
        }
    }
}
