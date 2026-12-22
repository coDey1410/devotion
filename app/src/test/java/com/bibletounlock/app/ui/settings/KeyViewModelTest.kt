package com.bibletounlock.app.ui.settings

import com.bibletounlock.app.explain.ExplainProblem
import com.bibletounlock.app.explain.FakeKeys
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class KeyViewModelTest {
    private val keys = FakeKeys(null)
    private var reply = CompletableDeferred<ExplainProblem?>()
    private val vm by lazy { KeyViewModel(keys) { reply.await() } }

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun tearDown() = Dispatchers.resetMain()

    @Test fun `a key is stored only once Google accepts it`() {
        vm.submit("nonsense")
        assertEquals(KeyEntry.NOT_A_KEY, vm.entry.value)
        vm.onTyping()
        assertEquals(KeyEntry.IDLE, vm.entry.value)
        vm.submit(" key-0123456789abcdef ")
        assertEquals(KeyEntry.CHECKING, vm.entry.value)
        assertNull(keys.key)
        reply.complete(null)
        assertEquals(KeyEntry.IDLE, vm.entry.value)
        assertEquals("key-0123456789abcdef", keys.key)
    }

    @Test fun `a key that fails the check is not stored`() {
        mapOf(
            ExplainProblem.KEY_REJECTED to KeyEntry.REJECTED,
            ExplainProblem.OFFLINE to KeyEntry.OFFLINE,
            ExplainProblem.BUSY to KeyEntry.FAILED,
        ).forEach { (problem, shown) ->
            reply = CompletableDeferred(problem)
            vm.submit("key-0123456789abcdef")
            assertEquals(shown, vm.entry.value)
            assertNull(keys.key)
        }
    }
}
