// Selectors follow keiyoushi/extensions-source@820900c (src/en/mangademon),
// Apache License 2.0.
package sources

import com.example.core.source.Source
import com.example.core.source.SourceChapter
import com.example.core.source.SourcePage
import com.example.core.source.SourceSeries
import com.example.core.source.SourceSeriesPage
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import org.jsoup.Jsoup
import org.jsoup.nodes.Document

private const val BASE = "https://demonicscans.org"
private const val AGENT = "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 " +
    "(KHTML, like Gecko) Chrome/155.0.0.0 Mobile Safari/537.36"
private const val GAP_MS = 600L
private val PAGE_HEADERS = mapOf("User-Agent" to AGENT, "Referer" to "$BASE/")
private val NUMBER = Regex("""\d+(?:\.\d+)?""")

/** One request at a time, at least GAP_MS apart. Never hammer the site. */
private object MangaDemonGate {
    private var last = 0L

    @Synchronized
    fun pause() {
        val wait = last + GAP_MS - System.currentTimeMillis()
        if (wait > 0) Thread.sleep(wait)
        last = System.currentTimeMillis()
    }
}

/** Calls block the thread: run them off the main thread. */
class MangaDemon : Source {
    override val id = "mangademon"
    override val name = "Manga Demon"

    /** Empty query is Popular. A text query has a single page. */
    override suspend fun search(query: String, page: Int): SourceSeriesPage {
        val p = page.coerceAtLeast(1)
        val text = query.trim()
        if (text.isEmpty()) {
            return listing(get("/advanced.php?list=$p&status=all&orderby=VIEWS%20DESC"))
        }
        if (p > 1) return SourceSeriesPage(emptyList(), false)
        val doc = get("/search.php?manga=" + URLEncoder.encode(text, "UTF-8"))
        val items = doc.select("body > a[href]").mapNotNull { a ->
            val href = a.absUrl("href")
            val title = clean(a.selectFirst("div.seach-right > div")?.ownText().orEmpty())
            if (href.isBlank() || title.isEmpty()) {
                null
            } else {
                SourceSeries(
                    url = pathOf(href),
                    title = title,
                    coverUrl = a.selectFirst("img")?.absUrl("src")?.ifBlank { null }
                )
            }
        }
        return SourceSeriesPage(items, false)
    }

    override suspend fun details(series: SourceSeries): SourceSeries {
        val doc = get(series.url)
        val root = doc.selectFirst("div#manga-info-container")
            ?: throw IOException("Details page not recognised")
        val title = root.selectFirst("h1.big-fat-titles")?.text()?.let { clean(it) }
        val description = root
            .selectFirst("div#manga-info-rightColumn > div > div.white-font")
            ?.text()?.let { clean(it) }
        val cover = doc.selectFirst("div#manga-page img")?.absUrl("src")?.ifBlank { null }
        return series.copy(
            title = title?.ifEmpty { null } ?: series.title,
            coverUrl = cover ?: series.coverUrl,
            description = description?.ifEmpty { null }
        )
    }

    /** The site lists newest first; like MangaDex, return oldest first. */
    override suspend fun chapters(series: SourceSeries): List<SourceChapter> {
        val doc = get(series.url)
        val seen = HashSet<String>()
        val result = ArrayList<SourceChapter>()
        for (a in doc.select("div#chapters-list a.chplinks")) {
            val href = a.absUrl("href")
            if (href.isBlank()) continue
            val url = pathOf(href)
            if (!seen.add(url)) continue
            val name = clean(a.ownText())
            result += SourceChapter(
                url = url,
                name = name.ifEmpty { "Chapter" },
                number = NUMBER.find(name)?.value?.toFloatOrNull()
            )
        }
        return result.reversed()
    }

    override suspend fun pages(chapter: SourceChapter): List<SourcePage> =
        get(chapter.url).select("div > img.imgholder")
            .map { it.absUrl("src") }
            .filter { it.isNotBlank() }
            .map { SourcePage(it, PAGE_HEADERS) }

    private fun listing(doc: Document): SourceSeriesPage {
        val items = doc.select("div#advanced-content > div.advanced-element").mapNotNull { card ->
            val href = card.selectFirst("a")?.absUrl("href").orEmpty()
            val title = clean(card.selectFirst("h1")?.ownText().orEmpty())
            if (href.isBlank() || title.isEmpty()) {
                null
            } else {
                SourceSeries(
                    url = pathOf(href),
                    title = title,
                    coverUrl = card.selectFirst("img")?.absUrl("src")?.ifBlank { null }
                )
            }
        }
        val next = items.isNotEmpty() &&
            doc.select("div.pagination > ul > a > li").any { it.text().contains("Next") }
        return SourceSeriesPage(items, next)
    }

    private fun get(path: String): Document {
        val url = if (path.startsWith("http")) path else BASE + path
        if (!url.startsWith("https://")) throw IOException("Not a secure address")
        MangaDemonGate.pause()
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 20_000
            connection.readTimeout = 30_000
            connection.setRequestProperty("User-Agent", AGENT)
            connection.setRequestProperty("Referer", "$BASE/")
            val code = connection.responseCode
            if (connection.getHeaderField("cf-mitigated") == "challenge") {
                throw IOException("Challenge page, stopping")
            }
            if (code != HttpURLConnection.HTTP_OK) throw IOException("HTTP $code")
            val html = connection.inputStream.use { it.readBytes().decodeToString() }
            if (html.contains("<title>Just a moment")) throw IOException("Challenge page, stopping")
            return Jsoup.parse(html, url)
        } finally {
            connection.disconnect()
        }
    }

    private fun clean(text: String) = text.replace(Regex("\\s+"), " ").trim()

    private fun pathOf(absolute: String) =
        if (absolute.startsWith(BASE)) absolute.removePrefix(BASE) else absolute
}
