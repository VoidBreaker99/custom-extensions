package eu.kanade.tachiyomi.extension.en.source01

import org.jsoup.nodes.Document
import org.jsoup.nodes.Element

data class ParsedThreadItem(
    val title: String,
    val url: String,
    val thumbnailUrl: String?,
    val author: String?,
)

data class ParsedThreadList(
    val items: List<ParsedThreadItem>,
    val nextPageUrl: String?,
)

data class ParsedThreadDetails(
    val title: String,
    val author: String?,
    val genre: String?,
    val description: String?,
    val thumbnailUrl: String?,
    val totalPages: Int,
)

/**
 * Pure Jsoup HTML parser for XenForo 2.3 gallery/forum threads.
 */
object ForumParser {

    private val THREAD_PATH_REGEX = Regex("""(/threads/[^/?#]+/)""")
    private val THREAD_WITHOUT_SLASH_REGEX = Regex("""(/threads/[^/?#]+)(?:$|/)""")
    private val IMAGE_EXTENSIONS = listOf(".jpg", ".jpeg", ".png", ".gif", ".webp")

    /**
     * Decodes a hex-encoded ASCII/UTF-8 string cleanly on all Android API levels.
     */
    fun decodeHex(hex: String): String {
        val bytes = ByteArray(hex.length / 2)
        for (i in bytes.indices) {
            val idx = i * 2
            bytes[i] = hex.substring(idx, idx + 2).toInt(16).toByte()
        }
        return bytes.decodeToString()
    }

    /**
     * Normalizes any thread/post URL to the canonical `/threads/<slug>.<id>/` path.
     */
    fun normalizeThreadUrl(rawUrl: String): String {
        val path = rawUrl
            .substringAfter("://")
            .let { if (rawUrl.contains("://")) "/" + it.substringAfter("/", "") else rawUrl }
            .substringBefore("#")
            .substringBefore("?")

        THREAD_PATH_REGEX.find(path)?.let { return it.groupValues[1] }
        THREAD_WITHOUT_SLASH_REGEX.find(path)?.let { return "${it.groupValues[1]}/" }
        return if (path.endsWith("/")) path else "$path/"
    }

    /**
     * Resolves a potentially relative URL against [baseUrl].
     */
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

    /**
     * Parses a standard XenForo forum or what's-new thread listing page.
     */
    fun parseForumThreadList(document: Document, baseUrl: String): ParsedThreadList {
        val seen = HashSet<String>()
        val items = document.select("div.structItem--thread").mapNotNull { element ->
            val link = element.selectFirst("div.structItem-title a[data-tp-primary]")
                ?: element.selectFirst("div.structItem-title a[href*=/threads/]")
                ?: return@mapNotNull null

            val href = link.attr("href")
            if (href.isBlank()) return@mapNotNull null

            val normalizedUrl = normalizeThreadUrl(href)
            if (!seen.add(normalizedUrl)) return@mapNotNull null

            val title = link.text().trim().ifEmpty { return@mapNotNull null }
            val author = element.attr("data-author").trim()
                .ifEmpty { element.selectFirst("ul.structItem-parts a.username")?.text()?.trim().orEmpty() }
                .ifEmpty { null }
            val thumb = element.selectFirst("div.structItem-iconContainer img")
                ?.let { extractImgAttrUrl(it, baseUrl) }

            ParsedThreadItem(
                title = title,
                url = normalizedUrl,
                thumbnailUrl = thumb,
                author = author,
            )
        }

        val nextPageUrl = parseNextPageUrl(document, baseUrl)
        return ParsedThreadList(items = items, nextPageUrl = nextPageUrl)
    }

    /**
     * Parses XenForo search results (supports both `li.block-row` and `div.structItem--thread`).
     */
    fun parseSearchResults(document: Document, baseUrl: String): ParsedThreadList {
        val searchRows = document.select("li.block-row")
        if (searchRows.isEmpty()) {
            return parseForumThreadList(document, baseUrl)
        }

        val seen = HashSet<String>()
        val items = searchRows.mapNotNull { element ->
            val link = element.selectFirst("h3.contentRow-title a[href*=/threads/]")
                ?: return@mapNotNull null

            val href = link.attr("href")
            if (href.isBlank()) return@mapNotNull null

            val normalizedUrl = normalizeThreadUrl(href)
            if (!seen.add(normalizedUrl)) return@mapNotNull null

            val title = link.text().trim().ifEmpty { return@mapNotNull null }
            val author = element.attr("data-author").trim()
                .ifEmpty { element.selectFirst(".contentRow-minor a.username")?.text()?.trim().orEmpty() }
                .ifEmpty { null }
            val thumb = element.selectFirst(".contentRow-figure img")
                ?.let { extractImgAttrUrl(it, baseUrl) }

            ParsedThreadItem(
                title = title,
                url = normalizedUrl,
                thumbnailUrl = thumb,
                author = author,
            )
        }

        val nextPageUrl = parseNextPageUrl(document, baseUrl)
        return ParsedThreadList(items = items, nextPageUrl = nextPageUrl)
    }

