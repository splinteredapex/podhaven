package com.podhaven.app.data.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.json.JSONObject

data class SearchResult(
    val title: String,
    val author: String,
    val feedUrl: String,
    val artworkUrl: String?,
    val genre: String?,
    val episodeCount: Int,
    /** Date of the newest episode (epoch ms), 0 if unknown. */
    val latestRelease: Long = 0,
)

/**
 * A podcast directory. Apple is the only one today; Podcast Index can be added
 * later by implementing this interface.
 */
interface PodcastDirectory {
    suspend fun search(term: String, limit: Int = 50): List<SearchResult>
    /** Top chart; genreId null = all shows. */
    suspend fun top(genreId: Int? = null): List<SearchResult>
}

/** Apple Podcasts top-level categories, for Discover. */
val PODCAST_GENRES: List<Pair<String, Int?>> = listOf(
    "Top" to null, "Comedy" to 1303, "News" to 1489, "Sport" to 1545, "Technology" to 1318,
    "True Crime" to 1488, "History" to 1487, "Business" to 1321, "Science" to 1533,
    "Society" to 1324, "Health" to 1512, "TV & Film" to 1309, "Education" to 1304,
    "Leisure" to 1502, "Arts" to 1301, "Music" to 1310, "Fiction" to 1483,
    "Kids & Family" to 1305, "Religion" to 1314,
)

class AppleDirectory(private val country: String = "GB") : PodcastDirectory {

    override suspend fun search(term: String, limit: Int): List<SearchResult> = withContext(Dispatchers.IO) {
        val url = "https://itunes.apple.com/search".toHttpUrl().newBuilder()
            .addQueryParameter("term", term)
            .addQueryParameter("media", "podcast")
            .addQueryParameter("entity", "podcast")
            .addQueryParameter("country", country)
            .addQueryParameter("limit", limit.toString())
            .build()
        val body = get(url.toString())
        val arr = JSONObject(body).optJSONArray("results") ?: return@withContext emptyList()
        (0 until arr.length()).mapNotNull<Int, SearchResult> { i ->
            val o = arr.getJSONObject(i)
            val feed = o.optString("feedUrl").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            SearchResult(
                title = o.optString("collectionName", o.optString("trackName")),
                author = o.optString("artistName"),
                feedUrl = feed,
                artworkUrl = o.optString("artworkUrl600").ifBlank { o.optString("artworkUrl100") }.ifBlank { null },
                genre = o.optString("primaryGenreName").ifBlank { null },
                episodeCount = o.optInt("trackCount"),
                latestRelease = releaseMs(o),
            )
        }.distinctBy { it.feedUrl }
    }

    private val topCache = HashMap<Int, List<SearchResult>>()

    /** Top 100 chart (optionally per genre), resolved to feed URLs via the lookup API, chart order kept. */
    override suspend fun top(genreId: Int?): List<SearchResult> = withContext(Dispatchers.IO) {
        val key = genreId ?: 0
        synchronized(topCache) { topCache[key] }?.let { return@withContext it }
        val t0 = System.currentTimeMillis()
        val genre = if (genreId != null) "/genre=$genreId" else ""
        val chart = JSONObject(get("https://itunes.apple.com/${country.lowercase()}/rss/toppodcasts/limit=100$genre/json"))
        val entries = chart.optJSONObject("feed")?.optJSONArray("entry") ?: return@withContext emptyList()
        val ids = (0 until entries.length()).mapNotNull {
            entries.getJSONObject(it).optJSONObject("id")?.optJSONObject("attributes")?.optString("im:id")
        }
        if (ids.isEmpty()) return@withContext emptyList()
        val lookup = JSONObject(get("https://itunes.apple.com/lookup?id=${ids.joinToString(",")}&entity=podcast"))
        val arr = lookup.optJSONArray("results") ?: return@withContext emptyList()
        val byId = (0 until arr.length()).mapNotNull { i ->
            val o = arr.getJSONObject(i)
            val feed = o.optString("feedUrl").ifBlank { null } ?: return@mapNotNull null
            o.optLong("collectionId").toString() to SearchResult(
                o.optString("collectionName"), o.optString("artistName"), feed,
                o.optString("artworkUrl600").ifBlank { null }, o.optString("primaryGenreName").ifBlank { null },
                o.optInt("trackCount"), releaseMs(o),
            )
        }.toMap()
        val result = ids.mapNotNull { byId[it] }.distinctBy { it.feedUrl }
        if (result.isNotEmpty()) synchronized(topCache) { topCache[key] = result }
        com.podhaven.app.util.AppLog.i("Directory", "Top chart genre=${genreId ?: "all"}: ${result.size} shows in ${System.currentTimeMillis() - t0} ms")
        result
    }

    private fun releaseMs(o: JSONObject): Long =
        runCatching { java.time.Instant.parse(o.optString("releaseDate")).toEpochMilli() }.getOrDefault(0L)

    private fun get(url: String): String {
        Http.client.newCall(Request.Builder().url(url).build()).execute().use { r ->
            if (!r.isSuccessful) {
                com.podhaven.app.util.AppLog.w("Directory", "HTTP ${r.code} ${com.podhaven.app.util.AppLog.url(url)}")
                error("Directory returned HTTP ${r.code}")
            }
            return r.body?.string() ?: ""
        }
    }
}
