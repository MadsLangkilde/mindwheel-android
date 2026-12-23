package dk.langkilde.mindwheel.remote

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

/**
 * `reminders.list` kept to the chosen scope (remote-api.md, Only the selected scope): a reminder shows where its
 * `scope` shows; one of no scope, or of a scope that is gone, only where everything shows. The Mac does this when the
 * phone passes `scope`; one from before 2026-12-23 sends every reminder, so the phone keeps to it too.
 */
object ScopedReminders {
    fun keep(reminders: List<JsonObject>, visible: Set<String>?): List<JsonObject> =
        reminders.filter { Scopes.shows(visible, it.string("scope")) }

    /** [o], `reminders.list`'s answer, with only what [visible] shows; when that took some away, its sentence counts again. */
    fun keep(o: ActionOutcome, visible: Set<String>?): ActionOutcome {
        val data = o.dataElement as? JsonObject ?: return o
        val all = data.objects("reminders")
        val kept = keep(all, visible)
        if (kept.size == all.size) return o
        val trimmed = JsonObject(data + ("reminders" to JsonArray(kept)))
        return o.copy(speech = speech(kept), data = trimmed, dataElement = trimmed)
    }

    /** As the Mac says it: "2 reminders. The first: Call Anna, due 2026-12-24." */
    fun speech(reminders: List<JsonObject>): String {
        val first = reminders.firstOrNull() ?: return "No reminders in this scope."
        val due = first.string("due")?.takeIf { it.isNotBlank() }
        val count = if (reminders.size == 1) "1 reminder" else "${reminders.size} reminders"
        return "$count. The first: ${first.string("title").orEmpty()}" + (due?.let { ", due $it." } ?: ".")
    }

    /** Where the reminders of no scope are while [current] is chosen: the scope that shows everything; null when [current] does, or none does. */
    fun elsewhere(current: String?, scopes: List<Scope>?): String? {
        if (Scopes.visible(current, scopes) == null) return null
        return scopes?.firstOrNull { it.all }?.title
    }
}
