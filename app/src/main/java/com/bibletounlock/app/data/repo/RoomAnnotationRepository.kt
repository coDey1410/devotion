package com.bibletounlock.app.data.repo

import com.bibletounlock.app.data.user.AnnotationDao
import com.bibletounlock.app.data.user.AnnotationEntity
import com.bibletounlock.app.domain.Annotation
import com.bibletounlock.app.domain.AnnotationRepository
import com.bibletounlock.app.domain.ChapterRef
import com.bibletounlock.app.domain.Clock
import com.bibletounlock.app.domain.HighlightColor
import com.bibletounlock.app.domain.VerseRef
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class RoomAnnotationRepository(private val dao: AnnotationDao, private val clock: Clock) : AnnotationRepository {
    private val saveLock = Mutex()

    override fun forChapter(ref: ChapterRef): Flow<List<Annotation>> =
        dao.forChapter(ref.bookId, ref.chapter).map { rows -> rows.map { it.toDomain() } }

    override val all: Flow<List<Annotation>> = dao.all().map { rows -> rows.map { it.toDomain() } }

    override suspend fun save(ref: VerseRef, color: HighlightColor?, note: String?) = saveLock.withLock {
        val text = note?.trim()?.ifEmpty { null }
        if (color == null && text == null) {
            dao.delete(ref.bookId, ref.chapter, ref.verse)
        } else {
            // Room's upsert matches on the primary key, so an existing row's id has to be reused.
            val id = dao.find(ref.bookId, ref.chapter, ref.verse)?.id ?: 0
            dao.upsert(AnnotationEntity(id, ref.bookId, ref.chapter, ref.verse, color?.name, text, clock.now()))
        }
    }
}

private fun AnnotationEntity.toDomain() =
    Annotation(VerseRef(bookId, chapter, verse), enumOrNull<HighlightColor>(color), note, updatedAt)
