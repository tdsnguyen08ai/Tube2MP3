package vn.tds.nhocxuongtan

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

enum class Kind(val big: Boolean = false) { DEP, MEO, GA, MAYC, BINH(true), XE(true), BOSS(true) }
enum class Diff(val speed: Float, val reach: Float, val gap: Float) {
    EASY(.72f, 1.25f, 1.3f), NORMAL(1f, 1f, 1f), HARD(1.25f, .92f, .85f)
}
enum class Ev { LIKE, PERFECT, MISS, NEED_STANCE, BLOCK, BUMP, STOMP, HURT, STAR, READY, ROAR, REV, TICKLE, LAUGH, TIRED, WIN, LOSE }
data class Event(val type: Ev, val side: Int = 0, val d: Float = 0f, val kind: Kind? = null, val value: Int = 0)

enum class St { COME, STUN, HAPPY, AWAY }
class Friend(val kind: Kind, val side: Int) {
    var d = World.START
    var age = 0f
    var st = St.COME
    var t = 0f
    var pause = 0f
    var bounced = 0
    /** Độ cao khỏi mặt đất, chỉ để vẽ và để biết gà đã hạ xuống chưa. */
    var y = 0f
    /** Mèo đã dừng dỗi xong chưa. */
    var dash = false
}

enum class Bp { ENTER, WAVE, WINDUP, CHARGE, STUN, BACK, FINAL, DONE }
/** Trùm: Xe Máy Khò Khè và Mây Cau Có dùng chung một cách chơi. */
class Boss(val kind: Kind, val rounds: Int) {
    var phase = Bp.ENTER
    var t = 0f
    var side = 1
    var d = 560f
    var laughs = 0
    var need = 0
    var hover = 1f
    var left = 0
}

data class Spawn(val time: Float, val kind: Kind, val side: Int)
data class Plan(val spawns: List<Spawn>, val speed: Float, val boss: Kind? = null, val rounds: Int = 3)

/** Toàn bộ luật chơi, không dính gì tới Android nên test được. */
class World(val plan: Plan, val diff: Diff, val endless: Boolean = false, seed: Int = 1, val tutorial: Boolean = false) {
    companion object {
        const val START = 900f
        const val CONTACT = 88f
        const val REACH = 270f
        const val BEST = 170f
        const val MAX_STANCE = 3.5f
        fun speedOf(k: Kind) = when (k) { Kind.DEP -> 330f; Kind.MEO -> 300f; Kind.GA -> 290f; Kind.MAYC -> 300f; Kind.BINH -> 185f; else -> 300f }
        const val CAT_STOP = 430f
        const val CAT_WAIT = .8f
        const val CAT_DASH = 500f

        /** Thời gian từ lúc xuất hiện tới khi vào đúng tầm like. */
        fun travel(k: Kind, speed: Float): Float =
            if (k == Kind.MEO) (START - CAT_STOP) / (300f * speed) + CAT_WAIT + (CAT_STOP - BEST) / (CAT_DASH * speed)
            else (START - (if (k.big) CONTACT + 60 else BEST)) / (speedOf(k) * speed)
    }

    val friends = ArrayList<Friend>()
    val events = ArrayList<Event>()
    var boss: Boss? = null
        private set
    var time = 0f; private set
    var hearts = 3; private set
    var score = 0; private set
    var stars = 0; private set
    var combo = 0; private set
    var bestCombo = 0; private set
    var energy = 0f; private set
    var safe = 0f; private set
    var roaring = 0f; private set
    var stance = 0f; private set
    var tired = 0f; private set
    /** 1 = thắng, -1 = thua. */
    var result = 0; private set
    val happy = HashMap<Kind, Int>()
    var likeSide = 0; private set
    var likeT = 0f; private set
    private var holdL = false
    private var holdR = false
    private var holdC = false
    private var whiff = 0f
    private var next = 0
    private var over = 0f
    private val rnd = Random(seed)
    private var endlessAt = 2.5f
    private val speed = plan.speed * diff.speed
    val reach = REACH * diff.reach
    val multiplier get() = 1 + min(4, combo / 5)
    val inStance get() = stance > 0f
    val stamina get() = 1f - stance / MAX_STANCE
    private fun endlessSpeed() = (1f + time / 150f).coerceAtMost(1.55f) * diff.speed
    private val pace get() = if (endless) endlessSpeed() else speed

