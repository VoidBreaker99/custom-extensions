package eu.kanade.tachiyomi.extension.en.source01

import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ForumParserTest {

    private val baseUrl = "https://example.org"

    @Test
    fun `decodeHex decodes url accurately`() {
        assertEquals(
            "https://example.org",
            ForumParser.decodeHex("68747470733a2f2f6578616d706c652e6f7267"),
        )
    }

    @Test
    fun `normalizeThreadUrl strips post and page suffixes`() {
        assertEquals(
            "/threads/sample-thread.771/",
            ForumParser.normalizeThreadUrl("/threads/sample-thread.771/post-404895"),
        )
        assertEquals(
            "/threads/sample-thread.771/",
            ForumParser.normalizeThreadUrl("https://example.org/threads/sample-thread.771/page-12"),
        )
        assertEquals(
            "/threads/sample-thread.771/",
            ForumParser.normalizeThreadUrl("/threads/sample-thread.771"),
        )
    }

    @Test
    fun `parseForumThreadList extracts threads, deduplicates, and detects next page`() {
        val html = """
            <html><body>
              <div class="structItem structItem--thread" data-author="alice">
                <div class="structItem-iconContainer">
                  <img src="/data/avatars/s/0/1.jpg" />
                </div>
                <div class="structItem-title">
                  <a href="/threads/gallery-one.101/" data-tp-primary="on">Gallery One</a>
                </div>
              </div>
              <div class="structItem structItem--thread" data-author="alice">
                <div class="structItem-title">
                  <a href="/threads/gallery-one.101/post-99" data-tp-primary="on">Gallery One</a>
                </div>
              </div>
              <a href="/forums/8/page-2" class="pageNav-jump pageNav-jump--next">Next</a>
            </body></html>
        """.trimIndent()

        val parsed = ForumParser.parseForumThreadList(Jsoup.parse(html, baseUrl), baseUrl)
        assertEquals(1, parsed.items.size)
        assertEquals("Gallery One", parsed.items[0].title)
        assertEquals("/threads/gallery-one.101/", parsed.items[0].url)
        assertEquals("https://example.org/data/avatars/s/0/1.jpg", parsed.items[0].thumbnailUrl)
        assertEquals("alice", parsed.items[0].author)
        assertEquals("https://example.org/forums/8/page-2", parsed.nextPageUrl)
    }

    @Test
    fun `parseSearchResults handles block rows and next page`() {
        val html = """
            <html><body>
              <ol class="block-body">
                <li class="block-row" data-author="bob">
                  <div class="contentRow">
                    <span class="contentRow-figure"><img src="/data/avatars/s/0/2.jpg" /></span>
                    <div class="contentRow-main">
                      <h3 class="contentRow-title">
                        <a href="/threads/gif-pack.202/post-555">Gif Pack</a>
                      </h3>
                    </div>
                  </div>
                </li>
              </ol>
              <a href="/search/1234/?page=2&amp;q=gif" class="pageNav-jump pageNav-jump--next">Next</a>
            </body></html>
        """.trimIndent()

        val parsed = ForumParser.parseSearchResults(Jsoup.parse(html, baseUrl), baseUrl)
        assertEquals(1, parsed.items.size)
        assertEquals("/threads/gif-pack.202/", parsed.items[0].url)
        assertEquals("https://example.org/search/1234/?page=2&q=gif", parsed.nextPageUrl)
    }

    @Test
    fun `extractImageUrls keeps images and gifs while filtering smilies and avatars`() {
        val html = """
            <html><body>
              <h1 class="p-title-value">Test Gallery</h1>
              <ul class="pageNav-main">
                <li class="pageNav-page"><a href="/threads/t.1/">1</a></li>
                <li class="pageNav-page"><a href="/threads/t.1/page-14">14</a></li>
              </ul>
              <article class="message message--post">
                <div class="message-avatar"><img src="/data/avatars/m/0/1.jpg" class="avatar" /></div>
                <div class="message-body">
                  <div class="bbWrapper">
                    <img class="smilie smilie--emoji" src="https://cdn.jsdelivr.net/joypixels/assets/8.0/png/unicode/64/1f3a5.png" />
                    <img src="https://i.ibb.co/abc/anim.gif" data-url="https://i.ibb.co/abc/anim.gif" class="bbImage" />
                    <img src="http://example.net/t1/123.gif" class="bbImage" />
                    <img src="https://i.ibb.co/abc/anim.gif" class="bbImage" />
                    <img class="reaction-image" src="https://cdn.jsdelivr.net/joypixels/assets/8.0/png/unicode/64/1f44d.png" />
                  </div>
                </div>
              </article>
            </body></html>
        """.trimIndent()

        val doc = Jsoup.parse(html, baseUrl)
        assertEquals(14, ForumParser.parseTotalPages(doc))
        assertEquals(
            listOf(
                "https://i.ibb.co/abc/anim.gif",
                "http://example.net/t1/123.gif",
            ),
            ForumParser.extractImageUrls(doc, baseUrl),
        )
        val details = ForumParser.parseThreadDetails(doc, baseUrl)
        assertEquals("https://i.ibb.co/abc/anim.gif", details.thumbnailUrl)
        assertNull(ForumParser.toAbsoluteUrl("data:image/png;base64,AAA", baseUrl))
    }
}
