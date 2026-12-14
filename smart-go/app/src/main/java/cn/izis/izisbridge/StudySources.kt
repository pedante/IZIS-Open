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

internal class StudySources(private val context: Context) {
    private val cache = File(context.cacheDir, "josekipedia").apply { mkdirs() }
    private val http = OkHttpClient.Builder().callTimeout(18, TimeUnit.SECONDS).followRedirects(false).build()
    private val ogs = "https://online-go.com/api/v1"

    private fun get(url: String, limit: Int, service: String, accept: String): ByteArray {
        val request = Request.Builder().url(url).header("Accept", accept)
            .header("User-Agent", "IZIS Open Go/0.6 (Android; SGF review)").build()
        http.newCall(request).execute().use { response ->
            check(response.isSuccessful) {
                if (response.code == 429) context.getString(R.string.source_limit, service)
                else context.getString(R.string.source_http, service, response.code)
            }
            return requireNotNull(response.body).byteStream().readStudyDocument(limit)
        }
    }

    data class OgsPage(val rows: List<JSONObject>, val next: Int?)
    fun ogsGames(player: String, page: Int): OgsPage {
        require(player.matches(Regex("[1-9][0-9]{0,11}"))) { context.getString(R.string.ogs_numeric_id) }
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
        require(id.matches(Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}[A-Za-z0-9]{0,5}"))) { context.getString(R.string.gogod_id) }
        return get("https://smartgo.com/gogod/?sgf=$id", 12 * 1024 * 1024, "GoGoD / ELF", "application/x-go-sgf, */*")
    }

    fun cwiCollections() = CwiCatalog.collections(get(CWI_INDEX, 2_000_000, "CWI", "text/html").toString(Charsets.UTF_8))

    fun cwiPage(collection: CwiCollection): CwiPage {
        val url = requireNotNull(collection.url.toHttpUrlOrNull())
        require(CwiCatalog.trusted(url)) { context.getString(R.string.cwi_link) }
        val data = get(collection.url, 4_000_000, "CWI", "text/html")
        val html = data.toString(Charsets.UTF_8).let { if ('\uFFFD' in it) data.toString(Charsets.ISO_8859_1) else it }
        return CwiPage(CwiCatalog.games(collection, html), CwiCatalog.sections(collection, html))
    }

    fun cwiGame(entry: LibraryGame): StudyGame {
        val url = requireNotNull(entry.metadata.optString("link").toHttpUrlOrNull())
        require(CwiCatalog.trusted(url) && url.encodedPath.endsWith(".sgf", true)) { context.getString(R.string.cwi_game_link) }
        return StudyGame(readSgf(get(url.toString(), 12 * 1024 * 1024, "CWI", "application/x-go-sgf, */*")).single())
    }

    fun hostedReview(sgf: String, source: LibrarySource): String {
        require(sgf.toByteArray(Charsets.UTF_8).size <= 256 * 1024) { context.getString(R.string.kifubara_limit) }
        val body = JSONObject().put("sgf", sgf).put("source", "smart-go")
        if (source == LibrarySource.OGS) body.put("platform", "ogs")
        if (source == LibrarySource.FOX) body.put("platform", "foxwq")
        val request = Request.Builder().url("https://kifubara.app/api/import")
            .post(body.toString().toRequestBody("application/json".toMediaType())).build()
        http.newCall(request).execute().use { response ->
            val data = requireNotNull(response.body).byteStream().readStudyDocument(64 * 1024).toString(Charsets.UTF_8)
            val message = runCatching { JSONObject(data) }.getOrNull()
            check(response.code in listOf(200, 201)) {
                message?.optString("message")?.takeIf { it.isNotBlank() } ?: context.getString(R.string.source_http, "Kifubara", response.code)
            }
            val url = message?.optString("review_url")?.toHttpUrlOrNull()
            require(url != null && url.isHttps && url.host == "kifubara.app" && url.encodedPath.startsWith("/review/")) {
                context.getString(R.string.kifubara_bad_link)
            }
            return url.toString()
        }
    }

    fun translation(id: Long, language: String): String {
        require(id > 0 && language.matches(Regex("[a-z]{2}")))
        val url = "https://www.josekipedia.com/db/description.php?action=get&lang=$language&nodeid=$id"
        val data = JSONObject(get(url, 250_000, "Josekipedia", "application/json").toString(Charsets.UTF_8))
        check(data.optInt("result", -1) == 0) { context.getString(R.string.translation_missing) }
        val text = data.getString("text")
        // Some translated descriptions contain UTF-8 bytes decoded as Latin-1.
        val decoded = if (text.all { it.code < 256 }) runCatching {
            text.toByteArray(Charsets.ISO_8859_1).decodeToString(throwOnInvalidSequence = true)
        }.getOrNull() else null
        return Html.fromHtml((decoded ?: text).replace("\n", "<br>"), Html.FROM_HTML_MODE_LEGACY).toString()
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
            require(result.optLong("_id") == id) { context.getString(R.string.joseki_wrong) }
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

internal enum class JosekiPreference(val label: Int, val screenRgb: Int, val ledRgb: Int) {
    IDEAL(R.string.ideal_move, 0x176342, 0x000300), GOOD(R.string.good_move, 0x265887, 0x000006),
    BAD(R.string.bad_move, 0x962e37, 0x080000), TRICK(R.string.trick_move, 0x80500a, 0x040400),
    QUESTION(R.string.question, 0x68437a, 0x080808)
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

// Josekipedia public English label IDs and bibliography (lang/en/labels.js, lang/sources.js).
private val labels = mapOf(
    23 to R.string.joseki_label_23,
    10 to R.string.joseki_label_10,
    21 to R.string.joseki_label_21,
    49 to R.string.joseki_label_49,
    54 to R.string.joseki_label_54,
    4 to R.string.joseki_label_4,
    25 to R.string.joseki_label_25,
    51 to R.string.joseki_label_51,
    18 to R.string.joseki_label_18,
    12 to R.string.joseki_label_12,
    28 to R.string.joseki_label_28,
    29 to R.string.joseki_label_29,
    2 to R.string.joseki_label_2,
    1 to R.string.joseki_label_1,
    32 to R.string.joseki_label_32,
    35 to R.string.joseki_label_35,
    50 to R.string.joseki_label_50,
    7 to R.string.joseki_label_7,
    33 to R.string.joseki_label_33,
    42 to R.string.joseki_label_42,
    43 to R.string.joseki_label_43,
    22 to R.string.joseki_label_22,
    15 to R.string.joseki_label_15,
    14 to R.string.joseki_label_14,
    40 to R.string.joseki_label_40,
    45 to R.string.joseki_label_45,
    31 to R.string.joseki_label_31,
    36 to R.string.joseki_label_36,
    44 to R.string.joseki_label_44,
    30 to R.string.joseki_label_30,
    16 to R.string.joseki_label_16,
    27 to R.string.joseki_label_27,
    53 to R.string.joseki_label_53,
    46 to R.string.joseki_label_46,
    47 to R.string.joseki_label_47,
    13 to R.string.joseki_label_13,
    39 to R.string.joseki_label_39,
    19 to R.string.joseki_label_19,
    5 to R.string.joseki_label_5,
    26 to R.string.joseki_label_26,
    9 to R.string.joseki_label_9,
    20 to R.string.joseki_label_20,
    48 to R.string.joseki_label_48,
    55 to R.string.joseki_label_55,
    3 to R.string.joseki_label_3,
    24 to R.string.joseki_label_24,
    52 to R.string.joseki_label_52,
    17 to R.string.joseki_label_17,
    11 to R.string.joseki_label_11
)
private val books = mapOf(
    "100tips" to "100 Tips for Amateur Players 1",
    "100tips2" to "100 Tips for Amateur Players 2",
    "dobj21" to "21st Century Dictionary of Basic Joseki",
    "21st" to "21st Century New Openings",
    "38bj" to "38 Basic Joseki",
    "ctp" to "A Compendium Of Trick Plays",
    "aaj" to "All About Joseki",
    "afg" to "Appreciating Famous games",
    "cosmic" to "Cosmic Go: A Guide to Four-Stone Handicap Games",
    "dobj" to "Dictionary Of Basic Joseki",
    "eoj" to "Encyclopedia of Joseki",
    "ej" to "Essential Joseki",
    "jiot" to "Jungsuk In Our Time",
    "ksob" to "Korean Style of Baduk",
    "mgs" to "Making Good Shape",
    "mjf1" to "Modern Joseki and Fuseki Volume 1",
    "mjf2" to "Modern Joseki and Fuseki Volume 2",
    "nm" to "New Moves",
    "pacjm" to "Punishing and Correcting Joseki Mistakes",
    "ssj" to "Sekai no Shin Joseki",
    "shojiten" to "Shin Hayawakari Shojiten",
    "sps" to "Star Point Joseki",
    "tij" to "Tricks in Joseki"
)

internal fun josekiLabels(context: Context, node: StudyNode): String {
    val items = josekiMetadata(node)?.optJSONArray("_labels") ?: return ""
    return (0 until items.length()).mapNotNull { labels[items.optInt(it)]?.let(context::getString) }.joinToString(" ")
}

internal fun josekiSources(node: StudyNode): String {
    val items = josekiMetadata(node)?.optJSONArray("_sources") ?: return ""
    return (0 until items.length()).mapNotNull { i ->
        val item = items.optJSONArray(i) ?: return@mapNotNull null
        val id = item.optString(0)
        listOf(item.optString(2).ifBlank { books[id] ?: id }, item.optString(1))
            .filter { it.isNotBlank() }.joinToString(" · ")
    }.joinToString("\n")
}

internal data class JosekiOption(val node: StudyNode, val move: GoMove, val preference: JosekiPreference?,
                                val number: Int, val highlighted: Boolean = false) {
    val rgb get() = if (highlighted) {
        if (preference == JosekiPreference.IDEAL) 0x000800 else 0x000008
    } else preference?.ledRgb ?: 0x030303
}

internal fun josekiOptions(r: StudyReview): List<JosekiOption> {
    if (!r.isJoseki || r.playingAgainstAi || r.mode == ReviewMode.GUESS && !r.hint) return emptyList()
    val options = r.children.filter { it[JOSEKI].isNotEmpty() }.mapIndexedNotNull { index, child ->
        r.game.move(child)?.let { JosekiOption(child, it, josekiPreference(child), index + 1) }
    }
    val best = listOf(JosekiPreference.IDEAL, JosekiPreference.GOOD).firstNotNullOfOrNull { category ->
        options.firstOrNull { it.preference == category && it.move.point?.let { p -> r.position.board[p] == 0 } == true }
    }
    return options.map { if (it === best) it.copy(highlighted = true) else it }
}
