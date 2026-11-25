package cn.izis.izisbridge

import android.text.Html
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONObject

internal const val CWI_HOME = "https://homepages.cwi.nl/~aeb/go/games/"
internal const val CWI_INDEX = "${CWI_HOME}games/index.html"
internal const val KIFUBARA_GAMES = "https://kifubara.app/games"
internal const val GOGOD_HOME = "https://gogodonline.co.uk/"
internal data class CwiCollection(val title: String, val url: String, val tournament: Boolean)
internal data class CwiPage(val games: List<JSONObject>, val sections: List<CwiCollection>)

internal object CwiCatalog {
    private val anchors = Regex("""<a\b[^>]*\bhref\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+))[^>]*>(.*?)</a\s*>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val sections = Regex("""<(h[1-4]|tr)\b[^>]*>(.*?)(?:</\1\s*>|(?=<tr\b))""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val cells = Regex("""<td\b[^>]*>(.*?)(?:</td\s*>|(?=<td\b)|$)""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val date = Regex("""(?<!\d)(1[0-9]{3}|20[0-9]{2})(?:[-_.](\d{2})(?:[-_.](\d{2}))?)?(?!\d)""")
    private fun clean(html: String) = Html.fromHtml(html, Html.FROM_HTML_MODE_LEGACY).toString().replace(Regex("\\s+"), " ").trim()
    private fun links(html: String, page: HttpUrl) = anchors.findAll(html).mapNotNull { a ->
        val href = a.groupValues.subList(1, 4).firstOrNull(String::isNotBlank) ?: return@mapNotNull null
        if (href.startsWith('#')) return@mapNotNull null
        val url = page.resolve(href.replace("&amp;", "&")) ?: return@mapNotNull null
        if (!trusted(url)) return@mapNotNull null
        url.newBuilder().fragment(null).build() to clean(a.groupValues[4])
    }

    fun trusted(url: HttpUrl) = url.isHttps && url.host == "homepages.cwi.nl" && url.port == 443 &&
        url.username.isEmpty() && url.password.isEmpty() && url.encodedPath.startsWith("/~aeb/go/games/")

    fun collections(html: String): List<CwiCollection> {
        val page = CWI_INDEX.toHttpUrl()
        val headings = Regex("<h2[^>]*>.*?</h2>", RegexOption.IGNORE_CASE).findAll(html).toList()
        return headings.flatMapIndexed { i, heading ->
            val title = clean(heading.value)
            if (title != "Players" && title != "Tournaments") emptyList() else {
                val block = html.substring(heading.range.last + 1, headings.getOrNull(i + 1)?.range?.first ?: html.length)
                links(block, page).filter { (url, name) ->
                    name.isNotBlank() && url.encodedPath.startsWith("/~aeb/go/games/games/") &&
                        (url.encodedPath.endsWith('/') || url.encodedPath.endsWith(".html"))
                }.map { (url, name) -> CwiCollection(name, url.toString(), title == "Tournaments") }.toList()
            }
        }.distinctBy { it.url }
    }

    fun games(collection: CwiCollection, html: String): List<JSONObject> {
        val page = collection.url.toHttpUrl()
        var heading = ""
        val hints = mutableMapOf<HttpUrl, Triple<String, List<String>, String>>()
        for (part in sections.findAll(html)) {
            val content = part.groupValues[2]
            if (!part.groupValues[1].equals("tr", true)) { heading = clean(content); continue }
            val columns = cells.findAll(content).map { clean(it.groupValues[1]) }.toList()
            val names = columns.drop(2).take(2).takeIf {
                collection.tournament && columns.size >= 5 && columns[1].matches(Regex("[12][0-9]{3}")) && it.all { name -> name.any(Char::isLetter) }
            }.orEmpty()
            links(content, page).forEach { (url, label) ->
                hints[url] = Triple(heading, names, label.takeIf { it.matches(Regex("[BW]\\+[^ ]+|[Jj]igo")) }.orEmpty())
            }
        }
        return links(html, page).filter { it.first.encodedPath.endsWith(".sgf", true) }.distinctBy { it.first }.map { (url, label) ->
            val filename = url.pathSegments.last().removeSuffix(".sgf")
            val hint = hints[url]
            val period = date.find(filename)?.groupValues?.drop(1)?.filter(String::isNotBlank)?.joinToString("-").orEmpty()
            val players = hint?.second.orEmpty().ifEmpty { if (collection.tournament) emptyList() else listOf(collection.title) }
            JSONObject().put("SO", url.toString()).put("DT", period).put("EV", if (collection.tournament) collection.title else hint?.first.orEmpty())
                .put("participants", players.joinToString(" · ")).put("RE", hint?.third.orEmpty())
                .put("GN", if (players.size == 2) players.joinToString(" vs ") + " · $filename" else
                    if (label.length > 8 && label != filename) label else "${collection.title} · $filename")
        }.toList()
    }

    fun sections(collection: CwiCollection, html: String): List<CwiCollection> {
        val page = collection.url.toHttpUrl()
        val folder = page.encodedPath.substringBeforeLast('/') + '/'
        return links(html, page).filter { (url, label) ->
            label.isNotBlank() && url != page && url.encodedPath.startsWith(folder) && url.encodedPath != folder &&
                (url.encodedPath.endsWith('/') || url.encodedPath.endsWith(".html"))
        }.map { (url, label) -> CwiCollection("${collection.title} · $label", url.toString(), collection.tournament) }
            .distinctBy { it.url }.toList()
    }
}
