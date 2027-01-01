package vn.tds.nhocxuongtan

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.util.Log
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** Vẽ mọi màn hình và nhận thao tác. Khung ảo cao 720, rộng theo tỉ lệ máy, nhóc luôn ở giữa. */
@SuppressLint("ViewConstructor")
class GameView(context: Context) : View(context) {
    private enum class Screen { STORY, TITLE, MAP, SHOP, BOOK, SETTINGS, PLAY, PAUSE, RESULT, REST, ENDING }
    private class Btn(val label: String, val r: RectF, val action: () -> Unit)
    private class Bit(var x: Float, var y: Float, var vx: Float, var vy: Float, val kind: Int, val size: Float, val life: Float) { var t = 0f }
    private class Pop(val text: String, val x: Float, val y: Float, val color: Int, val size: Float) { var t = 0f }

    private val save = Save(context)
    private val art = Art(context)
    private val sound = Sound(context, save)
    private var screen = if (save.learned) Screen.TITLE else Screen.STORY
    private var behind = Screen.TITLE
    private var t = 0f
    private var last = 0L
    private var running = false
    private var scale = 1f
    private var vw = 1280f
    private val cx get() = vw / 2
    private var edge = 40f
    private val buttons = ArrayList<Btn>()
    private var pressed: String? = null
    private var logged = ""

