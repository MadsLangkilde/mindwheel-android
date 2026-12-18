package dk.langkilde.mindwheel.remote

import kotlinx.serialization.json.JsonObject

/**
 * Updating MindWheel on the Mac from the phone (docs/remote-api.md "Updating MindWheel from the phone"; the `update`
 * feature in `hello`): `app.update.check` looks at the release feed, `app.update.install` starts it, and
 * `app.update.progress` events tell how it goes until MindWheel restarts and the phone reconnects to the new version.
 */
data class UpdateCheck(
    /** The version running now, as `hello` gives it. */
    val running: String,
    val available: Boolean,
    val latest: Latest?,
    /** False when this MindWheel can't update itself; [reason] says why (a development build, no download, a bad signature). */
    val canInstall: Boolean,
    val reason: String?,
    /** `idle`, `downloading`, `installing` or `restarting`: an update already under way. */
    val state: String,
    /** The last `app.update.progress` while [busy]. */
    val progress: UpdateProgress? = null,
) {
    data class Latest(val version: String, val title: String?, val notes: List<String>, val beta: Boolean)

    /** The version to offer, when there is one this MindWheel can install. */
    val offer: Latest? get() = latest?.takeIf { available && canInstall && !AppUpdate.same(it.version, running) }

    val busy: Boolean get() = state in setOf("downloading", "verifying", "installing", "restarting")

    companion object {
        fun parse(o: JsonObject): UpdateCheck = UpdateCheck(
            running = o.text("running").orEmpty(),
            available = o.bool("available") == true,
            latest = o.obj("latest")?.let { l ->
                l.text("version")?.takeIf { it.isNotBlank() }?.let { v ->
                    Latest(v, l.string("title")?.takeIf { it.isNotBlank() }, l.strings("notes").filter { it.isNotBlank() }, l.bool("beta") == true)
                }
            },
            canInstall = o.bool("canInstall") != false,
            reason = o.string("reason")?.trim()?.takeIf { it.isNotEmpty() },
            state = o.string("state") ?: "idle",
            progress = o.obj("progress")?.let(UpdateProgress::parse),
        )
    }
}

/** One `app.update.progress` event. */
data class UpdateProgress(val version: String, val phase: String, val fraction: Double?, val message: String) {
    companion object {
        const val DOWNLOADING = "downloading"
        const val VERIFYING = "verifying"
        const val INSTALLING = "installing"
        const val RESTARTING = "restarting"
        const val FAILED = "failed"

        fun parse(o: JsonObject): UpdateProgress? {
            val phase = o.string("phase") ?: return null
            return UpdateProgress(o.text("version").orEmpty(), phase, o.double("fraction")?.coerceIn(0.0, 1.0), o.string("message").orEmpty())
        }
    }
}

/** Where an update the phone started is. */
sealed interface UpdateRun {
    data object Idle : UpdateRun

    /** `app.update.install` is on its way. */
    data class Starting(val version: String) : UpdateRun

    /** Downloading, checking or installing: [fraction] while downloading. */
    data class Going(val version: String, val phase: String, val fraction: Double?, val message: String) : UpdateRun

    /** MindWheel restarts: the phone waits for it to come back, without an offline message. */
    data class Restarting(val version: String, val sinceMillis: Long) : UpdateRun

    data class Done(val version: String) : UpdateRun

    /** It didn't work: [message] in plain words, with Try again. */
    data class Failed(val version: String, val message: String) : UpdateRun

    /** The full-screen progress shows for everything but [Idle]. */
    val shows: Boolean get() = this !is Idle

    /** The connection may drop now: MindWheel installs or restarts. */
    val expectsRestart: Boolean
        get() = this is Restarting || (this is Going && (phase == UpdateProgress.INSTALLING || phase == UpdateProgress.RESTARTING))
}

/** The update's steps, worked out from what the Mac says and the connection does. No I/O, so it can be tested. */
object AppUpdate {
    /** How long MindWheel may take to come back after it went to restart. */
    const val COME_BACK_MS = 150_000L

