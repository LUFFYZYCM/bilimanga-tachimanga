package eu.kanade.tachiyomi.extension.zh.bilimanga

import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import keiyoushi.annotation.Source
import keiyoushi.network.Fetch
import keiyoushi.utils.asJsoup
import keiyoushi.source.KeiSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl

/**
 * Independent site adapter for https://www.bilimanga.net.
 *
 * Selectors and URL patterns are intentionally isolated here so site redesigns
 * can be handled without depending on another extension's implementation.
 */
@Source
class BiliManga : KeiSource() {
    override val name = "哔哩漫画"
    override val lang = "zh"
    override val baseUrl = "https://www.bilimanga.net"

    private val site get() = baseUrl.toHttpUrl()

    override suspend fun getPopularManga(page: Int): MangasPage {
        val url = site.newBuilder()
            .addPathSegments("top/weekvisit")
            .addPathSegment("$page.html")
            .build()
        return parseMangaList(client.get(url, Fetch.DOCUMENT).asJsoup(), page)
    }

    override suspend fun getLatestUpdates(page: Int): MangasPage {
        val url = site.newBuilder()
            .addPathSegments("top/lastupdate")
            .addPathSegment("$page.html")
            .build()
        return parseMangaList(client.get(url, Fetch.DOCUMENT).asJsoup(), page)
    }

    override suspend fun getSearchMangaList(
        page: Int,
        query: String,
        filters: FilterList,
    ): MangasPage {
        val url = site.newBuilder()
            .addPathSegment("search")
            .addPathSegment("${query}_$page.html")
            .build()
        val document = client.get(url, Fetch.DOCUMENT).asJsoup()
        if (CAPTCHA_SELECTOR in document.outerHtml()) {
            throw Exception("哔哩漫画要求搜索验证码。请先在浏览器中完成站点验证后重试。")
        }
        return parseMangaList(document, page)
    }

    override suspend fun getMangaByUrl(url: HttpUrl): SManga? {
        if (url.host != site.host || !MANGA_PATH.matches(url.encodedPath)) return null
        return parseManga(client.get(url, Fetch.DOCUMENT).asJsoup())
    }

    override suspend fun fetchMangaDetails(manga: SManga): SManga {
        val url = site.resolve(manga.url) ?: throw Exception("无效的漫画链接")
        return parseManga(client.get(url, Fetch.DOCUMENT).asJsoup())
    }

    override suspend fun fetchChapterList(manga: SManga): List<SChapter> {
        val url = site.newBuilder()
            .addPathSegments("read/${manga.id}/catalog")
            .build()
        val document = client.get(url, Fetch.DOCUMENT).asJsoup()
        val chapters = document.select(".chapter-li-a, a.chapter-li-a").mapNotNull { element ->
            val href = element.absUrl("href")
            if (href.isBlank() || href.startsWith("javascript:")) return@mapNotNull null
            SChapter.create().apply {
                name = element.text().trim().ifBlank { "未命名章节" }
                setUrlWithoutDomain(href)
            }
        }.distinctBy { it.url }.reversed()

        if (chapters.isEmpty()) throw Exception("没有找到章节目录，网站页面结构可能已变化")
        return chapters
    }

    override suspend fun getPageList(chapter: SChapter): List<Page> {
        val url = site.resolve(chapter.url) ?: throw Exception("无效的章节链接")
        val document = client.get(url, Fetch.DOCUMENT).asJsoup()
        val imageElements = document.select("#acontentz img.imagecontent, img.imagecontent, .imagecontent img")
        val imageUrls = imageElements.mapNotNull { image ->
            sequenceOf(image.attr("data-src"), image.attr("data-original"), image.attr("src"))
                .map(String::trim)
                .firstOrNull { it.isNotBlank() && !it.startsWith("data:") }
                ?.let { document.location().toHttpUrl().resolve(it)?.toString() }
        }.distinct()

        if (imageUrls.isEmpty()) {
            val hint = document.selectFirst("#acontentz")?.text()?.take(160)
            throw Exception(hint?.takeIf(String::isNotBlank) ?: "没有找到章节图片；可能需要站点验证或页面结构已变化")
        }
        return imageUrls.mapIndexed { index, imageUrl -> Page(index, imageUrl = imageUrl) }
    }

    private fun parseMangaList(document: org.jsoup.nodes.Document, page: Int): MangasPage {
        val mangas = document.select(".book-layout").mapNotNull { item ->
            val link = item.selectFirst("a[href*=/detail/]")
                ?: item.takeIf { it.tagName() == "a" }
                ?: return@mapNotNull null
            val image = item.selectFirst("img")
            val title = image?.attr("alt")?.takeIf(String::isNotBlank)
                ?: item.selectFirst(".book-title, .book-name")?.text()
                ?: link.text()
            val href = link.absUrl("href")
            if (href.isBlank() || title.isBlank()) return@mapNotNull null
            SManga.create().apply {
                setUrlWithoutDomain(href)
                this.title = title.trim()
                thumbnail_url = image?.let {
                    sequenceOf(it.attr("data-src"), it.attr("data-original"), it.attr("src"))
                        .map(String::trim)
                        .firstOrNull(String::isNotBlank)
                        ?.let { raw -> link.ownerDocument()?.location()?.toHttpUrl()?.resolve(raw)?.toString() }
                }
            }
        }.distinctBy { it.url }

        val hasNext = document.selectFirst("#pagelink .next, .pagination .next, a[rel=next]") != null ||
            mangas.size >= PAGE_SIZE
        return MangasPage(mangas, hasNext && page < MAX_PAGE_GUARD)
    }

    private fun parseManga(document: org.jsoup.nodes.Document): SManga {
        val title = document.selectFirst(".book-title")?.text()?.trim()
            ?: throw Exception("无法读取漫画标题，页面结构可能已变化")
        return SManga.create().apply {
            setUrlWithoutDomain(document.location())
            this.title = title
            thumbnail_url = document.selectFirst(".book-cover")?.let {
                sequenceOf(it.absUrl("src"), it.absUrl("data-src"))
                    .firstOrNull(String::isNotBlank)
            }
            author = document.selectFirst(".authorname")?.text()?.trim()
            artist = document.selectFirst(".illname")?.text()?.trim()
            description = document.selectFirst("#bookSummary, .book-summary, .book-intro")?.text()?.trim()
            genre = document.select(".tag-small").joinToString { it.text() }
            status = when {
                document.select(".book-meta em").any { it.text().contains("已完结") } -> SManga.COMPLETED
                document.select(".book-meta em").any { it.text().contains("連載中") || it.text().contains("连载中") } -> SManga.ONGOING
                else -> SManga.UNKNOWN
            }
            initialized = true
        }
    }

    companion object {
        private const val PAGE_SIZE = 50
        private const val MAX_PAGE_GUARD = 500
        private const val CAPTCHA_SELECTOR = "checkcode.php"
        private val MANGA_PATH = Regex("/detail/\\d+\\.html")
    }
}
