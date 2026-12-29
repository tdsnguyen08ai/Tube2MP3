package vn.tds.tube2mp3

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SavedTest {
    private val video = Video("aqz-KE-bpKQ", "Bài: một", "Kênh", 200, 1500)

    @Test fun readsSearchOutput() {
        val out = """
            {"id":"aqz-KE-bpKQ","title":"A","channel":"K","duration":61.0,"view_count":12,"live_status":null}
            WARNING: gì đó
            {"id":"aaaaaaaaaaa","title":"B","channel":null,"uploader":"U","duration":null,"view_count":null,"live_status":"is_live","description":null}
            {"id":"UCabc","title":"không phải video"}
            {hỏng
            {"id":"aqz-KE-bpKQ","title":"trùng"}
        """.trimIndent()
        val list = Video.lines(out)
        assertEquals(listOf("A", "B"), list.map { it.title })
        assertEquals(61L, list[0].seconds)
        assertEquals(12L, list[0].views)
        assertFalse(list[0].live)
        assertEquals("U", list[1].channel)
        assertEquals(-1L, list[1].views)
        assertEquals("", list[1].description)
        assertTrue(list[1].live)
    }

    @Test fun readsDataFromOlderVersion() {
        val old = """{"history":["b","a"],"later":[{"id":"aqz-KE-bpKQ","title":"L","channel":"K","duration":5}],
            "favorites":["Bài một|100","Bài hai|200"],
            "playlists":[{"id":"p1","name":"P","keys":["Bài hai|200","Bài một|100"]}],
            "downloads":{"aaaaaaaaaaa":"Bài một|100"}}"""
        val s = Saved.fromOldJson(old)
        assertEquals(listOf("yt:aaaaaaaaaaa", "name:Bài hai"), s.favorites)
        assertEquals(listOf("name:Bài hai", "yt:aaaaaaaaaaa"), s.playlists[0].keys)
        assertEquals("Bài một", s.songOf("yt:aaaaaaaaaaa")!!.title)
        val back = SyncDoc.build(SyncDoc.fromJson(SyncDoc.toJson(SyncDoc.first(s))), s.downloads)
        assertEquals(s, back)
    }

    @Test fun historyKeepsNewestOnce() {
        val s = Saved().searched("a").searched("b").searched("A")
        assertEquals(listOf("A", "b"), s.history)
        assertEquals(30, (1..50).fold(Saved()) { acc, i -> acc.searched("q$i") }.history.size)
    }

    @Test fun editsPlaylists() {
        var s = Saved().createPlaylist(" P ", listOf("a", "b", "c"))
        val id = s.playlists[0].id
        assertEquals("P", s.playlists[0].name)
        s = s.swap(id, "a", "b")
        assertEquals(listOf("b", "a", "c"), s.playlists[0].keys)
        s = s.addTo(id, "a").addTo(id, "d").removeFrom(id, "b").swap(id, "a", "zzz")
        assertEquals(listOf("a", "c", "d"), s.playlists[0].keys)
        assertTrue(s.deletePlaylist(id).playlists.isEmpty())
    }

    @Test fun togglesLater() {
        assertTrue(Saved().toggleLater(video).toggleLater(video).later.isEmpty())
    }

    @Test fun formatsViewsAndFiltersLength() {
        assertEquals("", Text.views(-1))
        assertEquals("999 lượt xem", Text.views(999))
        assertEquals("1,5 nghìn lượt xem", Text.views(1500))
        assertEquals("2 triệu lượt xem", Text.views(2_000_000))
        assertEquals("12 triệu lượt xem", Text.views(12_345_678))
        assertEquals("1,2 tỷ lượt xem", Text.views(1_234_567_890))
        val lengths = listOf(0L, 299L, 300L, 1200L, 1201L).map { s ->
            Length.entries.drop(1).filter { it.matches(video.copy(seconds = s)) }
        }
        assertEquals(
            listOf(emptyList(), listOf(Length.SHORT), listOf(Length.MEDIUM), listOf(Length.MEDIUM), listOf(Length.LONG)),
            lengths
        )
    }
}
