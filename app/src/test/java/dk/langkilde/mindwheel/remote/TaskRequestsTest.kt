package dk.langkilde.mindwheel.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskRequestsTest {
    private fun request(id: String, status: String = "pending", canDecide: Boolean = true, mine: Boolean = false) = jsonOf(
        "id" to id, "factory" to "f1", "factoryName" to "API",
        "by" to jsonOf("id" to "k-anna", "name" to "Anna", "email" to "anna@x.dk", "device" to "Anna's Pixel", "role" to "member", "words" to "a b c d"),
        "titles" to listOf("Add search", "Fix paging"), "items" to emptyList<Int>(), "kind" to "pbi", "scope" to "alpha", "start" to true,
        "at" to 1_766_000_000.0, "status" to status, "headline" to "Anna wants to add 2 tasks to API",
        "created" to if (status == "approved") listOf(41, 42) else emptyList(), "decidedBy" to "Mads".takeIf { status != "pending" },
        "note" to "Next sprint".takeIf { status == "declined" }, "mine" to mine, "canDecide" to canDecide,
    )

    @Test
    fun requestsParseWithWhoAndWhat() {
        val r = TaskRequest.parse(request("r1"))!!
        assertEquals("Anna wants to add 2 tasks to API", r.headline)
        assertEquals("Anna · Member · Anna's Pixel", r.who)
        assertEquals(listOf("Add search", "Fix paging"), r.what)
        assertTrue(r.isPending && r.start && r.canDecide)
        assertEquals(MemberRole.MEMBER, r.byRole)

        val queued = TaskRequest.parse(jsonOf("id" to "r2", "items" to listOf(12, 14.0), "status" to "approved", "created" to listOf(12, 14),
            "decidedBy" to "Bo", "by" to jsonOf("name" to "Anna", "role" to "viewer")))!!
        assertEquals(listOf("#12", "#14"), queued.what)
        assertEquals("Approved by Bo · #12, #14", queued.outcome)
        assertEquals(MemberRole.VIEWER, queued.byRole)
        assertEquals("Anna wants to add 2 tasks to a factory", queued.headline)

        val declined = TaskRequest.parse(request("r3", "declined"))!!
        assertEquals("Declined by Mads: Next sprint", declined.outcome)
        assertEquals(TaskRequest.Status.PENDING, TaskRequest.Status.of("something new"))
        assertNull(TaskRequest.parse(jsonOf("factory" to "f1")))
    }

    @Test
    fun onlyPendingOnesThisConnectionMayDecideNeedYou() {
        val list = TaskRequest.list(jsonOf("requests" to listOf(
            request("done", "approved"), request("mine", canDecide = false, mine = true), request("yours"),
        )))
        assertEquals(listOf("yours"), TaskRequests.needsYou(list).map { it.id })
        assertEquals(listOf("mine", "yours", "done"), TaskRequests.ordered(list).map { it.id })
    }

    @Test
    fun paramsSayOnlyWhatIsNeeded() {
        assertEquals(jsonOf("status" to "pending"), TaskRequests.listParams(pendingOnly = true))
        assertEquals(jsonOf("factory" to "f1"), TaskRequests.listParams("f1"))
        assertEquals(jsonOf("id" to "r", "decision" to "approve"), TaskRequests.decideParams("r", true, "  "))
        assertEquals(jsonOf("id" to "r", "decision" to "decline", "note" to "Later"), TaskRequests.decideParams("r", false, " Later "))
        assertEquals(jsonOf("factory" to "f1", "text" to "A\nB"), TaskRequests.addParams("f1", "A\nB"))
    }

    @Test
    fun addingToSomeoneElsesFactorySaysWhetherItWaits() {
        val pending = TaskRequests.added(jsonOf("status" to "pending", "created" to emptyList<Any>(), "text" to "Sent to Mads for approval: 2 tasks for API.",
            "request" to request("r1", canDecide = false, mine = true)))
        assertTrue(pending.pending)
        assertEquals("Sent to Mads for approval: 2 tasks for API.", pending.text)
        assertEquals("r1", pending.request?.id)
        val added = TaskRequests.added(jsonOf("status" to "added", "created" to listOf(jsonOf("id" to 41, "title" to "A")), "text" to ""))
        assertFalse(added.pending)
        assertEquals("Created 1 task.", added.text)
    }

    @Test
    fun addingRulesRoundTripAndKeepDefaults() {
        val a = FactoryAdding.parse(jsonOf("roles" to jsonOf("member" to "direct", "owner" to "never", "viewer" to "sometimes"),
            "people" to jsonOf("k1" to "never", "k2" to "?")))!!
        assertEquals(TaskAdding.DIRECT, a.mode(MemberRole.MEMBER))
        assertEquals(TaskAdding.DIRECT, a.mode(MemberRole.ADMIN))
        assertEquals(TaskAdding.NEVER, a.mode(MemberRole.VIEWER))
        assertEquals(mapOf("k1" to TaskAdding.NEVER), a.people)
        assertEquals(a, FactoryAdding.parse(a.toJson()))
        val b = a.withRole(MemberRole.VIEWER, TaskAdding.APPROVAL).withPerson("k3", TaskAdding.DIRECT).withPerson("k1", null)
        assertEquals(TaskAdding.APPROVAL, b.mode(MemberRole.VIEWER))
        assertEquals(mapOf("k3" to TaskAdding.DIRECT), b.people)
        assertNull(FactoryAdding.parse(null))
    }

    @Test
    fun sharingSendsAddingBackOnlyWhenTheMacGaveIt() {
        val old = FactorySharing.parse(jsonOf("visibility" to "private", "rules" to emptyList<Any>()))
        assertNull(old.adding)
        assertFalse(old.toJson().containsKey("adding"))
        val new = FactorySharing.parse(jsonOf("visibility" to "network", "rules" to emptyList<Any>(),
            "adding" to jsonOf("roles" to jsonOf("admin" to "direct", "member" to "approval", "viewer" to "never"), "people" to jsonOf("k" to "direct"))))
        assertEquals(TaskAdding.DIRECT, new.adding?.people?.get("k"))
        assertEquals(new, FactorySharing.parse(new.toJson()))
    }

    @Test
    fun rolesAndAddingComeWithPeopleAndSharedFactories() {
        val n = NetworkInfo.parse(jsonOf("settings" to jsonOf("joining" to "ask"), "memberRoles" to listOf(jsonOf("id" to "admin")),
            "pendingRequests" to 2, "people" to listOf(jsonOf("id" to "k", "name" to "Anna", "role" to "admin"), jsonOf("id" to "j", "name" to "Bo"))))
        assertTrue(n.hasRoles)
        assertEquals(2, n.pendingRequests)
        assertEquals(listOf(MemberRole.ADMIN, MemberRole.MEMBER), n.people.map { it.role })
        assertFalse(NetworkInfo.parse(jsonOf("settings" to jsonOf("joining" to "ask"))).hasRoles)

        val f = SharedFactory.parse(jsonOf("id" to "f", "can" to listOf("see", "view"), "adding" to "approval", "requestsPending" to 1))!!
        assertTrue(f.mayAdd)
        assertEquals(1, f.requestsPending)
        assertFalse(SharedFactory.parse(jsonOf("id" to "f", "adding" to "never"))!!.mayAdd)
        assertFalse(SharedFactory.parse(jsonOf("id" to "f", "can" to listOf("see", "view", "answer", "control")))!!.mayAdd)

        val w = GuestWelcome.parse(jsonOf("owner" to jsonOf("name" to "Mads"), "you" to jsonOf("owner" to false, "role" to "admin")))
        assertEquals("you're an Admin", w.roleLine)
        assertNull(GuestWelcome.parse(jsonOf("owner" to jsonOf("name" to "Mads"), "you" to jsonOf("owner" to false))).roleLine)
        assertEquals("you're a Viewer", GuestWelcome.parse(jsonOf("you" to jsonOf("role" to "viewer"))).roleLine)
    }
}
