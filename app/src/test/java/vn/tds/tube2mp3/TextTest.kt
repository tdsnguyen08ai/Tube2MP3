package vn.tds.tube2mp3

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TextTest {
    private val id = "aqz-KE-bpKQ"

    @Test fun acceptsEveryLinkForm() {
        listOf(
            "https://www.youtube.com/watch?v=$id",
            "https://www.youtube.com/watch?list=PLabc&v=$id&index=2",
            "https://m.youtube.com/watch?app=desktop&v=$id",
            "https://youtu.be/$id?si=AbCdEf",
            "https://youtube.com/shorts/$id?feature=share",
            "https://music.youtube.com/watch?v=$id&si=x",
            "youtube.com/live/$id",
            "Xem video này nhé: https://youtu.be/$id cảm ơn"
        ).forEach { assertEquals(it, id, Text.videoId(it)) }
    }

    @Test fun rejectsOtherText() {
        listOf("", "xin chào", "https://vimeo.com/123", "https://www.youtube.com/@kenh",
            "https://youtu.be/short", "https://www.youtube.com/playlist?list=PL123")
            .forEach { assertNull(it, Text.videoId(it)) }
    }

    @Test fun cleansFileNames() {
        assertEquals("a b c", Text.safeFileName("a/b:c?"))
        assertEquals("audio", Text.safeFileName("???"))
        assertEquals("Đường về nhà", Text.safeFileName(" Đường  về nhà. "))
        assertTrue(Text.safeFileName("🎵ế".repeat(200)).toByteArray().size <= 180)
    }

    @Test fun formatsDuration() {
        assertEquals("0:05", Text.duration(5))
        assertEquals("3:07", Text.duration(187))
        assertEquals("1:02:03", Text.duration(3723))
    }

    @Test fun translatesErrors() {
        assertTrue("riêng tư" in Text.friendlyError("ERROR: [youtube] x: Private video. Sign in"))
        assertTrue("mạng" in Text.friendlyError("Failed to resolve 'www.youtube.com'"))
        assertTrue("Cập nhật" in Text.friendlyError("HTTP Error 403: Forbidden"))
        assertTrue("bộ nhớ" in Text.friendlyError("OSError: [Errno 28] No space left on device"))
        assertTrue("tạm chặn" in Text.friendlyError("Sign in to confirm you're not a bot"))
    }
}