    /** Bước hướng dẫn đang chờ: 0 không, 1 like trái, 2 like phải, 3 xuống tấn, 4 mặt ngầu. */
    var teach = 0; private set
    private var taught = 0

    private fun ev(t: Ev, side: Int = 0, d: Float = 0f, k: Kind? = null, v: Int = 0) { events += Event(t, side, d, k, v) }

    // ---- Điều khiển
    fun hold(left: Boolean, right: Boolean, center: Boolean) { holdL = left; holdR = right; holdC = center }

    fun tap(side: Int) {
        if (result != 0 || roaring > 0) return
        if (teach == 3 || teach == 4) return
        if (teach != 0 && side != (if (teach == 1) -1 else 1)) return
        likeSide = side; likeT = .22f
        val b = boss
        if (b != null && b.phase == Bp.STUN && b.side == side) { tickle(b); return }
        val f = friends.filter { it.st == St.COME && it.side == side && it.d <= reach && (it.kind != Kind.GA || it.y < 130f) }.minByOrNull { it.d }
        if (f == null) { whiff = .22f; return }
        if (f.kind.big) { ev(Ev.NEED_STANCE, side, f.d, f.kind); return }
        val perfect = abs(f.d - BEST) < 45f
        cheer(f, perfect)
        gain(if (perfect) 150 else 100)
        energy(if (perfect) 11f else 7f)
        ev(if (perfect) Ev.PERFECT else Ev.LIKE, side, f.d, f.kind, combo)
        if (teach != 0) { teach = 0; taught++ }
    }

    fun roar() {
        if (result != 0 || energy < 100f || roaring > 0) return
        energy = 0f; roaring = 1.15f
        ev(Ev.ROAR)
        friends.filter { it.st == St.COME || it.st == St.STUN }.forEach { cheer(it, false); gain(100); ev(Ev.LIKE, it.side, it.d, it.kind, combo) }
        boss?.let { b ->
            if (b.phase == Bp.FINAL) {
                b.phase = Bp.DONE; b.t = 0f
                count(b.kind); gain(2000)
                ev(Ev.LAUGH, 0, 0f, b.kind)
            }
        }
        if (teach == 4) { teach = 0; taught++ }
    }

    private fun tickle(b: Boss) {
        b.need--
        gain(120); energy(3f)
        ev(Ev.TICKLE, b.side, b.d, b.kind, b.need)
        if (b.need <= 0) { b.laughs++; b.phase = Bp.BACK; b.t = 0f; ev(Ev.LAUGH, b.side, b.d, b.kind) }
    }

    private fun count(k: Kind) { happy[k] = (happy[k] ?: 0) + 1 }
    private fun cheer(f: Friend, perfect: Boolean) {
        f.st = St.HAPPY; f.t = 0f
        count(f.kind)
        combo++; bestCombo = maxOf(bestCombo, combo)
        stars += if (perfect) 2 else 1
    }
    private fun gain(points: Int) { score += points * multiplier }
    private fun energy(v: Float) {
        val before = energy
        energy = min(100f, energy + v)
        if (before < 100f && energy >= 100f) ev(Ev.READY)
    }

    private fun hurt(side: Int, kind: Kind) {
        if (safe > 0) return
        // Trong lúc học thì không mất tim.
        if (!tutorial) hearts--
        combo = 0; safe = 1.5f
        ev(Ev.HURT, side, CONTACT, kind)
        if (hearts <= 0) { result = -1; ev(Ev.LOSE) }
    }

    // ---- Chạy
    fun update(raw: Float) {
        if (result != 0) { likeT = 0f; friends.forEach { animate(it, raw) }; friends.removeAll { it.st != St.COME && it.t > 1.6f }; return }
        val dt = if (teach != 0) raw * .04f else raw
        time += dt
        safe = maxOf(0f, safe - dt); roaring = maxOf(0f, roaring - dt); likeT = maxOf(0f, likeT - raw)
        updateStance(raw)
        if (whiff > 0f) {
            whiff -= dt
            if (stance > 0) whiff = 0f
            else if (whiff <= 0f) { if (diff != Diff.EASY) combo = 0; ev(Ev.MISS, likeSide) }
        }
        spawn()
        val slow = if (roaring > 0) 0f else 1f
        friends.toList().forEach { move(it, dt * slow); animate(it, dt) }
        friends.removeAll { it.st != St.COME && it.st != St.STUN && it.t > 1.6f }
        boss?.let { moveBoss(it, dt * slow) }
        if (tutorial) teachStep()
        checkEnd(dt)
    }

