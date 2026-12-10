package cn.izis.izisbridge

import android.content.Context
import android.text.Html
import android.util.AtomicFile
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.util.concurrent.TimeUnit

internal fun InputStream.readStudyDocument(limit: Int = 12 * 1024 * 1024): ByteArray {
    val buffer = ByteArray(8192)
    val output = java.io.ByteArrayOutputStream()
    while (true) {
        val count = read(buffer)
        if (count < 0) return output.toByteArray()
        require(output.size() + count <= limit) { "Document exceeds the supported size" }
        output.write(buffer, 0, count)
    }
}

internal class StudySources(context: Context) {
    private val cache = File(context.cacheDir, "josekipedia").apply { mkdirs() }
    private val http = OkHttpClient.Builder().callTimeout(18, TimeUnit.SECONDS).followRedirects(false).build()
    private val ogs = "https://online-go.com/api/v1"

    private fun get(url: String, limit: Int, service: String, accept: String): ByteArray {
        val request = Request.Builder().url(url).header("Accept", accept)
            .header("User-Agent", "Smart Go/0.6 (Android; SGF review)").build()
        http.newCall(request).execute().use { response ->
            check(response.isSuccessful) {
                if (response.code == 429) "$service rate limit reached. Try again later."
                else "$service returned HTTP ${response.code}"
            }
            return requireNotNull(response.body).byteStream().readStudyDocument(limit)
        }
    }

    data class OgsPage(val rows: List<JSONObject>, val next: Int?)
    fun ogsGames(player: String, page: Int): OgsPage {
        require(player.matches(Regex("[1-9][0-9]{0,11}"))) { "Enter the numeric player ID from your OGS profile link" }
        require(page > 0)
        val response = JSONObject(get("$ogs/players/$player/games?ordering=-ended&ended__isnull=false&page_size=50&page=$page",
            2_000_000, "OGS", "application/json").toString(Charsets.UTF_8))
        val results = response.getJSONArray("results")
        val rows = (0 until results.length()).mapNotNull { index ->
            val row = results.getJSONObject(index)
            if (row.isNull("ended")) return@mapNotNull null
            fun player(color: String) = row.optJSONObject("players")?.optJSONObject(color)?.optString("username").orEmpty()
            JSONObject().put("id", row.getLong("id")).put("GN", row.optString("name"))
                .put("PB", player("black")).put("PW", player("white")).put("DT", row.optString("ended").take(10))
                .put("EV", row.optJSONObject("related")?.optJSONObject("tournament")?.optString("name").orEmpty())
                .put("size", row.optInt("width")).put("RE", row.optString("outcome"))
                .put("SO", "https://online-go.com/game/${row.getLong("id")}")
        }
        return OgsPage(rows, if (response.isNull("next")) null else page + 1)
    }

    fun ogsGame(entry: LibraryGame): LibraryGame {
        val id = entry.metadata.getLong("id")
        require(id > 0)
        val tree = StudyGame(readSgf(get("$ogs/games/$id/sgf", 12 * 1024 * 1024, "OGS", "application/x-go-sgf, */*")).single())
        if (tree.root["SO"].isEmpty()) tree.root["SO"] = "https://online-go.com/game/$id"
        return entry.copy(game = tree)
    }

