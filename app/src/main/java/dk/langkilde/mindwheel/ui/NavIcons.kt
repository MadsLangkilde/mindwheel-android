package dk.langkilde.mindwheel.ui

import androidx.compose.ui.graphics.vector.ImageVector

/** A section's icon from MindWheel's own set, as the set's file name: by its id, else by the Mac's SF Symbol name. */
fun sectionIconName(id: String, sfSymbol: String = ""): String = when (id) {
    "home" -> "home"
    "today" -> "today"
    "inbox" -> "inbox"
    "notes" -> "note"
    "skills" -> "skills"
    "sharing" -> "lock"
    "decisions" -> "decision"
    "meetings" -> "meetings"
    "meetingNotes" -> "meeting-notes"
    "discussions" -> "sessions"
    "ideas" -> "idea"
    "research" -> "research"
    "facts" -> "facts"
    "followups" -> "follow-ups"
    "references" -> "bookmark"
    "backlog" -> "backlog"
    "pullRequests", "prs" -> "pull-request"
    "sessions", "assistant" -> "sessions"
    "reminders" -> "reminders"
    "goals" -> "goals"
    "architecture" -> "architecture"
    "overview", "work" -> "work"
    "myWork" -> "my-work"
    "factories" -> "factory"
    "test", "testing" -> "test"
    "strategies" -> "strategy"
    "project", "projects" -> "projects"
    "instances" -> "instances"
    "knowledge" -> "knowledge"
    "tags" -> "tags"
    "people" -> "people"
    "voice" -> "voice"
    "allActions" -> "all-actions"
    "connection" -> "connection"
    "more" -> "more"
    "usage" -> "usage"
    "ask" -> "ask"
    "network" -> "network"
    "settings" -> "settings"
    "outside" -> "outside-sessions"
    else -> symbolIconName(sfSymbol)
}

private fun symbolIconName(name: String): String = when {
    name.isBlank() -> "note"
    "magnifyingglass" in name -> "search"
    name.startsWith("note") || "pencil" in name -> "note"
    "bubble" in name -> "sessions"
    "checklist" in name || "checkmark" in name -> "follow-ups"
    "person" in name -> "people"
    "lightbulb" in name -> "idea"
    "bookmark" in name -> "bookmark"
    "hammer" in name || "wrench" in name -> "factory"
    "flask" in name || "testtube" in name -> "test"
    "bell" in name -> "reminders"
    "calendar" in name || "sun" in name -> "today"
    "tray" in name -> "inbox"
    "flag" in name || "mountain" in name -> "goals"
    "gear" in name -> "settings"
    "folder" in name -> "projects"
    "list" in name -> "backlog"
    "doc" in name || "book" in name -> "knowledge"
    else -> "note"
}

/** A section's icon in its selected state: the set's filled or duotone variant. */
fun sectionIcon(id: String, sfSymbol: String = ""): ImageVector =
    sectionIconName(id, sfSymbol).let { MwIcons.named("$it-fill") ?: MwIcons.named(it) } ?: MwIcons.NoteFill

/** A section's icon at rest: the set's outline. Tabs show it while they aren't selected. */
fun sectionIconOutlined(id: String, sfSymbol: String = ""): ImageVector =
    MwIcons.named(sectionIconName(id, sfSymbol)) ?: MwIcons.Note
