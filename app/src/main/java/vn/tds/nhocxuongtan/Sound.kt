package vn.tds.nhocxuongtan

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.SoundPool

class Sound(private val context: Context, private val save: Save) {
    private val names = listOf(
        "like", "perfect", "miss", "stomp", "block", "roar", "giggle", "hurt", "win", "lose", "tap", "star", "rev", "ready"
    )
    private val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
    private val pool = SoundPool.Builder().setMaxStreams(8).setAudioAttributes(attrs).build()
    private val ids = names.associateWith { n -> context.assets.openFd("snd/$n.ogg").use { pool.load(it, 1) } }
    private var player: MediaPlayer? = null
    private var track: String? = null
    private var active = false

    fun play(name: String, rate: Float = 1f, volume: Float = 1f) {
        if (save.sound && active) ids[name]?.let { pool.play(it, volume, volume, 1, 0, rate.coerceIn(.5f, 2f)) }
    }

    fun music(name: String) {
        if (track == name) return
        track = name
        restart()
    }

    fun restart() {
        player?.release(); player = null
        val name = track ?: return
        if (!save.music || !active) return
        player = runCatching {
            MediaPlayer().apply {
                setAudioAttributes(attrs)
                context.assets.openFd("snd/$name.ogg").use { setDataSource(it.fileDescriptor, it.startOffset, it.length) }
                isLooping = true
                setVolume(.45f, .45f)
                prepare()
                start()
            }
        }.getOrNull()
    }

    fun quiet(low: Boolean) { runCatching { player?.setVolume(if (low) .15f else .45f, if (low) .15f else .45f) } }
    fun resume() { active = true; pool.autoResume(); restart() }
    fun pause() { active = false; pool.autoPause(); player?.release(); player = null }
    fun release() { pause(); pool.release() }
}
