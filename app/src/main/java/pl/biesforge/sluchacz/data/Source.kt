package pl.biesforge.sluchacz.data

import android.net.Uri
import org.json.JSONObject
import java.util.UUID

enum class SourceType(val label: String, val scheme: String) {
    HTTP("HTTP(S)", "https"),
    WEBDAV("WebDAV", "dav"),
    FTP("FTP", "ftp"),
    FTPS("FTPS", "ftps"),
    LOCAL("Local folder", "content"),
}

/**
 * Źródło plików.
 *  - HTTP: url np. https://serwer.pl/audiobooki/ (katalog z listingiem nginx/Apache autoindex).
 *  - WebDAV: url np. dav://serwer.pl/audiobooki/ albo davs://serwer.pl/audiobooki/.
 *    Logowanie: Basic (login + hasło) albo Bearer (pusty login, token w polu hasła).
 *  - FTP / FTPS (explicit TLS): url np. ftp://192.168.1.10:21/audiobooki
 */
data class Source(
    val id: String = UUID.randomUUID().toString().replace("-", "").take(10),
    val name: String,
    val type: SourceType,
    val url: String,
    val user: String = "",
    val password: String = "",
    val ftpPassive: Boolean = true,
) {
    val uri: Uri get() = Uri.parse(url)

    /** Ścieżka startowa (zdekodowana), zawsze zakończona "/". */
    val rootPath: String
        get() {
            if (type == SourceType.LOCAL) return "/"
            val p = uri.path.orEmpty().ifEmpty { "/" }
            return if (p.endsWith("/")) p else "$p/"
        }

    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("name", name).put("type", type.name)
        .put("url", url).put("user", user).put("password", password)
        .put("ftpPassive", ftpPassive)

    companion object {
        fun fromJson(o: JSONObject) = Source(
            id = o.getString("id"),
            name = o.optString("name"),
            type = runCatching { SourceType.valueOf(o.optString("type")) }.getOrDefault(SourceType.HTTP),
            url = o.optString("url"),
            user = o.optString("user"),
            password = o.optString("password"),
            ftpPassive = o.optBoolean("ftpPassive", true),
        )

        /** Adds a default scheme and maps the WebDAV dav/davs aliases to http/https. */
        fun normalizeUrl(type: SourceType, raw: String): String {
            val t = raw.trim()
            if (t.isEmpty()) return t
            if (type == SourceType.LOCAL) return t
            val withScheme = if ("://" in t) t else "${type.scheme}://$t"
            return if (type == SourceType.WEBDAV) {
                when {
                    withScheme.startsWith("dav://", ignoreCase = true) -> "http://${withScheme.substringAfter("://")}"
                    withScheme.startsWith("davs://", ignoreCase = true) -> "https://${withScheme.substringAfter("://")}"
                    else -> withScheme
                }
            } else withScheme
        }
    }
}
