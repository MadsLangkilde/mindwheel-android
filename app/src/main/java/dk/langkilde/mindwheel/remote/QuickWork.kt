package dk.langkilde.mindwheel.remote

import kotlinx.serialization.json.JsonObject

/**
 * Tasks made straight from a short form instead of through a session (`work.create`): one work item per line in the
 * project's tracker, assigned to the user, optionally queued first in a factory (`factory.queue`). Only Macs with the
 * `quickWork` feature have it.
 */
object QuickWork {
    const val FEATURE = "quickWork"

    fun supported(hello: HelloInfo?): Boolean = hello?.features?.contains(FEATURE) == true

    private val markers = listOf("- [ ] ", "- ", "* ", "• ")
    private val numbered = Regex("""^\d+[.)]\s+""")

    /** The tasks [text] makes, as the Mac reads it: each non-empty line, list markers dropped. */
    fun titles(text: String): List<String> = text.lines().map { line ->
        var t = line.trim()
        markers.firstOrNull { t.startsWith(it) }?.let { t = t.removePrefix(it) }
        t.replaceFirst(numbered, "").trim()
    }.filter { it.isNotEmpty() }

    /** A description goes with a task only when there is just one. */
    fun takesDescription(text: String): Boolean = titles(text).size <= 1

    fun createLabel(count: Int): String = if (count > 1) "Create $count tasks" else "Create task"

    /**
     * `work.create`'s params. With [factory] the tasks are queued there, and [start] starts or resumes it when it
     * isn't taking work.
     */
    fun params(scope: String?, text: String, bug: Boolean, description: String, factory: String?, start: Boolean): JsonObject =
        jsonOf(
            "scope" to scope,
            "text" to text,
            "kind" to if (bug) "bug" else "pbi",
            "description" to description.trim().takeIf { it.isNotEmpty() && titles(text).size == 1 },
            "factory" to factory,
            "start" to (factory != null && start).takeIf { it },
        )

    /** `factory.queue`'s params: [remove] takes them out of the queue again. */
    fun queueParams(factory: String, workItems: List<Int>, remove: Boolean = false): JsonObject =
        jsonOf("factory" to factory, "work_items" to workItems.map { it.toString() }, "remove" to remove.takeIf { it })

    data class Created(val id: Int?, val title: String)
    data class Failed(val title: String, val error: String)

    /** What `work.create` did; [text] is what to show, as the Mac says it. */
    data class Result(val created: List<Created>, val failed: List<Failed>, val queuedIn: String?, val started: Boolean, val text: String) {
        val anyFailed get() = failed.isNotEmpty()

        companion object {
            fun parse(o: JsonObject): Result {
                val created = o.objects("created").map { Created(it.int("id"), it.string("title").orEmpty()) }
                val failed = o.objects("failed").map { Failed(it.string("title").orEmpty(), it.string("error").orEmpty()) }
                val text = o.string("text")?.takeIf { it.isNotBlank() } ?: when {
                    created.isEmpty() && failed.isEmpty() -> "Nothing was created."
                    failed.isEmpty() -> "Created ${created.size} task${if (created.size == 1) "" else "s"}."
                    else -> "Couldn't create ${failed.joinToString { "“${it.title}”" }}: ${failed.first().error}"
                }
                return Result(created, failed, o.string("queuedIn"), o.bool("started") == true, text)
            }
        }
    }
}
