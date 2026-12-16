package eu.kanade.tachiyomi.animeextension.en.video01

import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class Video01ParserTest {

    private val baseUrl = "https://example.org"

    @Test
    fun `decodeHex decodes ascii strings`() {
        assertEquals(
            "https://example.org",
            Video01Parser.decodeHex("68747470733a2f2f6578616d706c652e6f7267"),
        )
    }

    @Test
    fun `parseVideoList skips category links, deduplicates, and finds next page`() {
        val html = """
            <html><body>
              <div class="thblock">
                <a class="athlink" href="/en/category-only/"><div class="th-title">Category</div></a>
              </div>
              <div class="thblock">
                <a class="athlink" href="/en/clip/1001.html" title="Sample Title" data-thumb="https://cdn.example.org/1.webp">
                  <div class="thposter2"><img src="https://cdn.example.org/1.webp" /></div>
                </a>
                <div class="thopisanie"><a href="/en/clip/1001.html">Sample Title</a></div>
              </div>
              <div class="thblock">
                <a class="athlink" href="https://example.org/en/clip/1001.html" title="Sample Title"></a>
                <div class="thopisanie"><a href="https://example.org/en/clip/1001.html">Sample Title</a></div>
              </div>
              <ul class="paginblock">
                <li class="active"><a class="btn" href="/en/latest/">1</a></li>
                <li><a class="btn" href="/en/latest/2/">2</a></li>
              </ul>
            </body></html>
        """.trimIndent()

        val parsed = Video01Parser.parseVideoList(Jsoup.parse(html, baseUrl), baseUrl)
        assertEquals(1, parsed.items.size)
        assertEquals("Sample Title", parsed.items[0].title)
        assertEquals("/en/clip/1001.html", parsed.items[0].url)
        assertEquals("https://cdn.example.org/1.webp", parsed.items[0].thumbnailUrl)
        assertEquals("https://example.org/en/latest/2/", parsed.nextPageUrl)
    }

    @Test
    fun `parseVideoDetails and extractVideoUrls read metadata and mp4 source`() {
        val html = """
            <html>
              <head>
                <meta property="og:image" content="https://cdn.example.org/cover.webp" />
              </head>
              <body>
                <div class="vidnazv"><h1>Clip One</h1></div>
                <video id="video-id">
                  <source src="https://cdn.example.org/stream.mp4?token=abc" type="video/mp4" />
                </video>
                <div class="vidinfo">
                  <ul class="vidtextlist">
                    <li>Duration: 12:34 mins</li>
                    <li>Views: 500</li>
                  </ul>
                  <div class="vidcatg">
                    <a href="/en/tag/demo/">demo</a>
                    <a href="/en/tag/hd/">hd</a>
                  </div>
                </div>
              </body>
            </html>
        """.trimIndent()

        val doc = Jsoup.parse(html, baseUrl)
        val details = Video01Parser.parseVideoDetails(doc, baseUrl)
        assertEquals("Clip One", details.title)
        assertEquals("demo, hd", details.genre)
        assertEquals("Duration: 12:34 mins\nViews: 500", details.description)
        assertEquals("https://cdn.example.org/cover.webp", details.thumbnailUrl)

        assertEquals(
            listOf("https://cdn.example.org/stream.mp4?token=abc"),
            Video01Parser.extractVideoUrls(doc, baseUrl),
        )
        assertNull(Video01Parser.toAbsoluteUrl("data:image/png;base64,AAA", baseUrl))
    }

    @Test
    fun `extractVideoUrls falls back to json-ld contentUrl`() {
        val html = """
            <html><head>
              <script type="application/ld+json">
                {"@type":"VideoObject","contentUrl":"https:\/\/cdn.example.org\/fallback.mp4"}
              </script>
            </head><body></body></html>
        """.trimIndent()

        assertEquals(
            listOf("https://cdn.example.org/fallback.mp4"),
            Video01Parser.extractVideoUrls(Jsoup.parse(html, baseUrl), baseUrl),
        )
    }
}
