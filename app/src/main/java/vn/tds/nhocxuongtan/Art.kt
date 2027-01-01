package vn.tds.nhocxuongtan

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import org.json.JSONObject

/** Nạp hình đã vẽ sẵn và ghép thành nhân vật. Tọa độ hình lấy gốc ở chân nhân vật. */
class Art(private val context: Context) {
    private class Sprite(val bmp: Bitmap, val x: Float, val y: Float, val w: Float, val h: Float)
    private val map: Map<String, Sprite>
    val font: Typeface = Typeface.createFromAsset(context.assets, "baloo.ttf")
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private var bgName = ""
    private var bg: Bitmap? = null

    init {
        val json = JSONObject(context.assets.open("sprites.json").bufferedReader().use { it.readText() })
        map = json.keys().asSequence().associateWith { k ->
            val a = json.getJSONArray(k)
            Sprite(load(k), a.getDouble(0).toFloat(), a.getDouble(1).toFloat(), a.getDouble(2).toFloat(), a.getDouble(3).toFloat())
        }
    }

    private fun load(name: String) = context.assets.open("img/$name.webp").use { BitmapFactory.decodeStream(it)!! }

    /** Nền rộng 1800, tâm trùng với nhóc nên máy dài hay ngắn đều vừa. */
    fun background(c: Canvas, name: String, cx: Float) {
        if (bgName != name) { bg = load(name); bgName = name }
        rect.set(cx - 900, 0f, cx + 900, 720f)
        paint.alpha = 255
        bg?.let { c.drawBitmap(it, null, rect, paint) }
    }

    fun draw(c: Canvas, name: String, x: Float, y: Float, sx: Float = 1f, sy: Float = sx, rot: Float = 0f, alpha: Float = 1f) {
        val s = map[name] ?: return
        c.save()
        c.translate(x, y); if (rot != 0f) c.rotate(rot); c.scale(sx, sy)
        rect.set(s.x, s.y, s.x + s.w, s.y + s.h)
        paint.alpha = (alpha * 255).toInt().coerceIn(0, 255)
        c.drawBitmap(s.bmp, null, rect, paint)
        c.restore()
    }

    fun kid(
        c: Canvas, x: Float, y: Float, k: Float, pose: String, face: String, wear: List<Item>,
        squash: Float = 0f, tilt: Float = 0f, bob: Float = 0f
    ) {
        val low = when (pose) { "roar" -> 10f; "stand" -> -22f; else -> 0f }
        c.save()
        c.translate(x, y); c.scale(k * (1 + squash * .5f), k * (1 - squash))
        draw(c, "body_$pose", 0f, 0f)
        c.translate(0f, low + bob)
        if (Item.KHAN in wear) draw(c, Item.KHAN.sprite, 0f, -bob)
        c.rotate(tilt, 0f, -160f)
        draw(c, "head_$face", 0f, 0f)
        if (Item.KINH in wear) draw(c, Item.KINH.sprite, 0f, 0f)
        if (Item.NONLA in wear) draw(c, Item.NONLA.sprite, 0f, 0f)
        c.restore()
    }
}
