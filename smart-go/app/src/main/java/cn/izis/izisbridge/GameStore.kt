package cn.izis.izisbridge

import android.content.Context
import android.util.AtomicFile
import org.json.JSONObject
import java.io.File

class GameStore(private val context: Context) {
    private val directory = File(context.filesDir, "games").apply { mkdirs() }
    private val labels = context.getSharedPreferences("game_labels", Context.MODE_PRIVATE)

    private fun key(id: String, profile: String): String {
        require(id.matches(Regex("[0-9a-f]{32}")) && profile in listOf("cloud", "desktop"))
        return "$profile-$id"
    }

    @Synchronized fun save(record: JSONObject, profile: String, imported: Boolean = false) {
        val updated = (record.optDouble("updated") * 1000).toLong()
        val timestamp = if (imported && updated > 0) updated else System.currentTimeMillis()
        val value = JSONObject(record.toString()).put("profile", profile).put("saved_at", timestamp)
        val file = AtomicFile(File(directory, "${key(record.getString("id"), profile)}.json"))
        val stream = file.startWrite()
        try { stream.write(value.toString().toByteArray(Charsets.UTF_8)); file.finishWrite(stream) }
        catch (e: Exception) { file.failWrite(stream); throw e }
    }
    private fun key(record: JSONObject) = key(record.getString("id"), record.getString("profile"))
    fun title(record: JSONObject) = labels.getString("${key(record)}.title", "").orEmpty()
    fun favorite(record: JSONObject) = labels.getBoolean("${key(record)}.favorite", false)
    fun rename(record: JSONObject, title: String) {
        check(labels.edit().putString("${key(record)}.title", title.trim().take(80)).commit()) { context.getString(R.string.save_name_error) }
    }
    fun favorite(record: JSONObject, enabled: Boolean) {
        check(labels.edit().putBoolean("${key(record)}.favorite", enabled).commit()) { context.getString(R.string.save_favorite_error) }
    }
    @Synchronized fun delete(record: JSONObject) {
        val name = key(record)
        val path = File(directory, "$name.json")
        AtomicFile(path).delete()
        check(!path.exists() && !File(directory, "$name.json.bak").exists()) { context.getString(R.string.delete_error) }
        labels.edit().remove("$name.title").remove("$name.favorite").apply()
    }
    @Synchronized fun all(): List<JSONObject> = (directory.listFiles() ?: emptyArray()).filter { it.name.endsWith(".json") || it.name.endsWith(".json.bak") }
        .map { it.name.removeSuffix(".bak") }.distinct().mapNotNull { name ->
            try { JSONObject(String(AtomicFile(File(directory, name)).readFully(), Charsets.UTF_8)) } catch (_: Exception) { null }
        }.sortedByDescending { it.optLong("saved_at") }
}
