package dk.langkilde.mindwheel.remote

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CoalesceTest {
    @Test
    fun aBurstOfEventsReloadsOnceAfterItEnds() = runTest {
        val signals = Channel<Unit>(Channel.CONFLATED)
        val emitted = mutableListOf<Long>()
        val job = launch { coalesce(signals, 300, 2_000, { testScheduler.currentTime }) { emitted += testScheduler.currentTime } }
        repeat(20) {
            signals.send(Unit)
            delay(50)
        }
        delay(1_000)
        assertEquals("one reload for twenty events", 1, emitted.size)
        assertEquals(950L + 300L, emitted.single())
        job.cancel()
    }

    @Test
    fun aStreamThatNeverStopsStillReloadsEveryMaxWait() = runTest {
        val signals = Channel<Unit>(Channel.CONFLATED)
        val emitted = mutableListOf<Long>()
        val job = launch { coalesce(signals, 300, 2_000, { testScheduler.currentTime }) { emitted += testScheduler.currentTime } }
        repeat(100) {
            signals.send(Unit)
            delay(100)
        }
        job.cancel()
        assertEquals(4, emitted.size)
        assertEquals(listOf(2_000L, 4_100L, 6_200L, 8_300L), emitted)
    }
}
