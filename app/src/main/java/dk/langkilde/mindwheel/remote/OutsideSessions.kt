package dk.langkilde.mindwheel.remote

import kotlinx.serialization.json.JsonObject

/**
 * A Claude Code session started outside MindWheel (a terminal, Claude desktop, another app) in a project's folder, as
 * `outside.list` and `outside.get` give it. [updated] is in seconds since 1970; [activeNow]: written to in the last
 * two minutes.
 */
data class OutsideSession(
    val id: String,
    val title: String,
    val origin: String,
    val originTitle: String,
    val scope: String?,
    val cwd: String,
    val updated: Double,
    val activeNow: Boolean,
    val ignored: Boolean,
) {
    /** "Started in Terminal · 5m ago". */
    fun caption(nowSeconds: Double = System.currentTimeMillis() / 1000.0): String =
        "Started in $originTitle · " + if (activeNow) "active now" else TimeText.ago(updated, nowSeconds)

    val togetherText: String
        get() = "Work on It Together shares this same session with $originTitle: $originTitle shows what you write here " +
            "once the session is opened there again. Writing below works on it together."

    val takeOverText: String
        get() = "Take It Over: MindWheel carries on with a copy of its own; the session in $originTitle stays as it was."

    val activeWarning: String
        get() = "$originTitle wrote to it in the last two minutes. While it works there, wait for it to finish before writing here."

    /** What the notice says once it is carried on in MindWheel as [sessionTitle]. */
    fun continuedText(carry: String, sessionTitle: String = title): String =
        if (carry == TAKE_OVER) "MindWheel takes “$sessionTitle” over with a copy of its own; the session in $originTitle stays as it was."
        else "“$sessionTitle” is shared with $originTitle: what's said there shows here, and you can write from either place."

    val ignoredText: String get() = "“$title” is under Ignored in the session list; Show Again there brings it back."

    fun shownAgainText(scopeTitle: String?): String =
        "“$title” shows with " + (scopeTitle?.let { "$it's sessions" } ?: "its project's sessions") + " again."

    companion object {
        const val TOGETHER = "together"
        const val TAKE_OVER = "takeOver"

        fun parse(o: JsonObject): OutsideSession? {
            val id = o.text("id")?.takeIf { it.isNotBlank() } ?: return null
            val origin = o.string("origin") ?: "other"
            return OutsideSession(
                id = id,
                title = o.string("title")?.takeIf { it.isNotBlank() } ?: "Session",
                origin = origin,
                originTitle = o.string("originTitle")?.takeIf { it.isNotBlank() } ?: originTitle(origin),
                scope = o.string("scope")?.takeIf { it.isNotBlank() },
                cwd = o.string("cwd").orEmpty(),
                updated = o.double("updated") ?: 0.0,
                activeNow = o.bool("activeNow") == true,
                ignored = o.bool("ignored") == true,
            )
        }

        /** `sessions[]` of `outside.list`'s data, newest first. */
        fun list(data: JsonObject?): List<OutsideSession> =
            data.objects("sessions").mapNotNull(::parse).distinctBy { it.id }.sortedByDescending { it.updated }

        fun originTitle(origin: String): String = when (origin) {
            "terminal" -> "Terminal"
            "desktop" -> "Claude desktop"
            else -> "another app"
        }
    }
}

/** One line of what was said in an outside session (`outside.get` `items[]`): user, assistant or tool. */
data class OutsideItem(val role: String, val text: String, val at: Double? = null) {
    /** A tool line's text is "Tool\tdetail": the detail, or the tool's name when there is none. */
    val toolText: String get() = text.split('\t', limit = 2).let { if (it.size > 1) it[1] else it[0] }

    companion object {
        fun parse(o: JsonObject): OutsideItem? {
            val text = o.string("text")?.takeIf { it.isNotBlank() } ?: return null
            return OutsideItem(o.string("role") ?: "assistant", text, o.double("at"))
        }
    }
}

/** `outside.get`: the session and what was said in it. */
data class OutsideConversation(val session: OutsideSession?, val items: List<OutsideItem>) {
    companion object {
        fun parse(data: JsonObject?): OutsideConversation =
            OutsideConversation(data.obj("session")?.let(OutsideSession::parse), data.objects("items").mapNotNull(OutsideItem::parse))
    }
}