    private fun updateStance(dt: Float) {
        val holding = (holdL && holdR) || holdC
        tired = maxOf(0f, tired - dt)
        if (holding && tired <= 0f && roaring <= 0f) {
            stance += dt
            if (stance > MAX_STANCE) { stance = 0f; tired = 1f; ev(Ev.TIRED) }
        } else if (stance > 0f) {
            // Thả tay: nếu có bạn to đang khựng lại thì thành cú dậm đất.
            stance = 0f
            friends.filter { it.st == St.STUN && it.t > .1f }.forEach { big ->
                cheer(big, true); gain(300); energy(20f); ev(Ev.STOMP, big.side, big.d, big.kind, combo)
                friends.filter { it.st == St.COME && !it.kind.big && it.d < 380f }.forEach { cheer(it, false); gain(100) }
            }
        }
    }

    private fun spawn() {
        if (endless) {
            if (time >= endlessAt) {
                val ramp = (time / 100f).coerceAtMost(1f)
                val pool = buildList {
                    repeat(4) { add(Kind.DEP) }; if (time > 12) repeat(3) { add(Kind.MEO) }
                    if (time > 28) repeat(3) { add(Kind.GA) }; if (time > 45) { add(Kind.BINH); add(Kind.MAYC) }
                }
                val k = pool.random(rnd)
                friends += Friend(k, if (rnd.nextBoolean()) 1 else -1)
                endlessAt = time + (if (k == Kind.BINH) 3.4f else 1.9f - 1.05f * ramp) * diff.gap * (.85f + rnd.nextFloat() * .3f)
            }
            return
        }
        while (next < plan.spawns.size && plan.spawns[next].time <= time) { val s = plan.spawns[next++]; friends += Friend(s.kind, s.side) }
        if (plan.boss != null && boss == null && next >= plan.spawns.size && friends.none { it.st == St.COME || it.st == St.STUN }) {
            boss = Boss(plan.boss, plan.rounds); ev(Ev.REV, 0, 0f, plan.boss)
        }
    }

    private fun move(f: Friend, dt: Float) {
        f.age += dt
        if (f.st == St.STUN) {
            f.t += dt
            // Giữ tấn lâu quá thì bạn to cũng tự bật cười, chỉ là không được thưởng.
            if (f.t > 1.3f) { cheer(f, false); gain(150); ev(Ev.LIKE, f.side, f.d, f.kind, combo) }
            return
        }
        if (f.st != St.COME) return
        if (f.pause > 0f) { f.pause -= dt; return }
        var v = speedOf(f.kind) * pace
        if (f.kind == Kind.MEO) {
            if (!f.dash && f.d <= CAT_STOP) { f.dash = true; f.pause = CAT_WAIT; return }
            if (f.dash) v = CAT_DASH * pace
        }
        f.d -= v * dt
        val contact = if (f.kind.big) CONTACT + 50 else CONTACT
        if (f.d <= contact) {
            when {
                inStance && f.kind.big -> { f.st = St.STUN; f.t = 0f; f.d = contact; ev(Ev.BUMP, f.side, f.d, f.kind) }
                inStance -> {
                    f.bounced++; ev(Ev.BLOCK, f.side, f.d, f.kind)
                    if (f.bounced >= 2) { f.st = St.AWAY; f.t = 0f } else { f.d = 330f; f.pause = .45f }
                }
                else -> { f.st = St.AWAY; f.t = 0f; hurt(f.side, f.kind) }
            }
        }
    }

    private fun animate(f: Friend, dt: Float) {
        if (f.st == St.HAPPY || f.st == St.AWAY) { f.t += dt; f.y = maxOf(0f, 70f * sin((f.t * 9f).toDouble()).toFloat()); return }
        f.y = when (f.kind) {
            Kind.DEP -> 55f * abs(sin(f.age * 7f))
            Kind.GA -> { val p = ((START - f.d) / (START - 215f)).coerceIn(0f, 1f); 260f * sin(PI.toFloat() * (.25f + .75f * p)) }
            Kind.MAYC -> 90f + 14f * sin(f.age * 5f)
            else -> 0f
        }
    }

