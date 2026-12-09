package pl.biesforge.ook.remote

import org.junit.Assert.assertTrue
import org.junit.Test

class NaturalOrderTest {
    @Test
    fun comparesNumberedTracksNumerically() {
        assertTrue(NaturalOrder.compare("2.mp3", "10.mp3") < 0)
        assertTrue(NaturalOrder.compare("10.mp3", "2.mp3") > 0)
    }

    @Test
    fun sortsDirectoriesBeforeFiles() {
        val directory = RemoteEntry("Book", "/Book/", isDir = true)
        val track = RemoteEntry("01.mp3", "/01.mp3", isDir = false)

        assertTrue(NaturalOrder.entries.compare(directory, track) < 0)
    }
}
