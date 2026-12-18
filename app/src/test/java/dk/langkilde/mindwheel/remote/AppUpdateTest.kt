package dk.langkilde.mindwheel.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateTest {
    private fun check(json: String) = UpdateCheck.parse(parseJsonObject(json)!!)

    @Test fun theCheckOffersANewerVersionItCanInstall() {
        val c = check("""{"running":"1.4.0","available":true,"latest":{"version":"1.5.0","title":"Faster lists","notes":["Lists load at once","Fewer reconnects"],"beta":false},"canInstall":true,"state":"idle"}""")
        assertEquals("1.5.0", c.offer?.version)
        assertEquals(listOf("Lists load at once", "Fewer reconnects"), c.offer?.notes)
        assertNull("a development build can't", check("""{"running":"1.4.0","available":true,"latest":{"version":"1.5.0"},"canInstall":false,"reason":"A development build.","state":"idle"}""").offer)
        assertNull("up to date", check("""{"running":"1.5.0","available":false,"canInstall":true,"state":"idle"}""").offer)
        assertNull("the same version", check("""{"running":"v1.5.0","available":true,"latest":{"version":"1.5.0"},"canInstall":true}""").offer)
    }

    @Test fun itFollowsTheMacsProgressToTheRestart() {
        var run = AppUpdate.started("1.5.0")
        run = AppUpdate.installAnswered(run, started = true, version = "1.5.0")
        run = AppUpdate.onProgress(run, UpdateProgress("1.5.0", "downloading", 0.4, "12 of 30 MB"), now = 0)
        assertEquals(0.4, (run as UpdateRun.Going).fraction!!, 0.001)
        assertFalse(run.expectsRestart)
        run = AppUpdate.onProgress(run, UpdateProgress("1.5.0", "verifying", null, ""), now = 0)
        run = AppUpdate.onProgress(run, UpdateProgress("1.5.0", "installing", null, ""), now = 0)
        assertTrue("installing may drop the connection", run.expectsRestart)
        run = AppUpdate.onProgress(run, UpdateProgress("1.5.0", "restarting", null, ""), now = 1_000)
        assertTrue(run is UpdateRun.Restarting)
        assertEquals("Restarting MindWheel…", AppUpdate.phaseTitle(run))
        run = AppUpdate.onDisconnected(run, now = 1_500)
        assertTrue(run is UpdateRun.Restarting)
        run = AppUpdate.onReconnected(run, running = "1.5.0")
        assertEquals(UpdateRun.Done("1.5.0"), run)
        assertEquals("MindWheel is updated to 1.5.0", AppUpdate.phaseTitle(run))
    }

    @Test fun theSocketDroppingWhileItInstallsIsTheRestart() {
        val run = AppUpdate.onDisconnected(UpdateRun.Going("1.5.0", "installing", null, ""), now = 9)
        assertEquals(UpdateRun.Restarting("1.5.0", 9), run)
    }

    @Test fun failuresAreSaidPlainly() {
        val failed = AppUpdate.onProgress(UpdateRun.Going("1.5.0", "downloading", 0.2, ""), UpdateProgress("1.5.0", "failed", null, "The download's signature didn't match."), now = 0)
        assertEquals(UpdateRun.Failed("1.5.0", "The download's signature didn't match."), failed)
        val dropped = AppUpdate.onDisconnected(UpdateRun.Going("1.5.0", "downloading", 0.2, ""), now = 0)
        assertTrue(dropped is UpdateRun.Failed)
        val old = AppUpdate.onReconnected(UpdateRun.Restarting("1.5.0", 0), running = "1.4.0")
        assertTrue((old as UpdateRun.Failed).message.contains("1.4.0"))
        assertTrue(AppUpdate.timedOut(UpdateRun.Restarting("1.5.0", 0), now = AppUpdate.COME_BACK_MS) is UpdateRun.Failed)
        assertTrue(AppUpdate.timedOut(UpdateRun.Restarting("1.5.0", 0), now = 1_000) is UpdateRun.Restarting)
    }

    @Test fun anUpdateStartedElsewhereStillShows() {
        val run = AppUpdate.onProgress(UpdateRun.Idle, UpdateProgress("1.5.0", "downloading", 0.1, ""), now = 0)
        assertTrue(run.shows)
        assertEquals(UpdateRun.Idle, AppUpdate.onProgress(UpdateRun.Idle, UpdateProgress("1.5.0", "failed", null, "x"), now = 0))
    }

    @Test fun versionsCompareLoosely() {
        assertTrue(AppUpdate.same("v1.5.0", "1.5.0 "))
        assertFalse(AppUpdate.same("", ""))
        assertFalse(AppUpdate.same("1.5.0", "1.5.1"))
    }
}
