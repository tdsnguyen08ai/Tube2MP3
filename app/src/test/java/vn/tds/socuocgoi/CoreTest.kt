package vn.tds.socuocgoi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class CoreTest {
    private val zone = ZoneId.of("Asia/Ho_Chi_Minh")
    private fun at(y: Int, mo: Int, d: Int, h: Int, mi: Int, s: Int = 0) =
        LocalDateTime.of(y, mo, d, h, mi, s).atZone(zone).toInstant().toEpochMilli()

    private fun check(file: String, name: String, number: String, time: Long?) =
        assertEquals(file, ParsedName(name, number, time), FileNames.parse(file, zone))

    @Test fun readsSamsung() {
        check("Call recording Nguyễn Văn A_240115_143022.m4a", "Nguyễn Văn A", "", at(2024, 1, 15, 14, 30, 22))
        check("Bản ghi cuộc gọi Chị Hoa_261230_080501.m4a", "Chị Hoa", "", at(2026, 12, 30, 8, 5, 1))
        check("Call recording 0901234567_240115_143022.m4a", "", "0901234567", at(2024, 1, 15, 14, 30, 22))
        check("Cuộc gọi +84 90 123 45 67_240115_143022.m4a", "", "+84901234567", at(2024, 1, 15, 14, 30, 22))
    }

    @Test fun readsXiaomi() {
        check("Nguyễn Văn A(0901234567)_20240115143022.mp3", "Nguyễn Văn A", "0901234567", at(2024, 1, 15, 14, 30, 22))
        check("0901234567(0901234567)_20240115143022.mp3", "", "0901234567", at(2024, 1, 15, 14, 30, 22))
        check("Tổng đài(18001090)_20261230143022.mp3", "Tổng đài", "18001090", at(2026, 12, 30, 14, 30, 22))
    }

    @Test fun readsOppo() {
        check("Anh Ba-2401151430.mp3", "Anh Ba", "", at(2024, 1, 15, 14, 30))
        check("0901234567-2401151430.mp3", "", "0901234567", at(2024, 1, 15, 14, 30))
        check("Anh Ba 2024-01-15 14-30-22.amr", "Anh Ba", "", at(2024, 1, 15, 14, 30, 22))
    }

    @Test fun leavesUnknownNamesForManualEdit() {
        check("Ghi am 1.m4a", "Ghi am 1", "", null)
        check("abc_249915_143022.m4a", "abc 249915 143022", "", null)
        check("0901234567.m4a", "", "0901234567", null)
        check("0912101122.m4a", "", "0912101122", null)
        check("Callum_240115_143022.m4a", "Callum", "", at(2024, 1, 15, 14, 30, 22))
    }

    private val rec = Rec(
        "1", "content://a", "a.m4a", 10, 0, name = "Nguyễn Đức", number = "+84901234567",
        time = at(2026, 12, 30, 9, 0), note = "Báo giá thép", tags = listOf("Công trình"),
        marks = listOf(Mark(5000, "hẹn thứ Hai"))
    )

    @Test fun finds() {
        listOf("nguyen", "DUC", "0901234", "901 234", "bao gia", "cong trinh", "thu hai", "30/12", "30/12/2026",
            "30/12/26", "12/2026", "duc 30/12", "").forEach { assertTrue(it, rec.matches(it, zone)) }
        listOf("hoa", "0999", "29/12", "11/2026", "duc 1/1", "30/12/2025").forEach { assertFalse(it, rec.matches(it, zone)) }
    }

    @Test fun scanAddsNewKeepsEditsMarksMissing() {
        val a = Found("content://a", "A_240115_143022.m4a", 1, 5)
        val b = Found("content://b", "B_240116_143022.m4a", 1, 6)
        var book = Book().scanned(listOf(a, b), zone)
        assertEquals(listOf("B", "A"), book.visible.map { it.name })
        val id = book.recs[0].id
        book = book.edit(id) { it.copy(name = "Tên mới", hidden = true) }.scanned(listOf(a, b), zone)
        assertEquals(2, book.recs.size)
        assertEquals("Tên mới", book.recs[0].name)
        assertEquals(1, book.visible.size)
        book = book.scanned(listOf(a), zone)
        assertTrue(book.recs[1].missing)
        book = book.scanned(listOf(a, b.copy(size = 9)), zone)
        assertFalse(book.recs[1].missing)
        assertEquals(9L, book.recs[1].size)
    }

    @Test fun expiryKeepsImportant() {
        val now = at(2026, 12, 30, 0, 0)
        fun r(id: String, days: Int, star: Boolean = false) =
            rec.copy(id = id, time = now - days * Book.DAY, important = star)
        val book = Book(listOf(r("old", 31), r("star", 400, true), r("new", 29)))
        assertEquals(listOf("old"), book.expired(30, now).map { it.id })
        assertTrue(book.expired(0, now).isEmpty())
    }

    @Test fun survivesSave() = assertEquals(Book(listOf(rec)), Book.fromJson(Book(listOf(rec)).toJson()))

    @Test fun judgesSilence() {
        fun run(vararg parts: Triple<Int, Int, Boolean>) =
            Meter().also { m -> parts.forEach { (n, level, off) -> repeat(n) { m.add(level, off) } } }.verdict()
        assertEquals(Verdict.SILENT, Meter().verdict())
        assertEquals(Verdict.SILENT, run(Triple(50, 0, false)))
        assertEquals(Verdict.SILENT, run(Triple(50, 90, false)))
        assertEquals(Verdict.SILENT, run(Triple(10, 9000, false), Triple(40, 0, true)))
        assertEquals(Verdict.WEAK, run(Triple(50, 600, false)))
        assertEquals(Verdict.WEAK, run(Triple(40, 5000, false), Triple(10, 0, true)))
        assertEquals(Verdict.OK, run(Triple(30, 300, false), Triple(20, 5000, false)))
    }

    @Test fun pinPenaltyGrows() {
        assertEquals(listOf(0, 0, 30, 60, 120, 3600), listOf(1, 4, 5, 6, 7, 40).map(Lock::penalty))
    }
}
