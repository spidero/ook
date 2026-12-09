package pl.biesforge.ook.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.net.URL
import java.nio.charset.StandardCharsets

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class HttpBrowserTest {
    @Test
    fun decodesHtmlEntitiesInHrefAttributes() {
        val html = """
            <a href="A&amp;B.mp3">ampersand</a>
            <a href="&#39;quote&#39;.mp3">apostrophe</a>
            <a href="say &quot;hi&quot;.mp3">quotes</a>
        """.trimIndent()

        val entries = HttpBrowser.parseListing(
            html = html,
            base = URL("https://example.test/audiobooks/"),
            dirPath = "/audiobooks/",
        )

        assertEquals(setOf("A&B.mp3", "'quote'.mp3", "say \"hi\".mp3"), entries.map { it.name }.toSet())
    }

    @Test
    fun readsHtmlUsingCharsetFromContentType() {
        val content = "Café.mp3"
        val bytes = content.toByteArray(StandardCharsets.ISO_8859_1)

        val html = HttpBrowser.readHtml(
            ByteArrayInputStream(bytes),
            "text/html; charset=\"ISO-8859-1\"",
        )

        assertEquals(content, html)
    }

    @Test
    fun fallsBackToUtf8ForMissingOrInvalidCharset() {
        assertEquals(StandardCharsets.UTF_8, HttpBrowser.contentCharset("text/html"))
        assertEquals(StandardCharsets.UTF_8, HttpBrowser.contentCharset("text/html; charset=unknown-charset"))
        assertTrue(HttpBrowser.contentCharset("text/html; charset=UTF-8").equals(StandardCharsets.UTF_8))
    }
}
