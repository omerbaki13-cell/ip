package com.omer.iptv

import android.app.PictureInPictureParams
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextClock
import android.widget.TextView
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
    private val m3uUrl = "https://raw.githubusercontent.com/omerbaki13-cell/ip/refs/heads/main/boncuk.m3u"

    private val all = ArrayList<Ch>()
    private val shown = ArrayList<Ch>()
    private var favSet = HashSet<String>()
    private val tabBtns = LinkedHashMap<String, Button>()
    private var tab = "ALL"
    private var query = ""
    private var cur: Ch? = null
    private var resize = 0
    private val handler = Handler(Looper.getMainLooper())

    private lateinit var prefs: SharedPreferences
    private lateinit var panel: LinearLayout
    private lateinit var tabs: LinearLayout
    private lateinit var list: ListView
    private lateinit var banner: LinearLayout
    private lateinit var bannerName: TextView
    private lateinit var bannerSub: TextView
    private lateinit var playerView: PlayerView
    private lateinit var player: ExoPlayer

    private val rows = object : BaseAdapter() {
        override fun getCount() = shown.size
        override fun getItem(position: Int): Any = shown[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View = row(shown[position])
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun rounded(color: String, r: Int): GradientDrawable {
        val g = GradientDrawable()
        g.setColor(Color.parseColor(color))
        g.cornerRadius = dp(r).toFloat()
        return g
    }

    private fun lp(): LinearLayout.LayoutParams {
        val p = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        p.setMargins(dp(4), dp(4), dp(4), dp(4))
        return p
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        prefs = getSharedPreferences("iptv", MODE_PRIVATE)

        val ds = DefaultHttpDataSource.Factory().setUserAgent("Mozilla/5.0").setAllowCrossProtocolRedirects(true)
        player = ExoPlayer.Builder(this).setMediaSourceFactory(DefaultMediaSourceFactory(ds)).build()
        player.setWakeMode(C.WAKE_MODE_NETWORK)
        player.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                Toast.makeText(this@MainActivity, "Oynatılamadı: " + cur?.name, Toast.LENGTH_SHORT).show()
            }
        })

        playerView = PlayerView(this)
        playerView.useController = false
        playerView.player = player

        // Yan panel: başlık, kategori çipleri, arama, kanal listesi
        val title = TextView(this)
        title.text = "Kendi IPTV"
        title.textSize = 20f
        title.typeface = Typeface.DEFAULT_BOLD
        title.setTextColor(Color.parseColor("#E0B862"))
        title.setPadding(dp(16), dp(14), dp(16), dp(4))

        tabs = LinearLayout(this)
        val sc = HorizontalScrollView(this)
        sc.isHorizontalScrollBarEnabled = false
        sc.addView(tabs)

        val search = EditText(this)
        search.hint = "Kanal ara..."
        search.setSingleLine()
        search.textSize = 14f
        search.setTextColor(Color.WHITE)
        search.setHintTextColor(Color.parseColor("#8FA3BF"))
        search.background = rounded("#1B3A63", 12)
        search.setPadding(dp(14), dp(10), dp(14), dp(10))
        search.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) { query = s.toString(); refresh() }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
        val sp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        sp.setMargins(dp(12), dp(4), dp(12), dp(8))

        list = ListView(this)
        list.adapter = rows
        list.divider = null
        list.dividerHeight = 0
        list.selector = rounded("#254A78", 12)
        list.setPadding(dp(8), 0, dp(8), dp(8))
        list.clipToPadding = false
        list.setOnItemClickListener { _, _, i, _ -> play(shown[i]) }
        list.setOnItemLongClickListener { _, _, i, _ -> toggleFav(shown[i]); true }

        panel = LinearLayout(this)
        panel.orientation = LinearLayout.VERTICAL
        val bg = GradientDrawable()
        bg.setColor(Color.parseColor("#E6000000"))
        val r = dp(16).toFloat()
        bg.cornerRadii = floatArrayOf(0f, 0f, r, r, r, r, 0f, 0f)
        panel.background = bg
        panel.addView(title)
        panel.addView(sc)
        panel.addView(search, sp)
        panel.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        // Sağ üst saat
        val clock = TextClock(this)
        clock.format24Hour = "HH:mm"
        clock.format12Hour = "HH:mm"
        clock.textSize = 30f
        clock.typeface = Typeface.DEFAULT_BOLD
        clock.setTextColor(Color.WHITE)
        clock.setShadowLayer(8f, 0f, 2f, Color.BLACK)

        // Kanal bilgi kartı (kanal değişince birkaç saniye görünür)
        bannerName = TextView(this)
        bannerName.textSize = 22f
        bannerName.typeface = Typeface.DEFAULT_BOLD
        bannerName.setTextColor(Color.WHITE)
        bannerSub = TextView(this)
        bannerSub.textSize = 12f
        bannerSub.setTextColor(Color.parseColor("#9FB3CC"))
        banner = LinearLayout(this)
        banner.orientation = LinearLayout.VERTICAL
        banner.background = rounded("#B3000000", 16)
        banner.setPadding(dp(20), dp(12), dp(20), dp(12))
        banner.visibility = View.GONE
        banner.addView(bannerName)
        banner.addView(bannerSub)

        val root = FrameLayout(this)
        root.setBackgroundColor(Color.BLACK)
        val mp = ViewGroup.LayoutParams.MATCH_PARENT
        root.addView(playerView, FrameLayout.LayoutParams(mp, mp))
        val cp = FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END)
        cp.setMargins(0, dp(16), dp(24), 0)
        root.addView(clock, cp)
        val bp = FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.START)
        bp.setMargins(dp(32), 0, 0, dp(40))
        root.addView(banner, bp)
        root.addView(panel, FrameLayout.LayoutParams(dp(420), mp))
        setContentView(root)
        list.requestFocus()

        rebuildTabs()
        loadList()
    }

    private fun row(c: Ch): View {
        val r = LinearLayout(this)
        r.gravity = Gravity.CENTER_VERTICAL
        r.setPadding(dp(10), dp(8), dp(10), dp(8))
        val badge = TextView(this)
        badge.text = c.name.take(1).uppercase()
        badge.gravity = Gravity.CENTER
        badge.textSize = 16f
        badge.typeface = Typeface.DEFAULT_BOLD
        badge.setTextColor(Color.WHITE)
        badge.background = rounded("#1B3A63", 12)
        r.addView(badge, LinearLayout.LayoutParams(dp(40), dp(40)))
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(12), 0, dp(8), 0)
        val n = TextView(this)
        n.text = c.name
        n.textSize = 14f
        n.setTextColor(Color.WHITE)
        n.isSingleLine = true
        n.ellipsize = TextUtils.TruncateAt.END
        val g = TextView(this)
        g.text = if (c.radio) "Radyo" else c.group
        g.textSize = 11f
        g.setTextColor(Color.parseColor("#9FB3CC"))
        g.isSingleLine = true
        col.addView(n)
        col.addView(g)
        r.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (c.url in favSet) {
            val s = TextView(this)
            s.text = "★"
            s.textSize = 16f
            s.setTextColor(Color.parseColor("#FFC107"))
            r.addView(s)
        }
        return r
    }

    private fun chipBg(sel: Boolean): StateListDrawable {
        fun shape(fill: String, stroke: String, w: Int): GradientDrawable {
            val g = rounded(fill, 12)
            g.setStroke(dp(w), Color.parseColor(stroke))
            return g
        }
        val st = StateListDrawable()
        st.addState(intArrayOf(android.R.attr.state_focused), shape("#254A78", "#FFFFFF", 2))
        st.addState(intArrayOf(), if (sel) shape("#2E6BB0", "#4F8FD6", 1) else shape("#1B3A63", "#2A4F80", 1))
        return st
    }

    private fun chip(label: String): Button {
        val b = Button(this)
        b.text = label
        b.isAllCaps = false
        b.textSize = 13f
        b.setTextColor(Color.WHITE)
        b.minimumHeight = 0
        b.minimumWidth = 0
        b.setPadding(dp(14), dp(8), dp(14), dp(8))
        b.background = chipBg(false)
        return b
    }

    private fun paintTabs() {
        for ((k, b) in tabBtns) b.background = chipBg(k == tab)
    }

    private fun rebuildTabs() {
        tabs.removeAllViews()
        tabBtns.clear()
        fun addTab(key: String, label: String) {
            val b = chip(label)
            b.setOnClickListener { tab = key; paintTabs(); refresh() }
            tabs.addView(b, lp())
            tabBtns[key] = b
        }
        fun addAct(label: String, f: () -> Unit) {
            val b = chip(label)
            b.setOnClickListener { f() }
            tabs.addView(b, lp())
        }
        addTab("FAV", "★ Favoriler")
        addTab("ALL", "Tümü")
        all.filter { !it.radio }.map { it.group }.filter { it.isNotBlank() }.distinct().forEach { g -> addTab(g, g) }
        addTab("RADYO", "Radyo")
        addAct("+ Liste") { addListDialog() }
        addAct("Yenile") { loadList() }
        addAct("En/Boy") { toggleResize() }
        paintTabs()
    }

    private fun favs(): HashSet<String> = HashSet(prefs.getStringSet("fav", emptySet()) ?: emptySet())

    private fun toggleFav(c: Ch) {
        val s = favs()
        if (!s.remove(c.url)) s.add(c.url)
        prefs.edit().putStringSet("fav", s).apply()
        refresh()
    }

    private fun refresh() {
        favSet = favs()
        shown.clear()
        shown.addAll(all.filter { c ->
            val inTab = when (tab) {
                "FAV" -> c.url in favSet
                "ALL" -> !c.radio
                "RADYO" -> c.radio
                else -> !c.radio && c.group == tab
            }
            inTab && c.name.contains(query, ignoreCase = true)
        })
        rows.notifyDataSetChanged()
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

    private fun showBanner(c: Ch) {
        bannerName.text = c.name
        bannerSub.text = if (c.radio) "Radyo" else c.group
        banner.visibility = View.VISIBLE
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({ banner.visibility = View.GONE }, 3500)
    }

    private fun play(c: Ch) {
        cur = c
        player.setMediaItem(MediaItem.fromUri(c.url))
        player.prepare()
        player.play()
        if (!c.radio) panel.visibility = View.GONE
        showBanner(c)
    }

    private fun step(d: Int) {
        val i = shown.indexOf(cur)
        if (i >= 0 && shown.isNotEmpty()) play(shown[(i + d + shown.size) % shown.size])
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (panel.visibility != View.VISIBLE) {
            when (keyCode) {
                KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_CHANNEL_UP -> { step(-1); return true }
                KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_CHANNEL_DOWN -> { step(1); return true }
                KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MENU,
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                    panel.visibility = View.VISIBLE
                    banner.visibility = View.GONE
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
        if (cur?.radio != true && !pip) player.pause()
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacksAndMessages(null)
        player.release()
    }
}
