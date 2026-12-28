package vn.tds.tube2mp3

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.math.abs

/** Playlist chứa Track.key theo đúng thứ tự phát. */
data class Playlist(val id: String, val name: String, val keys: List<String>)

/** Mọi thứ người dùng lưu trong app. Các hàm đều trả về bản mới, dễ test. */
data class Saved(
    val history: List<String> = emptyList(),
    val later: List<Video> = emptyList(),
    val favorites: List<String> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
    /** Mã video -> Track.key của bài đã tải. */
    val downloads: Map<String, String> = emptyMap()
) {
    fun searched(query: String) =
        copy(history = (listOf(query) + history.filterNot { it.equals(query, true) }).take(30))

    fun toggleLater(video: Video) =
        if (later.any { it.id == video.id }) copy(later = later.filterNot { it.id == video.id })
        else copy(later = listOf(video.copy(description = "")) + later)

    fun toggleFavorite(key: String) =
        copy(favorites = if (key in favorites) favorites - key else listOf(key) + favorites)

    fun createPlaylist(name: String, keys: List<String> = emptyList()) =
        copy(playlists = playlists + Playlist(UUID.randomUUID().toString(), name.trim(), keys))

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

    fun toJson(): String = JSONObject()
        .put("history", JSONArray(history))
        .put("later", JSONArray(later.map {
            JSONObject().put("id", it.id).put("title", it.title).put("channel", it.channel)
                .put("duration", it.seconds).put("view_count", it.views).put("is_live", it.live)
        }))
        .put("favorites", JSONArray(favorites))
        .put("playlists", JSONArray(playlists.map {
            JSONObject().put("id", it.id).put("name", it.name).put("keys", JSONArray(it.keys))
        }))
        .put("downloads", JSONObject(downloads))
        .toString()

    companion object {
        fun fromJson(text: String): Saved {
            val root = JSONObject(text)
            fun array(json: JSONObject, key: String) = json.optJSONArray(key) ?: JSONArray()
            fun strings(a: JSONArray) = (0 until a.length()).map { a.getString(it) }
            fun objects(a: JSONArray) = (0 until a.length()).map { a.getJSONObject(it) }
            val map = root.optJSONObject("downloads") ?: JSONObject()
            return Saved(
                history = strings(array(root, "history")),
                later = objects(array(root, "later")).mapNotNull(Video::from),
                favorites = strings(array(root, "favorites")),
                playlists = objects(array(root, "playlists"))
                    .map { Playlist(it.getString("id"), it.getString("name"), strings(array(it, "keys"))) },
                downloads = map.keys().asSequence().associateWith { map.getString(it) }
            )
        }
    }
}

object Store {
    private lateinit var app: Context
    private val _state = MutableStateFlow(Saved())
    val state = _state.asStateFlow()
    private val prefs get() = app.getSharedPreferences("store", Context.MODE_PRIVATE)

    fun attach(context: Context) {
        app = context.applicationContext
        prefs.getString("data", null)?.let { text ->
            runCatching { Saved.fromJson(text) }.onSuccess { _state.value = it }
        }
    }

    @Synchronized
    fun change(edit: (Saved) -> Saved) {
        _state.update(edit)
        prefs.edit().putString("data", _state.value.toJson()).apply()
    }
}
