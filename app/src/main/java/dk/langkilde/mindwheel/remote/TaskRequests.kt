package dk.langkilde.mindwheel.remote

import kotlinx.serialization.json.JsonObject

/**
 * Teams on a MindWheel (remote-api.md, "Members and roles" and "Task requests"): each member has a role there, each
 * factory says how each role adds tasks to it, and tasks from someone who needs approval wait as a request until the
 * owner or an admin approves or declines it. Only Macs with the `approvals` feature have it.
 */
enum class MemberRole(val id: String, val title: String, val summary: String) {
    ADMIN("admin", "Admin", "Approves others' tasks. Also answers, starts and stops the factories shared with them."),
    MEMBER("member", "Member", "Does what each factory's sharing allows, and adds tasks as each factory says."),
    VIEWER("viewer", "Viewer", "Only looks: never answers, controls, changes or adds, whatever a factory's sharing says.");

    companion object {
        fun of(id: String?) = entries.firstOrNull { it.id == id }
    }
}

/** How someone may add tasks to a factory. */
enum class TaskAdding(val id: String, val title: String) {
    DIRECT("direct", "Add directly"),
    APPROVAL("approval", "Needs approval"),
    NEVER("never", "Can't add");

    companion object {
        fun of(id: String?) = entries.firstOrNull { it.id == id }
    }
}

/** One factory's rule for adding tasks (`sharing.adding`): a way per role, and exceptions per person (key id). */
data class FactoryAdding(val roles: Map<MemberRole, TaskAdding> = DEFAULTS, val people: Map<String, TaskAdding> = emptyMap()) {
    fun mode(role: MemberRole): TaskAdding = roles[role] ?: DEFAULTS[role] ?: TaskAdding.NEVER

    fun withRole(role: MemberRole, mode: TaskAdding) = copy(roles = roles + (role to mode))

    /** [mode] null: they add as their role says. */
    fun withPerson(id: String, mode: TaskAdding?) = copy(people = if (mode == null) people - id else people + (id to mode))

    fun toJson(): JsonObject = jsonOf(
        "roles" to MemberRole.entries.associate { it.id to mode(it).id },
        "people" to people.mapValues { it.value.id },
    )

    companion object {
        val DEFAULTS = mapOf(MemberRole.ADMIN to TaskAdding.DIRECT, MemberRole.MEMBER to TaskAdding.APPROVAL, MemberRole.VIEWER to TaskAdding.NEVER)

        fun parse(o: JsonObject?): FactoryAdding? {
            o ?: return null
            val r = o.obj("roles")
            val roles = DEFAULTS + MemberRole.entries.mapNotNull { role -> TaskAdding.of(r.string(role.id))?.let { role to it } }
            val p = o.obj("people")
            val people = p?.keys?.mapNotNull { k -> TaskAdding.of(p.string(k))?.let { k to it } }?.toMap().orEmpty()
            return FactoryAdding(roles, people)
        }
    }
}

