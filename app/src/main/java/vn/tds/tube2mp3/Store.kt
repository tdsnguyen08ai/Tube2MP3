package vn.tds.tube2mp3

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.math.abs

/** Playlist chứa tên gọi chung của bài (Saved.refOf) theo đúng thứ tự phát. */
data class Playlist(val id: String, val name: String, val keys: List<String>, val created: Long = 0)

/** Mọi thứ người dùng lưu trong app. Các hàm đều trả về bản mới, dễ test. */
data class Saved(
    val history: List<String> = emptyList(),
    val watched: List<Video> = emptyList(),
    val later: List<Video> = emptyList(),
    /** Tên gọi chung của bài, giống nhau trên mọi máy: xem refOf. */
    val favorites: List<String> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
    /** Tên, kênh của các bài từng tải, để máy khác biết mà tải lại. */
    val songs: Map<String, Video> = emptyMap(),
    /** Mã video -> Track.key của bài đã tải. Chỉ đúng trên máy này nên không đồng bộ. */
    val downloads: Map<String, String> = emptyMap()
) {
    private val idByKey by lazy { downloads.entries.associate { it.value to it.key } }
    private val songByName by lazy { songs.values.associateBy { Text.safeFileName(it.title) } }

    /**
     * Track.key có dung lượng file nên mỗi máy một khác. Tên gọi chung là mã video,
     * hoặc tên bài nếu bài tải từ bản cũ không rõ mã video.
     */
    fun refOf(track: Track): String {
        val id = idByKey[track.key]
            ?: songByName[track.name]?.takeIf { abs(it.seconds - track.seconds) <= 2 }?.id
        return if (id != null) VIDEO + id else NAME + track.name
    }

    /** Video của một bài có trong danh sách nhưng chưa tải trên máy này. */
    fun songOf(ref: String): Video? = songs[ref.removePrefix(VIDEO)]

    fun downloaded(video: Video, key: String) = copy(
        downloads = downloads + (video.id to key),
        songs = songs + (video.id to video.copy(description = "", views = -1))
    )

    fun watched(video: Video) = copy(
        watched = (listOf(video.copy(description = "")) + watched.filterNot { it.id == video.id }).take(MAX_WATCHED)
    )

    fun searched(query: String) =
        copy(history = (listOf(query) + history.filterNot { it.equals(query, true) }).take(MAX_HISTORY))

    fun toggleLater(video: Video) =
        if (later.any { it.id == video.id }) copy(later = later.filterNot { it.id == video.id })
        else copy(later = listOf(video.copy(description = "")) + later)

    fun toggleFavorite(key: String) =
        copy(favorites = if (key in favorites) favorites - key else listOf(key) + favorites)

    fun createPlaylist(name: String, keys: List<String> = emptyList()) =
        copy(playlists = playlists + Playlist(UUID.randomUUID().toString(), name.trim(), keys, System.currentTimeMillis()))

    fun deletePlaylist(id: String) = copy(playlists = playlists.filterNot { it.id == id })

    fun addTo(id: String, key: String) = edit(id) { if (key in it) it else it + key }

    fun removeFrom(id: String, key: String) = edit(id) { it - key }

    /** Đổi chỗ hai bài đang đứng cạnh nhau trên màn hình. */
    fun swap(id: String, a: String, b: String) = edit(id) { keys ->
        val i = keys.indexOf(a)
        val j = keys.indexOf(b)
        if (i < 0 || j < 0) keys else keys.toMutableList().also { it[i] = b; it[j] = a }
    }

    private fun edit(id: String, change: (List<String>) -> List<String>) =
        copy(playlists = playlists.map { if (it.id == id) it.copy(keys = change(it.keys)) else it })

    /** Tìm bài đã tải của một video. Bài tải từ bản cũ chưa có mã video nên so tên và thời lượng. */
    fun trackOf(video: Video, tracks: List<Track>): Track? {
        val key = downloads[video.id]
        tracks.find { it.key == key }?.let { return it }
        if (video.title.isBlank() || video.seconds <= 0) return null
        val name = Text.safeFileName(video.title)
        return tracks.find { it.name == name && abs(it.seconds - video.seconds) <= 2 }
    }

    companion object {
        const val MAX_HISTORY = 30
        const val MAX_WATCHED = 50
        const val VIDEO = "yt:"
        const val NAME = "name:"

        /** Đọc dữ liệu của bản 1.2-1.3, đổi Track.key sang tên gọi chung. */
        fun fromOldJson(text: String): Saved {
            val root = JSONObject(text)
            fun array(json: JSONObject, key: String) = json.optJSONArray(key) ?: JSONArray()
            fun strings(a: JSONArray) = (0 until a.length()).map { a.getString(it) }
            fun objects(a: JSONArray) = (0 until a.length()).map { a.getJSONObject(it) }
            val downloads = strings(root.optJSONObject("downloads") ?: JSONObject())
            val ids = downloads.entries.associate { it.value to it.key }
            fun name(key: String) = key.substringBeforeLast('|')
            fun ref(key: String) = ids[key]?.let { VIDEO + it } ?: (NAME + name(key))
            return Saved(
                history = strings(array(root, "history")),
                later = objects(array(root, "later")).mapNotNull(Video::from),
                favorites = strings(array(root, "favorites")).map(::ref).distinct(),
                playlists = objects(array(root, "playlists")).mapIndexed { i, p ->
                    Playlist(p.getString("id"), p.getString("name"), strings(array(p, "keys")).map(::ref).distinct(), i + 1L)
                },
                songs = downloads.mapValues { (id, key) -> Video(id, name(key), "", 0) },
                downloads = downloads
            )
        }

        fun strings(json: JSONObject): Map<String, String> =
            json.keys().asSequence().associateWith { json.getString(it) }
    }
}

object Store {
    private lateinit var app: Context
    private val _state = MutableStateFlow(Saved())
    val state = _state.asStateFlow()
    private var doc: Doc = emptyMap()
    private val prefs get() = app.getSharedPreferences("store", Context.MODE_PRIVATE)

    /** Gọi khi người dùng vừa đổi thứ cần đồng bộ. */
    var onChange: () -> Unit = {}

    fun attach(context: Context) {
        app = context.applicationContext
        runCatching {
            val current = prefs.getString("doc", null)
            if (current != null) {
                doc = SyncDoc.fromJson(current)
                _state.value = SyncDoc.build(
                    doc, Saved.strings(JSONObject(prefs.getString("downloads", null) ?: "{}"))
                )
            } else {
                prefs.getString("data", null)?.let { old ->
                    val saved = Saved.fromOldJson(old)
                    doc = SyncDoc.first(saved)
                    _state.value = saved
                    save()
                }
            }
        }
    }

    @Synchronized
    fun change(edit: (Saved) -> Saved) {
        val old = _state.value
        val new = edit(old)
        if (new == old) return
        val stamped = SyncDoc.stamp(old, new, doc, System.currentTimeMillis())
        val shared = stamped != doc
        doc = stamped
        _state.value = new
        save()
        if (shared) onChange()
    }

    /** Gộp dữ liệu từ máy khác vào máy này, trả về bản đã gộp để đưa lên Drive. */
    @Synchronized
    fun exchange(remote: Doc): Doc {
        doc = SyncDoc.merge(doc, remote, System.currentTimeMillis())
        _state.value = SyncDoc.build(doc, _state.value.downloads)
        save()
        return doc
    }

    private fun save() = prefs.edit()
        .putString("doc", SyncDoc.toJson(doc))
        .putString("downloads", JSONObject(_state.value.downloads as Map<*, *>).toString())
        .apply()
}
