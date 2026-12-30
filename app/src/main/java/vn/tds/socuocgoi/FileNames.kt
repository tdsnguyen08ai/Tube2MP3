package vn.tds.socuocgoi

import java.time.DateTimeException
import java.time.LocalDateTime
import java.time.ZoneId

data class ParsedName(val name: String, val number: String, val time: Long?)

/**
 * Đọc tên người, số điện thoại và ngày giờ từ tên file ghi âm:
 *   Samsung  "Call recording Nguyễn Văn A_240115_143022.m4a"
 *   Xiaomi   "Nguyễn Văn A(0901234567)_20240115143022.mp3"
 *   OPPO     "Nguyễn Văn A-2401151430.mp3"
 * và các biến thể có năm 4 chữ số, dấu cách, gạch nối.
 */
object FileNames {
    private val stamps = listOf(
        // 2024-01-15 14-30-22, 20240115_143022, 20240115143022, 2024.01.15 14.30
        Regex("""(?<!\d)(20\d{2})[-_. ]?(\d{2})[-_. ]?(\d{2})[-_. T]*(\d{2})[-_.: ]?(\d{2})(?:[-_.: ]?(\d{2}))?(?!\d)"""),
        // 240115_143022, 2401151430
        Regex("""(?<!\d)(\d{2})(\d{2})(\d{2})[-_ ]?(\d{2})(\d{2})(\d{2})?(?!\d)""")
    )
    private val prefix = Regex(
        """^(?:call recording|recorded call|call record|bản ghi (?:âm )?cuộc gọi|ghi âm cuộc gọi|cuộc gọi(?: với| từ| đến)?|call)(?=[\s_:-])[\s_:-]*""",
        RegexOption.IGNORE_CASE
    )
    private val bracketNumber = Regex("""[(\[]\s*(\+?[\d][\d\s.-]{2,18})\s*[)\]]""")
    private val number = Regex("""(?<![\d+])\+?\d(?:[\s.-]?\d){7,14}(?!\d)""")

    fun parse(fileName: String, zone: ZoneId = ZoneId.systemDefault()): ParsedName {
        var rest = fileName.substringBeforeLast('.', fileName).trim()
        var time: Long? = null
        for (pattern in stamps) {
            // Ngày giờ luôn nằm cuối; số điện thoại đứng trước có thể trông giống ngày giờ.
            val hit = pattern.findAll(rest).toList().asReversed().firstNotNullOfOrNull { m ->
                toTime(m, zone)?.let { m to it }
            } ?: continue
            time = hit.second
            rest = rest.removeRange(hit.first.range)
            break
        }
        rest = rest.replace(prefix, "")
        var digits = ""
        bracketNumber.find(rest)?.let {
            digits = clean(it.groupValues[1])
            rest = rest.removeRange(it.range)
        }
        if (digits.isEmpty()) number.find(rest)?.let {
            digits = clean(it.value)
            rest = rest.removeRange(it.range)
        }
        val name = rest.replace('_', ' ').replace(Regex("""\s+"""), " ").trim(' ', '-', '.', ',')
        // Số không có trong danh bạ thì Xiaomi ghi hai lần: 0901234567(0901234567).
        return if (name.isNotEmpty() && clean(name) == digits && name.none { it.isLetter() }) {
            ParsedName("", digits, time)
        } else {
            ParsedName(name, digits, time)
        }
    }

    private fun toTime(m: MatchResult, zone: ZoneId): Long? {
        val v = m.groupValues.drop(1).map { it.toIntOrNull() ?: 0 }
        // Số điện thoại 10 chữ số như 0912101122 cũng khớp mẫu, nên loại các năm không hợp lý.
        if (v[0] in 0..14) return null
        val year = if (v[0] < 100) 2000 + v[0] else v[0]
        return try {
            LocalDateTime.of(year, v[1], v[2], v[3], v[4], v[5]).atZone(zone).toInstant().toEpochMilli()
        } catch (e: DateTimeException) {
            null
        }
    }

    private fun clean(text: String) = text.filterIndexed { i, c -> c.isDigit() || (c == '+' && i == 0) }
}
