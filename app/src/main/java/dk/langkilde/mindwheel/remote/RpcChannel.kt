package dk.langkilde.mindwheel.remote

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * Matches each answer to its request by `id`, and hands events and binary frames to whoever listens.
 * The connection sets [sender] while a socket is open. A request remembers the socket it went out on, so when the
 * connection moves to a fresh socket, answers still arriving on the old one reach it, and only that socket closing
 * fails it ([failVia]).
 */
class RpcChannel(private val defaultTimeoutMs: Long = 30_000, private val clock: () -> Long = System::currentTimeMillis) {
    @Volatile var sender: ((String) -> Boolean)? = null
    @Volatile var binarySender: ((ByteArray) -> Boolean)? = null

    private class Waiting(val answer: CompletableDeferred<JsonObject>, val via: (String) -> Boolean, val since: Long)

    private val pending = ConcurrentHashMap<String, Waiting>()
    private val nextId = AtomicLong(1)

    /** When anything last came from the Mac (an answer, an event, a frame); see [Liveness]. */
    @Volatile var lastHeardAt: Long = clock()
        private set

    private val _events = MutableSharedFlow<RemoteMessage.Event>(extraBufferCapacity = 512)
    val events: SharedFlow<RemoteMessage.Event> = _events

    private val _frames = MutableSharedFlow<BinaryFrame>(extraBufferCapacity = 1024)
    val frames: SharedFlow<BinaryFrame> = _frames

    private val listeners = java.util.concurrent.CopyOnWriteArrayList<(RemoteMessage.Event) -> Unit>()
    private val frameListeners = java.util.concurrent.CopyOnWriteArrayList<(BinaryFrame) -> Unit>()

    fun addEventListener(l: (RemoteMessage.Event) -> Unit) { listeners += l }
    fun removeEventListener(l: (RemoteMessage.Event) -> Unit) { listeners -= l }
    fun addFrameListener(l: (BinaryFrame) -> Unit) { frameListeners += l }
    fun removeFrameListener(l: (BinaryFrame) -> Unit) { frameListeners -= l }

    val isOpen get() = sender != null

    /** A request on its way: sent already, its answer still to come. */
    inner class Call internal constructor(private val id: String, private val answer: CompletableDeferred<JsonObject>) {
        suspend fun await(timeoutMs: Long = defaultTimeoutMs): JsonObject = try {
            withTimeout(timeoutMs) { answer.await() }
        } catch (e: TimeoutCancellationException) {
            throw RemoteException(ErrorCodes.TIMEOUT, "The Mac didn't answer in time.")
        } finally {
            pending.remove(id)
        }
    }

    /**
     * Sends [method] now and returns the call to await. Throws an [RemoteException.unsent] one when there is no socket
     * or it refused the message, so nothing reached the Mac. [via]: a socket other than the current one (a fresh
     * connection saying hello before it takes over).
     */
    fun begin(method: String, params: JsonObject = EmptyJson, via: ((String) -> Boolean)? = null): Call {
        val send = via ?: sender ?: throw RemoteException(ErrorCodes.OFFLINE, OFFLINE_MESSAGE, unsent = true)
        val id = nextId.getAndIncrement().toString()
        val answer = CompletableDeferred<JsonObject>()
        pending[id] = Waiting(answer, send, clock())
        val sent = runCatching { send(RemoteMessage.Request(id, method, params).encode()) }.getOrDefault(false)
        if (!sent) {
            pending.remove(id)
            throw RemoteException(ErrorCodes.OFFLINE, OFFLINE_MESSAGE, unsent = true)
        }
        return Call(id, answer)
    }

    suspend fun call(method: String, params: JsonObject = EmptyJson, timeoutMs: Long = defaultTimeoutMs, via: ((String) -> Boolean)? = null): JsonObject =
        begin(method, params, via).await(timeoutMs)

    fun sendFrame(frame: BinaryFrame): Boolean = binarySender?.invoke(frame.encode()) ?: false

    /** [events]: false for a socket that isn't the current one, whose answers still count but whose events don't. */
    fun onText(text: String, events: Boolean = true) {
        lastHeardAt = clock()
        when (val m = RemoteMessage.decode(text)) {
            is RemoteMessage.Response -> pending.remove(m.id)?.answer?.complete(m.result as? JsonObject ?: EmptyJson)
            is RemoteMessage.Failure -> pending.remove(m.id)?.answer?.completeExceptionally(RemoteException(m.code, m.message))
            is RemoteMessage.Event -> if (events) {
                listeners.forEach { runCatching { it(m) } }
                _events.tryEmit(m)
            }
            is RemoteMessage.Request, null -> Unit
        }
    }

    fun onBinary(bytes: ByteArray) {
        lastHeardAt = clock()
        val frame = BinaryFrame.decode(bytes) ?: return
        frameListeners.forEach { runCatching { it(frame) } }
        _frames.tryEmit(frame)
    }

    /** A socket opened: what it hears counts as the Mac being there. */
    fun heard() { lastHeardAt = clock() }

    /** The socket closed: every waiting call fails now rather than at its timeout. */
    fun failAll(message: String = CLOSED_MESSAGE) {
        sender = null
        binarySender = null
        val waiting = pending.values.toList()
        pending.clear()
        waiting.forEach { it.answer.completeExceptionally(RemoteException(ErrorCodes.OFFLINE, message)) }
    }

    /** The socket [via] closed: the calls sent on it fail; calls on another socket go on. */
    fun failVia(via: (String) -> Boolean, message: String = CLOSED_MESSAGE) {
        if (sender === via) {
            sender = null
            binarySender = null
        }
        pending.entries.filter { it.value.via === via }.forEach { (id, w) ->
            pending.remove(id)
            w.answer.completeExceptionally(RemoteException(ErrorCodes.OFFLINE, message))
        }
    }

    val pendingCount get() = pending.size

    /** When the oldest call still waiting for its answer was sent, or null when none waits. */
    val oldestWaitingSince: Long? get() = pending.values.minOfOrNull { it.since }

    /** How many calls wait on the socket [via]. */
    fun waitingOn(via: (String) -> Boolean): Int = pending.values.count { it.via === via }
}

const val OFFLINE_MESSAGE = "Can't reach the Mac right now."
const val CLOSED_MESSAGE = "The connection to the Mac closed before it answered."