    private var world: World? = null
    private var bot: Bot? = null
    private var level = 0
    private var mode = 0 // 0 màn thường, 1 vô tận, 2 học chơi
    private val touches = HashMap<Int, Int>()
    private val bits = ArrayList<Bit>()
    private val pops = ArrayList<Pop>()
    private var shake = 0f
    private var squash = 0f
    private var face = "grin"
    private var faceT = 0f
    private var banner = ""
    private var bannerT = 0f
    private var storyPage = 0
    private var mapArea = save.nextLevel / 5
    private var bookPage = 0
    private var restLeft = 0f
    private var newBest = false
    private var cheerText = ""
    private var frames = 0
    private var frameT = 0f

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = art.font }
    private val box = RectF()

    private companion object {
        const val GROUND = 622f
        const val KID = .78f
        const val INK = 0xFF2B1D26.toInt()
        const val BROWN = 0xFF4A3320.toInt()
        const val CREAM = 0xFFFFF6DF.toInt()
        const val YELLOW = 0xFFFFC93C.toInt()
        const val BLUE = 0xFF2F6FE0.toInt()
        const val RED = 0xFFF0483E.toInt()
        const val GREEN = 0xFF2F9E5B.toInt()
        const val ORANGE = 0xFFFF8A3C.toInt()
        const val GREY = 0xFFB9AD9C.toInt()
        const val WHITE = -1
        const val PLAY_LIMIT = 15 * 60f
        const val REST_SECONDS = 20f
        val PRAISE = listOf("Hay quá!", "Dễ thương!", "Đỉnh!", "Cười rồi!", "Tuyệt!")
        val AGAIN = listOf("Suýt được rồi!", "Lần sau chắc chắn được!", "Hít thở sâu, xuống tấn nào!", "Nhóc vẫn ngầu lắm!")
        val BOOK = listOf(
            Triple(Kind.DEP, "Dép Lạc", "Tớ cáu vì lạc mất chiếc kia. Ai thấy nó thì bảo nó về ăn cơm nhé!"),
            Triple(Kind.MEO, "Mèo Mun Dỗi", "Tớ không dỗi. Tớ chỉ ngồi quay lưng để suy nghĩ về con cá thôi."),
            Triple(Kind.GA, "Gà Trống Gắt", "Ò ó o! Xin lỗi, tớ gáy lúc 3 giờ sáng vì đồng hồ tớ chạy nhanh."),
            Triple(Kind.BINH, "Bình Nước Ục Ịch", "Ục ục! Tớ không béo, tớ chỉ đang giữ nước cho cả nhà."),
            Triple(Kind.XE, "Xe Máy Khò Khè", "Khò khè... brừm! Tớ chỉ cần ai đó hỏi: hôm nay bạn có mệt không?"),
            Triple(Kind.MAYC, "Mây Nhí", "Anh Mây Cau Có rủ tớ cau có chung. Nhưng cười vui hơn nhiều!"),
            Triple(Kind.BOSS, "Mây Cau Có", "Lâu lắm rồi không ai chọc tớ cười. Cười ra cả mưa luôn nè!")
        )
    }

    private fun sprite(k: Kind) = when (k) {
        Kind.DEP -> "dep"; Kind.MEO -> "meo"; Kind.GA -> "ga"; Kind.BINH -> "binh"; Kind.XE -> "xe"; Kind.BOSS -> "boss"; Kind.MAYC -> "mayc"
    }
    private val wear get() = Item.entries.filter(save::wears)

    // ---------- Vòng đời
    fun resume() {
        running = true; last = 0
        if (System.currentTimeMillis() - save.lastSeen > 10 * 60_000L) save.playSeconds = 0f
        sound.resume(); postInvalidateOnAnimation()
    }
    fun pause() {
        running = false
        if (screen == Screen.PLAY) { screen = Screen.PAUSE; release() }
        save.lastSeen = System.currentTimeMillis()
        sound.pause()
    }
    fun release() { touches.clear(); world?.hold(false, false, false) }
    fun destroy() = sound.release()

    /** @return false nếu đang ở màn hình đầu và nên thoát game. */
    fun back(): Boolean {
        when (screen) {
            Screen.TITLE -> return false
            Screen.PLAY -> { release(); screen = Screen.PAUSE }
            Screen.PAUSE -> { screen = Screen.PLAY; last = 0 }
            Screen.REST -> Unit
            Screen.STORY -> endStory()
            Screen.RESULT -> leave()
            else -> screen = Screen.TITLE
        }
        return true
    }

    fun smoke(go: String, n: Int) {
        save.learned = true
        when (go) {
            "level" -> { start(0, n); bot = Bot(world!!) }
            "endless" -> { start(1, 0); bot = Bot(world!!) }
            "teach" -> start(2, 0)
            "rich" -> { save.wallet = 2000; (0 until 20).forEach { save.setRating(it, 1 + it % 3) }; screen = Screen.TITLE }
            "rest" -> { save.playSeconds = PLAY_LIMIT; screen = Screen.TITLE }
            "story" -> { storyPage = 0; screen = Screen.STORY }
        }
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        // Màn hình quá vuông (máy gập, tablet) thì thu nhỏ theo chiều rộng để không mất hai bên.
        scale = min(h / 720f, w / 1080f).coerceAtLeast(.01f)
        vw = w / scale
    }

    override fun onApplyWindowInsets(insets: android.view.WindowInsets): android.view.WindowInsets {
        if (android.os.Build.VERSION.SDK_INT >= 28) insets.displayCutout?.let {
            edge = 40f + max(it.safeInsetLeft, it.safeInsetRight) / scale
        }
        return super.onApplyWindowInsets(insets)
    }

    // ---------- Vòng lặp
    override fun onDraw(c: Canvas) {
        val now = System.nanoTime()
        val dt = if (last == 0L) 0f else ((now - last) / 1e9f).coerceIn(0f, .05f)
        last = now
        if (running) step(dt)
        buttons.clear()
        c.drawColor(0xFFC4906A.toInt())
        c.save()
        c.scale(scale, scale)
        c.translate(0f, (height / scale - 720f) / 2)
        render(c)
        c.restore()
        if (BuildConfig.SMOKE) trace(dt)
        if (running) postInvalidateOnAnimation()
    }

    private fun trace(dt: Float) {
        val oy = (height / scale - 720f) / 2
        val s = "SCREEN $screen " + buttons.joinToString(";") { "${it.label}@${(it.r.centerX() * scale).toInt()},${((it.r.centerY() + oy) * scale).toInt()}" }
        if (s != logged) { logged = s; Log.i("NXT", s) }
        frames++; frameT += dt
        if (frameT >= 3f) { Log.i("NXT", "FPS ${(frames / frameT).toInt()} ${world?.let { "t=${it.time.toInt()} hearts=${it.hearts} score=${it.score} boss=${it.boss?.phase}" }}"); frames = 0; frameT = 0f }
    }

    private fun step(dt: Float) {
        t += dt
        sound.music(when {
            screen == Screen.PLAY || screen == Screen.PAUSE || screen == Screen.RESULT ->
                if (world?.boss != null && world?.boss?.phase != Bp.DONE) "m_boss" else if (mode == 0) "m_${level / 5 + 1}" else "m_1"
            else -> "m_menu"
        })
        shake = max(0f, shake - dt * 3); squash *= max(0f, 1 - dt * 9); faceT = max(0f, faceT - dt); bannerT = max(0f, bannerT - dt)
        bits.forEach { it.t += dt; it.x += it.vx * dt; it.y += it.vy * dt; if (it.kind != 2) it.vy += 900 * dt }
        bits.removeAll { it.t > it.life }
        pops.forEach { it.t += dt }; pops.removeAll { it.t > .9f }
        when (screen) {
            Screen.PLAY -> {
                played += dt
                if (played >= 1f) { save.playSeconds += played; played = 0f }
                val w = world ?: return
                bot?.play(dt)
                w.update(dt)
                // Bản sao để tiếng và hạt sao không đụng vào danh sách của luật chơi.
                val list = w.events.toList(); w.events.clear()
                list.forEach(::react)
                if (w.result != 0) { endT += dt; if (endT > 1.1f) finish(w) }
                if (save.playSeconds > PLAY_LIMIT + 120) { release(); rest(Screen.PAUSE) }
            }
            Screen.REST -> { restLeft -= dt; if (restLeft <= 0f) restLeft = 0f }
            Screen.ENDING -> if (Random.nextFloat() < dt * 40) bits += Bit(cx + Random.nextFloat() * 700 - 350, 300f, 0f, 200f, 1, 14f, 1.2f)
            else -> Unit
        }
        if (screen != Screen.PLAY && screen != Screen.REST && screen != Screen.PAUSE && save.playSeconds >= PLAY_LIMIT) rest(screen)
    }
    private var played = 0f
    private var endT = 0f

    private fun rest(back: Screen) { behind = back; restLeft = REST_SECONDS; screen = Screen.REST }

    // ---------- Phản ứng với sự kiện
    private fun px(e: Event) = cx + e.side * e.d
    private fun react(e: Event) {
        when (e.type) {
            Ev.LIKE, Ev.PERFECT -> {
                val p = e.type == Ev.PERFECT
                sound.play(if (p) "perfect" else "like", 1f + min(10, e.value) * .035f)
                burst(px(e), 470f, if (p) 12 else 7)
                pops += Pop(if (p) PRAISE.random() else "+1", px(e), 400f, if (p) ORANGE else BLUE, if (p) 44f else 34f)
                if (e.value > 0 && e.value % 5 == 0) { banner = "Liên hoàn x${world!!.multiplier}"; bannerT = 1.1f }
                mood("grin", .5f); buzz(false)
            }
            Ev.MISS -> sound.play("miss", 1f, .6f)
            Ev.NEED_STANCE -> { sound.play("block"); pops += Pop("Xuống tấn!", px(e), 330f, RED, 42f) }
            Ev.BLOCK -> { sound.play("block"); shake = .25f }
            Ev.BUMP -> { sound.play("stomp", 1.2f); shake = .7f; squash = .12f; buzz(true); mood("focus", 1f) }
            Ev.STOMP -> { sound.play("stomp"); sound.play("giggle"); shake = 1f; squash = .16f; burst(px(e), 420f, 18); pops += Pop("Dậm đất!", px(e), 300f, ORANGE, 52f); mood("grin", .8f); buzz(true) }
            Ev.HURT -> { sound.play("hurt"); shake = .8f; mood("oops", 1.1f); buzz(true) }
            Ev.READY -> sound.play("ready")
            Ev.ROAR -> { sound.play("roar"); sound.play("giggle"); shake = 1.4f; buzz(true) }
            Ev.REV -> { sound.play("rev"); mood("wow", .7f) }
            Ev.TICKLE -> { sound.play("like", 1.3f); burst(px(e), 430f, 5); buzz(false); mood("grin", .5f) }
            Ev.LAUGH -> { sound.play("giggle"); burst(px(e), 380f, 16); pops += Pop("Ha ha ha!", px(e), 260f, ORANGE, 54f) }
            Ev.TIRED -> { pops += Pop("Mỏi chân quá!", cx, 230f, RED, 38f); mood("oops", .8f) }
            Ev.WIN -> sound.play("win")
            Ev.LOSE -> sound.play("lose")
            Ev.STAR -> Unit
        }
    }
    private fun mood(f: String, time: Float) { face = f; faceT = time }
    private fun buzz(strong: Boolean) {
        if (save.shake) performHapticFeedback(
            if (strong) HapticFeedbackConstants.LONG_PRESS else HapticFeedbackConstants.VIRTUAL_KEY
        )
    }
    private fun burst(x: Float, y: Float, n: Int) = repeat(n) {
        val a = Random.nextFloat() * 2 * PI.toFloat(); val v = 160 + Random.nextFloat() * 320
        bits += Bit(x, y, cos(a) * v, sin(a) * v - 220, 0, 10 + Random.nextFloat() * 12, .5f + Random.nextFloat() * .5f)
    }

    // ---------- Bắt đầu và kết thúc màn
    private fun start(m: Int, l: Int) {
        mode = m; level = l
        val d = save.diff
        world = when (m) {
            1 -> World(Plan(emptyList(), 1f), d, endless = true, seed = Random.nextInt())
            2 -> World(Levels.tutorial, Diff.EASY, tutorial = true)
            else -> World(Levels.plan(l, d), d, seed = l)
        }
        bot = null; endT = 0f; bits.clear(); pops.clear(); release(); faceT = 0f; shake = 0f
        banner = when (m) { 1 -> "Vô tận"; 2 -> "Học ba tuyệt chiêu"; else -> "${Levels.areas[l / 5]} ${l % 5 + 1}" }; bannerT = 1.8f
        screen = Screen.PLAY
    }

    private fun finish(w: World) {
        release()
        newBest = false
        if (mode == 2) { save.learned = true; start(0, 0); return }
        save.wallet += w.stars
        w.happy.forEach { (k, n) -> save.addMet(k, n) }
        if (mode == 1) { if (w.score > save.best) { save.best = w.score; newBest = true } } else save.setRating(level, w.rating)
        cheerText = if (w.result == 1) PRAISE.random() else AGAIN.random()
        t = 0f
        screen = if (w.result == 1 && mode == 0 && level == Levels.COUNT - 1) Screen.ENDING else Screen.RESULT
    }
    private fun leave() { mapArea = level / 5; screen = if (mode == 0) Screen.MAP else Screen.TITLE }
    private fun endStory() { if (save.learned) screen = Screen.TITLE else start(2, 0) }

    // ---------- Chạm
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val i = e.actionIndex
        val x = e.getX(i) / scale
        val y = e.getY(i) / scale - (height / scale - 720f) / 2
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val b = buttons.lastOrNull { it.r.contains(x, y) }
                if (b != null) {
                    // Trong lúc chơi nút phải ăn ngay, không đợi nhấc tay.
                    if (screen == Screen.PLAY) click(b) else pressed = b.label
                } else if (screen == Screen.PLAY) {
                    val zone = if (abs(x - cx) < 125 && y > 200) 0 else if (x < cx) -1 else 1
                    touches[e.getPointerId(i)] = zone
                    if (zone != 0) world?.tap(zone)
                    holds()
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                touches.remove(e.getPointerId(i)); holds()
                val b = buttons.lastOrNull { it.r.contains(x, y) }
                if (b != null && b.label == pressed) click(b)
                pressed = null
            }
            MotionEvent.ACTION_CANCEL -> { release(); pressed = null }
        }
        return true
    }
    private fun holds() { if (bot == null) world?.hold(-1 in touches.values, 1 in touches.values, 0 in touches.values) }
    private fun click(b: Btn) { sound.play("tap"); b.action() }

    // ---------- Công cụ vẽ
    private fun text(c: Canvas, s: String, x: Float, y: Float, size: Float, color: Int = BROWN, align: Paint.Align = Paint.Align.CENTER, outline: Int = 0) {
        txt.textSize = size; txt.textAlign = align
        if (outline != 0) { txt.style = Paint.Style.STROKE; txt.strokeWidth = size * .22f; txt.strokeJoin = Paint.Join.ROUND; txt.color = outline; c.drawText(s, x, y, txt) }
        txt.style = Paint.Style.FILL; txt.color = color
        c.drawText(s, x, y, txt)
    }
    private fun wrap(c: Canvas, s: String, x: Float, y: Float, size: Float, width: Float, color: Int = BROWN, outline: Int = 0) {
        txt.textSize = size
        var row = ""; var yy = y
        for (word in s.split(' ')) {
            val next = if (row.isEmpty()) word else "$row $word"
            if (txt.measureText(next) > width) { text(c, row, x, yy, size, color, outline = outline); yy += size * 1.2f; row = word } else row = next
        }
        text(c, row, x, yy, size, color, outline = outline)
    }
    private fun panel(c: Canvas, l: Float, tp: Float, w: Float, h: Float, color: Int = CREAM, r: Float = 34f) {
        box.set(l, tp, l + w, tp + h)
        fill.color = color; c.drawRoundRect(box, r, r, fill)
        line.color = INK; line.strokeWidth = 7f; line.pathEffect = null; c.drawRoundRect(box, r, r, line)
    }
    private fun button(c: Canvas, label: String, x: Float, y: Float, w: Float, h: Float, color: Int, shown: String = label, size: Float = h * .46f, on: Boolean = true, action: () -> Unit) {
        val down = pressed == label
        val dy = if (down) 5f else 0f
        box.set(x - w / 2, y - h / 2 + 8, x + w / 2, y + h / 2 + 8)
        fill.color = INK; c.drawRoundRect(box, h * .36f, h * .36f, fill)
        panel(c, x - w / 2, y - h / 2 + dy, w, h, if (on) color else GREY, h * .36f)
        if (shown.isNotEmpty()) text(c, shown, x, y + dy + size * .34f, size, if (color == YELLOW || color == CREAM) BROWN else WHITE)
        if (on) buttons += Btn(label, RectF(x - w / 2 - 8, y - h / 2 - 8, x + w / 2 + 8, y + h / 2 + 16), action)
    }
    private fun arrow(c: Canvas, x: Float, y: Float, dir: Int, label: String, action: () -> Unit) {
        button(c, label, x, y, 96f, 96f, YELLOW, "", action = action)
        line.color = BROWN; line.strokeWidth = 13f
        c.drawLine(x - dir * 12, y - 20, x + dir * 12, y, line); c.drawLine(x - dir * 12, y + 20, x + dir * 12, y, line)
    }
    private fun home(c: Canvas) = arrow(c, edge + 50, 70f, -1, "Quay lại") { screen = Screen.TITLE }
    private fun wallet(c: Canvas) {
        panel(c, vw - edge - 190, 30f, 190f, 72f, CREAM, 30f)
        art.draw(c, "star_1", vw - edge - 150, 66f, .72f)
        text(c, "${save.wallet}", vw - edge - 66, 81f, 42f)
    }
    private fun veil(c: Canvas, color: Int) { fill.color = color; c.drawRect(-20f, -400f, vw + 20, 1120f, fill) }
    private fun shadow(c: Canvas, x: Float, y: Float, w: Float) { fill.color = 0x33000000; box.set(x - w, y - w * .12f, x + w, y + w * .12f); c.drawOval(box, fill) }
    private fun blink(base: String) = if (base == "grin" && t % 4f > 3.7f) "focus" else base

    // ---------- Các màn hình
    private fun render(c: Canvas) {
        when (screen) {
            Screen.STORY -> story(c)
            Screen.TITLE -> title(c)
            Screen.MAP -> map(c)
            Screen.SHOP -> shop(c)
            Screen.BOOK -> book(c)
            Screen.SETTINGS -> settings(c)
            Screen.PLAY -> play(c, true)
            Screen.PAUSE -> { play(c, false); paused(c) }
            Screen.RESULT -> { play(c, false); result(c) }
            Screen.REST -> resting(c)
            Screen.ENDING -> ending(c)
        }
    }

    private fun story(c: Canvas) {
        art.background(c, "bg1", cx)
        veil(c, 0x33FFFFFF)
        when (storyPage) {
            0 -> { art.draw(c, "boss_0", cx + sin(t) * 60, 430f + sin(t * 2) * 10, 1.25f) }
            1 -> listOf("dep", "meo", "ga", "binh", "xe").forEachIndexed { i, n ->
                val k = if (n == "xe") .9f else 1.1f
                art.draw(c, "${n}_0", cx + (i - 2) * 205f, GROUND + 10 - abs(sin(t * 6 + i)) * 16, k, k, sin(t * 9 + i) * 3)
            }
            else -> { shadow(c, cx, GROUND + 6, 150f); art.kid(c, cx, GROUND, 1.02f, "stance", "roar", emptyList(), sin(t * 6) * .02f) }
        }
        val s = listOf("Mây Cau Có bay qua phố núi...", "Cả xóm bỗng hóa cáu kỉnh!", "Nhóc có ba tuyệt chiêu làm ai cũng vui lại!")[storyPage]
        panel(c, cx - 470, 24f, 940f, 96f)
        text(c, s, cx, 90f, 44f)
        arrow(c, vw - edge - 60, 640f, 1, "Tiếp") { if (storyPage < 2) storyPage++ else endStory() }
    }

    private fun title(c: Canvas) {
        art.background(c, "bg1", cx)
        veil(c, 0x22FFFFFF)
        shadow(c, cx - 250, GROUND + 6, 170f)
        val roar = t % 5f < 1.2f
        art.kid(c, cx - 250, GROUND, 1.12f, if (roar) "roar" else "stance", if (roar) "roar" else blink("grin"), wear, sin(t * 4) * .015f, sin(t * 2) * 2)
        text(c, "Nhóc Xuống Tấn", cx + 230, 150f, 92f, YELLOW, outline = INK)
        button(c, "Chơi", cx + 230, 260f, 380f, 116f, RED, size = 64f) { mapArea = save.nextLevel / 5; screen = Screen.MAP }
        button(c, "Vô tận", cx + 230, 390f, 380f, 88f, BLUE) { start(1, 0) }
        text(c, if (save.best > 0) "Điểm cao nhất: ${save.best}" else "", cx + 230, 466f, 30f, WHITE, outline = INK)
        button(c, "Tủ đồ", cx + 65, 530f, 200f, 84f, YELLOW) { screen = Screen.SHOP }
        button(c, "Bạn bè", cx + 285, 530f, 200f, 84f, YELLOW) { screen = Screen.BOOK }
        button(c, "Cài đặt", cx + 505, 530f, 200f, 84f, YELLOW) { screen = Screen.SETTINGS }
        wallet(c)
    }

    private fun map(c: Canvas) {
        art.background(c, "bg${mapArea + 1}", cx)
        veil(c, 0x44FFFFFF)
        home(c); wallet(c)
        text(c, Levels.areas[mapArea], cx, 110f, 76f, YELLOW, outline = INK)
        for (i in 0..4) {
            val l = mapArea * 5 + i
            val x = cx + (i - 2) * 182f
            val y = 320f + if (i % 2 == 0) 20f else -20f
            val open = save.open(l)
            val boss = i == 4
            button(c, "Màn ${l + 1}", x, y, 140f, 140f, if (boss) RED else BLUE, if (boss || !open) "" else "${i + 1}", 78f, open) { start(0, l) }
            if (boss) art.draw(c, if (l == 19) "boss_0" else "xe_0", x, y + if (l == 19) 36f else 50f, if (l == 19) .34f else .38f, alpha = if (open) 1f else .45f)
            else if (!open) lock(c, x, y)
            for (k in 0..2) art.draw(c, if (save.rating(l) > k) "star_1" else "star_0", x + (k - 1) * 44f, y + 108f, .6f)
        }
        if (mapArea > 0) arrow(c, edge + 50, 330f, -1, "Khu trước") { mapArea-- }
        if (mapArea < 3) arrow(c, vw - edge - 50, 330f, 1, "Khu sau") { mapArea++ }
        listOf("Dễ", "Vừa", "Khó").forEachIndexed { i, s ->
            button(c, s, cx + (i - 1) * 210f, 620f, 190f, 84f, if (save.diff.ordinal == i) GREEN else CREAM) { save.diff = Diff.entries[i] }
        }
    }
    private fun lock(c: Canvas, x: Float, y: Float) {
        line.color = INK; line.strokeWidth = 11f; box.set(x - 20, y - 42, x + 20, y + 6); c.drawArc(box, 180f, 180f, false, line)
        box.set(x - 32, y - 16, x + 32, y + 36); fill.color = INK; c.drawRoundRect(box, 10f, 10f, fill)
    }

    private fun shop(c: Canvas) {
        art.background(c, "bg3", cx); veil(c, 0x66FFFFFF); home(c); wallet(c)
        text(c, "Tủ đồ", cx, 104f, 72f, YELLOW, outline = INK)
        shadow(c, cx - 360, GROUND + 6, 110f)
        art.kid(c, cx - 360, GROUND, 1.05f, "stand", blink("grin"), wear, sin(t * 4) * .012f)
        Item.entries.forEachIndexed { i, item ->
            val x = cx - 40 + i * 232f
            panel(c, x - 106, 170f, 212f, 400f)
            val dy = when (item) { Item.NONLA -> 322f + 335f * .8f; Item.KINH -> 322f + 235f * 1.1f; Item.KHAN -> 322f + 138f * 1.2f }
            val k = when (item) { Item.NONLA -> .8f; Item.KINH -> 1.1f; Item.KHAN -> 1.2f }
            art.draw(c, item.sprite, if (item == Item.KHAN) x - 30 else x, dy, k)
            text(c, item.label, x, 440f, 33f)
            if (save.owns(item)) button(c, item.label, x, 512f, 180f, 76f, if (save.wears(item)) GREEN else CREAM, if (save.wears(item)) "Đang đeo" else "Đeo", 32f) { save.toggle(item); sound.play("star") }
            else {
                val ok = save.wallet >= item.price
                button(c, "Mua ${item.label}", x, 512f, 180f, 76f, YELLOW, "", on = ok) { save.buy(item); sound.play("win"); burst(x, 300f, 20) }
                art.draw(c, "star_1", x - 48, 512f, .7f); text(c, "${item.price}", x + 26, 526f, 40f)
            }
        }
        sparks(c)
    }

    private fun book(c: Canvas) {
        art.background(c, "bg2", cx); veil(c, 0x66FFFFFF); home(c)
        text(c, "Sổ Bạn Bè", cx, 104f, 72f, YELLOW, outline = INK)
        val (kind, name, quote) = BOOK[bookPage]
        val n = save.met(kind)
        panel(c, cx - 440, 150f, 880f, 440f)
        val k = when (kind) { Kind.BOSS -> .95f; Kind.XE -> 1.05f; Kind.MAYC -> 1.6f; else -> 1.45f }
        if (n > 0) art.draw(c, "${sprite(kind)}_1", cx - 250, 520f - abs(sin(t * 3)) * 14, k, k, sin(t * 3) * 3)
        else { art.draw(c, "${sprite(kind)}_0", cx - 250, 520f, k, alpha = .22f); text(c, "?", cx - 250, 440f, 150f, BROWN) }
        text(c, if (n > 0) name else "Bạn bí ẩn", cx + 170, 240f, 52f, BLUE)
        wrap(c, if (n > 0) quote else "Hãy làm bạn ấy cười để mở trang này.", cx + 170, 310f, 36f, 460f)
        if (n > 0) text(c, "Đã làm vui $n lần", cx + 170, 550f, 32f, GREEN)
        arrow(c, cx - 510, 370f, -1, "Trang trước") { bookPage = (bookPage + BOOK.size - 1) % BOOK.size }
        arrow(c, cx + 510, 370f, 1, "Trang sau") { bookPage = (bookPage + 1) % BOOK.size }
        BOOK.indices.forEach { i -> fill.color = if (i == bookPage) ORANGE else BROWN; c.drawCircle(cx + (i - 3) * 38f, 640f, if (i == bookPage) 12f else 8f, fill) }
    }

    private fun settings(c: Canvas) {
        art.background(c, "bg4", cx); veil(c, 0x66FFFFFF); home(c)
        text(c, "Cài đặt", cx, 104f, 72f, YELLOW, outline = INK)
        panel(c, cx - 330, 150f, 660f, 480f)
        fun row(i: Int, label: String, on: Boolean, flip: () -> Unit) {
            val y = 215f + i * 100
            text(c, label, cx - 280, y + 15, 44f, align = Paint.Align.LEFT)
            button(c, label, cx + 210, y, 170f, 78f, if (on) GREEN else CREAM, if (on) "Bật" else "Tắt", action = flip)
        }
        row(0, "Nhạc nền", save.music) { save.music = !save.music; sound.restart() }
        row(1, "Tiếng động", save.sound) { save.sound = !save.sound }
        row(2, "Rung nhẹ", save.shake) { save.shake = !save.shake }
        button(c, "Học lại ba tuyệt chiêu", cx, 540f, 560f, 88f, BLUE) { start(2, 0) }
    }

    // ---------- Màn chơi
    private fun play(c: Canvas, live: Boolean) {
        val w = world ?: return
        c.save()
        if (shake > 0 && live) c.translate(sin(t * 70) * shake * 9, cos(t * 83) * shake * 7)
        art.background(c, if (mode == 0) "bg${level / 5 + 1}" else if (mode == 1) "bg${(w.time / 40).toInt() % 4 + 1}" else "bg1", cx)
        veil(c, 0x2EFFFFFF)
        val boss = w.boss
        if (boss != null && boss.kind == Kind.BOSS && boss.phase != Bp.DONE) veil(c, 0x3A4A5078)
        // Vòng ngắm: bạn nào vào đây là like được.
        for (s in intArrayOf(-1, 1)) {
            val hot = w.friends.any { it.side == s && it.st == St.COME && !it.kind.big && it.d < w.reach && (it.kind != Kind.GA || it.y < 130) }
            line.color = if (hot) YELLOW else 0x88FFFFFF.toInt(); line.strokeWidth = if (hot) 11f else 7f
            line.pathEffect = DASH
            box.set(cx + s * World.BEST - 74, GROUND - 12, cx + s * World.BEST + 74, GROUND + 22); c.drawOval(box, line)
            line.pathEffect = null
        }
        if (boss != null && (boss.hover > .5f || boss.d > 300)) drawBoss(c, w, boss)
        w.friends.sortedByDescending { it.d }.forEach { drawFriend(c, w, it) }
        drawKid(c, w)
        if (boss != null && !(boss.hover > .5f || boss.d > 300)) drawBoss(c, w, boss)
        if (w.roaring > 0) for (i in 0..3) {
            val r = ((1.15f - w.roaring) * 1.6f + i * .25f) % 1f
            line.color = ORANGE; line.alpha = ((1 - r) * 220).toInt(); line.strokeWidth = 16f
            c.drawCircle(cx, 430f, 130 + r * 620, line); line.alpha = 255
        }
        sparks(c)
        c.restore()
        if (live) hud(c, w)
    }
    private val DASH = DashPathEffect(floatArrayOf(22f, 18f), 0f)

    private fun drawFriend(c: Canvas, w: World, f: Friend) {
        val x = cx + f.side * f.d
        val n = sprite(f.kind)
        val big = f.kind.big
        val k = if (big) 1f else 1.04f
        val mirror = if (f.side > 0) 1f else -1f
        when (f.st) {
            St.COME, St.STUN -> {
                shadow(c, x, GROUND + 6, if (big) 90f else 58f)
                val sulk = f.kind == Kind.MEO && f.pause > 0 && f.dash
                val wob = if (f.st == St.STUN) sin(f.t * 45) * 5 else if (big) sin(f.age * 9) * 4 else sin(f.age * 11) * 6
                val sq = if (f.kind == Kind.DEP) 1 - .12f * (1 - min(1f, f.y / 20)) else if (sulk) .93f else 1f
                art.draw(c, "${n}_0", x, GROUND - f.y, k * mirror, k * sq, wob)
                if (sulk) text(c, "Hứ!", x, GROUND - 180, 40f, RED, outline = WHITE)
                if (big && f.st == St.COME && f.d < 420 && !w.inStance) text(c, "Giữ hai bên!", x, GROUND - 240 - abs(sin(t * 8)) * 12, 42f, RED, outline = WHITE)
                if (f.st == St.STUN) text(c, "Thả tay!", x, GROUND - 240 - abs(sin(t * 12)) * 16, 54f, GREEN, outline = WHITE)
            }
            St.HAPPY -> {
                val out = f.t * f.t * 420
                val a = (1.5f - f.t).coerceIn(0f, 1f)
                art.draw(c, "${n}_1", x + f.side * out, GROUND - f.y, -k * mirror, k, sin(f.t * 14) * 8, a)
                art.draw(c, "heart_1", x + f.side * out, GROUND - f.y - (if (big) 250 else 180) - f.t * 40, .6f, alpha = a)
            }
            St.AWAY -> art.draw(c, "${n}_0", x + f.side * f.t * 520, GROUND - f.y, k * mirror, k, f.side * f.t * 90, (1.3f - f.t).coerceIn(0f, 1f))
        }
    }

    private fun drawBoss(c: Canvas, w: World, b: Boss) {
        val done = b.phase == Bp.DONE
        val n = sprite(b.kind) + if (done || b.phase == Bp.BACK && b.laughs > 0 && b.t < .7f) "_1" else "_0"
        val x = cx + b.side * b.d * (1 - b.hover)
        val y = GROUND - 10 - b.hover * 320 + sin(t * 3) * 8 * b.hover
        val rev = if (b.phase == Bp.WINDUP) sin(t * 60) * 5 else if (b.phase == Bp.STUN) sin(t * 30) * 6 else 0f
        val k = if (b.kind == Kind.XE) .92f else .92f - .22f * b.hover
        if (b.hover < .5f) shadow(c, x, GROUND + 6, 110f)
        if (done && b.kind == Kind.BOSS && Random.nextFloat() < .5f) bits += Bit(x + Random.nextFloat() * 260 - 130, y, 0f, 180f, 1, 13f, 1f)
        val jump = if (done) abs(sin(t * 8)) * 34 else 0f
        art.draw(c, n, x + rev, y - jump, k, k, if (done) sin(t * 9) * 8 else rev * .6f)
        val top = y - if (b.kind == Kind.XE) 330 else 215
        when (b.phase) {
            Bp.WINDUP, Bp.CHARGE -> if (!w.inStance) text(c, "Giữ hai bên!", x.coerceIn(200f, vw - 200), max(170f, top) - abs(sin(t * 8)) * 12, 50f, RED, outline = WHITE)
            Bp.STUN -> text(c, "Like liên tục! ${b.need}", x.coerceIn(220f, vw - 220), max(170f, top) - abs(sin(t * 12)) * 12, 50f, GREEN, outline = WHITE)
            Bp.FINAL -> text(c, "Mặt ngầu đi nhóc!", cx, 300f - abs(sin(t * 8)) * 10, 54f, RED, outline = WHITE)
            else -> Unit
        }
    }

    private fun drawKid(c: Canvas, w: World) {
        val pose: String; val f: String
        when {
            w.roaring > 0 -> { pose = "roar"; f = "roar" }
            w.result == 1 -> { pose = "roar"; f = "grin" }
            w.result == -1 -> { pose = "stand"; f = "oops" }
            w.inStance -> { pose = "stance"; f = "focus" }
            w.likeT > 0 -> { pose = if (w.likeSide < 0) "likeL" else "likeR"; f = if (faceT > 0) face else "focus" }
            else -> { pose = "stance"; f = if (faceT > 0) face else blink("grin") }
        }
        shadow(c, cx, GROUND + 6, 130f)
        val lean = if (w.likeT > 0) w.likeSide * 7f else 0f
        val sq = if (w.inStance) .07f + sin(t * 30) * .006f else squash + sin(t * 5) * .012f
        val hop = if (w.result == 1) abs(sin(t * 7)) * 40 else 0f
        art.kid(c, cx, GROUND - hop, KID, pose, f, wear, sq, lean + if (w.roaring > 0) sin(t * 50) * 3 else 0f, if (w.roaring > 0) sin(t * 60) * 4 else 0f)
        if (w.inStance) {
            box.set(cx - 90, GROUND + 34, cx + 90, GROUND + 52); fill.color = 0x66000000; c.drawRoundRect(box, 9f, 9f, fill)
            box.right = cx - 90 + 180 * w.stamina; fill.color = if (w.stamina < .3f) RED else GREEN; c.drawRoundRect(box, 9f, 9f, fill)
        }
    }

    private fun sparks(c: Canvas) {
        bits.forEach { b ->
            val a = 1 - b.t / b.life
            if (b.kind == 1) { line.color = 0xFF57A8FF.toInt(); line.strokeWidth = 7f; c.drawLine(b.x, b.y, b.x - 3, b.y + 22, line) }
            else art.draw(c, "star_1", b.x, b.y, b.size / 34f, rot = b.t * 260, alpha = a)
        }
        pops.forEach { p ->
            val g = min(1f, p.t * 9)
            text(c, p.text, p.x.coerceIn(130f, vw - 130), p.y - p.t * 70, p.size * (.5f + .5f * g), p.color, outline = WHITE)
        }
    }

    private fun hud(c: Canvas, w: World) {
        for (i in 0..2) art.draw(c, if (w.hearts > i) "heart_1" else "heart_0", edge + 36 + i * 76f, 64f, if (w.hearts == 1 && i == 0) .72f + sin(t * 8) * .07f else .72f)
        text(c, "${w.score}", cx, 72f, 56f, WHITE, outline = INK)
        if (w.combo >= 3) text(c, "x${w.multiplier}  liền ${w.combo}", cx, 116f, 32f, YELLOW, outline = INK)
        button(c, "Tạm dừng", vw - edge - 44, 62f, 84f, 84f, CREAM, "") { release(); screen = Screen.PAUSE }
        fill.color = BROWN; c.drawRoundRect(vw - edge - 62, 42f, vw - edge - 50, 82f, 4f, 4f, fill); c.drawRoundRect(vw - edge - 38, 42f, vw - edge - 26, 82f, 4f, 4f, fill)
        // Thanh năng lượng
        val l = edge; val full = w.energy >= 100
        box.set(l, 116f, l + 224, 146f); fill.color = 0x77000000; c.drawRoundRect(box, 15f, 15f, fill)
        box.right = l + max(30f, 224 * w.energy / 100); fill.color = if (full && (t * 6).toInt() % 2 == 0) YELLOW else ORANGE; if (w.energy > 1) c.drawRoundRect(box, 15f, 15f, fill)
        box.right = l + 224; line.color = INK; line.strokeWidth = 5f; c.drawRoundRect(box, 15f, 15f, line)
        // Nút gợi ý hai bên
        if (w.result == 0) for (s in intArrayOf(-1, 1)) {
            val held = s in touches.values
            fill.color = if (held) 0x99FFC93C.toInt() else 0x44FFFFFF
            val x = if (s < 0) edge + 74 else vw - edge - 74
            c.drawCircle(x, 600f, 80f, fill)
            art.draw(c, "thumb", x + s * 2f, 612f, if (s < 0) -1.45f else 1.45f, 1.45f, alpha = if (held) 1f else .75f)
        }
        if (full && w.roaring <= 0 && w.result == 0) {
            val k = 1 + sin(t * 9) * .05f
            button(c, "Mặt ngầu", cx, 205f, 150f * k, 150f * k, RED, "") { w.roar() }
            art.draw(c, "head_roar", cx, 205f + 262 * .5f * k, .5f * k)
        }
        if (w.teach != 0) teach(c, w.teach)
        if (bannerT > 0) text(c, banner, cx, 300f, 66f * min(1f, (1.9f - bannerT) * 6).coerceAtLeast(.4f), YELLOW, outline = INK)
    }

    private fun teach(c: Canvas, n: Int) {
        val b = abs(sin(t * 5)) * 26
        val s = when (n) {
            1, 2 -> "Chạm để Like!"; 3 -> "Giữ cả hai bên!"; else -> "Chạm Mặt Ngầu!"
        }
        panel(c, cx - 250, 236f, 500f, 92f)
        text(c, s, cx, 299f, 50f, RED)
        if (n == 1 || n == 3) art.draw(c, "hand", edge + 100, 560f - b, 1.25f)
        if (n == 2 || n == 3) art.draw(c, "hand", vw - edge - 100, 560f - b, -1.25f, 1.25f)
        if (n == 4) art.draw(c, "hand", cx + 110, 200f + b, 1.1f)
    }

    private fun paused(c: Canvas) {
        veil(c, 0x88000000.toInt())
        panel(c, cx - 260, 110f, 520f, 490f)
        text(c, "Tạm dừng", cx, 200f, 64f)
        button(c, "Chơi tiếp", cx, 295f, 400f, 100f, GREEN) { screen = Screen.PLAY; last = 0 }
        button(c, "Chơi lại", cx, 410f, 400f, 88f, BLUE) { start(mode, level) }
        button(c, "Thoát", cx, 520f, 400f, 88f, YELLOW) { leave() }
    }

    private fun result(c: Canvas) {
        val w = world ?: return
        val win = w.result == 1
        veil(c, 0x77000000)
        panel(c, cx - 380, 70f, 760f, 570f)
        text(c, if (win) cheerText else if (mode == 1) "Giỏi lắm nhóc ơi!" else cheerText, cx, 160f, 58f, if (win) BLUE else ORANGE)
        art.draw(c, if (win || newBest) "head_grin" else "head_focus", cx - 240, 560f, .82f, .82f, sin(t * 4) * 4)
        if (mode == 0 && win) for (i in 0..2) {
            val g = ((t - .3f - i * .3f) * 5).coerceIn(0f, 1f)
            art.draw(c, "star_0", cx + 40 + i * 118f, 245f, 1.45f)
            if (w.rating > i) art.draw(c, "star_1", cx + 40 + i * 118f, 245f, 1.45f * g, rot = (1 - g) * 180)
        }
        val y = if (mode == 0 && win) 350f else 260f
        text(c, "${w.score} điểm", cx + 150, y, 54f)
        if (newBest) text(c, "Kỷ lục mới!", cx + 150, y - 60, 40f, RED)
        art.draw(c, "star_1", cx + 92, y + 48, .8f); text(c, "+${w.stars}", cx + 175, y + 64, 44f, ORANGE)
        if (w.bestCombo >= 5) text(c, "Liên hoàn ${w.bestCombo}", cx + 150, y + 116, 34f, GREEN)
        if (win && level < Levels.COUNT - 1) button(c, "Màn tiếp", cx + 150, 510f, 340f, 92f, GREEN) { start(0, level + 1) }
        else button(c, "Chơi lại ngay", cx + 150, 510f, 340f, 92f, GREEN, size = 42f) { start(mode, level) }
        button(c, if (mode == 0) "Bản đồ" else "Về nhà", cx + 150, 600f, 260f, 64f, YELLOW, size = 32f) { leave() }
    }

    private fun resting(c: Canvas) {
        art.background(c, "bg4", cx); veil(c, 0xAA20264A.toInt())
        art.draw(c, "head_sleepy", cx - 260, 620f + sin(t * 1.5f) * 8, 1.35f, 1.35f, sin(t) * 3)
        text(c, "Nghỉ mắt nhé!", cx + 200, 230f, 72f, YELLOW, outline = INK)
        wrap(c, "Nhóc chơi 15 phút rồi. Nhìn ra xa, chớp mắt và uống ngụm nước nào.", cx + 200, 310f, 38f, 560f, WHITE)
        if (restLeft > 0) text(c, "${restLeft.toInt() + 1}", cx + 200, 580f, 110f, WHITE)
        else button(c, "Chơi tiếp", cx + 200, 540f, 340f, 100f, GREEN) { save.playSeconds = 0f; screen = behind }
    }

    private fun ending(c: Canvas) {
        art.background(c, "bg4", cx)
        art.draw(c, "boss_1", cx, 330f + sin(t * 3) * 8, .95f)
        listOf("dep" to -520f, "meo" to -370f, "ga" to 360f, "binh" to 530f).forEachIndexed { i, (n, dx) ->
            art.draw(c, "${n}_1", cx + dx, GROUND - abs(sin(t * 5 + i)) * 30, .95f)
        }
        art.draw(c, "xe_1", cx - 215, GROUND - abs(sin(t * 4)) * 16, .62f)
        art.kid(c, cx, GROUND + 10 - abs(sin(t * 6)) * 24, .72f, "roar", "grin", wear)
        sparks(c)
        text(c, "Cả phố núi cười ra mưa!", cx, 80f, 64f, YELLOW, outline = INK)
        if (t > 2) button(c, "Về bản đồ", vw - edge - 150, 650f, 270f, 80f, GREEN, size = 36f) { leave() }
    }
}
