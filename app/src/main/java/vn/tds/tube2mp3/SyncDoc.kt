package vn.tds.tube2mp3

import org.json.JSONArray
import org.json.JSONObject

/** Một mục được đồng bộ. value = null nghĩa là đã xóa, để máy khác cũng xóa theo. */
data class Entry(val time: Long, val value: String?)

/**
 * Bản đồng bộ: mỗi mục (một từ khóa, một bài yêu thích, một playlist...) có thời điểm sửa riêng.
 * Gộp hai máy thì mục nào sửa sau được giữ, nên không máy nào ghi đè toàn bộ máy kia.
 */
typealias Doc = Map<String, Entry>

object SyncDoc {
    private const val VERSION = 1
    private const val HISTORY = "h:"
    private const val WATCHED = "w:"
    private const val LATER = "l:"
    private const val FAVORITE = "f:"
    private const val PLAYLIST = "p:"
    private const val SONG = "s:"
    private const val KEEP_DELETED = 180L * 24 * 60 * 60 * 1000

    private fun entries(s: Saved): Map<String, String> = buildMap {
        s.history.forEach { put(HISTORY + it, "1") }
        s.watched.forEach { put(WATCHED + it.id, video(it)) }
        s.later.forEach { put(LATER + it.id, video(it)) }
        s.favorites.forEach { put(FAVORITE + it, "1") }
        s.songs.values.forEach { put(SONG + it.id, video(it)) }
        s.playlists.forEach {
            put(
                PLAYLIST + it.id,
                JSONObject().put("name", it.name).put("created", it.created)
                    .put("keys", JSONArray(it.keys)).toString()
            )
        }
    }

    /** Ghi thời điểm cho những mục vừa đổi giữa hai trạng thái. */
    fun stamp(old: Saved, new: Saved, doc: Doc, now: Long): Doc {
        val before = entries(old)
        val after = entries(new)
        // Luôn lớn hơn mọi mốc đã có, kể cả khi đồng hồ hai máy lệch nhau.
        val time = maxOf(now, (doc.values.maxOfOrNull { it.time } ?: 0) + 1)
        val changed = (before.keys + after.keys).filter { before[it] != after[it] || it !in doc }.toMutableSet()
        // Tìm lại từ khóa cũ hoặc xem lại video cũ: nội dung không đổi nhưng phải lên đầu danh sách.
        new.history.firstOrNull()?.let { if (it != old.history.firstOrNull()) changed += HISTORY + it }
        new.watched.firstOrNull()?.let { if (it.id != old.watched.firstOrNull()?.id) changed += WATCHED + it.id }
        return doc + changed.associateWith { Entry(time, after[it]) }
    }

    /** Mốc cho dữ liệu có từ trước khi có đồng bộ: rất cũ, nhưng giữ đúng thứ tự. */
    fun first(s: Saved): Doc {
        val order = listOf(s.history.map { HISTORY + it }, s.later.map { LATER + it.id }, s.favorites.map { FAVORITE + it })
            .flatMap { list -> list.mapIndexed { i, key -> key to 1_000_000L - i } }.toMap()
        return entries(s).mapValues { (key, value) -> Entry(order[key] ?: 1_000_000L, value) }
    }

    fun merge(a: Doc, b: Doc, now: Long): Doc {
        val all = (a.keys + b.keys).associateWith { key ->
            val x = a[key]
            val y = b[key]
            when {
                x == null -> y!!
                y == null -> x
                x.time != y.time -> if (x.time > y.time) x else y
                else -> if (x.value.orEmpty() >= y.value.orEmpty()) x else y
            }
        }.filterValues { it.value != null || it.time > now - KEEP_DELETED }
        // Lịch sử vượt giới hạn thì xóa hẳn mục cũ, kẻo lần sau máy khác lại đưa về.
        val extra = listOf(HISTORY to Saved.MAX_HISTORY, WATCHED to Saved.MAX_WATCHED)
            .flatMap { (prefix, max) -> sorted(all, prefix).drop(max) }
        return all + extra.associateWith { Entry(all.getValue(it).time + 1, null) }
    }

    /** Các mục còn sống của một nhóm, mới nhất trước. */
    private fun sorted(doc: Doc, prefix: String): List<String> = doc.entries
        .filter { it.key.startsWith(prefix) && it.value.value != null }
        .sortedWith(compareByDescending<Map.Entry<String, Entry>> { it.value.time }.thenBy { it.key })
        .map { it.key }

    fun build(doc: Doc, downloads: Map<String, String>): Saved {
        fun names(prefix: String) = sorted(doc, prefix).map { it.removePrefix(prefix) }
        fun videos(prefix: String) = sorted(doc, prefix).mapNotNull { key ->
            runCatching { Video.from(JSONObject(doc.getValue(key).value!!)) }.getOrNull()
        }
        return Saved(
            history = names(HISTORY),
            watched = videos(WATCHED),
            later = videos(LATER),
            favorites = names(FAVORITE),
            songs = videos(SONG).associateBy { it.id },
            playlists = sorted(doc, PLAYLIST).mapNotNull { key ->
                runCatching {
                    val json = JSONObject(doc.getValue(key).value!!)
                    val keys = json.getJSONArray("keys")
                    Playlist(
                        key.removePrefix(PLAYLIST), json.getString("name"),
                        (0 until keys.length()).map { keys.getString(it) }, json.optLong("created")
                    )
                }.getOrNull()
            }.sortedWith(compareBy({ it.created }, { it.name }, { it.id })),
            downloads = downloads
        )
    }

    fun toJson(doc: Doc): String {
        val items = JSONObject()
        doc.forEach { (key, e) -> items.put(key, JSONArray().put(e.time).put(e.value ?: JSONObject.NULL)) }
        return JSONObject().put("version", VERSION).put("items", items).toString()
    }

    fun fromJson(text: String): Doc {
        val root = JSONObject(text)
        if (root.optInt("version", 1) > VERSION) {
            throw UserError("Máy khác đang dùng bản app mới hơn. Hãy cập nhật app trên máy này.")
        }
        val items = root.optJSONObject("items") ?: return emptyMap()
        return items.keys().asSequence().associateWith { key ->
            val pair = items.getJSONArray(key)
            Entry(pair.getLong(0), if (pair.isNull(1)) null else pair.getString(1))
        }
    }

    private fun video(v: Video): String = JSONObject()
        .put("id", v.id).put("title", v.title).put("channel", v.channel)
        .put("duration", v.seconds).put("view_count", v.views).put("is_live", v.live).toString()
}
