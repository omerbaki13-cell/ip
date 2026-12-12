package com.omer.iptv

import android.graphics.Color
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.ArrayAdapter
import android.widget.FrameLayout
import android.widget.ListView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import java.net.HttpURLConnection
import java.net.URL

class MainActivity : AppCompatActivity() {
    // Liste linki: her açılışta buradan indirilir
    private val m3uUrl = "https://raw.githubusercontent.com/omerbaki13-cell/ip/refs/heads/main/boncuk.m3u"

    private lateinit var list: ListView
    private lateinit var playerView: PlayerView
    private lateinit var player: ExoPlayer
    private lateinit var adapter: ArrayAdapter<String>
    private val names = ArrayList<String>()
    private val urls = ArrayList<String>()
    private var current = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val ds = DefaultHttpDataSource.Factory()
            .setUserAgent("Mozilla/5.0")
            .setAllowCrossProtocolRedirects(true)
        player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(ds))
            .build()
        player.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                Toast.makeText(this@MainActivity, "Oynatılamadı: " + names.getOrNull(current), Toast.LENGTH_SHORT).show()
            }
        })

        playerView = PlayerView(this)
        playerView.useController = false
        playerView.player = player

        adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, names)
        list = ListView(this)
        list.adapter = adapter
        list.setBackgroundColor(Color.argb(215, 0, 0, 0))
        list.setOnItemClickListener { _, _, i, _ -> play(i) }

        val root = FrameLayout(this)
        root.setBackgroundColor(Color.BLACK)
        root.addView(playerView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        val w = (340 * resources.displayMetrics.density).toInt()
        root.addView(list, FrameLayout.LayoutParams(w, ViewGroup.LayoutParams.MATCH_PARENT))
        setContentView(root)
        list.requestFocus()

        loadList()
    }

    private fun loadList() {
        Thread {
            var text: String? = null
            try {
                val c = URL("$m3uUrl?t=${System.currentTimeMillis()}").openConnection() as HttpURLConnection
                c.connectTimeout = 10000
                c.readTimeout = 15000
                text = c.inputStream.bufferedReader().readText()
                openFileOutput("cache.m3u", MODE_PRIVATE).use { it.write(text!!.toByteArray()) }
            } catch (e: Exception) {
                try { text = openFileInput("cache.m3u").bufferedReader().readText() } catch (_: Exception) {}
            }
            val n = ArrayList<String>()
            val u = ArrayList<String>()
            var name: String? = null
            text?.lineSequence()?.forEach { raw ->
                val l = raw.trim()
                if (l.startsWith("#EXTINF")) {
                    name = l.substringAfterLast(",").trim()
                } else if (l.isNotEmpty() && !l.startsWith("#")) {
                    n.add(name ?: l)
                    u.add(l)
                    name = null
                }
            }
            runOnUiThread {
                if (n.isEmpty()) {
                    Toast.makeText(this, "Liste yüklenemedi", Toast.LENGTH_LONG).show()
                } else {
                    names.clear(); names.addAll(n)
                    urls.clear(); urls.addAll(u)
                    adapter.notifyDataSetChanged()
                }
            }
        }.start()
    }

    private fun play(i: Int) {
        current = i
        player.setMediaItem(MediaItem.fromUri(urls[i]))
        player.prepare()
        player.play()
        list.visibility = View.GONE
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (list.visibility != View.VISIBLE && (keyCode == KeyEvent.KEYCODE_BACK ||
                    keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_MENU ||
                    keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER)) {
            list.visibility = View.VISIBLE
            list.setSelection(current)
            list.requestFocus()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onStop() { super.onStop(); player.pause() }
    override fun onDestroy() { super.onDestroy(); player.release() }
}
