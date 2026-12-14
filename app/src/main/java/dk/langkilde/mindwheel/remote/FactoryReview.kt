package dk.langkilde.mindwheel.remote

import kotlinx.serialization.json.JsonObject

/**
 * Answering a factory's request to review a pull request it opened but leaves to the user to complete
 * (`waits.kind: review`, `factory.review`). Only Macs with the `factoryReview` feature have it.
 */
object FactoryReview {
    const val FEATURE = "factoryReview"

    fun supported(hello: HelloInfo?): Boolean = hello?.features?.contains(FEATURE) == true

    enum class Decision(val id: String, val pending: String) {
        APPROVE("approve", "Approving…"),
        CHANGES("changes", "Sending your changes…"),
        CLAUDE("claude", "Starting a review with Claude…"),
        OTHERS("others", "Leaving it to someone else…"),
    }

    /** Whether [waits] shows the review buttons; without the Mac's feature only its text shows. */
    fun showsButtons(waits: FactoryBoard.Waits?, hello: HelloInfo?): Boolean = waits?.isReview == true && supported(hello)

    fun params(factory: String, workItem: Int, decision: Decision, note: String? = null): JsonObject = jsonOf(
        "factory" to factory,
        "work_item" to workItem,
        "decision" to decision.id,
        "note" to note?.trim()?.takeIf { decision == Decision.CHANGES && it.isNotEmpty() },
    )

    /** The review session `claude` started, when the answer names it. */
    fun reviewSession(data: JsonObject): String? =
        (data.text("session") ?: data.obj("session")?.text("id"))?.takeIf { it.isNotBlank() }
}
