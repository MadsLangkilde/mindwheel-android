package dk.langkilde.mindwheel.remote

import kotlinx.serialization.json.JsonObject

/**
 * A scope from `hello`: part of a [project] (a Mac older than projects sends none), or the project-wide one when [wide].
 * [shows] are the scopes whose sessions, factories and builds show while it is chosen; [all] says it shows everything
 * (the Overview). A Mac from before 2026-12-23 sends neither.
 */
data class Scope(
    val id: String,
    val title: String,
    val project: String? = null,
    val projectTitle: String? = null,
    val wide: Boolean = false,
    val shows: List<String>? = null,
    val all: Boolean = false,
) {
    companion object {
        fun parse(o: JsonObject): Scope? {
            val id = o.text("id")?.takeIf { it.isNotBlank() } ?: return null
            return Scope(id, o.string("title") ?: id, o.text("project")?.takeIf { it.isNotBlank() }, o.string("projectTitle"), o.bool("wide") == true,
                o["shows"]?.let { o.strings("shows") }, o.bool("all") == true)
        }
    }
}

/** One project's scopes for a picker: the project-wide scope first. [title] is null for scopes of no project. */
data class ScopeGroup(val project: String?, val title: String?, val scopes: List<Scope>)

object Scopes {
    /** The Mac's scopes by project, projects in the order they first appear, each with its project-wide scope first. */
    fun grouped(scopes: List<Scope>): List<ScopeGroup> =
        scopes.groupBy { it.project }.map { (project, list) ->
            val title = project?.let { p ->
                list.firstNotNullOfOrNull { s -> s.projectTitle?.takeIf { t -> t.isNotBlank() } } ?: list.firstOrNull { s -> s.wide }?.title ?: p
            }
            ScopeGroup(project, title, list.sortedByDescending { it.wide })
        }

    /**
     * The scope the phone works in: its own choice while the Mac still has it, else the Mac's current one. Without a
     * list from the Mac (not connected yet), the choice as it is.
     */
    fun resolve(chosen: String?, macCurrent: String?, scopes: List<Scope>?): String? = when {
        scopes == null -> chosen ?: macCurrent
        chosen != null && scopes.any { it.id == chosen } -> chosen
        macCurrent != null && (scopes.isEmpty() || scopes.any { it.id == macCurrent }) -> macCurrent
        else -> scopes.firstOrNull()?.id ?: chosen
    }

    /**
     * The scopes whose sessions, factories, pull requests and builds show while [current] is chosen; null shows
     * everything (no scope chosen, or the Overview that spans every scope). An older Mac doesn't say: a project-wide
     * scope then shows its project, any other only itself.
     */
    fun visible(current: String?, scopes: List<Scope>?): Set<String>? {
        current ?: return null
        val s = scopes?.firstOrNull { it.id == current } ?: return setOf(current)
        if (s.all) return null
        s.shows?.let { return it.toSet() + s.id }
        if (!s.wide) return setOf(s.id)
        if (s.project == null) return null
        return scopes.filter { it.project == s.project }.map { it.id }.toSet()
    }

    /** Whether something of [scope] shows with [visible]; one of no scope only with everything, unless [unscoped]. */
    fun shows(visible: Set<String>?, scope: String?, unscoped: Boolean = false): Boolean = when {
        visible == null -> true
        scope.isNullOrBlank() -> unscoped
        else -> scope in visible
    }

    /** Whether something that works in several scopes (a factory) shows with [visible]. */
    fun showsAny(visible: Set<String>?, scopes: Collection<String>): Boolean = visible == null || scopes.any { it in visible }

    /** How a scope reads on its own, outside its group ("Acme Go · Android"). */
    fun label(s: Scope): String =
        if (s.projectTitle.isNullOrBlank() || s.projectTitle == s.title) s.title else "${s.projectTitle} · ${s.title}"
}
