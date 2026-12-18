package dk.langkilde.mindwheel.remote

import kotlinx.serialization.json.JsonObject

/**
 * A session asks whether to move its work item on the tracker's board (`trackerAsk`; docs/remote-api.md "Work items
 * on the board"): move it to the [suggestedColumn] (an Azure DevOps board column, which may keep the state) or set the
 * [suggested] state, another column or state, or leave it, and whether to remember the choice. Answered with
 * `session.tracker`.
 */
data class TrackerAsk(
    val workItem: Int,
    val title: String,
    val type: String,
    val event: String,
    val current: String,
    val suggested: String?,
    val states: List<State>,
    val tracker: String,
    val question: String,
    val remember: List<Remember>,
    val reason: String?,
    val column: String? = null,
    val columns: List<Column> = emptyList(),
    val suggestedColumn: String? = null,
) {
    data class State(val name: String, val category: String)

    /** A board column and the state it keeps this type in. */
    data class Column(val name: String, val state: String)

    /** "Every time for PBIs in Shop", with the tag it is for when it names one. */
    data class Remember(val title: String, val tag: String?)

    /** What "Another state…" lists: the type's states but the current one and Removed ones. Empty: type a state. */
    val otherStates: List<String>
        get() = states.filter { it.name != current && it.category != "Removed" && !it.name.equals("Removed", ignoreCase = true) }.map { it.name }

    /** What "Another column or state…" lists as columns: the board's but the one it is in. */
    val otherColumns: List<Column> get() = columns.filter { it.name != column }

    /** The primary action: "Move to In PR (stays In Progress)", else "Set to Resolved"; null when it suggests nothing. */
    val primaryTitle: String?
        get() = suggestedColumn?.let { c ->
            val keeps = columns.firstOrNull { it.name == c }?.state?.takeIf { it.isNotBlank() && it == current }
            "Move to $c" + (keeps?.let { " (stays $it)" } ?: "")
        } ?: suggested?.let { "Set to $it" }

    /** "Bug · In Progress · column Active · Azure DevOps". */
    val context: String get() = listOf(type, current, column?.let { "column $it" }.orEmpty(), tracker).filter { it.isNotBlank() }.joinToString(" · ")

    /** What happened to make it ask. */
    val happened: String?
        get() = when (event) {
            "start" -> "Implementation started"
            "pr" -> "A pull request was made"
            "merged" -> "The pull request was merged"
            else -> null
        }

    /** A line for a Needs you row: "Move #7311 on the board? · Login fails · Bug · In Progress · column Active". */
    val line: String get() = listOf("Move #$workItem on the board?", title, type, current, column?.let { "column $it" }.orEmpty()).filter { it.isNotBlank() }.joinToString(" · ")

    companion object {
        fun parse(o: JsonObject?): TrackerAsk? {
            if (o == null) return null
            val item = o.int("workItem") ?: o.text("workItem")?.toIntOrNull() ?: return null
            val title = o.string("title").orEmpty()
            val current = o.string("current").orEmpty()
            return TrackerAsk(
                workItem = item, title = title, type = o.string("type").orEmpty(), event = o.string("event").orEmpty(),
                current = current, suggested = o.string("suggested")?.takeIf { it.isNotBlank() },
                states = o.objects("states").mapNotNull { s -> s.string("name")?.takeIf { it.isNotBlank() }?.let { State(it, s.string("category").orEmpty()) } },
                tracker = o.string("tracker").orEmpty(),
                question = o.string("question")?.trim()?.takeIf { it.isNotEmpty() }
                    ?: "Move #$item${if (title.isNotBlank()) " “$title”" else ""}${if (current.isNotBlank()) " ($current)" else ""} on the board?",
                remember = o.objects("remember").mapNotNull { r -> r.string("title")?.takeIf { it.isNotBlank() }?.let { Remember(it, r.string("tag")?.takeIf { t -> t.isNotBlank() }) } },
                reason = o.string("reason")?.trim()?.takeIf { it.isNotEmpty() },
                column = o.string("column")?.takeIf { it.isNotBlank() },
                columns = o.objects("columns").mapNotNull { c -> c.string("name")?.takeIf { it.isNotBlank() }?.let { Column(it, c.string("state").orEmpty()) } },
                suggestedColumn = o.string("suggestedColumn")?.takeIf { it.isNotBlank() },
            )
        }

        /**
         * `session.tracker`: set [state] or move to [column] (or [leave] it), once or remembered by [remember];
         * [dismiss] closes the ask without moving anything or saving a rule.
         */
        fun answer(
            session: String, state: String?, leave: Boolean, remember: Remember?, column: String? = null, dismiss: Boolean = false,
        ): JsonObject = if (dismiss) jsonOf("id" to session, "dismiss" to true) else jsonOf(
            "id" to session,
            "column" to column?.takeIf { !leave },
            "state" to state?.takeIf { !leave && column == null },
            "leave" to (if (leave) true else null),
            "remember" to if (remember == null) "once" else "always",
            "tag" to remember?.tag,
        )

        /** The primary action's answer: the suggested column when there is one, else the suggested state. */
        fun primary(session: String, ask: TrackerAsk, remember: Remember?): JsonObject? = when {
            ask.suggestedColumn != null -> answer(session, null, false, remember, column = ask.suggestedColumn)
            ask.suggested != null -> answer(session, ask.suggested, false, remember)
            else -> null
        }
    }
}