    private fun moveBoss(b: Boss, dt: Float) {
        b.t += dt
        val s = speed
        fun go(p: Bp) { b.phase = p; b.t = 0f }
        val rest = if (b.kind == Kind.BOSS) 1f else 0f
        b.hover += ((if (b.phase == Bp.WAVE || b.phase == Bp.ENTER || b.phase == Bp.FINAL || b.phase == Bp.DONE) rest else 0f) - b.hover) * min(1f, dt * 4)
        when (b.phase) {
            Bp.ENTER -> if (b.t > 1.6f) { b.left = wave(b); go(Bp.WAVE) }
            Bp.WAVE -> {
                b.d += (620f - b.d) * min(1f, dt * 3)
                if (b.t > .5f && friends.none { it.st == St.COME || it.st == St.STUN }) { b.side = if (rnd.nextBoolean()) 1 else -1; go(Bp.WINDUP); ev(Ev.REV, b.side, b.d, b.kind) }
            }
            Bp.WINDUP -> { b.d += (560f - b.d) * min(1f, dt * 5); if (b.t > 1.25f / diff.speed) go(Bp.CHARGE) }
            Bp.CHARGE -> {
                b.d -= 560f * s * dt
                if (b.d <= 150f) {
                    b.d = 150f
                    if (inStance) { b.need = if (diff == Diff.EASY) 3 else 4; go(Bp.STUN); ev(Ev.BUMP, b.side, b.d, b.kind) }
                    else { hurt(b.side, b.kind); go(Bp.BACK) }
                }
            }
            Bp.STUN -> if (b.t > 4f) go(Bp.BACK)
            Bp.BACK -> {
                b.d += (620f - b.d) * min(1f, dt * 4)
                if (b.t > .9f) {
                    if (b.laughs >= b.rounds) { energy = 99.9f; energy(1f); go(Bp.FINAL) }
                    else { b.left = wave(b); go(Bp.WAVE) }
                }
            }
            Bp.FINAL -> b.d += (430f - b.d) * min(1f, dt * 3)
            Bp.DONE -> Unit
        }
    }

    /** Trùm gọi thêm vài bạn nhỏ trước mỗi lần lao tới. */
    private fun wave(b: Boss): Int {
        val n = 2 + b.laughs.coerceAtMost(2) + if (b.kind == Kind.BOSS) 1 else 0
        val pool = if (b.kind == Kind.BOSS) listOf(Kind.MAYC) else listOf(Kind.DEP, Kind.DEP, Kind.MEO)
        var side = if (rnd.nextBoolean()) 1 else -1
        repeat(n) { i ->
            friends += Friend(pool.random(rnd), side).apply { d = START + i * 330f * diff.gap }
            if (rnd.nextFloat() < .7f) side = -side
        }
        return n
    }

    private fun checkEnd(dt: Float) {
        if (endless || result != 0) return
        val quiet = friends.none { it.st == St.COME || it.st == St.STUN }
        val done = if (tutorial) taught >= 4 else if (plan.boss != null) boss?.phase == Bp.DONE else next >= plan.spawns.size
        if (quiet && done) { over += dt; if (over > if (plan.boss != null) 3.2f else 1.2f) { result = 1; ev(Ev.WIN) } } else over = 0f
    }

    private fun teachStep() {
        if (teach == 4 || (teach == 3 && inStance)) { if (teach == 3) { teach = 0; taught++ }; return }
        if (teach != 0) return
        val small = friends.firstOrNull { it.st == St.COME && !it.kind.big && it.d <= BEST + 10 }
        val big = friends.firstOrNull { it.st == St.COME && it.kind.big && it.d <= 250f }
        when {
            small != null -> teach = if (small.side < 0) 1 else 2
            big != null && !inStance -> teach = 3
            taught == 3 && next >= plan.spawns.size && friends.none { it.st == St.COME && it.d > 620f } && friends.any { it.st == St.COME } -> { energy = 99.9f; energy(1f); teach = 4 }
        }
    }

    /** Số sao của màn theo số tim còn lại. */
    val rating get() = if (result == 1) hearts.coerceIn(1, 3) else 0
}
