package eu.kanade.tachiyomi.animeextension.en.video01

import eu.kanade.tachiyomi.animesource.model.AnimeFilter
import eu.kanade.tachiyomi.animesource.model.AnimeFilterList
import eu.kanade.tachiyomi.animesource.model.AnimesPage
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.animesource.model.SEpisode
import eu.kanade.tachiyomi.animesource.model.Video
import eu.kanade.tachiyomi.animesource.online.AnimeHttpSource
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.util.asJsoup
import okhttp3.Headers
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.net.URLEncoder

class Video01 : AnimeHttpSource() {

    override val name = "FSV Video"

    override val baseUrl: String = Video01Parser.decodeHex(BASE_URL_HEX)

    override val lang = "en"

    override val supportsLatest = true

    private val siteHost: String by lazy {
        baseUrl.substringAfter("://").substringBefore("/")
    }

    override val client: OkHttpClient by lazy {
        network.cloudflareClient.newBuilder()
            .addInterceptor { chain ->
                val request = chain.request()
                val updated = if (request.url.host.endsWith(siteHost)) {
                    request.newBuilder()
                        .header("Cookie", SITE_COOKIE)
                        .build()
                } else {
                    request
                }
                chain.proceed(updated)
            }
            .build()
    }

    @Volatile
    private var nextSearchPageUrl: String? = null

    override fun headersBuilder(): Headers.Builder = super.headersBuilder()
        .add("User-Agent", USER_AGENT)
        .add("Referer", "$baseUrl/")

    override fun popularAnimeRequest(page: Int): Request {
        val path = Video01Parser.decodeHex(POPULAR_PATH_HEX)
        val suffix = if (page > 1) "$page/" else ""
        return GET("$baseUrl$path$suffix", headers)
    }

    override fun popularAnimeParse(response: Response): AnimesPage {
        val parsed = Video01Parser.parseVideoList(response.asJsoup(), baseUrl)
        return toAnimesPage(parsed)
    }

    override fun latestUpdatesRequest(page: Int): Request {
        val path = Video01Parser.decodeHex(LATEST_PATH_HEX)
        val suffix = if (page > 1) "$page/" else ""
        return GET("$baseUrl$path$suffix", headers)
    }

    override fun latestUpdatesParse(response: Response): AnimesPage {
        val parsed = Video01Parser.parseVideoList(response.asJsoup(), baseUrl)
        return toAnimesPage(parsed)
    }

    override fun searchAnimeRequest(page: Int, query: String, filters: AnimeFilterList): Request {
        if (page > 1) {
            val nextUrl = nextSearchPageUrl
            if (!nextUrl.isNullOrBlank()) {
                return GET(nextUrl, headers)
            }
        } else {
            nextSearchPageUrl = null
        }

        val trimmed = query.trim()
        if (trimmed.isNotEmpty()) {
            val slug = trimmed
                .replace(Regex("\\s+"), "-")
                .let { URLEncoder.encode(it, "UTF-8").replace("+", "-") }
            val searchBase = Video01Parser.decodeHex(SEARCH_PATH_HEX)
            val pagePart = if (page > 1) "$page/" else ""
            return GET("$baseUrl$searchBase$slug/$pagePart", headers)
        }

        val sectionFilter = filters.filterIsInstance<SectionFilter>().firstOrNull()
        val selectedPath = sectionFilter?.selected?.path ?: Video01Parser.decodeHex(POPULAR_PATH_HEX)
        val pagePart = if (page > 1) "$page/" else ""
        return GET("$baseUrl$selectedPath$pagePart", headers)
    }

    override fun searchAnimeParse(response: Response): AnimesPage {
        val parsed = Video01Parser.parseVideoList(response.asJsoup(), baseUrl)
        nextSearchPageUrl = parsed.nextPageUrl
        return toAnimesPage(parsed)
    }

    override fun animeDetailsParse(response: Response): SAnime {
        val details = Video01Parser.parseVideoDetails(response.asJsoup(), baseUrl)
        return SAnime.create().apply {
            title = details.title
            genre = details.genre
            description = details.description
            thumbnail_url = details.thumbnailUrl
            status = SAnime.COMPLETED
        }
    }

    override fun episodeListParse(response: Response): List<SEpisode> {
        val episodePath = response.request.url.encodedPath
        return listOf(
            SEpisode.create().apply {
                url = episodePath
                name = "Play Video"
                episode_number = 1f
            },
        )
    }

    override fun videoListParse(response: Response): List<Video> {
        val urls = Video01Parser.extractVideoUrls(response.asJsoup(), baseUrl)
        val videoHeaders = Headers.Builder()
            .add("User-Agent", USER_AGENT)
            .add("Referer", "$baseUrl/")
            .build()

        return urls.mapIndexed { index, url ->
            val label = if (urls.size == 1) "MP4" else "MP4 #${index + 1}"
            Video(
                url = url,
                quality = label,
                videoUrl = url,
                headers = videoHeaders,
            )
        }
    }

    override fun getAnimeUrl(anime: SAnime): String = "$baseUrl${anime.url}"

    override fun getEpisodeUrl(episode: SEpisode): String = "$baseUrl${episode.url}"

    override fun getFilterList(): AnimeFilterList = AnimeFilterList(
        AnimeFilter.Header("Leave search blank to browse a section"),
        SectionFilter(),
    )

    private fun toAnimesPage(parsed: ParsedVideoList): AnimesPage {
        val entries = parsed.items.map { item ->
            SAnime.create().apply {
                title = item.title
                url = item.url
                thumbnail_url = item.thumbnailUrl
            }
        }
        return AnimesPage(entries, parsed.nextPageUrl != null)
    }

    private data class SectionOption(val label: String, val path: String) {
        override fun toString(): String = label
    }

    private class SectionFilter : AnimeFilter.Select<SectionOption>(
        name = "Section",
        values = SECTION_OPTIONS,
    ) {
        val selected: SectionOption get() = values[state]
    }

    companion object {
        private const val BASE_URL_HEX = "68747470733a2f2f6672657368736578766964656f732e636f6d"
        private const val POPULAR_PATH_HEX = "2f656e2f746f702d782d766964732f"
        private const val LATEST_PATH_HEX = "2f656e2f6e65772d736578706f726e2f"
        private const val LONG_PATH_HEX = "2f656e2f6c6f6e672d7878782d766964732f"
        private const val SEARCH_PATH_HEX = "2f656e2f782d706f726e2d73656172636865732f"

        private const val SITE_COOKIE = "_sv=1; clicked=1"
        private const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

        private val SECTION_OPTIONS = arrayOf(
            SectionOption("Top Rated", Video01Parser.decodeHex(POPULAR_PATH_HEX)),
            SectionOption("Latest", Video01Parser.decodeHex(LATEST_PATH_HEX)),
            SectionOption("Long Videos", Video01Parser.decodeHex(LONG_PATH_HEX)),
            SectionOption("Tamil", "/en/tamil/"),
            SectionOption("Hindi", "/en/hindi/"),
            SectionOption("Telugu", "/en/telugu/"),
            SectionOption("Bengali", "/en/bengali/"),
            SectionOption("Marathi", "/en/marathi/"),
            SectionOption("Kannada", "/en/kannada/"),
            SectionOption("Malayalam", "/en/malayalam/"),
        )
    }
}
