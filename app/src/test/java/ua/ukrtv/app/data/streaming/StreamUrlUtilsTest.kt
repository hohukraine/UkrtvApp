package ua.ukrtv.app.data.streaming

import org.junit.Assert.*
import org.junit.Test
import ua.ukrtv.app.domain.model.StreamType

class StreamUrlUtilsTest {

    // --- isForbiddenUrl ---

    @Test
    fun `isForbiddenUrl youtube com`() = assertTrue(isForbiddenUrl("https://youtube.com/watch?v=123"))

    @Test
    fun `isForbiddenUrl youtu be`() = assertTrue(isForbiddenUrl("https://youtu.be/123"))

    @Test
    fun `isForbiddenUrl youtube-nocookie`() = assertTrue(isForbiddenUrl("https://youtube-nocookie.com/embed/123"))

    @Test
    fun `isForbiddenUrl trailer`() = assertTrue(isForbiddenUrl("https://cdn.example.com/trailer.mp4"))

    @Test
    fun `isForbiddenUrl preview`() = assertTrue(isForbiddenUrl("https://cdn.example.com/preview.mp4"))

    @Test
    fun `isForbiddenUrl youtube embed`() = assertTrue(isForbiddenUrl("https://youtube.com/embed/123"))

    @Test
    fun `isForbiddenUrl cdn embed path not forbidden`() {
        // This test case from the plan might be tricky depending on the exact URL
        // If it contains "/embed/", it will be forbidden.
        // We test that it's NOT forbidden if it doesn't have the slashes around "embed"
        assertFalse(isForbiddenUrl("https://cdn.example.com/video-embed/master.m3u8"))
    }

    @Test
    fun `isForbiddenUrl dash embed not forbidden`() {
        // Same as above
        assertFalse(isForbiddenUrl("https://example.com/some-embed-content"))
    }

    @Test
    fun `isForbiddenUrl Ukrainian trailer`() = assertTrue(isForbiddenUrl("https://cdn.example.com/трейлер.mp4"))

    @Test
    fun `isForbiddenUrl watch query`() = assertTrue(isForbiddenUrl("https://youtube.com/watch?v=abc"))

    @Test
    fun `isForbiddenUrl shorts`() = assertTrue(isForbiddenUrl("https://youtube.com/shorts/abc"))

    @Test
    fun `isForbiddenUrl valid m3u8 not forbidden`() = assertFalse(isForbiddenUrl("https://cdn.example.com/stream.m3u8"))

    @Test
    fun `isForbiddenUrl empty string`() = assertFalse(isForbiddenUrl(""))

    // --- isDirectStreamUrl ---

    @Test
    fun `isDirectStreamUrl m3u8`() = assertTrue(isDirectStreamUrl("https://cdn.example.com/stream.m3u8"))

    @Test
    fun `isDirectStreamUrl mpd`() = assertTrue(isDirectStreamUrl("https://cdn.example.com/stream.mpd"))

    @Test
    fun `isDirectStreamUrl mp4`() = assertTrue(isDirectStreamUrl("https://cdn.example.com/stream.mp4"))

    @Test
    fun `isDirectStreamUrl webm`() = assertTrue(isDirectStreamUrl("https://cdn.example.com/stream.webm"))

    @Test
    fun `isDirectStreamUrl with query params`() = assertTrue(isDirectStreamUrl("https://cdn.example.com/stream.m3u8?token=abc"))

    @Test
    fun `isDirectStreamUrl with fragment`() = assertTrue(isDirectStreamUrl("https://cdn.example.com/stream.m3u8#segment"))

    @Test
    fun `isDirectStreamUrl html not direct`() = assertFalse(isDirectStreamUrl("https://example.com/page.html"))

    @Test
    fun `isDirectStreamUrl empty`() = assertFalse(isDirectStreamUrl(""))

    @Test
    fun `isDirectStreamUrl case insensitive`() = assertTrue(isDirectStreamUrl("https://cdn.example.com/STREAM.M3U8"))

    // --- isVodIdUrl ---

    @Test
    fun `isVodIdUrl with vod path`() = assertTrue(isVodIdUrl("https://example.com/vod/12345"))

    @Test
    fun `isVodIdUrl dleid scheme`() = assertTrue(isVodIdUrl("dleid://12345"))

    @Test
    fun `isVodIdUrl vod with direct m3u8 is not vod`() = assertFalse(isVodIdUrl("https://example.com/vod/stream.m3u8"))

    @Test
    fun `isVodIdUrl regular page not vod`() = assertFalse(isVodIdUrl("https://example.com/page.html"))

    // --- getStreamType ---

    @Test
    fun `getStreamType m3u8 is HLS`() = assertEquals(StreamType.HLS, getStreamType("https://cdn.example.com/stream.m3u8"))

    @Test
    fun `getStreamType mpd is MPD`() = assertEquals(StreamType.MPD, getStreamType("https://cdn.example.com/stream.mpd"))

    @Test
    fun `getStreamType mp4 is MP4`() = assertEquals(StreamType.MP4, getStreamType("https://cdn.example.com/stream.mp4"))

    @Test
    fun `getStreamType with query is HLS`() = assertEquals(StreamType.HLS, getStreamType("https://cdn.example.com/stream.m3u8?token=abc"))

    @Test
    fun `getStreamType with fragment is HLS`() = assertEquals(StreamType.HLS, getStreamType("https://cdn.example.com/stream.m3u8#v=1"))

    @Test
    fun `getStreamType webm is MP4`() = assertEquals(StreamType.MP4, getStreamType("https://cdn.example.com/stream.webm"))

    @Test
    fun `getStreamType unknown is MP4`() = assertEquals(StreamType.MP4, getStreamType("https://cdn.example.com/stream.avi"))

    // --- inferReferer ---

    @Test
    fun `inferReferer uaflix`() = assertEquals("https://uafix.net/", inferReferer("https://uafix.net/stream.m3u8"))

    @Test
    fun `inferReferer uafix alias`() = assertEquals("https://uafix.net/", inferReferer("https://uaflix.net/media/stream.m3u8"))

    @Test
    fun `inferReferer uakino`() = assertEquals("https://uakino.best/", inferReferer("https://uakino.best/stream.m3u8"))

    @Test
    fun `inferReferer ashdi`() = assertEquals("https://ashdi.vip/", inferReferer("https://ashdi.vip/stream.m3u8"))

    @Test
    fun `inferReferer zetvideo returns empty`() = assertEquals("", inferReferer("https://zetvideo.net/stream.m3u8"))

    @Test
    fun `inferReferer unknown returns empty`() = assertEquals("", inferReferer("https://cdn.example.com/stream.m3u8"))

    // --- normalizePlaybackReferer ---

    @Test
    fun `normalizePlaybackReferer ashdi returns ashdi origin`() =
        assertEquals("https://ashdi.vip/", normalizePlaybackReferer("https://ashdi.vip/vid/1.m3u8", "https://uafix.net/"))

    @Test
    fun `normalizePlaybackReferer zetvideo returns empty referer`() =
        assertEquals("", normalizePlaybackReferer("https://zetvideo.net/vid/1/index.m3u8", "https://uafix.net/"))

    @Test
    fun `normalizePlaybackReferer standard returns original referer`() =
        assertEquals("https://uafix.net/", normalizePlaybackReferer("https://s30.hdvbua.pro/stream.m3u8", "https://uafix.net/"))
}
