package pl.biesforge.ook.data

import org.junit.Assert.assertEquals
import org.junit.Test

class SourceTest {
    @Test
    fun normalizesHttpAndFtpSources() {
        assertEquals("https://example.test/books", Source.normalizeUrl(SourceType.HTTP, "example.test/books"))
        assertEquals("ftp://example.test/books", Source.normalizeUrl(SourceType.FTP, "example.test/books"))
    }

    @Test
    fun mapsWebDavAliasesToHttpSchemes() {
        assertEquals("http://example.test/books", Source.normalizeUrl(SourceType.WEBDAV, "dav://example.test/books"))
        assertEquals("https://example.test/books", Source.normalizeUrl(SourceType.WEBDAV, "davs://example.test/books"))
    }

    @Test
    fun leavesLocalFolderUrisAndBlankInputAlone() {
        assertEquals("content://folder/tree/123", Source.normalizeUrl(SourceType.LOCAL, "content://folder/tree/123"))
        assertEquals("", Source.normalizeUrl(SourceType.HTTP, "  "))
    }
}
