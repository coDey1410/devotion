package com.bibletounlock.app.data.repo

import com.bibletounlock.app.domain.Book
import com.bibletounlock.app.domain.ChapterRef
import com.bibletounlock.app.domain.ReadingPlan

internal object ReadingPlans {
    const val DEFAULT_ID = "mark"

    fun from(books: List<Book>): List<ReadingPlan> = listOf(
        plan(DEFAULT_ID, "Gospel of Mark", books.filter { it.id == "MRK" }),
        plan("proverbs", "Proverbs", books.filter { it.id == "PRO" }),
        plan("john", "Gospel of John", books.filter { it.id == "JHN" }),
        plan("psalms", "Psalms", books.filter { it.id == "PSA" }),
        plan("newtestament", "New Testament", books.filterNot { it.isOldTestament }),
    )

    private fun plan(id: String, title: String, books: List<Book>) =
        ReadingPlan(id, title, books.flatMap { book -> (1..book.chapterCount).map { ChapterRef(book.id, it) } })
}
