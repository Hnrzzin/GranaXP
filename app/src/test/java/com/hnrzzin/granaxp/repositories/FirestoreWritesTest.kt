package com.hnrzzin.granaxp.repositories

import com.google.android.gms.tasks.TaskCompletionSource
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test

class FirestoreWritesTest {
    @Test fun offlineWriteReleasesTheScreenWithoutCancellingTheQueuedTask(): Unit = runBlocking {
        val pending = TaskCompletionSource<Void>()
        withTimeout(2_000) { pending.task.awaitOrQueue(timeoutMillis = 10) }
        assertFalse(pending.task.isComplete)
    }

    @Test fun refusedWriteStillReachesTheForm() {
        val refused = TaskCompletionSource<Void>().apply { setException(IllegalStateException("negado")) }
        assertThrows(IllegalStateException::class.java) { runBlocking { refused.task.awaitOrQueue() } }
    }

    @Test fun textBeyondTheRulesLimitIsRefusedBeforeQueueing() {
        requireTextLimits("a".repeat(200), "b".repeat(120))
        assertThrows(IllegalArgumentException::class.java) { requireTextLimits("a".repeat(201)) }
        assertThrows(IllegalArgumentException::class.java) { requireTextLimits("ok", "b".repeat(121)) }
    }
}