    fun historicalGame(id: String): ByteArray {
        require(id.matches(Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}[A-Za-z0-9]{0,5}"))) { "Enter a GoGoD game ID, e.g. 1846-09-11a" }
        return get("https://smartgo.com/gogod/?sgf=$id", 12 * 1024 * 1024, "GoGoD / ELF", "application/x-go-sgf, */*")
    }

    fun cwiCollections() = CwiCatalog.collections(get(CWI_INDEX, 2_000_000, "CWI", "text/html").toString(Charsets.UTF_8))

    fun cwiPage(collection: CwiCollection): CwiPage {
        val url = requireNotNull(collection.url.toHttpUrlOrNull())
        require(CwiCatalog.trusted(url)) { "Invalid CWI collection link" }
        val data = get(collection.url, 4_000_000, "CWI", "text/html")
        val html = data.toString(Charsets.UTF_8).let { if ('\uFFFD' in it) data.toString(Charsets.ISO_8859_1) else it }
        return CwiPage(CwiCatalog.games(collection, html), CwiCatalog.sections(collection, html))
    }

    fun cwiGame(entry: LibraryGame): StudyGame {
        val url = requireNotNull(entry.metadata.optString("link").toHttpUrlOrNull())
        require(CwiCatalog.trusted(url) && url.encodedPath.endsWith(".sgf", true)) { "Invalid CWI game link" }
        return StudyGame(readSgf(get(url.toString(), 12 * 1024 * 1024, "CWI", "application/x-go-sgf, */*")).single())
    }

    fun hostedReview(sgf: String, source: LibrarySource): String {
        require(sgf.toByteArray(Charsets.UTF_8).size <= 256 * 1024) { "Kifubara accepts records up to 256 KB" }
        val body = JSONObject().put("sgf", sgf).put("source", "smart-go")
        if (source == LibrarySource.OGS) body.put("platform", "ogs")
        if (source == LibrarySource.FOX) body.put("platform", "foxwq")
        val request = Request.Builder().url("https://kifubara.app/api/import")
            .post(body.toString().toRequestBody("application/json".toMediaType())).build()
        http.newCall(request).execute().use { response ->
            val data = requireNotNull(response.body).byteStream().readStudyDocument(64 * 1024).toString(Charsets.UTF_8)
            val message = runCatching { JSONObject(data) }.getOrNull()
            check(response.code in listOf(200, 201)) {
                message?.optString("message")?.takeIf { it.isNotBlank() } ?: "Kifubara returned HTTP ${response.code}"
            }
            val url = message?.optString("review_url")?.toHttpUrlOrNull()
            require(url != null && url.isHttps && url.host == "kifubara.app" && url.encodedPath.startsWith("/review/")) {
                "Kifubara returned an invalid review link"
            }
            return url.toString()
        }
    }

    @Synchronized fun joseki(id: Long, refresh: Boolean = false): JSONObject {
        require(id > 0)
        val path = File(cache, "$id.json")
        val file = AtomicFile(path)
        val cached = runCatching { JSONObject(file.readFully().toString(Charsets.UTF_8)) }.getOrNull()
        if (!refresh && cached != null && System.currentTimeMillis() - path.lastModified() < 7 * 86_400_000L) return cached
        return try {
            val bytes = get("https://www.josekipedia.com/db/node.php?id=$id", 2_000_000, "Josekipedia", "application/json, */*")
            val result = JSONObject(bytes.toString(Charsets.UTF_8))
            require(result.optLong("_id") == id) { "Josekipedia returned a different position" }
            val out = file.startWrite()
            try { out.write(bytes); file.finishWrite(out) }
            catch (e: Exception) { file.failWrite(out); throw e }
            cache.listFiles().orEmpty().filter { it.name.endsWith(".json") }
                .sortedByDescending { it.lastModified() }.drop(128).forEach { it.delete() }
            result
        } catch (error: Exception) {
            cached ?: throw error
        }
    }
}

private const val JP_DATA = "IZISJPDATA"
private const val JP_LOADED = "IZISJPLOADED"
internal fun josekiLoaded(node: StudyNode) = node[JP_LOADED] == "1"
internal fun josekiMetadata(node: StudyNode): JSONObject? =
    node[JP_DATA].takeIf { it.isNotBlank() }?.let { JSONObject(it) }

internal enum class JosekiPreference(val label: String, val screenRgb: Int, val ledRgb: Int) {
    IDEAL("Ideal move", 0x176342, 0x000800), GOOD("Good move", 0x265887, 0x000005),
    BAD("Bad move", 0x962e37, 0x080000), TRICK("Trick move", 0x80500a, 0x040400),
    QUESTION("Question", 0x68437a, 0x080808)
}

internal fun josekiPreference(node: StudyNode) =
    josekiMetadata(node)?.let { JosekiPreference.entries.getOrNull(it.optInt("_mtype", -1)) }

internal fun josekiClass(node: StudyNode) = josekiPreference(node)?.label

internal fun mergeJoseki(node: StudyNode, json: JSONObject) {
    require(node[JOSEKI].toLong() == json.getLong("_id"))
    fun apply(target: StudyNode, data: JSONObject) {
        val metadata = JSONObject()
        data.keys().forEach { key ->
            if (key != "_children") metadata.put(key, data.get(key))
        }
        target[JP_DATA] = metadata.toString()
        if (data.has("C")) target["C"] = Html.fromHtml(data.optString("C").replace("\r\n", "\n").replace("\n", "<br>"), Html.FROM_HTML_MODE_LEGACY).toString()
        for (color in listOf("B", "W")) if (data.has(color)) target[color] = data.getString(color)
    }
    apply(node, json)
    val children = json.optJSONArray("_children") ?: JSONArray()
    for (index in 0 until children.length()) {
        val child = children.getJSONObject(index)
        val id = child.getLong("_id").toString()
        val existing = node.children.firstOrNull { it[JOSEKI] == id }
        if (existing == null) node.add().also { it[JOSEKI] = id; apply(it, child) }
        else if (!josekiLoaded(existing)) apply(existing, child)
    }
    node[JP_LOADED] = "1"
}
