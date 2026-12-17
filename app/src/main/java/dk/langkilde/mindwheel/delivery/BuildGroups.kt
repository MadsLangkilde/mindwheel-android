package dk.langkilde.mindwheel.delivery

/** How Test lays out builds: each target's newest on its card, the older ones folded under it. */
object BuildGroups {
    /**
     * The builds of each of [targets] that aren't on its card ([onCard]), newest first, and under null those of no
     * target listed there.
     */
    fun older(targets: List<String>, deliveries: List<Delivery>, onCard: Set<String>): Map<String?, List<Delivery>> {
        val rest = deliveries.withIndex().filter { it.value.id !in onCard }
            .sortedWith(compareByDescending<IndexedValue<Delivery>> { it.value.created ?: Double.NEGATIVE_INFINITY }.thenBy { it.index })
            .map { it.value }
        return rest.groupBy { d -> d.target?.takeIf { it in targets } }
    }

    /** What "Delete older builds" deletes: all but those still building, which have to be stopped first. */
    fun deletable(builds: List<Delivery>): List<Delivery> = builds.filter { !it.isBuilding }
}

/**
 * Whether Test can build yet: the choice of what to build and the Build buttons wait for the Mac's answers to
 * `test.status` and `test.sources`. What came last time shows at once meanwhile, marked as being checked; with nothing
 * from before, a spinner says what it waits for, though only after a moment, so a quick answer never flashes it.
 */
enum class TestReadiness {
    /** Nothing to show yet, and only just asked: show nothing. */
    QUIET,
    /** Nothing to show yet, after a moment: the spinner and what it waits for. */
    WAITING,
    /** Last time's answers show, being checked: Build stays locked. */
    CHECKING,
    READY;

    val locked: Boolean get() = this != READY

    companion object {
        fun of(statusAnswered: Boolean, sourcesAnswered: Boolean, haveStatus: Boolean, haveSources: Boolean, waitedAMoment: Boolean): TestReadiness = when {
            statusAnswered && sourcesAnswered -> READY
            haveStatus && haveSources -> CHECKING
            waitedAMoment -> WAITING
            else -> QUIET
        }
    }
}
