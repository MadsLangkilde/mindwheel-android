package dk.langkilde.mindwheel.remote

import kotlinx.serialization.json.JsonObject

/** An answer to a session's `foreignFolder` offer, as `session.folder` takes it. */
sealed class FolderAnswer(val add: Boolean) {
    data object AddAsProject : FolderAnswer(true)
    /** Added as a project, and shown in the scope picked on the phone too. */
    data class AddTo(val scope: String) : FolderAnswer(true)
    data object NotNow : FolderAnswer(false)
    data object Never : FolderAnswer(false)

    fun params(session: String): JsonObject = jsonOf(
        "id" to session,
        "add" to add,
        "include_in" to (this as? AddTo)?.scope,
        "never" to if (this == Never) true else null,
    )

    companion object {
        /** The folder's last part: "app" for "/Users/me/projects/app". */
        fun name(folder: String): String = folder.trimEnd('/').substringAfterLast('/').ifEmpty { folder }
    }
}
