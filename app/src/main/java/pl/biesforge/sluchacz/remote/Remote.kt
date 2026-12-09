package pl.biesforge.sluchacz.remote

import android.net.Uri
import android.util.Base64
import pl.biesforge.sluchacz.data.Source
import pl.biesforge.sluchacz.data.SourceType

data class RemoteEntry(
    val name: String,
    /** Pełna, zdekodowana ścieżka na serwerze, np. "/audiobooki/Lalka/01.mp3". Katalogi kończą się "/". */
    val path: String,
    val isDir: Boolean,
    val size: Long = -1,
)

interface RemoteBrowser {
    /** Lista podkatalogów i plików audio w katalogu [path]. Blokujące – wołać z wątku IO. */
    fun list(source: Source, path: String): List<RemoteEntry>
}

object Remote {
    fun browser(s: Source): RemoteBrowser = when (s.type) {
        SourceType.HTTP -> HttpBrowser
        SourceType.WEBDAV -> WebDavBrowser
        SourceType.FTP, SourceType.FTPS -> FtpBrowser
        SourceType.LOCAL -> LocalBrowser
    }

    /** Buduje prawdziwy URL http(s) dla zdekodowanej ścieżki (koduje spacje, polskie znaki itd.). */
    fun httpUrl(s: Source, rawPath: String): String {
        val base = s.uri
        val authority = if (base.port > 0) "${base.host}:${base.port}" else base.host
        return Uri.Builder()
            .scheme(base.scheme ?: "https")
            .encodedAuthority(authority)
            .path(rawPath)
            .build()
            .toString()
    }

    /** Basic dla login+hasło, Bearer gdy login pusty, a hasło (token) podane. */
    fun authHeader(s: Source): String? = when {
        s.user.isNotEmpty() ->
            "Basic " + Base64.encodeToString("${s.user}:${s.password}".toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        s.password.isNotEmpty() -> "Bearer ${s.password}"
        else -> null
    }
}

object AudioFiles {
    private val EXT = setOf("mp3", "m4a", "m4b", "aac", "ogg", "oga", "opus", "flac", "wav", "mka", "wma")
    fun isAudio(name: String) = name.substringAfterLast('.', "").lowercase() in EXT
}

object CoverFiles {
    private val EXT = setOf("jpg", "jpeg", "png", "webp")
    private val PRIORITY = listOf("cover", "folder", "front", "okladka", "okładka")

    fun isImage(name: String): Boolean = name.substringAfterLast('.', "").lowercase() in EXT

    fun choose(entries: List<RemoteEntry>): RemoteEntry? {
        val images = entries.filter { !it.isDir && isImage(it.name) }
        return images.minWithOrNull(
            compareBy<RemoteEntry> {
                val base = it.name.substringBeforeLast('.').lowercase()
                PRIORITY.indexOf(base).let { index -> if (index < 0) PRIORITY.size else index }
            }.thenComparator { a, b -> NaturalOrder.compare(a.name, b.name) },
        )
    }
}

/** Sortowanie "naturalne": "2.mp3" przed "10.mp3". */
object NaturalOrder : Comparator<String> {
    private val chunk = Regex("\\d+|\\D+")
    override fun compare(a: String, b: String): Int {
        val ca = chunk.findAll(a.lowercase()).map { it.value }.toList()
        val cb = chunk.findAll(b.lowercase()).map { it.value }.toList()
        for (i in 0 until minOf(ca.size, cb.size)) {
            val x = ca[i]
            val y = cb[i]
            val r = if (x[0].isDigit() && y[0].isDigit()) {
                val nx = x.trimStart('0')
                val ny = y.trimStart('0')
                if (nx.length != ny.length) nx.length - ny.length else nx.compareTo(ny)
            } else x.compareTo(y)
            if (r != 0) return r
        }
        return ca.size - cb.size
    }

    val entries: Comparator<RemoteEntry> =
        compareBy<RemoteEntry> { !it.isDir }.thenComparator { a, b -> compare(a.name, b.name) }
}
