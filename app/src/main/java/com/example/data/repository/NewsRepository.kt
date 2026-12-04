package com.example.data.repository

import android.util.Xml
import com.example.data.model.NewsArticle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader
import java.util.concurrent.TimeUnit

enum class NewsCategory(val labelTh: String, val rssUrl: String) {
    TOP("ข่าวเด่น", "https://news.google.com/rss?hl=th&gl=TH&ceid=TH:th"),
    TECH("เทคโนโลยี", "https://news.google.com/rss/headlines/section/topic/TECHNOLOGY?hl=th&gl=TH&ceid=TH:th"),
    BUSINESS("เศรษฐกิจ", "https://news.google.com/rss/headlines/section/topic/BUSINESS?hl=th&gl=TH&ceid=TH:th"),
    WORLD("ต่างประเทศ", "https://news.google.com/rss/headlines/section/topic/WORLD?hl=th&gl=TH&ceid=TH:th"),
    SPORTS("กีฬา", "https://news.google.com/rss/headlines/section/topic/SPORTS?hl=th&gl=TH&ceid=TH:th")
}

class NewsRepository {
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    suspend fun fetchLatestNews(category: NewsCategory): Result<List<NewsArticle>> =
        withContext(Dispatchers.IO) {
            try {
                val request = Request.Builder()
                    .url(category.rssUrl)
                    .header("User-Agent", "Mozilla/5.0 (Android) KhuKitAI/1.0")
                    .build()

                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        return@withContext Result.failure(
                            IllegalStateException("โหลดข่าวไม่สำเร็จ (รหัส ${response.code})")
                        )
                    }
                    val xmlBody = response.body?.string().orEmpty()
                    if (xmlBody.isBlank()) {
                        return@withContext Result.failure(IllegalStateException("ไม่พบข้อมูลข่าว"))
                    }
                    val articles = parseRss(xmlBody, category.labelTh)
                    Result.success(articles)
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    private fun parseRss(xml: String, categoryLabel: String): List<NewsArticle> {
        val articles = mutableListOf<NewsArticle>()
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(StringReader(xml))

        var eventType = parser.eventType
        var insideItem = false
        var title = ""
        var link = ""
        var pubDate = ""
        var source = ""
        var description = ""

        while (eventType != XmlPullParser.END_DOCUMENT) {
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    val tag = parser.name.orEmpty().lowercase()
                    if (tag == "item") {
                        insideItem = true
                        title = ""
                        link = ""
                        pubDate = ""
                        source = ""
                        description = ""
                    } else if (insideItem) {
                        when (tag) {
                            "title" -> title = parser.nextText().trim()
                            "link" -> link = parser.nextText().trim()
                            "pubdate" -> pubDate = parser.nextText().trim()
                            "source" -> source = parser.nextText().trim()
                            "description" -> description = stripHtml(parser.nextText()).trim()
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name.equals("item", ignoreCase = true) && insideItem) {
                        insideItem = false
                        if (title.isNotBlank()) {
                            val cleanSource = source.ifBlank {
                                title.substringAfterLast(" - ", "ข่าวล่าสุด")
                            }
                            val cleanTitle = title.substringBeforeLast(" - ").ifBlank { title }
                            articles.add(
                                NewsArticle(
                                    id = "${articles.size}_${cleanTitle.hashCode()}",
                                    title = cleanTitle,
                                    source = cleanSource,
                                    publishedLabel = formatPubDate(pubDate),
                                    link = link,
                                    summary = description.ifBlank { cleanTitle },
                                    category = categoryLabel
                                )
                            )
                        }
                        if (articles.size >= 25) break
                    }
                }
            }
            eventType = parser.next()
        }
        return articles
    }

    private fun stripHtml(raw: String): String {
        return raw.replace(Regex("<[^>]*>"), " ")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace(Regex("\\s+"), " ")
    }

    private fun formatPubDate(raw: String): String {
        if (raw.isBlank()) return "ล่าสุด"
        return raw.replace(" GMT", "").take(22)
    }
}
