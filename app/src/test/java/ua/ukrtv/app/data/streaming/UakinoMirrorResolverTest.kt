package ua.ukrtv.app.data.streaming

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkAll
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import ua.ukrtv.app.data.network.HtmlHttpClient
import ua.ukrtv.app.domain.model.StreamResolutionResult
import ua.ukrtv.app.domain.model.StreamType
import ua.ukrtv.app.util.AppLogger

class UakinoMirrorResolverTest {

    private lateinit var htmlHttpClient: HtmlHttpClient
    private lateinit var streamResolver: StreamResolver
    private lateinit var resolver: UakinoMirrorResolver

    @Before
    fun setUp() {
        htmlHttpClient = mockk(relaxed = true)
        streamResolver = mockk(relaxed = true)
        resolver = UakinoMirrorResolver(htmlHttpClient, streamResolver)
        mockkObject(AppLogger)
    }

    @After
    fun tearDown() = unmockkAll()

    private fun movieSearchHtml(url: String, title: String) = """
        <html><body><a class="item__title" href="$url">$title</a></body></html>
    """.trimIndent()

    private fun detailHtml(label: String, iframeUrl: String) = """
        <html><head><title>Дивитися $label онлайн українською</title></head>
        <body><div class="item__label">$label</div>
        <iframe data-src="$iframeUrl"></iframe></body></html>
    """.trimIndent()

    private val streamResult = StreamResolutionResult(
        streamUrl = "https://s11.hdvbua.pro/media/content/stream/index.m3u8",
        streamType = StreamType.HLS,
        referer = "https://uakino.cx/",
        providerName = "hdvbua"
    )

    @Test
    fun `movie is resolved from mirror and source page points to mirror`() = runTest {
        val mirrorUrl = "https://uakino.cx/2169-serce-zvira-gr1.html"
        val iframeUrl = "https://hdvbua.pro/embed/1012441/e623cb5a2"
        coEvery { htmlHttpClient.getHtml(match { it.contains("do=search") }, any()) } returns
            movieSearchHtml(mirrorUrl, "Серце звіра")
        coEvery { htmlHttpClient.getHtml(mirrorUrl, any()) } returns
            detailHtml("Серце звіра (2026)", iframeUrl)
        coEvery { streamResolver.resolve(any(), any(), any(), any(), any(), any(), any(), any()) } returns streamResult

        val result = resolver.resolve(
            originalUrl = "https://uakino.best/filmy/serce-zvira.html",
            title = "Серце звіра",
            season = null,
            episode = null
        )

        assertEquals(mirrorUrl, result!!.sourcePageUrl)
        assertEquals("UAKino.cx", result.providerName)
        coVerify { streamResolver.resolve(match { it.contains("hdvbua") }, any(), any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `series mirror with mismatched S E is rejected before resolving stream`() = runTest {
        val mirrorUrl = "https://uakino.cx/301-volodar-persniv-persni-vladi.html"
        coEvery { htmlHttpClient.getHtml(match { it.contains("do=search") }, any()) } returns
            movieSearchHtml(mirrorUrl, "Володар перснів: Персні влади")
        coEvery { htmlHttpClient.getHtml(mirrorUrl, any()) } returns
            detailHtml("3 сезон 8 серія", "https://hdvbua.pro/embed/6591/e623cb5a2")

        val result = resolver.resolve(
            originalUrl = "https://uakino.best/serial/301-volodar-persniv-1-sezon.html",
            title = "Володар перснів: Персні влади",
            season = 1,
            episode = 2
        )

        assertNull(result)
        coVerify(exactly = 0) { streamResolver.resolve(any(), any(), any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `series mirror with matching S E keeps original page url for navigation`() = runTest {
        val mirrorUrl = "https://uakino.cx/301-volodar-persniv-persni-vladi.html"
        val originalUrl = "https://uakino.best/serial/301-volodar-persniv-3-sezon.html"
        coEvery { htmlHttpClient.getHtml(match { it.contains("do=search") }, any()) } returns
            movieSearchHtml(mirrorUrl, "Володар перснів: Персні влади")
        coEvery { htmlHttpClient.getHtml(mirrorUrl, any()) } returns
            detailHtml("3 сезон 8 серія", "https://hdvbua.pro/embed/6591/e623cb5a2")
        coEvery { streamResolver.resolve(any(), any(), any(), any(), any(), any(), any(), any()) } returns streamResult

        val result = resolver.resolve(
            originalUrl = originalUrl,
            title = "Володар перснів: Персні влади",
            season = 3,
            episode = 8
        )

        assertEquals(originalUrl, result!!.sourcePageUrl)
        assertEquals("UAKino.cx", result.providerName)
    }
}
