package vn.tds.socuocgoi

import org.json.JSONArray
import org.json.JSONObject
import java.text.Normalizer
import java.time.Instant
import java.time.ZoneId
import java.util.UUID

data class Mark(val ms: Long, val text: String)

data class Rec(
    val id: String,
    /** content://... của file gốc trong thư mục ghi âm, hoặc file:///... do app ghi. */
    val uri: String,
    val fileName: String,
    val size: Long,
    val modified: Long,
    val name: String = "",
    val number: String = "",
    val time: Long = modified,
    val duration: Long = 0,
    val note: String = "",
    val important: Boolean = false,
    val tags: List<String> = emptyList(),
    val marks: List<Mark> = emptyList(),
    /** File im lặng: không tính là ghi thành công. */
    val silent: Boolean = false,
    /** File gốc không còn trong thư mục. */
    val missing: Boolean = false,
    /** Người dùng bỏ khỏi sổ nhưng giữ file gốc. */
    val hidden: Boolean = false,
    val driveId: String = ""
) {
    /** File của app thì app được tự xóa; file gốc của máy thì phải hỏi. */
    val own get() = uri.startsWith("file:")
    val title get() = name.ifBlank { number.ifBlank { "Chưa rõ người gọi" } }

    fun matches(query: String, zone: ZoneId = ZoneId.systemDefault()): Boolean {
        if (query.isBlank()) return true
        val text = plain((listOf(name, note, fileName) + tags + marks.map { it.text }).joinToString(" "))
        val phone = local(number)
        val day = Instant.ofEpochMilli(time).atZone(zone)
        return query.trim().split(Regex("""\s+""")).all { word ->
            val date = DATE.matchEntire(word)?.groupValues?.drop(1)
            if (date != null) {
                val a = date[0].toInt()
                val b = date[1].toInt()
                val c = date[2].toIntOrNull()?.let { if (it < 100) 2000 + it else it }
                if (b > 999) a == day.monthValue && b == day.year
                else a == day.dayOfMonth && b == day.monthValue && (c == null || c == day.year)
            } else {
                val digits = local(word)
                plain(word) in text ||
                    (digits.length >= 3 && word.none { it.isLetter() } && digits in phone)
            }
        }
    }

    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("uri", uri).put("file", fileName).put("size", size).put("modified", modified)
        .put("name", name).put("number", number).put("time", time).put("duration", duration)
        .put("note", note).put("important", important).put("tags", JSONArray(tags))
        .put("marks", JSONArray(marks.map { JSONObject().put("ms", it.ms).put("text", it.text) }))
        .put("silent", silent).put("missing", missing).put("hidden", hidden).put("drive", driveId)

    companion object {
        private val DATE = Regex("""(\d{1,2})[/-](\d{1,4})(?:[/-](\d{2,4}))?""")

        fun newId(): String = UUID.randomUUID().toString()

        fun from(o: JSONObject): Rec {
            val tags = o.optJSONArray("tags") ?: JSONArray()
            val marks = o.optJSONArray("marks") ?: JSONArray()
            return Rec(
                id = o.getString("id"), uri = o.optString("uri"), fileName = o.optString("file"),
                size = o.optLong("size"), modified = o.optLong("modified"),
                name = o.optString("name"), number = o.optString("number"), time = o.optLong("time"),
                duration = o.optLong("duration"), note = o.optString("note"),
                important = o.optBoolean("important"),
                tags = (0 until tags.length()).map { tags.getString(it) },
                marks = (0 until marks.length()).map { i ->
                    marks.getJSONObject(i).let { Mark(it.getLong("ms"), it.optString("text")) }
                },
                silent = o.optBoolean("silent"), missing = o.optBoolean("missing"),
                hidden = o.optBoolean("hidden"), driveId = o.optString("drive")
            )
        }

        /** Bỏ dấu để tìm "nguyen" ra "Nguyễn". */
        fun plain(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFD)
            .replace(Regex("""\p{Mn}+"""), "").replace('đ', 'd').replace('Đ', 'D').lowercase()

        /** Đưa +84 901..., 84901..., 0901... về cùng một dạng. */
        fun local(number: String): String {
            val digits = number.filter { it.isDigit() }
            return when {
                number.trim().startsWith("+84") -> "0" + digits.drop(2)
                digits.startsWith("84") && digits.length >= 11 -> "0" + digits.drop(2)
                else -> digits
            }
        }
    }
}

/** Một file thấy trong thư mục ghi âm. */
data class Found(val uri: String, val fileName: String, val size: Long, val modified: Long)

data class Book(val recs: List<Rec> = emptyList()) {
    val visible get() = recs.filter { !it.hidden }.sortedByDescending { it.time }
    val tags get() = recs.flatMap { it.tags }.distinct().sortedBy(Rec::plain)

    fun edit(id: String, change: (Rec) -> Rec) = copy(recs = recs.map { if (it.id == id) change(it) else it })
    fun add(rec: Rec) = copy(recs = recs + rec)
    fun remove(ids: Set<String>) = copy(recs = recs.filterNot { it.id in ids })

    /** Đối chiếu sổ với thư mục: thêm file mới, đánh dấu file đã mất, giữ nguyên thứ người dùng đã sửa. */
    fun scanned(files: List<Found>, zone: ZoneId = ZoneId.systemDefault()): Book {
        val byUri = files.associateBy { it.uri }
        val known = recs.map { rec ->
            if (rec.own) return@map rec
            val file = byUri[rec.uri] ?: return@map rec.copy(missing = true)
            if (file.size != rec.size) rec.copy(missing = false, size = file.size, modified = file.modified, duration = 0)
            else rec.copy(missing = false)
        }
        val have = recs.mapTo(HashSet()) { it.uri }
        val new = files.filter { it.uri !in have }.map { file ->
            val parsed = FileNames.parse(file.fileName, zone)
            Rec(
                id = Rec.newId(), uri = file.uri, fileName = file.fileName, size = file.size,
                modified = file.modified, name = parsed.name, number = parsed.number,
                time = parsed.time ?: file.modified
            )
        }
        return copy(recs = known + new)
    }

    /** Các bản ghi quá hạn giữ, trừ mục quan trọng. days = 0 là không tự xóa. */
    fun expired(days: Int, now: Long): List<Rec> =
        if (days <= 0) emptyList()
        else recs.filter { !it.important && !it.hidden && !it.missing && it.time < now - days * DAY }

    fun toJson(): String = JSONObject().put("version", 1).put("recs", JSONArray(recs.map { it.toJson() })).toString()

    companion object {
        const val DAY = 24L * 60 * 60 * 1000

        fun fromJson(text: String): Book {
            val list = JSONObject(text).optJSONArray("recs") ?: return Book()
            return Book((0 until list.length()).map { Rec.from(list.getJSONObject(it)) })
        }
    }
}