/** A request to add tasks to a factory, as `factory.requests` gives it. */
data class TaskRequest(
    val id: String,
    val factory: String,
    val factoryName: String,
    val byId: String,
    val byName: String,
    val byEmail: String,
    val byDevice: String,
    val byRole: MemberRole,
    val byWords: String,
    val titles: List<String>,
    val items: List<Int>,
    val kind: String,
    val description: String?,
    val scope: String,
    val start: Boolean,
    val at: Double,
    val status: Status,
    val headline: String,
    val decidedBy: String?,
    val decidedAt: Double?,
    val note: String?,
    val created: List<Int>,
    val problem: String?,
    val mine: Boolean,
    val canDecide: Boolean,
) {
    enum class Status(val id: String, val title: String) {
        PENDING("pending", "Waiting for approval"),
        APPROVED("approved", "Approved"),
        DECLINED("declined", "Declined"),
        WITHDRAWN("withdrawn", "Withdrawn"),
        FAILED("failed", "Couldn't be made");

        companion object {
            fun of(id: String?) = entries.firstOrNull { it.id == id } ?: PENDING
        }
    }

    val isPending get() = status == Status.PENDING

    /** What it adds, one line each: the titles, or the work items it queues. */
    val what: List<String> get() = titles + items.map { "#$it" }

    /** Who asked: "Anna · Member · Anna's Pixel". */
    val who: String get() = listOf(byName.ifBlank { "Someone" }, byRole.title, byDevice).filter { it.isNotBlank() }.joinToString(" · ")

    /** How it went, for the requester: "Approved by Mads · #41, #42" or "Declined by Mads: Next sprint". */
    val outcome: String get() = buildString {
        append(status.title)
        decidedBy?.takeIf { it.isNotBlank() && status != Status.WITHDRAWN }?.let { append(" by $it") }
        if (created.isNotEmpty()) append(" · " + created.joinToString { "#$it" })
        note?.takeIf { it.isNotBlank() }?.let { append(": $it") }
        problem?.takeIf { it.isNotBlank() }?.let { append(" ($it)") }
    }

    companion object {
        fun parse(o: JsonObject): TaskRequest? {
            val id = o.string("id") ?: return null
            val by = o.obj("by")
            val titles = o.strings("titles")
            val items = o.array("items").mapNotNull { (it as? kotlinx.serialization.json.JsonPrimitive)?.content?.toDoubleOrNull()?.toInt() }
            val factoryName = o.string("factoryName") ?: "a factory"
            val name = by.string("name") ?: ""
            return TaskRequest(
                id = id, factory = o.string("factory") ?: "", factoryName = factoryName,
                byId = by.string("id") ?: "", byName = name, byEmail = by.string("email") ?: "", byDevice = by.string("device") ?: "",
                byRole = MemberRole.of(by.string("role")) ?: MemberRole.MEMBER, byWords = by.string("words") ?: "",
                titles = titles, items = items, kind = o.string("kind") ?: "pbi", description = o.string("description"),
                scope = o.string("scope") ?: "", start = o.bool("start") == true, at = o.double("at") ?: 0.0,
                status = Status.of(o.string("status")),
                headline = o.string("headline") ?: "${name.ifBlank { "Someone" }} wants to add ${TaskRequests.count(titles.size + items.size)} to $factoryName",
                decidedBy = o.string("decidedBy"), decidedAt = o.double("decidedAt"), note = o.string("note"),
                created = o.array("created").mapNotNull { (it as? kotlinx.serialization.json.JsonPrimitive)?.content?.toDoubleOrNull()?.toInt() },
                problem = o.string("problem"), mine = o.bool("mine") == true, canDecide = o.bool("canDecide") == true,
            )
        }

        fun list(o: JsonObject): List<TaskRequest> = o.objects("requests").mapNotNull(::parse)
    }
}

object TaskRequests {
    const val FEATURE = "approvals"
    const val CHANGED = "factory.requests.changed"

    fun supported(hello: HelloInfo?): Boolean = hello?.features?.contains(FEATURE) == true

    fun count(n: Int) = if (n == 1) "1 task" else "$n tasks"

    /** The requests that wait on this phone's user: pending, and this connection may decide them. */
    fun needsYou(list: List<TaskRequest>): List<TaskRequest> = list.filter { it.isPending && it.canDecide }

    /** Pending first, then the rest as the Mac sent them (newest first). */
    fun ordered(list: List<TaskRequest>): List<TaskRequest> = list.filter { it.isPending } + list.filterNot { it.isPending }

    fun listParams(factory: String? = null, pendingOnly: Boolean = false): JsonObject =
        jsonOf("factory" to factory, "status" to "pending".takeIf { pendingOnly })

    fun decideParams(id: String, approve: Boolean, note: String? = null): JsonObject =
        jsonOf("id" to id, "decision" to if (approve) "approve" else "decline", "note" to note?.trim()?.takeIf { it.isNotEmpty() })

    fun withdrawParams(id: String): JsonObject = jsonOf("id" to id)

    /** `work.create` for a factory on someone else's MindWheel: one task per line of [text]. */
    fun addParams(factory: String, text: String): JsonObject = jsonOf("factory" to factory, "text" to text)

    /** What adding tasks to someone else's factory did: in at once, or waiting for approval; [text] to show. */
    data class Added(val pending: Boolean, val text: String, val request: TaskRequest?)

    fun added(o: JsonObject): Added {
        val pending = o.string("status") == "pending"
        val request = o.obj("request")?.let(TaskRequest::parse)
        val text = o.string("text")?.takeIf { it.isNotBlank() } ?: QuickWork.Result.parse(o).text
        return Added(pending, text, request)
    }
}
