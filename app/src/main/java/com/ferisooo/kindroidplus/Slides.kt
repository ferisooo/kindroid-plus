package com.ferisooo.kindroidplus

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.net.Uri
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewConfiguration
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import org.json.JSONObject
import java.util.UUID
import kotlin.math.abs

/**
 * The selfie slideshow: the Kin's selfies take turns as the chat background.
 * assets/slides.js does it on the page; this side keeps the settings, gives the page
 * a bridge to read them, and shows a small 🖼 button on chat pages that opens them.
 *
 * When Kindroid won't share the selfie list, the page asks for the gallery to be looked
 * through: a hidden copy of the chat page opens on the Kin's photo gallery behind the real
 * one, scrolls through it and keeps the selfies it shows ([gatherFrom]), at most every
 * [GATHER_EVERY_MS] per Kin.
 */
class Slides(
    private val activity: Activity,
    private val root: FrameLayout,
    private val myPictures: MyPictures,
    private val lock: Lock,
    private val look: Look,
) {

    private val prefs = activity.getSharedPreferences("slides", Context.MODE_PRIVATE)

    /** Made up each run, so no page can count on it. */
    private val bridgeName = "kp" + UUID.randomUUID().toString().replace("-", "").take(10)

    /** What the page last said: how many selfies it found, or what went wrong (JSON). */
    @Volatile private var lastReport = ""

    /** "video" or "photo" when one is kept as the chat's 📌 wallpaper (instead of the slideshow), else "". */
    @Volatile private var wallpaperKind = ""

    private val source: String by lazy { activity.assets.open("slides.js").bufferedReader().use { it.readText() } }

    /** The themes' look of Kindroid's own page (assets/look.js). Its files are asked for again after an update. */
    private val lookScript: String by lazy {
        val source = activity.assets.open("look.js").bufferedReader().use { it.readText() }
        val version = activity.packageManager.getPackageInfo(activity.packageName, 0).lastUpdateTime.toString(36)
        "(function (KP_BRIDGE, KP_VERSION) {\n$source\n})('$bridgeName', '$version');"
    }

    private fun script(mode: String) = "(function (KP_BRIDGE, KP_MODE) {\n$source\n})('$bridgeName', '$mode');"

    /** The hidden gallery page while it's looking (null otherwise), the Kin, and how many so far. */
    private var gatherer: WebView? = null
    private var gatheringKin: String? = null
    @Volatile private var gatheredSoFar = 0

    private val on get() = prefs.getBoolean(ON, true)
    private val order get() = prefs.getString(ORDER, null)?.takeIf { it in ORDERS.map { o -> o.first } } ?: "random"
    private val seconds get() = prefs.getInt(SECONDS, 10).takeIf { it in SECONDS_CHOICES } ?: 10
    private val bubbles get() = prefs.getString(BUBBLES, null)?.takeIf { it in BUBBLE_CHOICES.map { b -> b.first } } ?: "glass"
    private val showPhotos get() = prefs.getBoolean(PHOTOS, true)
    private val showVideos get() = prefs.getBoolean(VIDEOS, true)
    private val showMine get() = prefs.getBoolean(MINE, true)
    private val favoritesOnly get() = prefs.getBoolean(FAVORITES, false)
    private val smooth get() = prefs.getBoolean(SMOOTH, true)

    private inner class Bridge {
        @JavascriptInterface
        fun settings(): String = JSONObject()
            .put("on", on).put("order", order).put("seconds", seconds).put("bubbles", bubbles)
            .put("photos", showPhotos).put("videos", showVideos).put("mine", showMine).put("mineGen", myPictures.gen)
            .put("favorites", favoritesOnly).put("smooth", smooth)
            .put("barsSlim", barsSlim).put("barsClear", barsClear).put("barsHide", barsHide)
            .put("look", look.forPage())
            .toString()

        /** My pictures for the slideshow: [{url, at}]. */
        @JavascriptInterface
        fun myPictures(): String = myPictures.json()

        /** A Kindroid sheet (gallery, scene, settings) opened or closed on the page. */
        @JavascriptInterface
        fun sheet(open: Boolean) {
            activity.runOnUiThread {
                sheetOpen = open
                pageChanged(lastUrl)
            }
        }

        /** Something of Kindroid's covers the chat (a sheet, or the Kin's menu): the 🖼 button hides. */
        @JavascriptInterface
        fun cover(hide: Boolean) {
            activity.runOnUiThread {
                covered = hide
                pageChanged(lastUrl)
            }
        }

        /** "✨ Write it for me" by the Personality box of a Kin being made: its name, size and words so far. */
        @JavascriptInterface
        fun newKin(json: String) {
            val said = runCatching { JSONObject(json) }.getOrNull() ?: return
            val box = NewKin.Box(said.optString("name").take(40), said.optInt("limit"), said.optString("current").take(4000))
            activity.runOnUiThread { if (!lock.isShowing) newKin.open(box) }
        }

        /** Kindroid's video menu or the ⭐ screen: "on" (set as wallpaper), "off", or "missing" (video not found). */
        @JavascriptInterface
        fun wallpaper(what: String) {
            activity.runOnUiThread {
                when (what) {
                    "on" -> {
                        // Nothing behind the chat shows with the slideshow off.
                        if (!on) prefs.edit().putBoolean(ON, true).apply()
                        toast("📌 Set as your chat wallpaper 💕")
                    }
                    "off" -> toast("Wallpaper off: back to the slideshow")
                    "missing" -> toast("Couldn't tell which video this is. Play it, then try again")
                }
            }
        }

        @JavascriptInterface
        fun report(json: String) {
            val said = runCatching { JSONObject(json) }.getOrNull() ?: return
            val kin = said.optString("kin")
            if (said.optString("mode") == "gather") {
                gatheredSoFar = said.optInt("count")
                if (said.optBoolean("done")) activity.runOnUiThread { stopGathering(finished = kin) }
                return
            }
            lastReport = json.take(1000)
            wallpaperKind = said.optString("wallpaper")
            if (said.optBoolean("needGallery") && kin.isNotEmpty()) activity.runOnUiThread { gatherFrom(kin) }
        }
    }

    /** The page you see (the last one attached). */
    private var page: WebView? = null

    fun attach(web: WebView) {
        page = web
        web.addJavascriptInterface(Bridge(), bridgeName)
    }

    /** ✨ New Kin: the owner's own AI asks what Kin they want and writes its backstory. */
    private val newKin = NewKin(activity, look) { text, done ->
        val web = page
        if (web == null) done(false)
        else web.evaluateJavascript("window.__kpPutBackstory ? window.__kpPutBackstory(${JSONObject.quote(text)}) : false") { done(it == "true") }
    }

    /** Runs [js] on the page you see, and hands its answer (JSON) to [done]. */
    private fun onPage(js: String, done: (String?) -> Unit) {
        val web = page ?: return done(null)
        web.evaluateJavascript(js) { done(it) }
    }

    /** Starts the slideshow on a Kindroid page (it runs once per page and watches for chats itself). */
    fun inject(web: WebView) {
        web.evaluateJavascript(script("show"), null)
        web.evaluateJavascript(lookScript, null)
    }

    /**
     * Opens the Kin's photo gallery in a hidden page behind the real one (so it's drawn and
     * loads like it's on screen) and lets slides.js scroll through it. Not more often than
     * every [GATHER_EVERY_MS] for a Kin, one at a time, only while the app is on screen.
     */
    private fun gatherFrom(kin: String) {
        if (gatherer != null || activity.isFinishing) return
        if (System.currentTimeMillis() - prefs.getLong(GATHERED_AT + kin, 0) < GATHER_EVERY_MS) return
        if (!KIN_ID.matches(kin)) return
        val page = WebView(activity)
        page.setBackgroundColor(Color.BLACK)
        page.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            // No sound from a page nobody sees.
            mediaPlaybackRequiresUserGesture = true
            setSupportMultipleWindows(false)
            setGeolocationEnabled(false)
        }
        android.webkit.CookieManager.getInstance().setAcceptThirdPartyCookies(page, true)
        page.addJavascriptInterface(Bridge(), bridgeName)
        page.webViewClient = object : android.webkit.WebViewClient() {
            // It never leaves Kindroid, and never opens other apps.
            override fun shouldOverrideUrlLoading(view: WebView, request: android.webkit.WebResourceRequest): Boolean =
                !(request.url.scheme == "https" && MainActivity.isKindroid(request.url.host))

            override fun onPageCommitVisible(view: WebView, url: String) = start(view, url)

            override fun onPageFinished(view: WebView, url: String) = start(view, url)

            private fun start(view: WebView, url: String) {
                if (MainActivity.isKindroid(Uri.parse(url).host)) view.evaluateJavascript(script("gather"), null)
            }

            override fun onRenderProcessGone(view: WebView, detail: android.webkit.RenderProcessGoneDetail): Boolean {
                activity.runOnUiThread { stopGathering(finished = null) }
                return true
            }
        }
        gatherer = page
        gatheringKin = kin
        gatheredSoFar = 0
        // Behind everything: the real page covers it.
        root.addView(page, 0, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        page.loadUrl("https://kindroid.ai/v2/chat/${Uri.encode(kin)}?gallery=1&media=photo")
        root.postDelayed({ if (gatherer === page) stopGathering(finished = null) }, GATHER_LONGEST_MS)
    }

    /** Closes the hidden gallery page. [finished]: the Kin whose gallery was looked through to the end. */
    fun stopGathering(finished: String?) {
        val page = gatherer ?: return
        if (finished != null && finished == gatheringKin) {
            prefs.edit().putLong(GATHERED_AT + finished, System.currentTimeMillis()).apply()
        }
        gatherer = null
        gatheringKin = null
        root.removeView(page)
        page.destroy()
    }

    /** The round 🖼 button at the right edge. Drag it up or down; tap it for the settings. */
    val button: TextView = TextView(activity).apply {
        textSize = 20f
        gravity = Gravity.CENTER
        contentDescription = "Selfie slideshow"
        visibility = View.GONE
        setOnClickListener { openSettings() }
        setOnTouchListener(Dragger())
    }

    fun buttonParams(): FrameLayout.LayoutParams {
        val size = dp(if (look.on) 54 else 44)
        return FrameLayout.LayoutParams(size, size, Gravity.TOP or Gravity.END).apply { rightMargin = dp(if (look.on) 2 else 6) }
    }

    private val restingAlpha get() = if (look.on) 0.92f else RESTING_ALPHA

    /** The 🖼 button: the theme's round button with a picture on it, or the plain one. */
    private fun dressButton() {
        button.alpha = restingAlpha
        if (look.on) {
            button.text = ""
            button.background = LayerDrawable(arrayOf(look.disc(), look.icon("1f5bc"))).apply {
                // The disc's shadow is under it, so its middle is a little above the picture's.
                setLayerInset(1, dp(13), dp(12), dp(13), dp(15))
            }
        } else {
            button.text = "🖼"
            button.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(0xCC, 0x1E, 0x1A, 0x22))
                setStroke(dp(1), Color.argb(0x99, 0xFF, 0x6F, 0xA5))
            }
        }
        if (button.parent != null) button.layoutParams = buttonParams()
    }

    init {
        dressButton()
        look.changed += ::dressButton
        root.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> place() }
    }

    /** Whether one of Kindroid's sheets is open on the page (then the 🖼 button keeps out of its way). */
    var sheetOpen = false
        private set
    private var covered = false
    private var lastUrl: String? = null

    /** The button only shows in a Kin's chat (not group chats or other pages), and not over a sheet. */
    fun pageChanged(url: String?) {
        lastUrl = url
        button.visibility = if (isKinChat(url) && !sheetOpen && !covered) View.VISIBLE else View.GONE
    }

    /**
     * The phone's back button: the page first closes what's open on it (a sheet, the Kin's
     * menu); [otherwise] runs when there was nothing to close.
     */
    fun back(web: WebView, otherwise: () -> Unit) {
        web.evaluateJavascript("window.__kpBack ? window.__kpBack() : false") { done -> if (done != "true") otherwise() }
    }

    /** One of the app's own pop-ups opened or closed: the chat's bars stay while it's open. */
    fun hold(held: Boolean) {
        page?.evaluateJavascript("window.__kpHold && window.__kpHold($held)", null)
    }

    private fun room(): Float = (root.height - root.paddingTop - root.paddingBottom - button.height).coerceAtLeast(0).toFloat()

    private fun place() {
        button.translationY = prefs.getFloat(BUTTON_AT, 0.2f).coerceIn(0f, 1f) * room()
    }

    private inner class Dragger : View.OnTouchListener {
        private val slop = ViewConfiguration.get(activity).scaledTouchSlop
        private var downY = 0f
        private var startY = 0f
        private var dragging = false

        override fun onTouch(v: View, e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downY = e.rawY
                    startY = v.translationY
                    dragging = false
                    v.alpha = 1f
                    v.isPressed = true
                }
                MotionEvent.ACTION_MOVE -> {
                    val moved = e.rawY - downY
                    if (!dragging && abs(moved) > slop) dragging = true
                    if (dragging) v.translationY = (startY + moved).coerceIn(0f, room())
                }
                MotionEvent.ACTION_UP -> {
                    v.alpha = restingAlpha
                    v.isPressed = false
                    if (dragging) {
                        val r = room()
                        prefs.edit().putFloat(BUTTON_AT, if (r > 0) v.translationY / r else 0.2f).apply()
                    } else {
                        v.performClick()
                    }
                }
                MotionEvent.ACTION_CANCEL -> {
                    v.alpha = restingAlpha
                    v.isPressed = false
                }
            }
            return true
        }
    }

    /** Tiles of the pop-up's grid: their value line, worked out again after any change. */
    private val tileValues = mutableListOf<Pair<TextView, () -> String>>()

    private fun refreshTiles() = tileValues.forEach { (view, value) -> view.text = value() }

    /**
     * The "Kindroid+ 💕" pop-up: the slideshow and smooth video switches, the themes, then a 3 by 3 grid of same-size tiles
     * (each a title and what's chosen; a tap opens its choices), then what was found.
     */
    private fun openSettings() {
        tileValues.clear()
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            val side = if (look.on) dp(2) else dp(18)
            setPadding(side, dp(6), side, dp(4))
        }
        var dialog: AlertDialog? = null
        val close = { dialog?.dismiss() }
        box.addView(Switch(activity).apply {
            text = "Slideshow behind the chat"
            textSize = 16f
            isChecked = on
            setPadding(dp(4), 0, dp(4), dp(8))
            setOnCheckedChangeListener { _, checked -> prefs.edit().putBoolean(ON, checked).apply() }
            look.switch(this)
        })
        box.addView(Switch(activity).apply {
            text = "Smooth video motion (60 fps)"
            textSize = 15f
            isChecked = smooth
            setPadding(dp(4), 0, dp(4), dp(8))
            setOnCheckedChangeListener { _, checked -> prefs.edit().putBoolean(SMOOTH, checked).apply() }
            look.switch(this)
        })
        // The page sees a new theme within a second by itself; this pop-up opens again in it.
        box.addView(themes {
            close()
            openSettings()
        })
        val tiles = listOf(
            tile("1f3b2", "Order", { ORDERS.first { it.first == order }.third }) { v ->
                menu(v, ORDERS.map { it.second to (it.first == order) }) { prefs.edit().putString(ORDER, ORDERS[it].first).apply() }
            },
            tile("23f1", "Speed", { shortSeconds(seconds) }) { v ->
                menu(v, SECONDS_CHOICES.map { secondsLabel(it) to (it == seconds) }) { prefs.edit().putInt(SECONDS, SECONDS_CHOICES[it]).apply() }
            },
            tile("1f4ac", "Boxes", { BUBBLE_CHOICES.first { it.first == bubbles }.third }) { v ->
                menu(v, BUBBLE_CHOICES.map { it.second to (it.first == bubbles) }) { prefs.edit().putString(BUBBLES, BUBBLE_CHOICES[it].first).apply() }
            },
            tile("1f39e", "Show", { if (wallpaperKind.isNotEmpty()) "📌 Wallpaper" else showLabel() }) { v ->
                if (wallpaperKind.isEmpty()) chooseShow()
                else menu(v, listOf("Back to the slideshow" to false, "What the slideshow shows…" to false)) {
                    if (it == 0) onPage("window.__kpUnpin ? window.__kpUnpin() : 'none'") {
                        wallpaperKind = ""
                        refreshTiles()
                        toast("Back to the slideshow")
                    } else chooseShow()
                }
            },
            tile("2b50", "⭐ Favorites", { if (favoritesOnly) "Only ⭐" else "All" }) { v ->
                menu(v, listOf(
                    "Show all" to !favoritesOnly,
                    "⭐ Favorites only" to favoritesOnly,
                    "⭐ Pick favorites / 📌 wallpaper…" to false,
                    "⭐ Star the one showing" to false,
                    "📌 Keep the one showing as wallpaper" to false,
                )) { which ->
                    when (which) {
                        0, 1 -> prefs.edit().putBoolean(FAVORITES, which == 1).apply()
                        2 -> {
                            close()
                            onPage("window.__kpOpenFavorites ? window.__kpOpenFavorites() : false") {
                                if (it != "true") toast("Open a chat with your Kin first")
                            }
                        }
                        3 -> onPage("window.__kpStarCurrent ? window.__kpStarCurrent() : 'none'") {
                            toast(when (it) {
                                "\"on\"" -> "⭐ Starred!"
                                "\"off\"" -> "Unstarred"
                                else -> "Nothing showing yet"
                            })
                        }
                        4 -> onPage("window.__kpPinCurrent ? window.__kpPinCurrent() : 'none'") {
                            val kind = it?.trim('"').orEmpty()
                            if (kind == "video" || kind == "photo") {
                                wallpaperKind = kind
                                refreshTiles()
                                toast("📌 Kept as your chat wallpaper 💕")
                            } else {
                                toast("Nothing showing yet")
                            }
                        }
                    }
                }
            },
            tile("1f4f7", "📱 Pictures", { myPictures.count().let { if (it == 1) "1 picture" else "$it pictures" } }) { v ->
                menu(v, listOf("Add pictures…" to false, "See all / take out…" to false)) {
                    close()
                    if (it == 0) myPictures.pick() else myPictures.manage()
                }
            },
            tile("2728", "✨ New Kin", { newKin.provider?.label?.substringBefore(" (") ?: "Set up" }) { v ->
                val items = listOfNotNull(
                    "✨ Write a backstory…",
                    "📋 Copy the last backstory".takeIf { newKin.last.isNotEmpty() },
                    "Your AI and key…",
                )
                menu(v, items.map { it to false }) {
                    close()
                    when {
                        it == 0 -> newKin.open()
                        it == items.lastIndex -> newKin.setUp()
                        else -> newKin.copyLast()
                    }
                }
            },
            tile("1f39a", "Bars", { barsLabel() }) { chooseBars() },
            tile("1f512", "🔒 Lock", { lock.kind?.let { if (it == Lock.Kind.PATTERN) "Pattern" else it.label } ?: "Off" }) {
                close()
                lock.settings()
            },
        )
        // (Taller when the phone's letters are set bigger: there's a picture above the words too.)
        val high = if (look.on) (dp(104) * activity.resources.configuration.fontScale.coerceIn(1f, 1.5f)).toInt() else dp(78)
        val gap = dp(if (look.on) 2 else 4)
        fun place() = LinearLayout.LayoutParams(0, high, 1f).apply { setMargins(gap, gap, gap, gap) }
        tiles.chunked(3).forEach { row ->
            box.addView(LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                row.forEach { addView(it, place()) }
                // A short last row keeps its tiles the same size as the rest.
                repeat(3 - row.size) { addView(View(activity), place()) }
            })
        }
        status()?.let { line ->
            box.addView(TextView(activity).apply {
                text = line
                textSize = 13f
                if (look.on) look.ink(this, Look.Ink.QUIET) else alpha = 0.7f
                setPadding(dp(if (look.on) 12 else 4), dp(10), dp(4), 0)
            })
        }
        dialog = look.dialog(activity)
            .setTitle("Kindroid+ 💕")
            .setView(ScrollView(activity).apply { addView(box) })
            .setPositiveButton("Done", null)
            .show()
            .let(look::dress)
    }

    /** "Theme": a row of small forests to choose from, and the plain look. [chosen] runs after a tap on another one. */
    private fun themes(chosen: () -> Unit): View {
        val row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        val scroller = HorizontalScrollView(activity).apply {
            isHorizontalScrollBarEnabled = false
            addView(row)
        }
        for (theme in Look.Theme.entries + null) {
            val now = theme == look.theme
            val name = theme?.label ?: "Plain"
            val picture = ImageView(activity).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                if (theme != null) setImageBitmap(look.swatch(theme)) else setBackgroundColor(Color.rgb(0x2B, 0x26, 0x31))
                look.rounded(this, 14)
            }
            val item = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(3), 0, dp(3), 0)
                contentDescription = "$name theme" + if (now) ", chosen" else ""
                addView(FrameLayout(activity).apply {
                    addView(picture, FrameLayout.LayoutParams(dp(58), dp(66)))
                    if (now) addView(ImageView(activity).apply { setImageDrawable(look.tick()) },
                        FrameLayout.LayoutParams(dp(28), dp(28), Gravity.BOTTOM or Gravity.END))
                })
                addView(TextView(activity).apply {
                    text = name
                    textSize = 12f
                    gravity = Gravity.CENTER
                    maxLines = 1
                    setTextColor(if (now) Color.rgb(0xFF, 0x6F, 0xA5) else Color.WHITE)
                    look.ink(this, if (now) Look.Ink.ACCENT else Look.Ink.WORDS)
                }, LinearLayout.LayoutParams(dp(58), ViewGroup.LayoutParams.WRAP_CONTENT))
                setOnClickListener {
                    if (theme == look.theme) return@setOnClickListener
                    look.theme = theme
                    chosen()
                }
            }
            row.addView(item)
            if (now) scroller.post { scroller.scrollTo(item.left - (scroller.width - item.width) / 2, 0) }
        }
        return LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4), dp(2), dp(4), dp(8))
            addView(TextView(activity).apply {
                text = "Theme"
                textSize = 15f
                setTextColor(Color.WHITE)
                setPadding(dp(6), 0, 0, dp(4))
                look.ink(this)
            })
            addView(scroller)
        }
    }

    /** One square-ish tile of the grid: a small title over what's chosen, and ▾ (with a theme: its [icon] on top). */
    private fun tile(icon: String, title: String, value: () -> String, onTap: (View) -> Unit): View {
        val words = TextView(activity).apply {
            textSize = if (look.on) 13f else 14f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
            look.ink(this)
        }
        tileValues += words to { value() + " ▾" }
        words.text = value() + " ▾"
        return LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            if (look.on) {
                background = look.tile(tileValues.size - 1)
                setPadding(dp(8), dp(7), dp(8), dp(11))
                addView(ImageView(activity).apply { setImageDrawable(look.icon(icon)) }, LinearLayout.LayoutParams(dp(30), dp(30)))
            } else {
                background = GradientDrawable().apply {
                    cornerRadius = dp(18).toFloat()
                    setColor(Color.argb(0x2A, 0xFF, 0xFF, 0xFF))
                    setStroke(dp(1), Color.argb(0x66, 0xFF, 0x6F, 0xA5))
                }
                setPadding(dp(4), dp(6), dp(4), dp(6))
            }
            addView(TextView(activity).apply {
                // The picture stands in for the title's emoji.
                text = if (look.on) title.dropWhile { !it.isLetter() } else title
                textSize = 12f
                gravity = Gravity.CENTER
                maxLines = 1
                setTextColor(Color.rgb(0xFF, 0x6F, 0xA5))
                look.ink(this, Look.Ink.ACCENT)
            })
            addView(words)
            setOnClickListener { onTap(it) }
        }
    }

    /** A drop-down under a tile; the chosen one has a ✓. Picking saves it and updates the tiles. */
    private fun menu(anchor: View, items: List<Pair<String, Boolean>>, onPick: (Int) -> Unit) {
        look.popup(activity, anchor).apply {
            items.forEachIndexed { i, (words, chosen) -> menu.add(0, i, i, look.line(if (chosen) "✓  $words" else words)) }
            setOnMenuItemClickListener { item ->
                onPick(item.itemId)
                refreshTiles()
                true
            }
            show()
        }
    }

    private fun showLabel(): String {
        val parts = listOfNotNull("Photos".takeIf { showPhotos }, "Videos".takeIf { showVideos }, "Mine".takeIf { showMine })
        return when (parts.size) {
            0 -> "Nothing"
            3 -> "All"
            else -> parts.joinToString(" · ")
        }
    }

    private fun chooseShow() {
        val names = arrayOf("Kin's selfie photos", "Kin's video selfies (moving)", "My own pictures")
        val keys = arrayOf(PHOTOS, VIDEOS, MINE)
        val checked = booleanArrayOf(showPhotos, showVideos, showMine)
        look.dialog(activity)
            .setTitle("Show in the slideshow")
            .setMultiChoiceItems(names, checked) { _, which, isChecked -> prefs.edit().putBoolean(keys[which], isChecked).apply() }
            .setPositiveButton("Done", null)
            .setOnDismissListener { refreshTiles() }
            .show()
            .let(look::dress)
    }

    private val barsSlim get() = prefs.getBoolean(BARS_SLIM, true)
    private val barsClear get() = prefs.getBoolean(BARS_CLEAR, true)
    private val barsHide get() = prefs.getBoolean(BARS_HIDE, true)

    private fun barsLabel(): String {
        val parts = listOfNotNull("Slim".takeIf { barsSlim }, "Clear".takeIf { barsClear }, "Hide".takeIf { barsHide })
        return if (parts.isEmpty()) "Kindroid's" else parts.joinToString(" · ")
    }

    /** The chat's top and bottom bars: slimmer, see-through, and slide away while you look. */
    private fun chooseBars() {
        val names = arrayOf("Slimmer bars", "See-through bars", "Hide them while I look (tap to bring back)")
        val keys = arrayOf(BARS_SLIM, BARS_CLEAR, BARS_HIDE)
        val checked = booleanArrayOf(barsSlim, barsClear, barsHide)
        look.dialog(activity)
            .setTitle("Top and bottom bars")
            .setMultiChoiceItems(names, checked) { _, which, isChecked -> prefs.edit().putBoolean(keys[which], isChecked).apply() }
            .setPositiveButton("Done", null)
            .setOnDismissListener { refreshTiles() }
            .show()
            .let(look::dress)
    }

    private fun toast(words: String) = look.toast(words)

    private fun status(): String? {
        val json = runCatching { JSONObject(lastReport) }.getOrNull()
        val lines = mutableListOf<String>()
        if (gatherer != null) lines += "🔎 Looking through the selfie gallery… $gatheredSoFar so far"
        if (json != null) {
            if (wallpaperKind.isNotEmpty()) lines += "📌 A " + (if (wallpaperKind == "video") "video" else "picture") + " is your wallpaper (no slideshow)"
            json.optInt("fps").takeIf { it > 0 }?.let { fps ->
                lines += "🎬 This video: $fps frames a second" + if (smooth && fps < 45) ", smoothed to 60 ✨" else ""
            }
            val fromGallery = json.optString("from") == "gallery"
            val found = listOfNotNull(
                plural(json.optInt("photos"), "photo")?.let { if (fromGallery) "$it from the gallery" else it },
                plural(json.optInt("videos"), "video"),
                plural(json.optInt("mine"), "of my pictures", "of my pictures"),
            )
            when {
                found.isNotEmpty() -> lines += "Found " + found.joinToString(", ")
                json.optString("waiting").isNotEmpty() -> lines += json.optString("waiting") + "…"
                json.optString("problem").isNotEmpty() -> lines += "⚠️ " + json.optString("problem")
                fromGallery && gatherer == null -> lines += "⚠️ No selfies found yet"
            }
            if (json.optString("problem").isNotEmpty() && found.isNotEmpty()) lines += "⚠️ " + json.optString("problem")
            val favorites = json.optInt("favorites")
            if (favoritesOnly) lines += if (json.optBoolean("noFavs") || favorites == 0) "⭐ No favorites yet, so all of them show" else "⭐ Showing your $favorites favorites"
            else if (favorites > 0) lines += "⭐ $favorites starred"
            json.optString("listProblem").takeIf { it.isNotEmpty() }?.let { lines += "($it)" }
            json.optString("videoProblem").takeIf { it.isNotEmpty() }?.let { lines += "($it)" }
        }
        return lines.takeIf { it.isNotEmpty() }?.joinToString("\n")
    }

    private fun plural(n: Int, one: String, many: String = one + "s"): String? = when {
        n <= 0 -> null
        n == 1 && one.startsWith("of ") -> "1 $one"
        n == 1 -> "1 $one"
        else -> "$n $many"
    }

    private fun dp(value: Int): Int = (value * activity.resources.displayMetrics.density).toInt()

    companion object {
        private const val ON = "on"
        private const val ORDER = "order"
        private const val SECONDS = "seconds"
        private const val BUBBLES = "bubbles"
        private const val PHOTOS = "photos"
        private const val VIDEOS = "videos"
        private const val MINE = "mine"
        private const val FAVORITES = "favorites"
        private const val SMOOTH = "smooth"
        private const val BARS_SLIM = "bars_slim"
        private const val BARS_CLEAR = "bars_clear"
        private const val BARS_HIDE = "bars_hide"
        private const val BUTTON_AT = "button_at"
        private const val GATHERED_AT = "gathered_at:"
        private const val RESTING_ALPHA = 0.75f
        private const val GATHER_EVERY_MS = 6 * 60 * 60 * 1000L
        private const val GATHER_LONGEST_MS = 3 * 60 * 1000L
        private val KIN_ID = Regex("[A-Za-z0-9_-]{1,128}")

        val ORDERS = listOf(
            Triple("random", "Random", "Random"),
            Triple("newest", "Newest first", "Newest"),
            Triple("oldest", "Oldest first", "Oldest"),
        )
        val SECONDS_CHOICES = listOf(1, 2, 3, 5, 10, 30, 60, 300)
        val BUBBLE_CHOICES = listOf(
            Triple("solid", "Solid (Kindroid's own)", "Solid"),
            Triple("glass", "See-through", "See-through"),
            Triple("clear", "Very see-through", "Very clear"),
            Triple("none", "Invisible (only the words)", "Invisible"),
        )

        fun shortSeconds(s: Int) = if (s % 60 == 0) "${s / 60} min" else "$s sec"

        fun secondsLabel(s: Int) = when {
            s == 1 -> "1 second"
            s % 60 == 0 && s / 60 == 1 -> "1 minute"
            s % 60 == 0 -> "${s / 60} minutes"
            else -> "$s seconds"
        }

        /** Kindroid's chat with one Kin: kindroid.ai/v2/chat/<kin id>. */
        fun isKinChat(url: String?): Boolean {
            val uri = url?.let { runCatching { Uri.parse(it) }.getOrNull() } ?: return false
            if (!MainActivity.isKindroid(uri.host)) return false
            val parts = uri.pathSegments
            return parts.size == 3 && parts[0] == "v2" && parts[1] == "chat" && parts[2] != "group"
        }
    }
}
