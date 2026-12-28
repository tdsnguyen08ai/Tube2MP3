package vn.tds.tube2mp3

/** Các hàm xử lý chữ thuần Kotlin, có unit test trong TextTest.kt. */
object Text {
    private val VIDEO_ID = Regex(
        """(?:https?://)?(?:(?:www|m|music)\.)?(?:youtube(?:-nocookie)?\.com/(?:watch\?(?:[^\s#]*&)?v=|shorts/|live/|embed/)|youtu\.be/)([A-Za-z0-9_-]{11})(?![A-Za-z0-9_-])""",
        RegexOption.IGNORE_CASE
    )

    /** Tìm mã video trong đoạn chữ bất kì (link có thể kèm lời nhắn khi chia sẻ). */
    fun videoId(text: String): String? = VIDEO_ID.find(text)?.groupValues?.get(1)

    /** Link chuẩn, bỏ playlist và tham số theo dõi. */
    fun watchUrl(id: String) = "https://www.youtube.com/watch?v=$id"

    fun safeFileName(title: String): String {
        val clean = title
            .replace(Regex("""[\\/:*?"<>|\p{Cntrl}]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim().trim('.').trim()
        // Tên file tối đa 255 byte; tiếng Việt và emoji chiếm nhiều byte mỗi chữ.
        val out = StringBuilder()
        var bytes = 0
        var i = 0
        while (i < clean.length) {
            val cp = clean.codePointAt(i)
            val part = String(Character.toChars(cp))
            val size = part.toByteArray(Charsets.UTF_8).size
            if (bytes + size > 180) break
            out.append(part)
            bytes += size
            i += part.length
        }
        return out.toString().trim().ifEmpty { "audio" }
    }

    fun duration(seconds: Long): String {
        val h = seconds / 3600
        val m = seconds % 3600 / 60
        val s = seconds % 60
        fun two(n: Long) = n.toString().padStart(2, '0')
        return if (h > 0) "$h:${two(m)}:${two(s)}" else "$m:${two(s)}"
    }

    fun views(count: Long): String {
        fun short(unit: Long, name: String): String {
            val tenths = count * 10 / unit
            return if (tenths >= 100 || tenths % 10 == 0L) "${tenths / 10} $name"
            else "${tenths / 10},${tenths % 10} $name"
        }
        return when {
            count < 0 -> ""
            count >= 1_000_000_000 -> short(1_000_000_000, "tỷ") + " lượt xem"
            count >= 1_000_000 -> short(1_000_000, "triệu") + " lượt xem"
            count >= 1_000 -> short(1_000, "nghìn") + " lượt xem"
            else -> "$count lượt xem"
        }
    }

    /** Đổi lỗi kỹ thuật của yt-dlp thành câu dễ hiểu. */
    fun friendlyError(raw: String?): String {
        val e = raw.orEmpty().lowercase()
        fun has(vararg keys: String) = keys.any { it in e }
        return when {
            has("no space left", "enospc") ->
                "Máy hết bộ nhớ. Hãy xóa bớt file rồi thử lại."
            has("private video") ->
                "Video này ở chế độ riêng tư nên không tải được."
            has("members-only", "join this channel", "requires payment", "drm protected") ->
                "Video này chỉ dành cho người trả phí hoặc hội viên nên app không tải."
            has("confirm your age", "age-restricted", "inappropriate for some users") ->
                "Video này giới hạn độ tuổi và cần đăng nhập nên không tải được."
            has("not a bot", "http error 429", "too many requests") ->
                "YouTube đang tạm chặn mạng này. Hãy đợi một lúc, hoặc đổi giữa Wi-Fi và 4G."
            has("unable to resolve host", "failed to resolve", "name resolution", "no address associated",
                "network is unreachable", "timed out", "connection refused", "connection reset", "unknownhost") ->
                "Không kết nối được mạng. Hãy kiểm tra Wi-Fi hoặc 4G rồi thử lại."
            has("not available in your country", "blocked it in your country") ->
                "Video này bị chặn ở khu vực của bạn."
            has("live event", "premieres in") ->
                "Video này chưa phát sóng xong nên chưa tải được."
            has("video unavailable", "has been removed", "no longer available", "account associated") ->
                "Video này đã bị xóa hoặc không còn xem được."
            has("http error 403", "unable to extract", "signature", "requested format is not available",
                "javascript runtime", "nsig", "confirm you are on the latest version") ->
                "Bộ tải có thể đã cũ. Hãy bấm \"Cập nhật bộ tải\" rồi thử lại."
            else -> "Có lỗi khi xử lý video. Hãy cập nhật bộ tải rồi thử lại."
        }
    }
}