    /**
     * Parses thread metadata, cover image (first media image/GIF), and total page count.
     */
    fun parseThreadDetails(document: Document, baseUrl: String): ParsedThreadDetails {
        val titleEl = document.selectFirst("h1.p-title-value")
        val title = titleEl?.let { el ->
            val clone = el.clone()
            clone.select(".label, .labelLink").remove()
            clone.text().trim().ifEmpty { el.text().trim() }
        } ?: "Untitled Thread"

        val author = document.selectFirst("div.p-description a.username")?.text()?.trim()
            ?.ifEmpty { null }

        val genre = document.select("ul.p-breadcrumbs li a span[itemprop=name]")
            .lastOrNull()?.text()?.trim()
            ?.ifEmpty { null }

        val totalPages = parseTotalPages(document)
        val images = extractImageUrls(document, baseUrl)
        val firstAvatar = document.selectFirst("article.message--post .message-avatar img")
            ?.let { extractImgAttrUrl(it, baseUrl) }

        val firstPostSnippet = document.selectFirst("article.message--post .message-body .bbWrapper")
            ?.text()?.trim()?.take(400)
        val description = buildString {
            append("Pages: $totalPages")
            if (!firstPostSnippet.isNullOrBlank()) {
                append("\n\n")
                append(firstPostSnippet)
            }
        }

        return ParsedThreadDetails(
            title = title,
            author = author,
            genre = genre,
            description = description,
            thumbnailUrl = images.firstOrNull() ?: firstAvatar,
            totalPages = totalPages,
        )
    }

    /**
     * Finds the highest page number from XenForo `.pageNav-main`, defaulting to 1.
     */
    fun parseTotalPages(document: Document): Int {
        return document.select("ul.pageNav-main li.pageNav-page a")
            .mapNotNull { it.text().trim().toIntOrNull() }
            .maxOrNull()
            ?.coerceAtLeast(1)
            ?: 1
    }

    /**
     * Extracts all post images and animated GIFs from a thread page, preserving order and
     * excluding avatars, smilies, reactions, and duplicate URLs.
     */
    fun extractImageUrls(document: Document, baseUrl: String): List<String> {
        val results = LinkedHashSet<String>()
        val posts = document.select("article.message--post")

        for (post in posts) {
            val contentImages = post.select(".message-body .bbWrapper img, .message-attachments img")
            for (img in contentImages) {
                if (isIgnoredImage(img)) continue
                val url = extractImgAttrUrl(img, baseUrl) ?: continue
                if (!isIgnoredUrl(url)) {
                    results.add(url)
                }
            }

            val links = post.select(".message-body a.js-lbImage, .attachmentList a.file-preview")
            for (link in links) {
                val href = link.attr("href")
                val absHref = toAbsoluteUrl(href, baseUrl) ?: continue
                if (looksLikeDirectImage(absHref) && !isIgnoredUrl(absHref)) {
                    results.add(absHref)
                }
            }
        }

        return results.toList()
    }

    private fun parseNextPageUrl(document: Document, baseUrl: String): String? {
        val nextHref = document.selectFirst("a.pageNav-jump--next")?.attr("href") ?: return null
        return toAbsoluteUrl(nextHref, baseUrl)
    }

    private fun extractImgAttrUrl(img: Element, baseUrl: String): String? {
        val candidates = listOf(
            img.attr("data-src"),
            img.attr("data-url"),
            img.attr("src"),
        )
        for (candidate in candidates) {
            val resolved = toAbsoluteUrl(candidate, baseUrl)
            if (resolved != null) return resolved
        }
        return null
    }

    private fun isIgnoredImage(img: Element): Boolean {
        return img.hasClass("smilie") ||
            img.hasClass("reaction-image") ||
            img.hasClass("avatar") ||
            img.closest(".message-avatar") != null ||
            img.closest(".bbCodeBlock--quote") != null
    }

    private fun isIgnoredUrl(url: String): Boolean {
        val lower = url.lowercase()
        return lower.contains("/data/avatars/") ||
            lower.contains("/smilies/") ||
            lower.contains("joypixels") ||
            lower.contains("twemoji") ||
            lower.contains("/styles/default/xenforo/")
    }

    private fun looksLikeDirectImage(url: String): Boolean {
        val path = url.substringBefore("?").substringBefore("#").lowercase()
        return path.contains("/attachments/") || IMAGE_EXTENSIONS.any { path.endsWith(it) }
    }
}
