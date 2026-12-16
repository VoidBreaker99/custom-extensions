package eu.kanade.tachiyomi.animeextension.en.video01

import org.jsoup.nodes.Document
import org.jsoup.nodes.Element

data class ParsedVideoItem(
    val title: String,
    val url: String,
    val thumbnailUrl: String?,
)

data class ParsedVideoList(
    val items: List<ParsedVideoItem>,
    val nextPageUrl: String?,
)

data class ParsedVideoDetails(
    val title: String,
    val genre: String?,
    val description: String?,
    val thumbnailUrl: String?,
)

/**
 * Pure Jsoup HTML parser for video listing and player pages.
 */
object Video01Parser {

    private val BG_URL_REGEX = Regex("""url\(['"]?(https?://[^'")]+)['"]?\)""")
    private val JSON_LD_CONTENT_URL_REGEX = Regex(""""contentUrl"\s*:\s*"([^"]+\.(?:mp4|m3u8)[^"]*)"""")

    fun decodeHex(hex: String): String {
        val bytes = ByteArray(hex.length / 2)
        for (i in bytes.indices) {
            val idx = i * 2
            bytes[i] = hex.substring(idx, idx + 2).toInt(16).toByte()
        }
        return bytes.decodeToString()
    }

    fun toRelativePath(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            val afterScheme = trimmed.substringAfter("://")
            val slashIdx = afterScheme.indexOf('/')
            return if (slashIdx >= 0) afterScheme.substring(slashIdx) else "/"
        }
        return if (trimmed.startsWith("/")) trimmed else "/$trimmed"
    }

    fun toAbsoluteUrl(rawUrl: String, baseUrl: String): String? {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty() || trimmed.startsWith("data:", ignoreCase = true)) {
            return null
        }
        return when {
            trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true) -> trimmed
            trimmed.startsWith("//") -> "https:$trimmed"
            trimmed.startsWith("/") -> "$baseUrl$trimmed"
            else -> "$baseUrl/$trimmed"
        }
    }

    fun parseVideoList(document: Document, baseUrl: String): ParsedVideoList {
        val seen = HashSet<String>()
        val items = document.select("div.thblock").mapNotNull { card ->
            val link = card.selectFirst("a.athlink[href]")
                ?: card.selectFirst("div.thopisanie a[href]")
                ?: return@mapNotNull null

            val href = link.attr("href")
            if (href.isBlank() || !href.contains(".html", ignoreCase = true)) {
                return@mapNotNull null
            }

            val relPath = toRelativePath(href)
            if (!seen.add(relPath)) return@mapNotNull null

            val title = card.selectFirst("div.thopisanie a")?.text()?.trim()
                ?.ifEmpty { link.attr("title").trim() }
                ?.ifEmpty { card.selectFirst("div.th-title")?.text()?.trim().orEmpty() }
                ?.ifEmpty { return@mapNotNull null }
                ?: return@mapNotNull null

            val img = card.selectFirst("div.thposter2 img")
            val thumb = img?.let { extractImgUrl(it, baseUrl) }
                ?: link.attr("data-thumb").takeIf { it.isNotBlank() }?.let { toAbsoluteUrl(it, baseUrl) }

            ParsedVideoItem(
                title = title,
                url = relPath,
                thumbnailUrl = thumb,
            )
        }

        val nextLink = document.selectFirst("ul.paginblock li.active + li a[href]")
            ?: document.selectFirst("ul.paginblock a[rel=next][href]")
        val nextPageUrl = nextLink?.attr("href")?.let { toAbsoluteUrl(it, baseUrl) }

        return ParsedVideoList(items = items, nextPageUrl = nextPageUrl)
    }

    fun parseVideoDetails(document: Document, baseUrl: String): ParsedVideoDetails {
        val title = document.selectFirst("div.vidnazv h1")?.text()?.trim()
            ?.ifEmpty { document.selectFirst("h1")?.text()?.trim().orEmpty() }
            ?.ifEmpty { document.selectFirst("meta[property=og:title]")?.attr("content")?.trim().orEmpty() }
            ?.ifEmpty { "Untitled Video" }
            ?: "Untitled Video"

        val tags = document.select("div.vidcatg a")
            .mapNotNull { it.text().trim().takeIf(String::isNotEmpty) }
            .distinct()
        val genre = if (tags.isNotEmpty()) tags.joinToString(", ") else null

        val metaLines = document.select("ul.vidtextlist li")
            .mapNotNull { it.text().trim().takeIf(String::isNotEmpty) }
        val description = if (metaLines.isNotEmpty()) metaLines.joinToString("\n") else null

        val ogThumb = document.selectFirst("meta[property=og:image]")?.attr("content")
            ?.let { toAbsoluteUrl(it, baseUrl) }
        val styleThumb = document.select(".fluid-wrapper [style*=background]")
            .firstNotNullOfOrNull { el ->
                BG_URL_REGEX.find(el.attr("style"))?.groupValues?.get(1)
            }
            ?.let { toAbsoluteUrl(it, baseUrl) }

        return ParsedVideoDetails(
            title = title,
            genre = genre,
            description = description,
            thumbnailUrl = ogThumb ?: styleThumb,
        )
    }

    fun extractVideoUrls(document: Document, baseUrl: String): List<String> {
        val results = LinkedHashSet<String>()

        val sources = document.select("video#video-id source[src], video source[src], video#video-id[src], video[src]")
        for (el in sources) {
            val resolved = toAbsoluteUrl(el.attr("src"), baseUrl)
            if (resolved != null) {
                results.add(resolved)
            }
        }

        if (results.isEmpty()) {
            for (script in document.select("script[type=application/ld+json]")) {
                val data = script.data().replace("\\/", "/")
                for (match in JSON_LD_CONTENT_URL_REGEX.findAll(data)) {
                    val resolved = toAbsoluteUrl(match.groupValues[1], baseUrl)
                    if (resolved != null) {
                        results.add(resolved)
                    }
                }
            }
        }

        return results.toList()
    }

    private fun extractImgUrl(img: Element, baseUrl: String): String? {
        for (attr in listOf("data-src", "src")) {
            val resolved = toAbsoluteUrl(img.attr(attr), baseUrl)
            if (resolved != null) return resolved
        }
        return null
    }
}
