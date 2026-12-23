package dk.langkilde.mindwheel.remote

/**
 * Whether the Mac's answer about one session means the session is gone: deleted there (an incognito one archived, a
 * conversation not kept, an archived one cleared out after its days). An archived session is still found, so this
 * never stands for archived. Such a session gets a calm word on its own screen and nothing anywhere else: no error.
 */
object SessionGone {
    /** What the Mac says for a session it doesn't have, as the method error and as an action's words. */
    private const val NO_SUCH_SESSION = "no such session"

    fun of(e: Throwable): Boolean = e is RemoteException &&
        (e.code == ErrorCodes.NOT_FOUND || e.message.orEmpty().trim().trimEnd('.').lowercase() == NO_SUCH_SESSION)

    fun of(o: ActionOutcome): Boolean = o.status == ActionOutcome.Status.FAILED && says(o.speech)

    fun says(text: String): Boolean = text.trim().trimEnd('.').lowercase() == NO_SUCH_SESSION
}
