package dk.langkilde.mindwheel.remote

import kotlinx.serialization.json.JsonObject

/**
 * A fact waiting for the user's yes or no, from `facts.pending`: a new one ([isChange] false), or a change to the
 * fact [updates] (titled [updatesTitle]).
 */
data class PendingFact(
    val id: String,
    val title: String,
    val scope: String,
    val isChange: Boolean,
    val text: String? = null,
    val reason: String? = null,
    val question: String? = null,
    val updates: String? = null,
    val updatesTitle: String? = null,
    val proposedBy: String? = null,
) {
    companion object {
        fun parse(o: JsonObject): PendingFact? {
            val id = o.text("id")?.takeIf { it.isNotBlank() } ?: return null
            fun s(k: String) = o.string(k)?.trim()?.takeIf { it.isNotEmpty() }
            return PendingFact(
                id = id,
                title = s("title") ?: "Untitled fact",
                scope = s("scope").orEmpty(),
                isChange = o.string("kind") == "change",
                text = s("text"),
                reason = s("reason"),
                question = s("question"),
                updates = o.text("updates")?.takeIf { it.isNotBlank() },
                updatesTitle = s("updatesTitle"),
                proposedBy = s("proposedBy"),
            )
        }
    }
}

/** `facts.pending`'s answer; [supported] is false on a Mac older than it, which has only `facts.proposed` per scope. */
data class PendingFacts(val supported: Boolean, val entries: List<PendingFact>) {
    /** The entries by scope, in [order] (the Mac's scopes), then scopes it doesn't list, then those without one. */
    fun byScope(order: List<String>): List<Pair<String, List<PendingFact>>> {
        val grouped = entries.groupBy { it.scope }
        val keys = order.filter { it in grouped } + grouped.keys.filter { it !in order && it.isNotEmpty() } +
            listOf("").filter { it in grouped }
        return keys.map { it to grouped.getValue(it) }
    }

    companion object {
        val MISSING = PendingFacts(false, emptyList())

        fun parse(o: JsonObject) = PendingFacts(true, o.objects("entries").mapNotNull(PendingFact::parse))

        /**
         * The facts waiting in [scope] (every scope with none). A Mac from before 2026-12-23 answers with every scope's:
         * [visible] ([Scopes.visible]) then keeps those of the scopes [scope] shows, unless [macFilters].
         */
        suspend fun load(
            scope: String? = null,
            visible: Set<String>? = null,
            macFilters: Boolean = true,
            call: suspend (String, JsonObject) -> JsonObject,
        ): PendingFacts = try {
            val all = parse(call("facts.pending", jsonOf("scope" to scope)))
            if (macFilters) all else all.copy(entries = all.entries.filter { Scopes.shows(visible, it.scope, unscoped = true) })
        } catch (e: RemoteException) {
            if (!e.isUnknownMethod) throw e
            MISSING
        }

        /** `facts.decide`: what the Mac says it did, or a sentence of the phone's own when it says nothing. */
        suspend fun decide(fact: PendingFact, approve: Boolean, call: suspend (String, JsonObject) -> JsonObject): String {
            val r = call("facts.decide", jsonOf("id" to fact.id, "decision" to if (approve) "approve" else "decline"))
            return r.string("message")?.trim()?.takeIf { it.isNotEmpty() } ?: doneText(fact, approve)
        }

        fun doneText(fact: PendingFact, approve: Boolean): String = when {
            fact.isChange && approve -> "Updated “${fact.updatesTitle ?: fact.title}”."
            fact.isChange -> "Kept “${fact.updatesTitle ?: fact.title}” as it is."
            approve -> "Added “${fact.title}”."
            else -> "Declined “${fact.title}”."
        }
    }
}
