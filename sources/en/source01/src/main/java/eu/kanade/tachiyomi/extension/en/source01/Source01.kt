package eu.kanade.tachiyomi.extension.en.source01

import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.source.model.Filter
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.online.HttpSource
import eu.kanade.tachiyomi.util.asJsoup
import okhttp3.Headers
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

class Source01 : HttpSource() {

    override val name = "SB Gallery"

    override val baseUrl: String = ForumParser.decodeHex(TARGET_URL_HEX)

    override val lang = "en"

    override val supportsLatest = true

    override val client: OkHttpClient
        get() = network.cloudflareClient

    @Volatile
    private var nextSearchPageUrl: String? = null

    override fun headersBuilder(): Headers.Builder = super.headersBuilder()
        .add(
            "User-Agent",
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36",
        )

    override fun popularMangaRequest(page: Int): Request {
        val pagePart = if (page > 1) "page-$page" else ""
        val url = "$baseUrl/forums/8/$pagePart?order=view_count&direction=desc"
        return GET(url, headers)
    }

    override fun popularMangaParse(response: Response): MangasPage {
        val parsed = ForumParser.parseForumThreadList(response.asJsoup(), baseUrl)
        return toMangasPage(parsed)
    }

    override fun latestUpdatesRequest(page: Int): Request {
        val pagePart = if (page > 1) "page-$page" else ""
        val url = "$baseUrl/forums/8/$pagePart"
        return GET(url, headers)
    }

    override fun latestUpdatesParse(response: Response): MangasPage {
        val parsed = ForumParser.parseForumThreadList(response.asJsoup(), baseUrl)
        return toMangasPage(parsed)
    }

    override fun searchMangaRequest(page: Int, query: String, filters: FilterList): Request {
        if (page > 1) {
            val nextUrl = nextSearchPageUrl
            if (!nextUrl.isNullOrBlank()) {
                return GET(nextUrl, headers)
            }
        } else {
            nextSearchPageUrl = null
        }

        val forumFilter = filters.filterIsInstance<ForumFilter>().firstOrNull()
        val sortFilter = filters.filterIsInstance<SortFilter>().firstOrNull()
        val titleOnlyFilter = filters.filterIsInstance<TitleOnlyFilter>().firstOrNull()

        val trimmedQuery = query.trim()
        if (trimmedQuery.isNotEmpty()) {
            val urlBuilder = "$baseUrl/search/search".toHttpUrl().newBuilder()
                .addQueryParameter("keywords", trimmedQuery)
                .addQueryParameter("c[child_nodes]", "1")

            if (titleOnlyFilter?.state != false) {
                urlBuilder.addQueryParameter("c[title_only]", "1")
            }

            val selectedNodeId = forumFilter?.selected?.nodeId
            if (!selectedNodeId.isNullOrBlank()) {
                urlBuilder.addQueryParameter("c[nodes][]", selectedNodeId)
            }

            return GET(urlBuilder.build(), headers)
        }

        val selectedForum = forumFilter?.selected ?: FORUM_OPTIONS.first()
        val basePath = selectedForum.path.trimEnd('/')
        val pageSuffix = if (page > 1) "/page-$page" else "/"
        val urlBuilder = "$baseUrl$basePath$pageSuffix".toHttpUrl().newBuilder()

        val sortParam = sortFilter?.selectedParam
        if (!sortParam.isNullOrBlank() && selectedForum.supportsSort) {
            urlBuilder.addQueryParameter("order", sortParam)
            urlBuilder.addQueryParameter("direction", "desc")
        }

        return GET(urlBuilder.build(), headers)
    }

    override fun searchMangaParse(response: Response): MangasPage {
        val parsed = ForumParser.parseSearchResults(response.asJsoup(), baseUrl)
        nextSearchPageUrl = parsed.nextPageUrl
        return toMangasPage(parsed)
    }

    override fun mangaDetailsParse(response: Response): SManga {
        val details = ForumParser.parseThreadDetails(response.asJsoup(), baseUrl)
        return SManga.create().apply {
            title = details.title
            author = details.author
            artist = details.author
            genre = details.genre
            description = details.description
            thumbnail_url = details.thumbnailUrl
            status = SManga.ONGOING
        }
    }

    override fun chapterListParse(response: Response): List<SChapter> {
        val document = response.asJsoup()
        val requestPath = response.request.url.encodedPath
        val threadPath = ForumParser.normalizeThreadUrl(requestPath)
        val totalPages = ForumParser.parseTotalPages(document)

        return (totalPages downTo 1).map { pageNumber ->
            SChapter.create().apply {
                url = if (pageNumber == 1) threadPath else "${threadPath}page-$pageNumber"
                name = "Page $pageNumber"
                chapter_number = pageNumber.toFloat()
            }
        }
    }

    override fun pageListParse(response: Response): List<Page> {
        val imageUrls = ForumParser.extractImageUrls(response.asJsoup(), baseUrl)
        return imageUrls.mapIndexed { index, imageUrl ->
            Page(index = index, imageUrl = imageUrl)
        }
    }

    override fun imageUrlParse(response: Response): String = ""

    override fun getMangaUrl(manga: SManga): String = "$baseUrl${manga.url}"

    override fun getChapterUrl(chapter: SChapter): String = "$baseUrl${chapter.url}"

    override fun getFilterList(): FilterList = FilterList(
        Filter.Header("Leave search blank to browse a section"),
        ForumFilter(),
        SortFilter(),
        TitleOnlyFilter(),
    )

    private fun toMangasPage(parsed: ParsedThreadList): MangasPage {
        val mangas = parsed.items.map { item ->
            SManga.create().apply {
                title = item.title
                url = item.url
                thumbnail_url = item.thumbnailUrl
                author = item.author
            }
        }
        return MangasPage(mangas, parsed.nextPageUrl != null)
    }

    private data class ForumOption(
        val label: String,
        val path: String,
        val nodeId: String?,
        val supportsSort: Boolean = true,
    ) {
        override fun toString(): String = label
    }

    private class ForumFilter : Filter.Select<ForumOption>(
        name = "Section",
        values = FORUM_OPTIONS,
    ) {
        val selected: ForumOption get() = values[state]
    }

    private class SortFilter : Filter.Select<String>(
        name = "Sort By (Section Browse)",
        values = SORT_OPTIONS.map { it.first }.toTypedArray(),
    ) {
        val selectedParam: String? get() = SORT_OPTIONS[state].second
    }

    private class TitleOnlyFilter : Filter.CheckBox(
        name = "Search titles only",
        state = true,
    )

    companion object {
        private const val TARGET_URL_HEX = "68747470733a2f2f736578626162612e636f"

        private val FORUM_OPTIONS = arrayOf(
            ForumOption("Gallery Board (Main)", "/forums/8/", "8"),
            ForumOption("AI GIFs & Media", "/forums/9/", "9"),
            ForumOption("What's New (All Posts)", "/whats-new/posts/", null, supportsSort = false),
            ForumOption("Featured Threads", "/featured/", null, supportsSort = false),
            ForumOption("Section 3", "/forums/3/", "3"),
            ForumOption("Section 4", "/forums/4/", "4"),
            ForumOption("Section 13", "/forums/13/", "13"),
            ForumOption("Section 11", "/forums/11/", "11"),
            ForumOption("Section 10", "/forums/10/", "10"),
            ForumOption("Section 12", "/forums/12/", "12"),
        )

        private val SORT_OPTIONS = listOf(
            "Latest Reply" to null,
            "Most Viewed" to "view_count",
            "Most Replies" to "reply_count",
            "Newest Threads" to "post_date",
        )
    }
}
