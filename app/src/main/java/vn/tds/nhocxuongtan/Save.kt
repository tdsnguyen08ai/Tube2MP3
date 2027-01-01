package vn.tds.nhocxuongtan

import android.content.Context

enum class Item(val sprite: String, val label: String, val price: Int) {
    NONLA("acc_nonla", "Nón lá", 120), KINH("acc_kinh", "Kính mát", 300), KHAN("acc_khan", "Khăn choàng", 600)
}

/** Tiến trình chơi, chỉ nằm trên máy. */
class Save(context: Context) {
    private val p = context.getSharedPreferences("save", Context.MODE_PRIVATE)
    private fun put(key: String, v: Int) = p.edit().putInt(key, v).apply()

    fun rating(level: Int) = p.getInt("r$level", 0)
    fun setRating(level: Int, v: Int) { if (v > rating(level)) put("r$level", v) }
    fun open(level: Int) = level == 0 || rating(level - 1) > 0
    val nextLevel get() = (0 until Levels.COUNT).firstOrNull { rating(it) == 0 } ?: (Levels.COUNT - 1)
    var wallet get() = p.getInt("wallet", 0); set(v) = put("wallet", v)
    var best get() = p.getInt("best", 0); set(v) = put("best", v)
    var diff get() = Diff.entries[p.getInt("diff", 0)]; set(v) = put("diff", v.ordinal)
    var music get() = p.getInt("music", 1) == 1; set(v) = put("music", if (v) 1 else 0)
    var sound get() = p.getInt("sound", 1) == 1; set(v) = put("sound", if (v) 1 else 0)
    var shake get() = p.getInt("shake", 1) == 1; set(v) = put("shake", if (v) 1 else 0)
    var learned get() = p.getInt("learned", 0) == 1; set(v) = put("learned", if (v) 1 else 0)
    fun owns(i: Item) = p.getInt("own${i.name}", 0) == 1
    fun buy(i: Item) { if (!owns(i) && wallet >= i.price) { wallet -= i.price; put("own${i.name}", 1); put("wear${i.name}", 1) } }
    fun wears(i: Item) = owns(i) && p.getInt("wear${i.name}", 0) == 1
    fun toggle(i: Item) = put("wear${i.name}", if (wears(i)) 0 else 1)
    fun met(k: Kind) = p.getInt("met${k.name}", 0)
    fun addMet(k: Kind, n: Int) = put("met${k.name}", met(k) + n)
    /** Số giây đã chơi liên tục và lúc nghỉ gần nhất, để nhắc nghỉ mắt cả khi tắt mở lại game. */
    var playSeconds get() = p.getFloat("played", 0f); set(v) = p.edit().putFloat("played", v).apply()
    var lastSeen get() = p.getLong("seen", 0); set(v) = p.edit().putLong("seen", v).apply()
}
