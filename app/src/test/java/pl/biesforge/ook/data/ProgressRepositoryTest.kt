package pl.biesforge.ook.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ProgressRepositoryTest {
    @Test
    fun deletingSourceRemovesItsProgressAndKeepsOtherSources() {
        val repository = ProgressRepository(RuntimeEnvironment.getApplication())
        val suffix = UUID.randomUUID().toString()
        val removedSource = "removed-$suffix"
        val retainedSource = "retained-$suffix"
        val removedKey = "removed-book-$suffix"
        val retainedKey = "retained-book-$suffix"

        repository.saveBook(removedKey, removedSource, "/book/", "Removed", listOf("01.mp3"), "cover.jpg")
        repository.saveBook(retainedKey, retainedSource, "/book/", "Retained", listOf("01.mp3"))

        repository.deleteForSource(removedSource)

        assertTrue(repository.recent.value.none { it.sourceId == removedSource })
        assertEquals(retainedKey, repository.recent.value.single { it.sourceId == retainedSource }.key)
        assertEquals(null, repository.get(removedKey))
        assertNotNull(repository.get(retainedKey))

        repository.deleteForSource(retainedSource)
        assertFalse(repository.recent.value.any { it.key == retainedKey })
    }
}
