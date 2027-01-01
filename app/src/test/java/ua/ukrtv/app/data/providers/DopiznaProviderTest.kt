package ua.ukrtv.app.data.providers

import io.mockk.*
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import ua.ukrtv.app.data.network.HtmlHttpClient
import ua.ukrtv.app.util.AppLogger

class DopiznaProviderTest {

    private val pageUrl = "https://dopizna.com/serialy/pershyi-shliub-dzhordzhi-ta-mendi-2024"
    private val ashdiUrl = "https://ashdi.vip/serial/4295"

    private fun dopiznaPageHtml(): String = """
        <!DOCTYPE html><html><body><script>
        self.__next_f.push([1,"xed\\\\\":\\\\\"${'$'}undefined\\\\\",\\\\\"partner\\\\\":{\\\\\"url\\\\\":\\\\\"https://ashdi.vip/serial/4295\\\\\",\\\\\"provider\\\\\":\\\\\"ashdi\\\\\"},\\\\\"film\\\\\":false,\\\\\"seasons\\\\\":3,\\\\\"ongoing\\\\\":true,\\\\\"seasons\\\\\":[{\\\\\"n\\\\\":1,\\\\\"note\\\\\":\\\\\"22 серії\\\\\",\\\\\"eps\\\\\":[{\\\\\"n\\\\\":1,\\\\\"dur\\\\\":1260},{\\\\\"n\\\\\":2,\\\\\"dur\\\\\":1260}]}]"]);
        </script></body></html>
    """.trimIndent()

    private fun ashdiPageHtml(): String = """
        <html><body>
        <script>
        file:'[{"title":" Сезон 1","folder":[{"title":"Серія 1","file":"https://ashdi.vip/video01/2/new/s_1_ep_1_147145/hls/index.m3u8"},{"title":"Серія 2","file":"https://ashdi.vip/video01/2/new/s_1_ep_2_148425/hls/index.m3u8"}]}]'
        </script>
        </body></html>
    """.trimIndent()

    private lateinit var htmlClient: HtmlHttpClient
    private lateinit var provider: DopiznaProvider

    @Before
    fun setup() {
        mockkObject(AppLogger)
        every { AppLogger.d(any<String>(), any<String>()) } just Runs
        every { AppLogger.i(any<String>(), any<String>()) } just Runs
        every { AppLogger.e(any<String>(), any<String>()) } just Runs
        every { AppLogger.w(any<String>(), any<String>()) } just Runs

        htmlClient = mockk<HtmlHttpClient>(relaxed = true)
        provider = DopiznaProvider(htmlClient)

        coEvery { htmlClient.getHtml(pageUrl, "https://dopizna.com/") } returns dopiznaPageHtml()
        coEvery { htmlClient.getHtml(ashdiUrl, "https://ashdi.vip/") } returns ashdiPageHtml()
    }

    @After
    fun tearDown() {
        unmockkAll()
    }

    @Test
    fun `getMediaSource resolves series structure and episode streams`() = runTest {
        val mediaSource = provider.getMediaSource(pageUrl)
        assertNotNull(mediaSource)
        assertTrue(mediaSource is MediaSource.Series)

        val series = mediaSource as MediaSource.Series
        assertEquals(1, series.seasons.size)

        val s1 = series.seasons.first()
        assertEquals(1, s1.number)
        assertEquals(2, s1.episodes.size)

        assertEquals(1, s1.episodes[0].number)
        assertEquals("https://ashdi.vip/video01/2/new/s_1_ep_1_147145/hls/index.m3u8", s1.episodes[0].url)

        assertEquals(2, s1.episodes[1].number)
        assertEquals("https://ashdi.vip/video01/2/new/s_1_ep_2_148425/hls/index.m3u8", s1.episodes[1].url)
    }
}
