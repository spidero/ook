package pl.biesforge.ook.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * Książka = katalog z plikami audio. Zapamiętujemy listę plików (żeby dało się
 * wznowić offline z cache) oraz bieżący rozdział i pozycję.
 */
data class BookProgress(
    val key: String,
    val sourceId: String,
    val folder: String,
    val title: String,
    val files: List<String>,
    val index: Int = 0,
    val positionMs: Long = 0,
    val updated: Long = 0,
    val coverPath: String? = null,
)

class ProgressRepository(context: Context) {
    private val prefs = context.getSharedPreferences("progress", Context.MODE_PRIVATE)
    private val _recent = MutableStateFlow(loadRecent())
    val recent: StateFlow<List<BookProgress>> = _recent

    fun get(key: String): BookProgress? = prefs.getString(key, null)?.let { parse(key, it) }

    @Synchronized
    fun saveBook(
        key: String,
        sourceId: String,
        folder: String,
        title: String,
        files: List<String>,
        coverPath: String? = null,
    ) {
        val old = get(key)
        val p = BookProgress(
            key, sourceId, folder, title, files,
            index = old?.index ?: 0,
            positionMs = old?.positionMs ?: 0,
            updated = System.currentTimeMillis(),
            coverPath = coverPath ?: old?.coverPath,
        )
        write(p)
    }

    @Synchronized
    fun saveCoverPath(key: String, coverPath: String) {
        val old = get(key) ?: return
        write(old.copy(coverPath = coverPath, updated = System.currentTimeMillis()))
    }

    @Synchronized
    fun savePosition(key: String, index: Int, positionMs: Long) {
        val old = get(key) ?: return
        write(old.copy(index = index, positionMs = positionMs, updated = System.currentTimeMillis()))
    }

    @Synchronized
    fun delete(key: String) {
        prefs.edit().remove(key).apply()
        _recent.value = loadRecent()
    }

    @Synchronized
    fun deleteForSource(sourceId: String) {
        val keys = prefs.all.mapNotNull { (key, value) ->
            (value as? String)?.let { parse(key, it) }
                ?.takeIf { it.sourceId == sourceId }
                ?.key
        }
        if (keys.isEmpty()) return

        prefs.edit().apply {
            keys.forEach { remove(it) }
        }.apply()
        _recent.value = loadRecent()
    }

    fun last(): BookProgress? = _recent.value.firstOrNull()

    private fun write(p: BookProgress) {
        val o = JSONObject()
            .put("sourceId", p.sourceId).put("folder", p.folder).put("title", p.title)
            .put("files", JSONArray(p.files)).put("index", p.index)
            .put("positionMs", p.positionMs).put("updated", p.updated)
            .put("coverPath", p.coverPath)
        prefs.edit().putString(p.key, o.toString()).apply()
        _recent.value = loadRecent()
    }

    private fun parse(key: String, json: String): BookProgress? = runCatching {
        val o = JSONObject(json)
        val a = o.getJSONArray("files")
        BookProgress(
            key = key,
            sourceId = o.getString("sourceId"),
            folder = o.getString("folder"),
            title = o.optString("title"),
            files = (0 until a.length()).map { a.getString(it) },
            index = o.optInt("index"),
            positionMs = o.optLong("positionMs"),
            updated = o.optLong("updated"),
            coverPath = o.optString("coverPath").takeIf { it.isNotBlank() && it != "null" },
        )
    }.getOrNull()

    private fun loadRecent(): List<BookProgress> =
        prefs.all.mapNotNull { (k, v) -> (v as? String)?.let { parse(k, it) } }
            .sortedByDescending { it.updated }
}
