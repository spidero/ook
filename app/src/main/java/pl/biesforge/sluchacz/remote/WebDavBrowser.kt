package pl.biesforge.sluchacz.remote

import android.net.Uri
import android.util.Xml
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import pl.biesforge.sluchacz.data.Source
import java.io.IOException
import java.io.StringReader
import java.net.URL
import org.xmlpull.v1.XmlPullParser

/** Lists WebDAV collections and audio files with a depth-1 PROPFIND request. */
object WebDavBrowser : RemoteBrowser {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
        .readTimeout(20, java.util.concurrent.TimeUnit.SECONDS)
        .build()
    private val xmlType = "application/xml; charset=utf-8".toMediaType()
    private val requestBody = """
        <?xml version="1.0" encoding="utf-8" ?>
        <d:propfind xmlns:d="DAV:">
          <d:prop><d:resourcetype/><d:getcontentlength/></d:prop>
        </d:propfind>
    """.trimIndent()

    override fun list(source: Source, path: String): List<RemoteEntry> {
        val dirPath = if (path.endsWith("/")) path else "$path/"
        val request = Request.Builder()
            .url(Remote.httpUrl(source, dirPath))
            .method("PROPFIND", requestBody.toRequestBody(xmlType))
            .header("Depth", "1")
            .header("Accept", "application/xml,multistatus")
            .apply { Remote.authHeader(source)?.let { header("Authorization", it) } }
            .build()

        client.newCall(request).execute().use { response ->
            when (val code = response.code) {
                in 200..299 -> Unit
                401, 403 -> throw IOException("WebDAV HTTP $code – access denied (check username/password)")
                404 -> throw IOException("WebDAV HTTP 404 – folder not found")
                else -> throw IOException("WebDAV HTTP $code")
            }
            return parseResponses(response.body?.string().orEmpty(), response.request.url.toUrl(), dirPath)
        }
    }

    private fun parseResponses(xml: String, base: URL, dirPath: String): List<RemoteEntry> {
        val parser = Xml.newPullParser().apply {
            setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
            setInput(StringReader(xml))
        }
        val out = LinkedHashMap<String, RemoteEntry>()
        var inResponse = false
        var inPropstat = false
        var inResourceType = false
        var href: String? = null
        var size = -1L
        var isCollection = false
        var hasPropstatStatus = false
        var hasSuccessfulPropstat = false

        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            when (parser.eventType) {
                XmlPullParser.START_TAG -> when (parser.name.substringAfter(':')) {
                    "response" -> {
                        inResponse = true
                        href = null
                        size = -1L
                        isCollection = false
                        hasPropstatStatus = false
                        hasSuccessfulPropstat = false
                    }
                    "propstat" -> inPropstat = true
                    "resourcetype" -> if (inResponse) inResourceType = true
                    "collection" -> if (inResourceType) isCollection = true
                    "href" -> if (inResponse && href == null) href = parser.nextText()
                    "getcontentlength" -> if (inResponse) size = parser.nextText().toLongOrNull() ?: -1L
                    "status" -> if (inPropstat) {
                        hasPropstatStatus = true
                        val status = parser.nextText()
                        if (Regex("\\s2\\d\\d(?:\\s|$)").containsMatchIn(status)) {
                            hasSuccessfulPropstat = true
                        }
                    }
                }
                XmlPullParser.END_TAG -> when (parser.name.substringAfter(':')) {
                    "resourcetype" -> inResourceType = false
                    "propstat" -> inPropstat = false
                    "response" -> {
                        if (inResponse && (!hasPropstatStatus || hasSuccessfulPropstat)) {
                            addEntry(out, base, dirPath, href, size, isCollection)
                        }
                        inResponse = false
                    }
                }
            }
        }
        return out.values.sortedWith(NaturalOrder.entries)
    }

    private fun addEntry(
        out: MutableMap<String, RemoteEntry>,
        base: URL,
        dirPath: String,
        href: String?,
        size: Long,
        isCollection: Boolean,
    ) {
        if (href.isNullOrBlank()) return
        val abs = runCatching { URL(base, href) }.getOrNull() ?: return
        if (!abs.host.equals(base.host, ignoreCase = true) || abs.port != base.port) return

        val absPath = Uri.decode(abs.path)
        if (!absPath.startsWith(dirPath) || absPath == dirPath) return
        val rest = absPath.removePrefix(dirPath).trimEnd('/')
        if (rest.isEmpty() || rest.contains('/')) return

        val name = rest.substringAfterLast('/')
        val entryPath = if (isCollection) "$absPath/" else absPath
        if (!isCollection && !AudioFiles.isAudio(name) && !CoverFiles.isImage(name)) return
        out[entryPath] = RemoteEntry(name, entryPath, isCollection, if (isCollection) -1 else size)
    }
}
