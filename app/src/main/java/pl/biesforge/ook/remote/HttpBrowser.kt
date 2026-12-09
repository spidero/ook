package pl.biesforge.ook.remote

import android.net.Uri
import android.text.Html
import pl.biesforge.ook.data.Source
import java.io.IOException
import java.io.InputStream
import java.nio.charset.Charset
import java.net.HttpURLConnection
import java.net.URL

/**
 * Przegląda katalogi HTTP z listingiem HTML (nginx autoindex, Apache, lighttpd, Caddy file_server,
 * "python -m http.server" itd.) – wyciąga linki href, które są bezpośrednimi dziećmi katalogu.
 */
object HttpBrowser : RemoteBrowser {
    private val HREF = Regex("""href\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val CHARSET = Regex(
        """(?:^|;)\s*charset\s*=\s*(?:"([^"]+)"|'([^']+)'|([^;\s]+))""",
        RegexOption.IGNORE_CASE,
    )

    override fun list(source: Source, path: String): List<RemoteEntry> {
        val dirPath = if (path.endsWith("/")) path else "$path/"
        val conn = (URL(Remote.httpUrl(source, dirPath)).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 20_000
            instanceFollowRedirects = true
            setRequestProperty("Accept", "text/html,*/*")
            Remote.authHeader(source)?.let { setRequestProperty("Authorization", it) }
        }
        try {
            when (val code = conn.responseCode) {
                in 200..299 -> Unit
                401, 403 -> throw IOException("HTTP $code – access denied (check username/password)")
                404 -> throw IOException("HTTP 404 – folder not found")
                else -> throw IOException("HTTP $code")
            }
            val html = readHtml(conn.inputStream, conn.contentType)
            return parseListing(html, conn.url, dirPath)
        } finally {
            conn.disconnect()
        }
    }

    internal fun contentCharset(contentType: String?): Charset {
        val match = CHARSET.find(contentType.orEmpty()) ?: return Charsets.UTF_8
        val name = match.groupValues.drop(1).firstOrNull { it.isNotBlank() } ?: return Charsets.UTF_8
        return runCatching { Charset.forName(name.trim()) }.getOrDefault(Charsets.UTF_8)
    }

    internal fun readHtml(input: InputStream, contentType: String?): String =
        input.bufferedReader(contentCharset(contentType)).use { it.readText() }

    internal fun parseListing(html: String, base: URL, dirPath: String): List<RemoteEntry> {
        val out = LinkedHashMap<String, RemoteEntry>()
        for (m in HREF.findAll(html)) {
            val href = Html.fromHtml(m.groupValues[1].trim(), Html.FROM_HTML_MODE_LEGACY).toString()
            if (href.startsWith("?") || href.startsWith("mailto:") || href.startsWith("javascript:")) continue
            val abs = runCatching { URL(base, href) }.getOrNull() ?: continue
            if (!abs.host.equals(base.host, ignoreCase = true)) continue
            val absPath = Uri.decode(abs.path)
            if (!absPath.startsWith(dirPath) || absPath == dirPath) continue
            val rest = absPath.removePrefix(dirPath)
            val isDir = rest.endsWith("/")
            val name = rest.trimEnd('/')
            if (name.isEmpty() || name.contains('/')) continue
            if (!isDir && !AudioFiles.isAudio(name) && !CoverFiles.isImage(name)) continue
            out[absPath] = RemoteEntry(name, absPath, isDir)
        }
        return out.values.sortedWith(NaturalOrder.entries)
    }
}
