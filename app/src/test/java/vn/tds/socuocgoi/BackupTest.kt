package vn.tds.socuocgoi

import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class BackupTest {
    private val names = linkedMapOf<String, String>()
    private val contents = mutableMapOf<String, ByteArray>()
    private val server = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = answer(request)
        }
        start()
    }
    private val host = server.url("/").toString().removeSuffix("/")
    private val api = DriveApi("token", host)

    @After fun stop() = server.shutdown()

    private fun answer(x: RecordedRequest): MockResponse {
        if (x.getHeader("Authorization") != "Bearer token") return MockResponse().setResponseCode(401).setBody("no")
        val url = x.requestUrl!!
        val path = url.encodedPath
        val id = path.substringAfterLast('/')
        fun new(meta: String): String {
            val key = "id${names.size}"
            names[key] = JSONObject(meta).getString("name")
            contents[key] = ByteArray(0)
            return key
        }
        fun ok(body: String) = MockResponse().setBody(body)
        return when {
            path == "/drive/v3/files" && x.method == "GET" -> {
                val name = Regex("name='([^']+)'").find(url.queryParameter("q")!!)!!.groupValues[1]
                val found = names.filterValues { it == name }.keys.map { JSONObject().put("id", it) }
                ok(JSONObject().put("files", JSONArray(found)).toString())
            }
            path == "/drive/v3/files" -> ok("""{"id":"${new(x.body.readUtf8())}"}""")
            path == "/upload/drive/v3/files" -> ok("{}").addHeader("Location", "$host/session/${new(x.body.readUtf8())}")
            path.startsWith("/session/") || x.getHeader("X-HTTP-Method-Override") == "PATCH" -> {
                contents[id] = x.body.readByteArray()
                ok("""{"id":"$id"}""")
            }
            else -> MockResponse().setBody(okio.Buffer().write(contents[id]!!))
        }
    }

    private val rec = Rec("1", "content://a", "Anh Ba-2401151430.mp3", 3, 9, name = "Anh Ba", note = "ghi chú")

    @Test fun uploadsAndRestoresOnNewPhone() {
        val folder = api.folder()
        assertEquals(folder, api.folder())
        val id = api.upload(folder, rec.fileName, byteArrayOf(1, 2, 3).inputStream(), 3)
        val local = Book(listOf(rec.copy(driveId = id)))
        api.writeBook(folder, DriveApi.forDrive(local, api.readBook(folder)))
        val remote = api.readBook(folder)
        assertEquals(local, remote)
        assertTrue(DriveApi.toRestore(local, remote).isEmpty())
        val back = DriveApi.toRestore(Book(), remote).single()
        assertEquals("ghi chú", back.note)
        val file = File.createTempFile("rec", ".mp3")
        api.download(back.driveId, file)
        assertArrayEquals(byteArrayOf(1, 2, 3), file.readBytes())
        file.delete()
    }

    @Test fun emptyPhoneDoesNotWipeBackup() {
        val remote = Book(listOf(rec.copy(driveId = "d1")))
        assertEquals(remote, DriveApi.forDrive(Book(), remote))
    }

    @Test fun sameFileOnNewPhoneGetsNotesInsteadOfSecondUpload() {
        val remote = Book(listOf(rec.copy(driveId = "d1")))
        val fresh = rec.copy(id = "9", uri = "content://b", note = "")
        val merged = DriveApi.withRemoteNotes(Book(listOf(fresh)), remote).recs.single()
        assertEquals("ghi chú", merged.note)
        assertEquals("d1", merged.driveId)
        val edited = DriveApi.withRemoteNotes(Book(listOf(fresh.copy(note = "của tôi"))), remote).recs.single()
        assertEquals("của tôi", edited.note)
    }

    @Test(expected = DriveApi.Rejected::class) fun badTokenIsReported() { DriveApi("x", host).folder() }
}
