package com.bibletounlock.app.ui.reader

import com.bibletounlock.app.domain.ChapterContent
import com.bibletounlock.app.domain.MinuteBank
import com.bibletounlock.app.domain.ReadingRepository
import com.bibletounlock.app.domain.SettingsRepository
import com.bibletounlock.app.domain.Verification
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

data class Submission(val verification: Verification, val activeSeconds: Long, val takeaway: String?)

/**
 * Records and credits a finished chapter as two independent steps. If one fails the other still happens, and
 * calling [submit] again repeats only what is missing.
 */
class ChapterCompletion(
    private val reading: ReadingRepository,
    private val bank: MinuteBank,
    private val settings: SettingsRepository,
    var recorded: Boolean = false,
    var credit: Credit? = null,
) {
    /** Returns true when both steps are done. */
    suspend fun submit(content: ChapterContent, submission: Submission): Boolean {
        if (!recorded) {
            recorded = attempt {
                reading.complete(
                    content.ref, content.wordCount, submission.activeSeconds, submission.verification, submission.takeaway,
                )
            } != null
        }
        if (credit == null) credit = attempt { creditChapter(content) }
        return recorded && credit != null
    }

    private suspend fun creditChapter(content: ChapterContent): Credit {
        val offered = bank.rewardFor(content.wordCount)
        val balanceBefore = bank.balanceSeconds.first()
        val cap = settings.settings.first().bankCapMinutes * 60L
        val granted = bank.creditReading(content.ref, content.wordCount)
        val outcome = when {
            granted <= 0 && balanceBefore >= cap -> CreditOutcome.BANK_FULL
            granted <= 0 -> CreditOutcome.ALREADY_COUNTED
            granted < offered -> CreditOutcome.FILLED_BANK
            else -> CreditOutcome.GRANTED
        }
        return Credit(granted.coerceAtLeast(0), outcome)
    }

    private suspend fun <T : Any> attempt(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}
