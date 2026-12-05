package pl.biesforge.sluchacz.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray

/**
 * Lista źródeł w SharedPreferences (prywatny katalog aplikacji, allowBackup=false).
 */
class SourceRepository(context: Context) {
    private val prefs = context.getSharedPreferences("sources", Context.MODE_PRIVATE)
    private val _sources = MutableStateFlow(load())
    val sources: StateFlow<List<Source>> = _sources

    fun get(id: String): Source? = _sources.value.firstOrNull { it.id == id }

    @Synchronized
    fun upsert(s: Source) {
        val cur = _sources.value
        val list = if (cur.any { it.id == s.id }) cur.map { if (it.id == s.id) s else it } else cur + s
        save(list)
    }

    @Synchronized
    fun delete(id: String) = save(_sources.value.filterNot { it.id == id })

    private fun load(): List<Source> = runCatching {
        val a = JSONArray(prefs.getString("list", "[]"))
        (0 until a.length()).map { Source.fromJson(a.getJSONObject(it)) }
    }.getOrDefault(emptyList())

    private fun save(list: List<Source>) {
        prefs.edit().putString("list", JSONArray(list.map { it.toJson() }).toString()).apply()
        _sources.value = list
    }
}
