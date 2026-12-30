package vn.tds.socuocgoi

enum class Verdict { SILENT, WEAK, OK }

/** Đo tiếng thu được trong lúc ghi để biết file có dùng được không. */
class Meter {
    private var total = 0
    private var loud = 0
    private var blocked = 0
    var peak = 0
        private set

    /** @param silenced Android báo app đang bị tắt tiếng (có cuộc gọi hoặc app khác giữ micro). */
    fun add(level: Int, silenced: Boolean) {
        total++
        if (silenced) blocked++
        if (level >= SPEECH) loud++
        if (level > peak) peak = level
    }

    val everBlocked get() = blocked > 0

    fun verdict(): Verdict = when {
        total == 0 || peak < SILENCE || blocked * 2 > total -> Verdict.SILENT
        peak < SPEECH || loud * 50 < total || blocked * 10 > total -> Verdict.WEAK
        else -> Verdict.OK
    }

    companion object {
        /** Thang 0-32767 của MediaRecorder. Phòng yên tĩnh vẫn có tiếng nền trên mức này. */
        const val SILENCE = 120
        const val SPEECH = 1500
    }
}
