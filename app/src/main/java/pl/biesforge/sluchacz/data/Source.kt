package pl.biesforge.sluchacz.data

import android.net.Uri
import org.json.JSONObject
import java.util.UUID

enum class SourceType(val label: String, val scheme: String) {
    HTTP("HTTP(S)", "https"),
    FTP("FTP", "ftp"),
    FTPS("FTPS", "ftps"),
}

/**
 * Źródło plików.
 *  - HTTP: url np. https://serwer.pl/audiobooki/ (katalog z listingiem nginx/Apache autoindex).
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

        /** Dopisuje schemat, jeśli użytkownik go pominął, i poprawia http/https dla typu HTTP. */
        fun normalizeUrl(type: SourceType, raw: String): String {
            val t = raw.trim()
            if (t.isEmpty()) return t
            return if ("://" in t) t else "${type.scheme}://$t"
        }
    }
}