    /** Whether two version strings name the same version ("v1.4.0" and "1.4.0" do). */
    fun same(a: String?, b: String?): Boolean {
        fun norm(v: String?) = v?.trim()?.removePrefix("v")?.removePrefix("V")?.trim().orEmpty()
        return norm(a).isNotEmpty() && norm(a) == norm(b)
    }

    fun started(version: String): UpdateRun = UpdateRun.Starting(version)

    /** The Mac answered `app.update.install`. */
    fun installAnswered(run: UpdateRun, started: Boolean, version: String?): UpdateRun = when {
        run !is UpdateRun.Starting -> run
        started -> UpdateRun.Going(version ?: run.version, UpdateProgress.DOWNLOADING, null, "")
        else -> UpdateRun.Failed(run.version, "MindWheel on the Mac didn't start the update.")
    }

    fun onProgress(run: UpdateRun, p: UpdateProgress, now: Long): UpdateRun {
        val version = p.version.ifBlank { versionOf(run) ?: "" }
        if (run is UpdateRun.Idle || run is UpdateRun.Done) {
            // An update started elsewhere (on the Mac, or another phone) still shows, so the restart isn't a surprise.
            if (p.phase == UpdateProgress.FAILED) return run
        }
        return when (p.phase) {
            UpdateProgress.FAILED -> UpdateRun.Failed(version, p.message.ifBlank { "The update didn't finish." })
            UpdateProgress.RESTARTING -> if (run is UpdateRun.Restarting) run else UpdateRun.Restarting(version, now)
            else -> UpdateRun.Going(version, p.phase, p.fraction.takeIf { p.phase == UpdateProgress.DOWNLOADING }, p.message)
        }
    }

    /** The connection closed. While it installs or restarts, that is MindWheel restarting. */
    fun onDisconnected(run: UpdateRun, now: Long): UpdateRun = when {
        run is UpdateRun.Going && run.expectsRestart -> UpdateRun.Restarting(run.version, now)
        run is UpdateRun.Going || run is UpdateRun.Starting ->
            UpdateRun.Failed(versionOf(run).orEmpty(), "The connection to the Mac closed before the update finished. Check MindWheel on the Mac.")
        else -> run
    }

    /** Connected again, with [running] the version MindWheel says it runs now. */
    fun onReconnected(run: UpdateRun, running: String?): UpdateRun = when {
        run !is UpdateRun.Restarting -> run
        same(running, run.version) -> UpdateRun.Done(run.version)
        running.isNullOrBlank() -> UpdateRun.Done(run.version)
        else -> UpdateRun.Failed(run.version, "MindWheel restarted without updating: it still runs $running.")
    }

    /** It hasn't come back within [COME_BACK_MS]. */
    fun timedOut(run: UpdateRun, now: Long): UpdateRun =
        if (run is UpdateRun.Restarting && now - run.sinceMillis >= COME_BACK_MS)
            UpdateRun.Failed(run.version, "MindWheel didn't come back after restarting. Open it on the Mac, and the phone connects by itself.")
        else run

    /** The phase in words, for the progress screen. */
    fun phaseTitle(run: UpdateRun): String = when (run) {
        is UpdateRun.Starting -> "Starting the update…"
        is UpdateRun.Going -> when (run.phase) {
            UpdateProgress.DOWNLOADING -> "Downloading…"
            UpdateProgress.VERIFYING -> "Checking the download…"
            UpdateProgress.INSTALLING -> "Installing…"
            else -> "Updating…"
        }
        is UpdateRun.Restarting -> "Restarting MindWheel…"
        is UpdateRun.Done -> "MindWheel is updated to ${run.version}"
        is UpdateRun.Failed -> "The update didn't finish"
        UpdateRun.Idle -> ""
    }

    private fun versionOf(run: UpdateRun): String? = when (run) {
        is UpdateRun.Starting -> run.version
        is UpdateRun.Going -> run.version
        is UpdateRun.Restarting -> run.version
        is UpdateRun.Done -> run.version
        is UpdateRun.Failed -> run.version
        UpdateRun.Idle -> null
    }
}
