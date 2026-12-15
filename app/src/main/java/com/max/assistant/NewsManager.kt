package com.max.assistant

import android.util.Log
import kotlinx.coroutines.*
import okhttp3.OkHttpClient
import okhttp3.Request
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.TimeUnit

object NewsManager {

    private const val TAG = "NewsManager"
    private const val MAX_TITLE_LEN = 120
    private const val MAX_DESC_LEN  = 180

    // ── HTTP client ────────────────────────────────────────────────────────────
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    // ── RSS Feed Registry (same URLs as Python version) ───────────────────────
    private val RSS_FEEDS: Map<String, List<String>> = mapOf(

        // Countries
        "india" to listOf(
            "https://feeds.bbci.co.uk/news/world/asia/india/rss.xml",
            "https://timesofindia.indiatimes.com/rssfeedstopstories.cms",
            "https://www.thehindu.com/news/national/feeder/default.rss"
        ),
        "usa" to listOf(
            "https://feeds.bbci.co.uk/news/world/us_and_canada/rss.xml",
            "https://rss.nytimes.com/services/xml/rss/nyt/US.xml",
            "https://feeds.npr.org/1001/rss.xml"
        ),
        "uk" to listOf(
            "https://feeds.bbci.co.uk/news/uk/rss.xml",
            "https://www.theguardian.com/uk/rss"
        ),
        "australia" to listOf(
            "https://feeds.bbci.co.uk/news/world/australia/rss.xml",
            "https://www.abc.net.au/news/feed/51120/rss.xml"
        ),
        "canada" to listOf(
            "https://feeds.bbci.co.uk/news/world/us_and_canada/rss.xml",
            "https://www.cbc.ca/cmlink/rss-topstories"
        ),
        "world" to listOf(
            "https://feeds.bbci.co.uk/news/world/rss.xml",
            "https://rss.nytimes.com/services/xml/rss/nyt/World.xml"
        ),

        // Topics
        "technology" to listOf(
            "https://feeds.bbci.co.uk/news/technology/rss.xml",
            "https://feeds.feedburner.com/TechCrunch",
            "https://www.wired.com/feed/rss"
        ),
        "business" to listOf(
            "https://feeds.bbci.co.uk/news/business/rss.xml",
            "https://rss.nytimes.com/services/xml/rss/nyt/Business.xml"
        ),
        "sports" to listOf(
            "https://feeds.bbci.co.uk/sport/rss.xml",
            "https://www.espn.com/espn/rss/news"
        ),
        "entertainment" to listOf(
            "https://feeds.bbci.co.uk/news/entertainment_and_arts/rss.xml",
            "https://variety.com/feed/"
        ),
        "science" to listOf(
            "https://feeds.bbci.co.uk/news/science_and_environment/rss.xml",
            "https://www.sciencedaily.com/rss/top/science.xml"
        ),
        "health" to listOf(
            "https://feeds.bbci.co.uk/news/health/rss.xml",
            "https://rss.nytimes.com/services/xml/rss/nyt/Health.xml"
        ),
        "crypto" to listOf(
            "https://cointelegraph.com/rss",
            "https://coindesk.com/arc/outboundfeeds/rss/"
        )
    )

    // ── Data model ─────────────────────────────────────────────────────────────
    data class NewsItem(
        val title:       String,
        val description: String,
        val link:        String,
        val source:      String,
        val date:        String
    )

