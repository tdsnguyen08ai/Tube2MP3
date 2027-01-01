package vn.tds.nhocxuongtan

import kotlin.random.Random

object Levels {
    const val COUNT = 20
    val areas = listOf("Sân nhà", "Con hẻm", "Chợ sáng", "Đồi thông")
    fun area(level: Int) = level / 5

    val tutorial = Plan(
        listOf(Spawn(.3f, Kind.DEP, -1), Spawn(3.2f, Kind.DEP, 1), Spawn(5.5f, Kind.BINH, 1), Spawn(12f, Kind.DEP, -1), Spawn(12.05f, Kind.MEO, 1)), 1f
    )

    /** Mỗi màn được sinh từ số thứ tự, nên chơi lại luôn giống hệt để bé học nhịp. */
    fun plan(level: Int, diff: Diff): Plan {
        val rnd = Random(level * 7919 + 13)
        val step = level % 5
        val last = step == 4
        val speed = .86f + level * .022f
        val real = speed * diff.speed
        val pool = buildList {
            val w = when (level) {
                0 -> mapOf(Kind.DEP to 1); 1 -> mapOf(Kind.DEP to 2, Kind.MEO to 2); 2 -> mapOf(Kind.DEP to 3, Kind.MEO to 2)
                3, 4 -> mapOf(Kind.DEP to 4, Kind.MEO to 3, Kind.BINH to 2)
                5 -> mapOf(Kind.DEP to 2, Kind.GA to 3); in 6..14 -> mapOf(Kind.DEP to 4, Kind.MEO to 3, Kind.GA to 3, Kind.BINH to 2)
                else -> mapOf(Kind.DEP to 3, Kind.MEO to 3, Kind.GA to 3, Kind.BINH to 2, Kind.MAYC to 2)
            }
            w.forEach { (k, n) -> repeat(n) { add(k) } }
        }
        val length = if (level == COUNT - 1) 31f else if (last) 38f else 64f + step * 2 + area(level) * 2
        val base = (2.15f - level * .055f - step * .05f).coerceAtLeast(.95f) * diff.gap
        val spawns = ArrayList<Spawn>()
        // Tính theo thời điểm chạm tới nhóc, để không có hai việc phải làm cùng lúc.
        var at = 4.2f
        var side = if (rnd.nextBoolean()) 1 else -1
        var rest = 14f
        var prevBig = false
        while (at < length) {
            var kind = pool[rnd.nextInt(pool.size)]
            if (prevBig && kind.big) kind = Kind.DEP
            if (kind.big) at += 1.1f * diff.gap
            val start = at - World.travel(kind, real)
            spawns += Spawn(maxOf(.1f, start), kind, side)
            var gap = base * (.82f + rnd.nextFloat() * .36f)
            if (kind.big) gap = maxOf(gap, 1.7f * diff.gap)
            // Thỉnh thoảng có cặp hai bên gần nhau, rồi được nghỉ.
            else if (level >= 6 && rnd.nextFloat() < .16f) gap = .52f * diff.gap
            at += gap
            if (at > rest) { at += 1.6f; rest = at + 13f }
            if (rnd.nextFloat() < .62f) side = -side
            prevBig = kind.big
        }
        return Plan(spawns.sortedBy { it.time }, speed, if (level == COUNT - 1) Kind.BOSS else if (last) Kind.XE else null, if (level == COUNT - 1) 4 else 3)
    }
}

/** Người chơi máy: dùng để kiểm tra màn nào cũng qua được, và để chạy thử trên máy ảo. */
class Bot(private val world: World, private val skill: Float = 1f, seed: Int = 3) {
    private val rnd = Random(seed)
    private val skip = HashSet<Friend>()
    private val seen = HashSet<Friend>()
    private var tickle = 0f
    private var held = 0f

    fun play(dt: Float) {
        val w = world
        if (w.result != 0) return
        when (w.teach) {
            1 -> { w.tap(-1); return }; 2 -> { w.tap(1); return }; 4 -> { w.roar(); return }
            3 -> { w.hold(true, true, false); held = .01f; return }
        }
        val b = w.boss
        if (w.energy >= 100f && (b == null && w.friends.count { it.st == St.COME && it.d < 700 } >= 2 || b?.phase == Bp.FINAL && b.t > .8f)) w.roar()
        val big = w.friends.any { it.kind.big && (it.st == St.COME && it.d < 240f || it.st == St.STUN && it.t < .35f) }
        val charge = b != null && b.phase == Bp.CHARGE && b.d < 330f
        if (big || charge) { held += dt; w.hold(true, true, false); return }
        if (held > 0) { held = 0f; w.hold(false, false, false) }
        tickle -= dt
        if (b != null && b.phase == Bp.STUN && tickle <= 0) { w.tap(b.side); tickle = .22f; return }
        for (f in w.friends) {
            if (f.st != St.COME || f.kind.big || f.d > World.BEST + 20 || f in skip) continue
            if (seen.add(f) && rnd.nextFloat() > skill) { skip += f; continue }
            w.tap(f.side); return
        }
    }
}
