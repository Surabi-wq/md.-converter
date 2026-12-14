package id.surabi.mdconverter

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Stores a compact history index; Markdown bodies remain in app-private files. */
internal object ConversionHistoryStore {
    const val MAX_ITEMS = 100
    private const val PREFS = "conversion_history"
    private const val KEY_INDEX = "items"

    fun save(context: Context, files: List<ConvertedFile>) {
        val array = JSONArray()
        files.takeLast(MAX_ITEMS).forEach { file ->
            // Successful entries are durable only when their Markdown body was written.
            if (file.error == null && file.cacheFilePath == null) return@forEach
            val item = JSONObject()
                .put("id", file.id)
                .put("name", file.name)
                .put("format", file.format)
                .put("error", file.error ?: JSONObject.NULL)
                .put("path", file.cacheFilePath ?: JSONObject.NULL)
            val warnings = JSONArray()
            file.warnings.forEach { warnings.put(it) }
            item.put("warnings", warnings)
            array.put(item)
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_INDEX, array.toString()).apply()
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY_INDEX).apply()
    }

    fun load(context: Context): List<ConvertedFile> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_INDEX, null)
            ?: return emptyList()
        val historyDirectory = File(context.filesDir, "marka-history")
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    val path = if (item.isNull("path")) null else item.optString("path")
                    val error = if (item.isNull("error")) null else item.optString("error")
                    val bodyFile = path?.let { runCatching { File(it).canonicalFile }.getOrNull() }
                    val safeBody = bodyFile?.takeIf {
                        it.parentFile == historyDirectory.canonicalFile && it.isFile
                    }
                    if (error == null && safeBody == null) continue
                    val warningsJson = item.optJSONArray("warnings") ?: JSONArray()
                    val warnings = buildList {
                        for (warningIndex in 0 until warningsJson.length()) {
                            warningsJson.optString(warningIndex).takeIf { it.isNotBlank() }?.let(::add)
                        }
                    }
                    add(
                        ConvertedFile(
                            id = item.optLong("id", System.nanoTime()),
                            name = item.optString("name", "dokumen"),
                            format = item.optString("format", "unknown"),
                            markdown = "",
                            warnings = warnings,
                            error = error,
                            cacheFilePath = safeBody?.absolutePath
                        )
                    )
                }
            }.takeLast(MAX_ITEMS)
        }.getOrDefault(emptyList())
    }
}
