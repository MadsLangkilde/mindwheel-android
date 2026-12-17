package dk.langkilde.mindwheel.remote

import org.junit.Assert.assertEquals
import org.junit.Test

class ForeignFolderTest {
    @Test fun eachAnswerAsSessionFolderTakesIt() {
        assertEquals(parseJsonObject("""{"id":"s1","add":true}"""), FolderAnswer.AddAsProject.params("s1"))
        assertEquals(parseJsonObject("""{"id":"s1","add":true,"include_in":"web"}"""), FolderAnswer.AddTo("web").params("s1"))
        assertEquals(parseJsonObject("""{"id":"s1","add":false}"""), FolderAnswer.NotNow.params("s1"))
        assertEquals(parseJsonObject("""{"id":"s1","add":false,"never":true}"""), FolderAnswer.Never.params("s1"))
    }

    @Test fun folderName() {
        assertEquals("app", FolderAnswer.name("/Users/me/projects/app"))
        assertEquals("app", FolderAnswer.name("/Users/me/projects/app/"))
        assertEquals("app", FolderAnswer.name("app"))
    }
}
