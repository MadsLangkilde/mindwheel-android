package dk.langkilde.mindwheel.remote

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.json.JsonObject

/**
 * How the app's requests go out on [rpc]. Reads wait a moment for the connection, then fail; at most [maxReads] wait
 * on the Mac at once (one with a long timeout, such as a build, doesn't hold a place). Writes (an answer, a message, a
 * start) made while the connection is away wait in the order made and go out once it is back, for up to [writeWaitMs];
 * a write is sent once: one the socket took is never sent again, even when the socket closes before its answer. A
 * slow answer only fails its own request.
 */
class Requests(
    private val rpc: RpcChannel,
    private val awaitConnected: suspend (Long) -> Boolean,
    private val offline: (kept: Boolean) -> RemoteException,
    private val maxReads: Int = 4,
    private val readWaitMs: Long = 8_000,
    private val writeWaitMs: Long = 120_000,
) {
    private val reads = Semaphore(maxReads)
    private val writeOrder = Mutex()

    suspend fun read(method: String, params: JsonObject, timeoutMs: Long): JsonObject {
        if (!rpc.isOpen && !awaitConnected(readWaitMs)) throw offline(false)
        if (timeoutMs > LONG_READ_MS) return rpc.call(method, params, timeoutMs)
        return reads.withPermit {
            if (!rpc.isOpen && !awaitConnected(readWaitMs)) throw offline(false)
            rpc.call(method, params, timeoutMs)
        }
    }

    suspend fun write(method: String, params: JsonObject, timeoutMs: Long): JsonObject {
        suspend fun send(tries: Int): RpcChannel.Call {
            if (!rpc.isOpen && !awaitConnected(writeWaitMs)) throw offline(true)
            return try {
                rpc.begin(method, params)
            } catch (e: RemoteException) {
                if (!e.unsent || tries >= 3) throw e
                send(tries + 1)
            }
        }
        return writeOrder.withLock { send(1) }.await(timeoutMs)
    }

    /** Writes waiting for the connection to come back. */
    val writesWaiting: Boolean get() = writeOrder.isLocked

    companion object {
        const val LONG_READ_MS = 30_000L
    }
}
