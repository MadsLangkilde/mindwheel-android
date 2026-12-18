package dk.langkilde.mindwheel.remote

import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Turns bursts of signals on [source] into one [emit] each: [emit] runs once [quietMs] pass without another signal,
 * or [maxWaitMs] after the first of a burst that doesn't stop, so a list that changes all the time still updates.
 * Returns when [source] closes.
 */
suspend fun coalesce(source: ReceiveChannel<Unit>, quietMs: Long, maxWaitMs: Long, clock: () -> Long = System::currentTimeMillis, emit: suspend () -> Unit) {
    while (true) {
        if (source.receiveCatching().isClosed) return
        val first = clock()
        while (true) {
            val left = maxWaitMs - (clock() - first)
            if (left <= 0) break
            val more = withTimeoutOrNull(minOf(quietMs, left)) { source.receiveCatching() } ?: break
            if (more.isClosed) {
                emit()
                return
            }
        }
        emit()
    }
}
