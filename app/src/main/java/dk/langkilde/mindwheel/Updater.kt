package dk.langkilde.mindwheel

import dk.langkilde.mindwheel.remote.ActionOutcome
import dk.langkilde.mindwheel.remote.AppUpdate
import dk.langkilde.mindwheel.remote.ConnectionState
import dk.langkilde.mindwheel.remote.EmptyJson
import dk.langkilde.mindwheel.remote.ErrorCodes
import dk.langkilde.mindwheel.remote.RemoteException
import dk.langkilde.mindwheel.remote.RemoteMessage
import dk.langkilde.mindwheel.remote.UpdateCheck
import dk.langkilde.mindwheel.remote.UpdateProgress
import dk.langkilde.mindwheel.remote.UpdateRun
import dk.langkilde.mindwheel.remote.bool
import dk.langkilde.mindwheel.remote.jsonOf
import dk.langkilde.mindwheel.remote.string
import dk.langkilde.mindwheel.remote.userMessage
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject

/**
 * Updates MindWheel on the active Mac from the phone: checks the release feed through the Mac, starts the update,
 * follows `app.update.progress`, keeps the offline message away while MindWheel restarts, and says it is done once
 * the phone is connected to the new version. The steps are [AppUpdate]'s.
 */
class MacUpdater(private val app: MindWheelApp) {
    private val _run = MutableStateFlow<UpdateRun>(UpdateRun.Idle)
    val run: StateFlow<UpdateRun> = _run

    private val _check = MutableStateFlow<UpdateCheck?>(null)
    /** What the last check said, for this Mac. */
    val check: StateFlow<UpdateCheck?> = _check

    private val _checking = MutableStateFlow(false)
    val checking: StateFlow<Boolean> = _checking

    private val _problem = MutableStateFlow<String?>(null)
    /** Why the last check failed. */
    val problem: StateFlow<String?> = _problem

    private var waiting: Job? = null
    private var wasConnected = false

    /** The Mac can update itself from the phone (`update` in `hello.features`). */
    val supported: Boolean get() = app.connection.lastHello.value?.canUpdate == true

    suspend fun check(): UpdateCheck? {
        _checking.value = true
        return try {
            UpdateCheck.parse(call("app.update.check", EmptyJson, 60_000)).also {
                _check.value = it
                _problem.value = null
                // One already runs (started on the Mac, or before the phone came back): show where it is.
                if (it.busy && it.progress != null && _run.value == UpdateRun.Idle) onProgressOf(it.progress)
            }
        } catch (e: Exception) {
            if (e !is kotlinx.coroutines.CancellationException) _problem.value = e.userMessage()
            null
        } finally {
            _checking.value = false
        }
    }

    /** Starts updating to [version] (the offer the user confirmed). */
    fun install(version: String) {
        if (_run.value.let { it is UpdateRun.Starting || it is UpdateRun.Going || it is UpdateRun.Restarting }) return
        set(AppUpdate.started(version))
        app.scope.launch {
            try {
                val r = call("app.update.install", jsonOf("version" to version), 30_000)
                set(AppUpdate.installAnswered(_run.value, r.bool("started") == true, r.string("version")))
            } catch (e: RemoteException) {
                // The socket closed after the request went out: MindWheel may already be restarting.
                if (e.code == ErrorCodes.OFFLINE && !e.unsent) set(UpdateRun.Restarting(version, System.currentTimeMillis()))
                else set(UpdateRun.Failed(version, e.userMessage()))
            } catch (e: Exception) {
                if (e !is kotlinx.coroutines.CancellationException) set(UpdateRun.Failed(version, e.userMessage()))
            }
        }
    }

    /** Done or failed: back to where the user was. */
    fun dismiss() {
        waiting?.cancel()
        _run.value = UpdateRun.Idle
        app.connection.endQuietRestart()
    }

    /** Another Mac: nothing of this one's update stays. */
    fun forget() {
        dismiss()
        _check.value = null
        _problem.value = null
    }

    fun onEvent(e: RemoteMessage.Event) {
        if (e.name != "app.update.progress") return
        onProgressOf(UpdateProgress.parse(e.data) ?: return)
    }

    private fun onProgressOf(p: UpdateProgress) = set(AppUpdate.onProgress(_run.value, p, System.currentTimeMillis()))

    fun onConnection(s: ConnectionState) {
        val connected = s is ConnectionState.Connected
        if (wasConnected && !connected) set(AppUpdate.onDisconnected(_run.value, System.currentTimeMillis()))
        if (connected && !wasConnected && _run.value is UpdateRun.Restarting) {
            app.scope.launch {
                val running = check()?.running ?: (s as ConnectionState.Connected).hello.appVersion
                set(AppUpdate.onReconnected(_run.value, running))
                app.connection.endQuietRestart()
            }
        }
        wasConnected = connected
    }

    private fun set(next: UpdateRun) {
        _run.value = next
        if (next.expectsRestart) app.connection.expectRestart(AppUpdate.COME_BACK_MS)
        if (next is UpdateRun.Failed || next is UpdateRun.Done) app.connection.endQuietRestart()
        if (next is UpdateRun.Restarting && waiting?.isActive != true) {
            waiting = app.scope.launch {
                delay(AppUpdate.COME_BACK_MS)
                set(AppUpdate.timedOut(_run.value, System.currentTimeMillis()))
            }
        }
        if (next !is UpdateRun.Restarting) waiting?.cancel()
    }

    /** The method, or the action of the same name on a Mac that offers it only as an action. */
    private suspend fun call(method: String, params: JsonObject, timeoutMs: Long): JsonObject = try {
        app.call(method, params, timeoutMs)
    } catch (e: RemoteException) {
        if (!e.isUnknownMethod) throw e
        val o = app.runAction(method, params)
        if (o.status == ActionOutcome.Status.FAILED) throw RemoteException(ErrorCodes.FAILED, o.speech.ifBlank { "MindWheel on the Mac can't do that." })
        o.data
    }
}
