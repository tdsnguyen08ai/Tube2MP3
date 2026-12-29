package vn.tds.tube2mp3

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels

class MainActivity : ComponentActivity() {
    private val model: MainViewModel by viewModels()
    private val player: PlayerModel by viewModels()
    private val search: SearchModel by viewModels()
    private val watch: WatchModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) receive(intent)
        setContent { AppTheme { MainScreen(model, player, search, watch) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == Intent.ACTION_SEND) watch.close()
        receive(intent)
    }

    override fun onResume() {
        super.onResume()
        model.refresh()
        Sync.ifStale()
    }

    private fun receive(intent: Intent?) {
        if (intent == null || intent.action != Intent.ACTION_SEND) return
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        intent.getStringExtra(Intent.EXTRA_TEXT)?.let(model::shared)
    }
}
