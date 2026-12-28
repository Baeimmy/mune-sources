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
import org.json.JSONObject

private const val API = "https://api.mangadex.org"
private const val UPLOADS = "https://uploads.mangadex.org"
private const val AGENT = "Mune/1.0 (personal reader)"
private const val SEARCH_SIZE = 20
private const val FEED_SIZE = 500
private const val RESULT_CAP = 10_000

/** Calls block the thread: run them off the main thread. */
class MangaDex : Source {
    override val id = "mangadex"
    override val name = "MangaDex"

    override suspend fun search(query: String, page: Int): SourceSeriesPage {
        val offset = (page.coerceAtLeast(1) - 1) * SEARCH_SIZE
        var path = "/manga?limit=$SEARCH_SIZE&offset=$offset&includes%5B%5D=cover_art"
        if (query.isNotBlank()) path += "&title=" + URLEncoder.encode(query.trim(), "UTF-8")
        val json = get(path)
        val end = offset + SEARCH_SIZE
        return SourceSeriesPage(
            json.objects("data").map { series(it) },
            end < json.getInt("total") && end < RESULT_CAP
        )
    }

    override suspend fun details(series: SourceSeries): SourceSeries =
        series(get("/manga/${series.url}?includes%5B%5D=cover_art").getJSONObject("data"))

    override suspend fun chapters(series: SourceSeries): List<SourceChapter> {
        val result = mutableListOf<SourceChapter>()
        var offset = 0
        while (offset < RESULT_CAP) {
            val json = get(
                "/manga/${series.url}/feed?limit=$FEED_SIZE&offset=$offset" +
                    "&translatedLanguage%5B%5D=en&includes%5B%5D=scanlation_group" +
                    "&order%5Bchapter%5D=asc"
            )
            json.objects("data").forEach { item ->
                val attributes = item.getJSONObject("attributes")
                // Chapters hosted elsewhere have no pages here.
                if (attributes.text("externalUrl") != null) return@forEach
                val number = attributes.text("chapter")
                val title = attributes.text("title")
                val label = listOfNotNull(number?.let { "Ch. $it" }, title).joinToString(" - ")
                val groups = item.related("scanlation_group").mapNotNull { it.text("name") }
                result += SourceChapter(
                    url = item.getString("id"),
                    name = label.ifEmpty { "Oneshot" },
                    number = number?.toFloatOrNull(),
                    scanlator = groups.joinToString(", ").ifEmpty { null }
                )
            }
            offset += FEED_SIZE
            if (offset >= json.getInt("total")) break
            Thread.sleep(250)
        }
        return result
    }

    override suspend fun pages(chapter: SourceChapter): List<SourcePage> {
        val json = get("/at-home/server/${chapter.url}")
        val base = json.getString("baseUrl")
        val data = json.getJSONObject("chapter")
        val hash = data.getString("hash")
        val files = data.getJSONArray("data")
        return List(files.length()) { i ->
            SourcePage("$base/data/$hash/${files.getString(i)}", mapOf("User-Agent" to AGENT))
        }
    }

    private fun series(item: JSONObject): SourceSeries {
        val mangaId = item.getString("id")
        val attributes = item.getJSONObject("attributes")
        val cover = item.related("cover_art").firstOrNull()?.text("fileName")
        return SourceSeries(
            url = mangaId,
            title = attributes.localized("title") ?: "Untitled",
            coverUrl = cover?.let { "$UPLOADS/covers/$mangaId/$it.512.jpg" },
            description = attributes.localized("description")
        )
    }

    private fun get(path: String): JSONObject {
        val connection = URL(API + path).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 15_000
            connection.readTimeout = 15_000
            connection.setRequestProperty("User-Agent", AGENT)
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                throw IOException("MangaDex HTTP ${connection.responseCode}")
            }
            return JSONObject(connection.inputStream.use { it.readBytes().decodeToString() })
        } finally {
            connection.disconnect()
        }
    }

    private fun JSONObject.text(key: String): String? =
        if (isNull(key)) null else optString(key).ifBlank { null }

    private fun JSONObject.localized(key: String): String? {
        val map = optJSONObject(key) ?: return null
        return map.text("en") ?: map.keys().asSequence().firstOrNull()?.let { map.text(it) }
    }

    private fun JSONObject.objects(key: String): List<JSONObject> {
        val array = optJSONArray(key) ?: return emptyList()
        return List(array.length()) { array.getJSONObject(it) }
    }

    private fun JSONObject.related(type: String): List<JSONObject> =
        objects("relationships")
            .filter { it.optString("type") == type }
            .mapNotNull { it.optJSONObject("attributes") }
}
