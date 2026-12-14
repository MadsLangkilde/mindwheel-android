package dk.langkilde.mindwheel.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class LoadCacheKeyTest {
    @Test fun loadsInOneComposableAreKeptApartByTheirOwnClass() {
        val first: suspend () -> Int = { 1 }
        val second: suspend () -> Int = { 2 }
        val keys = arrayOf<Any?>("android")
        assertNotEquals(loadCacheKey(7, first, keys), loadCacheKey(7, second, keys))
        assertEquals(loadCacheKey(7, first, keys), loadCacheKey(7, first, arrayOf<Any?>("android")))
        assertNotEquals(loadCacheKey(7, first, keys), loadCacheKey(8, first, keys))
        assertEquals("factory.board/f1", loadCacheKey(7, first, keys, shared = "factory.board/f1"))
    }
}
