package com.omer.iptv

import android.app.PictureInPictureParams
import android.content.SharedPreferences
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL

data class Ch(val name: String, val url: String, val group: String, val radio: Boolean = false)

class MainActivity : AppCompatActivity() {
    // Ana liste: her açılışta buradan indirilir
    private val m3uUrl = "https://raw.githubusercontent.com/omerbaki13-cell/ip/refs/heads/main/boncuk.m3u"

    private val all = ArrayList<Ch>()
    private val shown = ArrayList<Ch>()
    private val labels = ArrayList<String>()
    private var tab = "ALL"
    private var query = ""
    private var cur: Ch? = null
    private var resize = 0

    private lateinit var prefs: SharedPreferences
    private lateinit var panel: LinearLayout
    private lateinit var tabs: LinearLayout
    private lateinit var list: ListView
    private lateinit var adapter: ArrayAdapter<String>
    private lateinit var playerView: PlayerView
    private lateinit var player: ExoPlayer

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        prefs = getSharedPreferences("iptv", MODE_PRIVATE)

        val ds = DefaultHttpDataSource.Factory()
            .setUserAgent("Mozilla/5.0")
            .setAllowCrossProtocolRedirects(true)
        player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(ds))
            .build()
        player.setWakeMode(C.WAKE_MODE_NETWORK)
        player.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                Toast.makeText(this@MainActivity, "Oynatılamadı: " + cur?.name, Toast.LENGTH_SHORT).show()
            }
        })

        playerView = PlayerView(this)
        playerView.useController = false
        playerView.player = player

        tabs = LinearLayout(this)
        val sc = HorizontalScrollView(this)
        sc.addView(tabs)

        val search = EditText(this)
        search.hint = "Ara..."
        search.setSingleLine()
        search.setTextColor(Color.WHITE)
        search.setHintTextColor(Color.GRAY)
        search.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) { query = s.toString(); refresh() }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })

        adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, labels)
        list = ListView(this)
        list.adapter = adapter
        list.setOnItemClickListener { _, _, i, _ -> play(shown[i]) }
        // Uzun bas (kumandada OK'a uzun bas) = favori ekle/çıkar
        list.setOnItemLongClickListener { _, _, i, _ -> toggleFav(shown[i]); true }

        panel = LinearLayout(this)
        panel.orientation = LinearLayout.VERTICAL
        panel.setBackgroundColor(Color.argb(215, 0, 0, 0))
        panel.addView(sc)
        panel.addView(search)
        panel.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        val root = FrameLayout(this)
        root.setBackgroundColor(Color.BLACK)
        root.addView(playerView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        val w = (400 * resources.displayMetrics.density).toInt()
        root.addView(panel, FrameLayout.LayoutParams(w, ViewGroup.LayoutParams.MATCH_PARENT))
        setContentView(root)
        list.requestFocus()

        rebuildTabs()
        loadList()
    }

    private fun favs(): HashSet<String> = HashSet(prefs.getStringSet("fav", emptySet()) ?: emptySet())

    private fun toggleFav(c: Ch) {
        val s = favs()
        if (!s.remove(c.url)) s.add(c.url)
        prefs.edit().putStringSet("fav", s).apply()
        refresh()
    }

    private fun refresh() {
        val fav = favs()
        shown.clear()
        shown.addAll(all.filter { c ->
            val inTab = when (tab) {
                "FAV" -> c.url in fav
                "ALL" -> !c.radio
                "RADYO" -> c.radio
                else -> !c.radio && c.group == tab
            }
            inTab && c.name.contains(query, ignoreCase = true)
        })
        labels.clear()
        labels.addAll(shown.map { (if (it.url in fav) "★ " else "") + it.name })
        adapter.notifyDataSetChanged()
    }

    private fun rebuildTabs() {
        tabs.removeAllViews()
        fun add(label: String, onClick: () -> Unit) {
            val b = Button(this)
            b.text = label
            b.setOnClickListener { onClick() }
            tabs.addView(b)
        }
        add("★ Favoriler") { tab = "FAV"; refresh() }
        add("Tümü") { tab = "ALL"; refresh() }
        all.filter { !it.radio }.map { it.group }.filter { it.isNotBlank() }.distinct()
            .forEach { g -> add(g) { tab = g; refresh() } }
        add("Radyo") { tab = "RADYO"; refresh() }
        add("+ Liste") { addListDialog() }
        add("Yenile") { loadList() }
        add("En/Boy") { toggleResize() }
    }

    private fun toggleResize() {
        val modes = intArrayOf(AspectRatioFrameLayout.RESIZE_MODE_FIT, AspectRatioFrameLayout.RESIZE_MODE_ZOOM, AspectRatioFrameLayout.RESIZE_MODE_FILL)
        val names = arrayOf("Sığdır", "Yakınlaştır", "Doldur")
        resize = (resize + 1) % 3
        playerView.resizeMode = modes[resize]
        Toast.makeText(this, names[resize], Toast.LENGTH_SHORT).show()
    }

    private fun addListDialog() {
        val et = EditText(this)
        et.hint = "https://.../liste.m3u"
        AlertDialog.Builder(this)
            .setTitle("Liste ekle (URL)")
            .setView(et)
            .setPositiveButton("Ekle") { _, _ ->
                val u = et.text.toString().trim()
                if (u.startsWith("http")) {
                    val s = HashSet(prefs.getStringSet("lists", emptySet()) ?: emptySet())
                    s.add(u)
                    prefs.edit().putStringSet("lists", s).apply()
                    loadList()
                }
            }
            .setNeutralButton("Eklenenleri sil") { _, _ ->
                prefs.edit().remove("lists").apply()
                loadList()
            }
            .setNegativeButton("İptal", null)
            .show()
    }

    private fun fetch(u: String, isMain: Boolean): String? {
        return try {
            val c = URL(u).openConnection() as HttpURLConnection
            c.connectTimeout = 10000
            c.readTimeout = 15000
            val t = c.inputStream.bufferedReader().readText()
            if (isMain) openFileOutput("cache.m3u", MODE_PRIVATE).use { it.write(t.toByteArray()) }
            t
        } catch (e: Exception) {
            if (isMain) {
                try { openFileInput("cache.m3u").bufferedReader().readText() } catch (e2: Exception) { null }
            } else {
                null
            }
        }
    }

    private fun parse(text: String): List<Ch> {
        val out = ArrayList<Ch>()
        val re = Regex("group-title=\"([^\"]*)\"")
        var name: String? = null
        var group = ""
        for (raw in text.lineSequence()) {
            val l = raw.trim()
            if (l.startsWith("#EXTINF")) {
                name = l.substringAfterLast(",").trim()
                group = re.find(l)?.groupValues?.get(1) ?: ""
            } else if (l.isNotEmpty() && !l.startsWith("#")) {
                out.add(Ch(name ?: l, l, group))
                name = null
                group = ""
            }
        }
        return out
    }

    private fun radios(): List<Ch> = try {
        val arr = JSONArray(assets.open("default_radio.json").bufferedReader().readText())
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.getJSONObject(i)
            val u = o.opt("url")
            val url = if (u is JSONArray) u.optString(0) else (u?.toString() ?: "")
            if (url.isBlank()) null else Ch(o.optString("name"), url, o.optString("group"), true)
        }
    } catch (e: Exception) {
        emptyList()
    }

    private fun loadList() {
        Thread {
            val items = ArrayList<Ch>()
            val main = fetch("$m3uUrl?t=${System.currentTimeMillis()}", true)
            if (main != null) items.addAll(parse(main))
            var failed = 0
            for (u in prefs.getStringSet("lists", emptySet()) ?: emptySet()) {
                val t = fetch(u, false)
                if (t != null) items.addAll(parse(t)) else failed++
            }
            items.addAll(radios())
            runOnUiThread {
                all.clear()
                all.addAll(items)
                rebuildTabs()
                refresh()
                val msg = when {
                    main == null -> "Liste yüklenemedi"
                    failed > 0 -> "$failed liste yenilenemedi"
                    else -> "Liste yenilendi"
                }
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
            }
        }.start()
    }

    private fun play(c: Ch) {
        cur = c
        player.setMediaItem(MediaItem.fromUri(c.url))
        player.prepare()
        player.play()
        if (!c.radio) panel.visibility = View.GONE
    }

    private fun step(d: Int) {
        val i = shown.indexOf(cur)
        if (i >= 0 && shown.isNotEmpty()) {
            val n = (i + d + shown.size) % shown.size
            play(shown[n])
            Toast.makeText(this, shown[n].name, Toast.LENGTH_SHORT).show()
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (panel.visibility != View.VISIBLE) {
            when (keyCode) {
                KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_CHANNEL_UP -> { step(-1); return true }
                KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_CHANNEL_DOWN -> { step(1); return true }
                KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MENU,
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                    panel.visibility = View.VISIBLE
                    list.setSelection(maxOf(0, shown.indexOf(cur)))
                    list.requestFocus()
                    return true
                }
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT >= 26 && player.isPlaying && cur?.radio == false) {
            enterPictureInPictureMode(PictureInPictureParams.Builder().build())
        }
    }

    override fun onStop() {
        super.onStop()
        val pip = Build.VERSION.SDK_INT >= 24 && isInPictureInPictureMode
        // Radyo arka planda çalmaya devam eder
        if (cur?.radio != true && !pip) player.pause()
    }

    override fun onDestroy() {
        super.onDestroy()
        player.release()
    }
}