    // ══════════════════════════════════════════════════════════════════════════
    // Public entry point
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Fetch news and return a formatted report via [callback] on the main thread.
     *
     * @param category  One of: india, usa, uk, australia, canada, world,
     *                  technology, business, sports, entertainment, science,
     *                  health, crypto
     * @param topN      How many headlines to return (1–15, default 5)
     * @param multiSource  If true, fetches ALL feeds for the category in parallel
     * @param callback  Called on the main thread with the final report string
     */
    fun getNews(
        category:    String  = "india",
        topN:        Int     = 5,
        multiSource: Boolean = true,
        callback:    (String) -> Unit
    ) {
        val cat = category.lowercase().trim()

        if (cat !in RSS_FEEDS) {
            val available = RSS_FEEDS.keys.sorted().joinToString(", ")
            callback("Boss, '$category' category nahi mila. Available: $available")
            return
        }

        val clampedN = topN.coerceIn(1, 15)
        val feeds    = if (multiSource) RSS_FEEDS[cat]!! else listOf(RSS_FEEDS[cat]!!.first())

        CoroutineScope(Dispatchers.IO).launch {
            val startMs = System.currentTimeMillis()

            // Fetch all feeds in parallel (mirrors Python's asyncio.gather)
            val results = feeds.map { url ->
                async { fetchFeed(url, clampedN + 5) }
            }.awaitAll()

            val fetchMs = System.currentTimeMillis() - startMs

            val allItems    = mutableListOf<NewsItem>()
            var sourcesHit  = 0
            results.forEach { feedItems ->
                if (feedItems.isNotEmpty()) {
                    allItems.addAll(feedItems)
                    sourcesHit++
                }
            }

            val unique = deduplicate(allItems)
            Log.d(TAG, "✅ ${unique.size} unique articles from $sourcesHit source(s) in ${fetchMs}ms")

            val report = formatReport(cat, unique, clampedN, fetchMs, sourcesHit)
            withContext(Dispatchers.Main) { callback(report) }
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Network
    // ══════════════════════════════════════════════════════════════════════════

    private fun fetchFeed(url: String, topN: Int): List<NewsItem> {
        return try {
            val request  = Request.Builder().url(url)
                .header("User-Agent", "Mozilla/5.0 Nova-Android-RSS")
                .build()
            val response = client.newCall(request).execute()
            if (!response.isSuccessful) return emptyList()
            val body = response.body?.string() ?: return emptyList()
            parseRss(body, url, topN)
        } catch (e: Exception) {
            Log.w(TAG, "Feed fetch failed: $url — ${e.message}")
            emptyList()
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    // RSS Parsing (XmlPullParser — built-in, no extra dependency)
    // ══════════════════════════════════════════════════════════════════════════

    private fun parseRss(xml: String, feedUrl: String, topN: Int): List<NewsItem> {
        val items = mutableListOf<NewsItem>()
        try {
            val factory = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }
            val parser  = factory.newPullParser()
            parser.setInput(StringReader(xml))

            var channelTitle = feedUrl
            var inItem       = false
            var currentTag   = ""

            // Accumulators (text can arrive in multiple TEXT events)
            var title       = StringBuilder()
            var description = StringBuilder()
            var link        = StringBuilder()
            var pubDate     = StringBuilder()

            var eventType = parser.eventType
            while (eventType != XmlPullParser.END_DOCUMENT && items.size < topN) {
                when (eventType) {

                    XmlPullParser.START_TAG -> {
                        currentTag = parser.name ?: ""
                        when (currentTag) {
                            "item", "entry" -> {
                                inItem = true
                                title.clear(); description.clear()
                                link.clear();  pubDate.clear()
                            }
                        }
                    }

                    XmlPullParser.TEXT -> {
                        val text = parser.text?.trim() ?: ""
                        if (text.isNotEmpty()) {
                            if (!inItem && currentTag == "title") {
                                channelTitle = text
                            } else if (inItem) {
                                when (currentTag) {
                                    "title"                       -> title.append(text)
                                    "description", "summary"      -> description.append(text)
                                    "link"                        -> link.append(text)
                                    "pubDate", "published",
                                    "updated", "dc:date"          -> pubDate.append(text)
                                }
                            }
                        }
                    }

                    XmlPullParser.END_TAG -> {
                        val tag = parser.name ?: ""
                        if ((tag == "item" || tag == "entry") && inItem) {
                            inItem = false
                            val t = title.toString().trim()
                            if (t.isNotBlank()) {
                                items.add(
                                    NewsItem(
                                        title       = cleanText(t,                         MAX_TITLE_LEN),
                                        description = cleanText(description.toString(),    MAX_DESC_LEN),
                                        link        = link.toString().trim(),
                                        source      = channelTitle,
                                        date        = formatDate(pubDate.toString().trim())
                                    )
                                )
                            }
                        }
                        if (!inItem) currentTag = ""
                    }
                }
                eventType = parser.next()
            }
        } catch (e: Exception) {
            Log.w(TAG, "RSS parse error for $feedUrl: ${e.message}")
        }
        return items
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Helpers
    // ══════════════════════════════════════════════════════════════════════════

    /** Strip HTML tags and truncate. */
    private fun cleanText(text: String, maxLen: Int): String {
        val cleaned = text.replace(Regex("<[^>]+>"), "").trim()
        return if (cleaned.length > maxLen) cleaned.substring(0, maxLen) + "…" else cleaned
    }

    /** Try multiple RSS date formats and return a human-readable string. */
    private fun formatDate(raw: String): String {
        if (raw.isBlank()) return "Date unknown"
        val inputFormats = listOf(
            "EEE, dd MMM yyyy HH:mm:ss Z",
            "EEE, dd MMM yyyy HH:mm:ss z",
            "yyyy-MM-dd'T'HH:mm:ssZ",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ss.SSSZ",
            "yyyy-MM-dd HH:mm:ss"
        )
        val outputFmt = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault())
        for (fmt in inputFormats) {
            try {
                val date = SimpleDateFormat(fmt, Locale.ENGLISH).parse(raw) ?: continue
                return outputFmt.format(date)
            } catch (_: Exception) { }
        }
        return raw.take(20)      // fallback: return raw trimmed
    }

    /** Remove near-duplicate headlines (same first 40 chars). */
    private fun deduplicate(items: List<NewsItem>): List<NewsItem> {
        val seen   = mutableSetOf<String>()
        return items.filter { item ->
            val key = item.title.take(40).lowercase()
            seen.add(key)        // add() returns true only if newly inserted
        }
    }

    /** Build the final readable news report (mirrors Python's _format_report). */
    private fun formatReport(
        category:   String,
        items:      List<NewsItem>,
        topN:       Int,
        fetchMs:    Long,
        sourcesHit: Int
    ): String {
        if (items.isEmpty()) {
            return "Boss, '${category}' ke liye koi news nahi mili.\n" +
                    "Check karein: internet on hai? Ya RSS feeds temporarily down ho sakti hain."
        }

        val now       = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date())
        val divider   = "─".repeat(55)
        val sb        = StringBuilder()

        sb.appendLine("📰 ${category.uppercase()} — Top ${minOf(topN, items.size)} Headlines")
        sb.appendLine("   🕐 ${fetchMs}ms mein fetch hua, $sourcesHit source(s) se  |  🗓 $now")
        sb.appendLine(divider)

        items.take(topN).forEachIndexed { idx, item ->
            sb.appendLine()
            sb.appendLine("${idx + 1}. ${item.title}")
            if (item.description.isNotBlank() && item.description != item.title) {
                sb.appendLine("   📝 ${item.description}")
            }
            sb.appendLine("   📅 ${item.date}  |  🗞 ${item.source}")
            if (item.link.isNotBlank()) {
                sb.appendLine("   🔗 ${item.link}")
            }
        }

        sb.appendLine()
        sb.appendLine(divider)
        sb.append("✅ ${items.size} unique articles fetched from $sourcesHit feed(s).")
        return sb.toString()
    }
}