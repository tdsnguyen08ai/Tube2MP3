package vn.tds.tube2mp3

import com.sun.net.httpserver.HttpServer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress
import java.net.URLDecoder

/** Hai máy giả đồng bộ với nhau qua một Google Drive giả. */
class SyncTest {
    private var clock = 5_000_000L

    private inner class Phone(val drive: FakeDrive) {
        var saved = Saved()
        var doc: Doc = emptyMap()

        fun change(edit: (Saved) -> Saved) {
            val new = edit(saved)
            doc = SyncDoc.stamp(saved, new, doc, ++clock)
            saved = new
        }

        fun sync() = DriveApi("token", drive.host).sync { remote ->
            doc = SyncDoc.merge(doc, remote, clock)
            saved = SyncDoc.build(doc, saved.downloads)
            doc
        }
    }

    private class FakeDrive {
        val names = linkedMapOf<String, String>()
        val contents = mutableMapOf<String, String>()
        var writes = 0
        private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val host get() = "http://127.0.0.1:${server.address.port}"

        init {
            server.createContext("/") { x ->
                val body = x.requestBody.bufferedReader().readText()
                val path = x.requestURI.path
                val query = URLDecoder.decode(x.requestURI.rawQuery.orEmpty(), "UTF-8")
                val id = path.substringAfterLast('/')
                val reply = when {
                    x.requestHeaders.getFirst("Authorization") != "Bearer token" -> null
                    path == "/drive/v3/about" -> """{"user":{"emailAddress":"a@b.c"}}"""
                    path == "/drive/v3/files" && x.requestMethod == "GET" -> {
                        val name = Regex("name='([^']+)'").find(query)!!.groupValues[1]
                        val found = names.filterValues { it == name }.keys.map { JSONObject().put("id", it) }
                        JSONObject().put("files", JSONArray(found)).toString()
                    }
                    path == "/drive/v3/files" -> {
                        val new = "id${names.size}"
                        names[new] = JSONObject(body).getString("name")
                        contents[new] = ""
                        """{"id":"$new"}"""
                    }
                    path.startsWith("/upload/drive/v3/files/") -> {
                        assertEquals("PATCH", x.requestHeaders.getFirst("X-HTTP-Method-Override"))
                        writes++
                        contents[id] = body
                        """{"id":"$id"}"""
                    }
                    "alt=media" in query -> contents[id]
                    else -> null
                }
                val bytes = (reply ?: "no").toByteArray()
                x.sendResponseHeaders(if (reply == null) 401 else 200, if (bytes.isEmpty()) -1 else bytes.size.toLong())
                if (bytes.isNotEmpty()) x.responseBody.use { it.write(bytes) }
                x.close()
            }
            server.start()
        }

        fun stop() = server.stop(0)
    }

    private val drive = FakeDrive()
    private val a = Phone(drive)
    private val b = Phone(drive)
    private val song = Video("aaaaaaaaaaa", "Đường \"về\" nhà 🎵", "Kênh", 200)
    private val other = Video("bbbbbbbbbbb", "B", "K", 100)

    @After fun stop() = drive.stop()

    @Test fun secondPhoneGetsEverything() {
        a.change { it.searched("sơn tùng").searched("jazz") }
        a.change { it.downloaded(song, "x|1").toggleFavorite("yt:${song.id}").toggleLater(other).watched(song) }
        a.change { it.createPlaylist("Chạy bộ", listOf("yt:${song.id}")) }
        a.sync(); b.sync()
        assertEquals(a.saved.history.toSet(), b.saved.history.toSet())
        assertEquals(listOf("yt:${song.id}"), b.saved.favorites)
        assertEquals(song.title, b.saved.songOf("yt:${song.id}")!!.title)
        assertEquals(a.saved.playlists, b.saved.playlists)
        assertEquals(listOf(other.id), b.saved.later.map { it.id })
        assertEquals(listOf(song.id), b.saved.watched.map { it.id })
        // Danh sách file đã tải là của riêng từng máy.
        assertTrue(b.saved.downloads.isEmpty())
        assertEquals("a@b.c", DriveApi("token", drive.host).email())
    }

    @Test fun offlineEditsOnBothPhonesAreKept() {
        a.change { it.toggleFavorite("yt:1") }
        b.change { it.toggleFavorite("yt:2") }
        a.sync(); b.sync(); a.sync()
        assertEquals(listOf("yt:2", "yt:1"), a.saved.favorites)
        assertEquals(a.saved, b.saved)
    }

    @Test fun removalReachesOtherPhoneAndDoesNotComeBack() {
        a.change { it.toggleFavorite("yt:1").searched("q") }
        a.sync(); b.sync()
        b.change { it.toggleFavorite("yt:1").copy(history = emptyList()) }
        a.sync(); b.sync(); a.sync(); b.sync()
        assertTrue(a.saved.favorites.isEmpty() && a.saved.history.isEmpty())
        assertEquals(a.saved, b.saved)
        a.change { it.toggleFavorite("yt:1") }
        a.sync(); b.sync()
        assertEquals(listOf("yt:1"), b.saved.favorites)
    }

    @Test fun laterPlaylistEditWins() {
        a.change { it.createPlaylist("P", listOf("x", "y")) }
        val id = a.saved.playlists[0].id
        a.sync(); b.sync()
        a.change { it.addTo(id, "z") }
        b.change { it.swap(id, "x", "y") }
        a.sync(); b.sync(); a.sync()
        assertEquals(listOf("y", "x"), a.saved.playlists[0].keys)
        assertEquals(a.saved, b.saved)
    }

    @Test fun repeatedSearchMovesToTopEverywhere() {
        listOf("1", "2", "3", "1").forEach { q -> a.change { it.searched(q) } }
        a.sync(); b.sync()
        assertEquals(listOf("1", "3", "2"), a.saved.history)
        assertEquals(a.saved.history, b.saved.history)
    }

    @Test fun historyLimitDoesNotFlipFlop() {
        repeat(25) { i -> a.change { it.searched("a$i") } }
        repeat(25) { i -> b.change { it.searched("b$i") } }
        repeat(3) { a.sync(); b.sync() }
        assertEquals(30, a.saved.history.size)
        assertEquals(a.saved, b.saved)
        assertEquals("b24", a.saved.history[0])
    }

    @Test fun writesOnlyWhenSomethingChanged() {
        a.change { it.searched("x") }
        a.sync(); a.sync(); b.sync(); a.sync()
        assertEquals(1, drive.writes)
    }

    @Test fun clockBehindStillWins() {
        a.change { it.toggleFavorite("yt:1") }
        a.sync(); b.sync()
        clock = 10
        b.change { it.toggleFavorite("yt:1") }
        b.sync(); a.sync()
        assertTrue(a.saved.favorites.isEmpty())
    }

    @Test(expected = DriveApi.Rejected::class) fun badTokenIsReported() {
        DriveApi("wrong", drive.host).sync { it }
    }

    @Test(expected = UserError::class) fun newerFormatIsNotOverwritten() {
        SyncDoc.fromJson("""{"version":2,"items":{}}""")
    }
}
