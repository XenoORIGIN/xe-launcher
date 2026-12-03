package com.xenoorigin.xelauncher.news

import com.xenoorigin.xelauncher.update.HttpResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant

/** One post from the Xenion website's news feed. Texts are keyed by language ("en", "th"). */
data class NewsItem(
    val id: String,
    val published: Instant?,
    val title: Map<String, String>,
    val body: Map<String, String>,
    val cover: String?,
    val clip: String?,
    val linkUrl: String?,
    val linkLabel: Map<String, String>,
    val notify: Boolean,
)

/** The text for [lang], else the other language, else "". */
fun NewsItem.text(map: Map<String, String>, lang: String): String =
    map[lang]?.takeIf { it.isNotBlank() } ?: map.values.firstOrNull { it.isNotBlank() } ?: ""

/** Reads `news/feed.json` from the Xenion website. Anything odd about it means "no news", never an error. */
object NewsFeed {
    /** Where the news lives (the news repo's GitHub Pages site). Moving the news is a change here only. */
    const val BASE = "https://xenoorigin.github.io/xenion-news/"
    const val URL = BASE + "feed.json"
    const val MAX_ITEMS = 30
    /** A feed bigger than this is not ours (or broken): no news. */
    const val MAX_CHARS = 1_000_000

    fun mediaUrl(path: String): String =
        if (path.startsWith("https://") || path.startsWith("http://")) path else BASE + path.removePrefix("/")

    fun parse(body: String): List<NewsItem> {
        if (body.isBlank() || body.length > MAX_CHARS) return emptyList()
        val root = runCatching { Json.parseToJsonElement(body) }.getOrNull() as? JsonObject ?: return emptyList()
        if ((root["v"] as? JsonPrimitive)?.intOrNull != 1) return emptyList()
        val items = root["items"] as? kotlinx.serialization.json.JsonArray ?: return emptyList()
        return items.mapNotNull { (it as? JsonObject)?.let(::item) }
            .distinctBy { it.id }
            // Newest first; posts without a readable date keep their place after the dated ones.
            .sortedWith(compareByDescending<NewsItem, Instant?>(nullsFirst()) { it.published })
            .take(MAX_ITEMS)
    }

    private fun item(o: JsonObject): NewsItem? {
        val id = o.str("id")?.takeIf { it.isNotBlank() } ?: return null
        val title = texts(o["title"]).takeIf { it.isNotEmpty() } ?: return null
        val link = o["link"] as? JsonObject
        return NewsItem(
            id = id,
            published = o.str("published")?.let { runCatching { Instant.parse(it) }.getOrNull() },
            title = title,
            body = texts(o["body"]),
            cover = o.str("cover")?.takeIf { it.isNotBlank() },
            clip = o.str("clip")?.takeIf { it.isNotBlank() },
            linkUrl = link?.str("url")?.takeIf { it.startsWith("https://") || it.startsWith("http://") },
            linkLabel = texts(link?.get("label")),
            notify = (o["notify"] as? JsonPrimitive)?.booleanOrNull ?: true,
        )
    }

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull

    private fun texts(e: JsonElement?): Map<String, String> =
        (e as? JsonObject)?.mapNotNull { (k, v) -> (v as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() }?.let { k to it } }
            ?.toMap().orEmpty()

    /** Writes [items] back in the feed's own format (so [parse] reads them again), for the copy kept on the phone. */
    fun encode(items: List<NewsItem>): String = buildJsonObject {
        put("v", 1)
        put("items", buildJsonArray {
            items.forEach { i ->
                add(buildJsonObject {
                    put("id", i.id)
                    i.published?.let { put("published", it.toString()) }
                    put("title", JsonObject(i.title.mapValues { JsonPrimitive(it.value) }))
                    put("body", JsonObject(i.body.mapValues { JsonPrimitive(it.value) }))
                    i.cover?.let { put("cover", it) }
                    i.clip?.let { put("clip", it) }
                    i.linkUrl?.let { url ->
                        put("link", buildJsonObject { put("url", url); put("label", JsonObject(i.linkLabel.mapValues { JsonPrimitive(it.value) })) })
                    }
                    put("notify", i.notify)
                })
            }
        })
    }.toString()

    /** The feed, or null when it couldn't be read (no network, site down, not found). */
    suspend fun fetch(get: suspend (String) -> HttpResult? = ::httpGet): List<NewsItem>? {
        val res = runCatching { get(URL) }.getOrNull() ?: return null
        if (res.code != 200) return null
        return parse(res.body)
    }

    private suspend fun httpGet(url: String): HttpResult? = withContext(Dispatchers.IO) {
        runCatching {
            (URL(url).openConnection() as HttpURLConnection).run {
                connectTimeout = 10_000; readTimeout = 10_000
                setRequestProperty("User-Agent", "XeLauncher")
                try {
                    val code = responseCode
                    if (code != 200) return@run HttpResult(code, "")
                    // Read at most one character past the limit, so a huge file is refused without filling memory.
                    val buf = CharArray(8192); val sb = StringBuilder()
                    inputStream.bufferedReader().use { r ->
                        while (sb.length <= MAX_CHARS) { val n = r.read(buf); if (n < 0) break; sb.append(buf, 0, n) }
                    }
                    HttpResult(code, sb.toString())
                } finally { disconnect() }
            }
        }.getOrNull()
    }
}
