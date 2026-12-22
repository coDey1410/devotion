package com.bibletounlock.app.ui.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bibletounlock.app.domain.BibleRepository
import com.bibletounlock.app.domain.Book
import com.bibletounlock.app.domain.ChapterRef
import com.bibletounlock.app.domain.ReadingRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn

data class BookProgress(val book: Book, val completed: Set<Int>)
data class ContinueReading(val ref: ChapterRef, val label: String, val planTitle: String)
data class LibraryState(val books: List<BookProgress>, val continueReading: ContinueReading?)

class LibraryViewModel(bible: BibleRepository, reading: ReadingRepository) : ViewModel() {
    val state: StateFlow<LibraryState?> = combine(
        flow { emit(bible.books()) }, reading.completedChapters, reading.planStatus,
    ) { books, completed, plan ->
        val byBook = completed.groupBy({ it.bookId }, { it.chapter })
        val next = plan.next
        LibraryState(
            books = books.map { BookProgress(it, byBook[it.id].orEmpty().toSet()) },
            continueReading = next?.let { ContinueReading(it, plan.nextLabel.orEmpty(), plan.plan.title) },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}
