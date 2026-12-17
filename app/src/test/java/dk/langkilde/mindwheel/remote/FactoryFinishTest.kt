package dk.langkilde.mindwheel.remote

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FactoryFinishTest {
    private val board = FactoryBoard.parse(Json.parseToJsonElement("""
        {"factory":{"id":"f","name":"F","status":"running"},
         "lanes":[
          {"id":"review","title":"In review","count":2,"cards":[
            {"workItem":7,"title":"Seven","lane":"review","canFinish":true},
            {"workItem":8,"title":"Eight","lane":"review"}]},
          {"id":"done","title":"Done","count":1,"cards":[{"workItem":1,"title":"One","lane":"done"}]}]}
    """).jsonObject)

    @Test
    fun canFinishIsRead() {
        assertTrue(board.card(7)!!.canFinish)
        assertFalse(board.card(8)!!.canFinish)
    }

    @Test
    fun aCardMovedToDoneShowsThereAtOnce() {
        val moved = board.movedToDone(setOf(7))
        assertEquals(listOf(8), moved.lane("review")!!.cards.map { it.workItem })
        assertEquals(1, moved.lane("review")!!.count)
        assertEquals(listOf(7, 1), moved.lane("done")!!.cards.map { it.workItem })
        assertEquals(2, moved.lane("done")!!.count)
        assertFalse(moved.card(7)!!.canFinish)
        assertEquals(moved, moved.movedToDone(setOf(7)))
    }
}
