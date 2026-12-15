package dk.langkilde.mindwheel.remote

/**
 * The Try Again button under a session's last error (Macs with the `retry` feature): shown when the Mac says the
 * error can be retried (`canRetry`) or Claude couldn't be reached (`connectionLost`); it calls `session.retry`. Older
 * Macs send neither field, so nothing shows. [index] is the error's place in the chat's items.
 */
data class RetryOffer(val index: Int) {
    companion object {
        fun of(items: List<ChatItem>, canRetry: Boolean, connectionLost: Boolean, busy: Boolean): RetryOffer? {
            if (busy || !(canRetry || connectionLost)) return null
            val index = items.indexOfLast { it.role == "error" && !it.local }.takeIf { it >= 0 } ?: return null
            return RetryOffer(index)
        }
    }
}
