package com.ferisooo.kindroidplus

import android.animation.ValueAnimator
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LightingColorFilter
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Animatable
import android.graphics.drawable.ClipDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.StateListDrawable
import android.graphics.fonts.Font
import android.graphics.fonts.FontFamily
import android.os.Build
import android.os.SystemClock
import android.text.SpannableString
import android.text.Spanned
import android.text.TextPaint
import android.text.style.MetricAffectingSpan
import android.util.TypedValue
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.webkit.WebResourceResponse
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.CheckedTextView
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ListView
import android.widget.PopupMenu
import android.widget.ProgressBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * The app's looks: seven warm themes made of ready-made, hand-drawn art (soft and layered, neither
 * flat nor 3D), and the plain one from before. Nothing is drawn by the app itself: painted forests
 * behind the lock and the start, and windows, ribbons, buttons, ticks and icons cut from art packs
 * (assets/art, made by tools/art/make.py; who drew what is in assets/art/LICENSES.txt).
 *
 * Here for the app's own screens, and [serve] hands the same pictures to the page (assets/look.js).
 * Every place that dresses something up asks [on] first and otherwise does what it did before.
 */
class Look(private val context: Context) {

    /**
     * A theme's colours. On the light windows: [words], [accent] (small titles) and [quiet]; [bright]
     * is for words on the main button. For Kindroid's page: [main] and [deep] (buttons), [paper] (light pages), [night]
     * (the dark behind everything), [cream] (words), [me] and [kin] (the words in see-through boxes).
     */
    enum class Theme(
        val label: String, val words: Int, val accent: Int, val quiet: Int, val bright: Int,
        val main: String, val deep: String, val paper: String, val night: String, val cream: String, val me: String, val kin: String,
    ) {
        RED("Red", 0xFF56170F.toInt(), 0xFFB3201F.toInt(), 0xFF8A5A4E.toInt(), 0xFFFFFFFF.toInt(),
            "#d9342f", "#b3201f", "#ffe4d0", "#1d0c0a", "#ffece2", "#ffd28f", "#ffa89c"),
        ORANGE("Orange", 0xFF57280A.toInt(), 0xFFB94C05.toInt(), 0xFF8A6244.toInt(), 0xFFFFFFFF.toInt(),
            "#e46c12", "#c05208", "#ffeacb", "#1e1007", "#ffefdf", "#ffe08a", "#ffb98a"),
        YELLOW("Yellow", 0xFF553804.toInt(), 0xFF9A5B00.toInt(), 0xFF84683A.toInt(), 0xFF4E2E00.toInt(),
            "#f2a50c", "#d07c00", "#fff0c4", "#1b1407", "#fff5de", "#fff08a", "#ffcf8f"),
        GREEN("Green", 0xFF2F3F12.toInt(), 0xFF43801F.toInt(), 0xFF667048.toInt(), 0xFFFFFFFF.toInt(),
            "#56972a", "#43801f", "#f8f2cf", "#10170b", "#f6f5e2", "#c4f58c", "#ffe2a0"),
        BLUE("Blue", 0xFF23365C.toInt(), 0xFF2A62B4.toInt(), 0xFF686E88.toInt(), 0xFFFFFFFF.toInt(),
            "#3d84d9", "#2a62b4", "#fdeee0", "#0d1422", "#fdf0e6", "#a9dcff", "#ffcdb5"),
        PINK("Pink", 0xFF5E1C38.toInt(), 0xFFC22F62.toInt(), 0xFF8E5D70.toInt(), 0xFFFFFFFF.toInt(),
            "#ea5487", "#cf3f70", "#ffe6e6", "#1d0c14", "#ffeef0", "#7dff9b", "#ff9fd0"),
        RAINBOW("Rainbow", 0xFF552745.toInt(), 0xFFB93A78.toInt(), 0xFF85607C.toInt(), 0xFFFFFFFF.toInt(),
            "#ea5487", "#a24fb8", "#fff2e2", "#190f1e", "#fff1ea", "#7dff9b", "#ff9fd0");

        val key = name.lowercase()
    }

    /** What the words are for; the theme picks the colour. */
    enum class Ink { WORDS, ACCENT, QUIET, BRIGHT }

    private val prefs = context.getSharedPreferences("slides", Context.MODE_PRIVATE)
    private val density = context.resources.displayMetrics.density

    /** The chosen theme, or null for the plain look. (Someone who turned the older 3D look off gets the plain one.) */
    var theme: Theme?
        get() {
            val key = prefs.getString(THEME, null) ?: if (prefs.getBoolean(OLD_3D, true)) Theme.PINK.key else PLAIN
            return Theme.entries.firstOrNull { it.key == key } ?: if (key == PLAIN) null else Theme.PINK
        }
        set(value) {
            prefs.edit().putString(THEME, value?.key ?: PLAIN).apply()
            forget()
            changed.forEach { it() }
        }

    val on get() = theme != null

    /** Things on screen all the time put these here, to dress up again when the theme changes. */
    val changed = mutableListOf<() -> Unit>()

    private fun dp(value: Int): Int = (value * density).toInt()

    /** For the page: the theme's name and colours ("" for the plain look). */
    fun forPage(): JSONObject = JSONObject().apply {
        val t = theme ?: return@apply
        put("name", t.key)
        put("main", t.main)
        put("deep", t.deep)
        put("bright", "#%06x".format(t.bright and 0xFFFFFF))
        put("words", "#%06x".format(t.words and 0xFFFFFF))
        put("paper", t.paper)
        put("night", t.night)
        put("cream", t.cream)
        put("me", t.me)
        put("kin", t.kin)
    }

    // ---- Pictures ----

    private fun bitmap(path: String, sample: Int = 1): Bitmap = pictures.getOrPut("$path/$sample") {
        context.assets.open("art/$path.webp").use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })!!
        }
    }

    /** A piece of the theme's art, by its name in assets/art/<theme>. */
    private fun piece(name: String) = bitmap("${(theme ?: Theme.PINK).key}/$name")

    /**
     * A box that grows to any size: its corners keep their look, only the middle stretches.
     * [size]: 1 = as big as it was made for (4 pixels to a dp).
     */
    private fun slab(name: String, size: Float = 1f, pressed: Boolean = false, wide: Int = 0, high: Int = 0): Slab {
        return Slab(piece(name), CUTS.getValue(name.substringBefore('-')), density / 4 * size, if (pressed) dp(1) else 0, wide, high)
    }

    /** A picture that sinks a little and darkens while it's pressed. */
    private fun pressable(make: (Boolean) -> Drawable): Drawable = StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_pressed), make(true))
        addState(intArrayOf(), make(false))
    }

    /** One of the grid's tiles ([number]: the rainbow theme has them in every colour). */
    fun tile(number: Int) = pressable { slab(if (theme == Theme.RAINBOW) "tile-${number % 6}" else "tile", 0.8f, it) }
    fun chip() = pressable { slab("tile", 0.55f, it) }
    fun button(main: Boolean) = pressable { slab(if (main) "button" else "button-soft", 0.95f, it) }

    /** A round button: in the theme's colour, or ([paper]) a light one. */
    fun disc(paper: Boolean = false) = pressable { Single(piece(if (paper) "disc-paper" else "disc"), if (it) dp(1) else 0) }

    /** The same round shape for the lock's dots (never pressed by itself). */
    fun dot(lit: Boolean): Drawable = Single(piece(if (lit) "disc" else "disc-paper"), 0)

    /** The band that joins the dots of a pattern. */
    fun band(): Bitmap = piece("rod")

    /** One of Noto's pictures (assets/art/icons), by its emoji code. */
    fun icon(code: String): Drawable = Single(bitmap("icons/$code"), 0)

    /** The theme's forest behind the lock, the start and the "no internet" note: the trees move a little over the sky. */
    fun backdrop(): Drawable = Forest(bitmap("${(theme ?: Theme.PINK).key}/sky", 2), piece("trees"), density)

    /** A light window for the lock and notes, like the pop-ups'; its top edge is [over] dp lower, where the ribbon is. */
    fun panel(over: Int = 0): Drawable = Panel(slab("panel"), dp(over), density)

    /** A small picture of a theme's forest, for the theme picker, and the tick on the chosen one. */
    fun swatch(t: Theme): Bitmap = bitmap("${t.key}/scene", 4).let { Bitmap.createBitmap(it, 0, it.height * 36 / 100, it.width, it.width * 66 / 58) }
    fun tick(): Drawable = Single(piece("tick-on"), 0)

    /** A heart, beating, for anything that's loading. */
    fun beat(): Drawable = Heart(bitmap("icons/heart"))

    // ---- Words ----

    private fun color(ink: Ink): Int = (theme ?: Theme.PINK).let {
        when (ink) {
            Ink.WORDS -> it.words
            Ink.ACCENT -> it.accent
            Ink.QUIET -> it.quiet
            Ink.BRIGHT -> it.bright
        }
    }

    /** Rounded letters: for titles and buttons, for reading, and bold. Emoji are Noto's (Android 10+; the phone's own before). */
    private fun face(name: String): Typeface = faces.getOrPut(name) {
        val path = "art/fonts/$name.ttf"
        if (Build.VERSION.SDK_INT < 29) return@getOrPut Typeface.createFromAsset(context.assets, path)
        val family = { file: String -> FontFamily.Builder(Font.Builder(context.assets, file).build()).build() }
        Typeface.CustomFallbackBuilder(family(path)).addCustomFallback(family("art/fonts/emoji.ttf")).setSystemFallback("sans-serif").build()
    }

    /** The theme's letters and colour for [view]. [title]: the rounder ones, for titles and buttons; [bold] false: for longer texts. */
    fun ink(view: TextView, ink: Ink = Ink.WORDS, title: Boolean = false, bold: Boolean = true) {
        if (!on) return
        view.typeface = face(if (title) "title" else if (bold) "words-bold" else "words")
        view.setTextColor(color(ink))
        view.setHintTextColor((color(Ink.QUIET) and 0xFFFFFF) or 0xB0000000.toInt())
        // A soft edge under white words on a coloured button, so they stand out.
        if (ink == Ink.BRIGHT && color(ink) == WHITE) shade(view) else view.setShadowLayer(0f, 0f, 0f, 0)
    }

    private fun shade(view: TextView) = view.setShadowLayer(density * 2, 0f, density, 0x77000000)

    /** The same for the lines of a drop-down, which are only handed over as text. */
    fun line(words: String): CharSequence = if (!on) words else SpannableString(words).apply {
        setSpan(Letters(face("words-bold"), color(Ink.WORDS)), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }

    private class Letters(private val face: Typeface, private val ink: Int) : MetricAffectingSpan() {
        override fun updateMeasureState(paint: TextPaint) { paint.typeface = face }
        override fun updateDrawState(paint: TextPaint) {
            paint.typeface = face
            paint.color = ink
        }
    }

    // ---- Pieces ----

    /** A place to type: a hollow in the window. */
    fun field(box: EditText) {
        if (!on) return
        ink(box, bold = false)
        box.background = slab("well").apply { padding = Rect(dp(14), dp(11), dp(14), dp(11)) }
        box.backgroundTintList = null
        if (box.textSize > dp(16)) box.textSize = 16f
        box.highlightColor = (color(Ink.ACCENT) and 0xFFFFFF) or 0x55000000
        if (Build.VERSION.SDK_INT >= 29) box.textCursorDrawable = box.textCursorDrawable?.mutate()?.apply { setTint(color(Ink.ACCENT)) }
    }

    fun switch(s: Switch) {
        if (!on) return
        ink(s)
        s.thumbTintList = null
        s.trackTintList = null
        s.thumbDrawable = InsetDrawable(Single(piece("disc-paper"), 0, dp(26)), dp(1))
        s.trackDrawable = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_checked), slab("pill", 0.7f, high = dp(30)))
            addState(intArrayOf(), slab("pill-off", 0.7f, high = dp(30)))
        }
        s.showText = false
        s.switchMinWidth = dp(54)
        s.minHeight = dp(40)
        s.setPadding(dp(10), dp(2), dp(4), dp(2))
        s.background = null
    }

    fun spinner(p: ProgressBar) {
        if (!on) return
        p.indeterminateTintList = null
        p.indeterminateDrawable = beat()
    }

    /** The loading line at the top of the page: a band in the theme's colour that grows. */
    fun loading(p: ProgressBar) {
        if (!on) return
        p.progressTintList = null
        p.progressDrawable = ClipDrawable(Single(piece("rod"), 0, fit = false), Gravity.START, ClipDrawable.HORIZONTAL)
    }

    /** A rounded thumbnail. */
    fun framed(view: View, round: Int = 14) {
        if (!on) return
        rounded(view, round)
    }

    fun rounded(view: View, round: Int) {
        view.clipToOutline = true
        view.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, outline: Outline) = outline.setRoundRect(0, 0, v.width, v.height, dp(round).toFloat())
        }
    }

    // ---- Pop-ups ----

    /** A pop-up: a light window with its title on a ribbon. */
    fun dialog(activity: Activity): AlertDialog.Builder =
        if (on) ArtDialog(activity) else AlertDialog.Builder(activity, android.R.style.Theme_Material_Dialog_Alert)

    private inner class ArtDialog(private val activity: Activity) : AlertDialog.Builder(activity, R.style.ArtDialog) {
        private var titled = false

        override fun setTitle(title: CharSequence?): AlertDialog.Builder {
            titled = true
            return setCustomTitle(ribbon(activity, title))
        }

        override fun create(): AlertDialog = super.create().apply {
            window?.setBackgroundDrawable(panel(if (titled) RIBBON_OVER else 0))
        }
    }

    /** [title] on the theme's ribbon, in the middle of a line as wide as what it's put in. */
    fun ribbon(activity: Activity, title: CharSequence?): View {
        val wide = min(dp(304), activity.resources.displayMetrics.widthPixels - dp(44))
        val high = wide * 160 / 608 // (the picture's own shape)
        val words = TextView(activity).apply {
            text = title
            gravity = Gravity.CENTER
            maxLines = 2
            ink(this, title = true)
            setTextColor(WHITE)
            shade(this)
            setAutoSizeTextTypeUniformWithConfiguration(11, 20, 1, TypedValue.COMPLEX_UNIT_SP)
        }
        val band = FrameLayout(activity).apply {
            background = Single(piece("ribbon"), 0)
            // The flat middle of the ribbon is a little above its centre; the folded ends stay free.
            addView(words, FrameLayout.LayoutParams(wide * 62 / 100, high * 52 / 100, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = high * 13 / 100 })
        }
        return FrameLayout(activity).apply {
            addView(band, FrameLayout.LayoutParams(wide, high, Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(2) })
        }
    }

    /** A small drop-down at [anchor]. Its lines go through [line]. */
    fun popup(activity: Activity, anchor: View): PopupMenu {
        val style = when (theme) {
            null -> return PopupMenu(activity, anchor)
            Theme.RED -> R.style.ArtPopup_Red
            Theme.ORANGE -> R.style.ArtPopup_Orange
            Theme.YELLOW -> R.style.ArtPopup_Yellow
            Theme.GREEN -> R.style.ArtPopup_Green
            Theme.BLUE -> R.style.ArtPopup_Blue
            Theme.PINK -> R.style.ArtPopup_Pink
            Theme.RAINBOW -> R.style.ArtPopup_Rainbow
        }
        return PopupMenu(ContextThemeWrapper(activity, style), anchor)
    }

    /** Dresses up Android's own parts of a pop-up once it's showing: message, list, buttons. */
    fun dress(dialog: AlertDialog): AlertDialog {
        if (!on) return dialog
        val root = dialog.window?.decorView ?: return dialog
        walk(root) { view ->
            when (view) {
                is ListView -> {
                    view.divider = null
                    view.selector = StateListDrawable().apply {
                        addState(intArrayOf(android.R.attr.state_pressed), slab("tile-on", 0.5f))
                        addState(intArrayOf(), ColorDrawable(0))
                    }
                    dressRows(view)
                }
            }
        }
        dialog.findViewById<TextView>(android.R.id.message)?.let { ink(it) }
        for (which in intArrayOf(AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_NEUTRAL)) {
            dialog.getButton(which)?.let { b ->
                val main = which == AlertDialog.BUTTON_POSITIVE
                b.background = button(main)
                b.backgroundTintList = null
                b.stateListAnimator = null
                b.isAllCaps = false
                b.letterSpacing = 0f
                b.textSize = 15f
                b.minWidth = dp(88)
                b.minimumWidth = dp(88)
                b.minHeight = dp(46)
                b.minimumHeight = dp(46)
                b.setPadding(dp(14), dp(7), dp(14), dp(11))
                ink(b, if (main) Ink.BRIGHT else Ink.WORDS, title = true)
                (b.parent as? View)?.let { bar -> bar.setPadding(bar.paddingLeft, dp(10), bar.paddingRight, 0) }
            }
        }
        return dialog
    }

    /** Every row of [list] gets dressed as it's made (so the list knows how tall it really is). */
    private fun dressRows(list: ListView) {
        val rows = list.adapter ?: return
        val single = list.choiceMode != AbsListView.CHOICE_MODE_MULTIPLE
        val chosen = (0 until rows.count).filter { list.isItemChecked(it) }
        list.adapter = object : BaseAdapter() {
            override fun getCount() = rows.count
            override fun getItem(position: Int): Any? = rows.getItem(position)
            override fun getItemId(position: Int) = rows.getItemId(position)
            override fun getView(position: Int, old: View?, parent: ViewGroup): View =
                rows.getView(position, old, parent).also { made -> walk(made) { row(it, single) } }
        }
        chosen.forEach { list.setItemChecked(it, true) }
        if (single && chosen.isNotEmpty()) list.setSelection(chosen[0])
    }

    private fun row(view: View, single: Boolean) {
        if (view !is TextView) return
        ink(view)
        if (view !is CheckedTextView) return
        // A box with a check, or a round one where only one can be chosen.
        val size = dp(28)
        val mark = StateListDrawable().apply {
            val art = { name: String -> Single(piece(name), 0, size) }
            addState(intArrayOf(android.R.attr.state_checked), art(if (single) "disc" else "tick-on"))
            addState(intArrayOf(), art(if (single) "disc-paper" else "tick-off"))
        }
        view.checkMarkDrawable = null
        view.compoundDrawablePadding = dp(12)
        view.compoundDrawableTintList = null
        view.setCompoundDrawablesRelativeWithIntrinsicBounds(mark, null, null, null)
    }

    private fun walk(view: View, each: (View) -> Unit) {
        each(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) walk(view.getChildAt(i), each)
    }

    /** A short note at the bottom of the screen. */
    fun toast(words: String, long: Boolean = false) {
        val length = if (long) Toast.LENGTH_LONG else Toast.LENGTH_SHORT
        if (!on) {
            Toast.makeText(context, words, length).show()
            return
        }
        val note = TextView(context).apply {
            text = words
            textSize = 15f
            gravity = Gravity.CENTER
            maxWidth = dp(320)
            background = slab("tile", 0.8f)
            setPadding(dp(22), dp(14), dp(22), dp(18))
            ink(this)
        }
        @Suppress("DEPRECATION") // Fine while the app is on screen, and that's the only time it says something.
        Toast(context).apply {
            duration = length
            view = note
            show()
        }
    }

    // ---- The page's share ----

    /** Answers the page's requests for /__kindroidplus/art/<folder>/<name>: pictures, letters and emoji. */
    fun serve(path: String): WebResourceResponse? {
        if (!path.startsWith(PATH_START)) return null
        val name = path.removePrefix(PATH_START)
        val stream = runCatching { if (NAME.matches(name)) context.assets.open("art/$name") else null }.getOrNull()
            ?: return WebResourceResponse("text/plain", "utf-8", 404, "Not Found", emptyMap(), "".byteInputStream())
        return WebResourceResponse(
            if (name.endsWith(".ttf")) "font/ttf" else "image/webp", null, 200, "OK",
            mapOf("Cache-Control" to "max-age=31536000", "Access-Control-Allow-Origin" to "*"), stream,
        )
    }

    // ---- How the pictures are put on screen ----

    /** What the kinds below share. */
    private abstract class Art : Drawable() {
        protected val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        override fun setAlpha(alpha: Int) { paint.alpha = alpha }
        override fun setColorFilter(filter: ColorFilter?) { paint.colorFilter = filter }
        @Deprecated("Deprecated in Java")
        override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    /** See [slab]. [down]: how far it sinks while pressed (then it's a little darker too). */
    private class Slab(
        private val picture: Bitmap, private val cut: Rect, private val scale: Float, private val down: Int,
        private val wide: Int, private val high: Int,
    ) : Art() {
        var padding: Rect? = null
        private val from = Rect()
        private val to = RectF()

        init {
            if (down > 0) paint.colorFilter = PRESSED
        }

        override fun draw(canvas: Canvas) {
            val b = bounds
            if (b.isEmpty) return
            // In a small space the corners shrink together, so they never overlap.
            val k = min(scale, min(b.width().toFloat() / (cut.left + cut.right), b.height().toFloat() / (cut.top + cut.bottom)))
            val sx = intArrayOf(0, cut.left, picture.width - cut.right, picture.width)
            val sy = intArrayOf(0, cut.top, picture.height - cut.bottom, picture.height)
            val x = floatArrayOf(b.left.toFloat(), b.left + cut.left * k, b.right - cut.right * k, b.right.toFloat())
            val y = floatArrayOf(b.top.toFloat(), b.top + cut.top * k, b.bottom - cut.bottom * k, b.bottom.toFloat())
            for (row in 0 until 3) for (column in 0 until 3) {
                from.set(sx[column], sy[row], sx[column + 1], sy[row + 1])
                to.set(x[column], y[row] + down, x[column + 1], y[row + 1] + down)
                if (to.width() > 0 && to.height() > 0) canvas.drawBitmap(picture, from, to, paint)
            }
        }

        override fun getPadding(out: Rect): Boolean {
            out.set(padding ?: return false)
            return true
        }

        override fun getIntrinsicWidth() = if (wide > 0) wide else -1
        override fun getIntrinsicHeight() = if (high > 0) high else -1
    }

    /** One whole picture, as big as fits ([fit] false: stretched). */
    private class Single(private val picture: Bitmap, private val down: Int, private val size: Int = -1, private val fit: Boolean = true) : Art() {
        private val to = RectF()

        init {
            if (down > 0) paint.colorFilter = PRESSED
        }

        override fun draw(canvas: Canvas) {
            val b = bounds
            if (b.isEmpty) return
            if (fit) {
                val k = min(b.width().toFloat() / picture.width, b.height().toFloat() / picture.height)
                val w = picture.width * k / 2
                val h = picture.height * k / 2
                to.set(b.exactCenterX() - w, b.exactCenterY() - h + down, b.exactCenterX() + w, b.exactCenterY() + h + down)
            } else {
                to.set(b)
            }
            canvas.drawBitmap(picture, null, to, paint)
        }

        override fun getIntrinsicWidth() = size
        override fun getIntrinsicHeight() = size
    }

    /** A pop-up's window, starting [over] lower than the pop-up, where the ribbon is. */
    private class Panel(private val window: Drawable, private val over: Int, private val density: Float) : Art() {
        override fun draw(canvas: Canvas) {
            val side = (10 * density).toInt()
            window.setBounds(bounds.left + side, bounds.top + over, bounds.right - side, bounds.bottom)
            window.draw(canvas)
        }

        override fun getPadding(out: Rect): Boolean {
            val side = (20 * density).toInt()
            out.set(side, if (over > 0) 0 else side, side, side)
            return true
        }
    }

    /** The sky, with the trees in front of it: both drift slowly, the trees more, so there's depth. */
    private class Forest(private val sky: Bitmap, private val trees: Bitmap, density: Float) : Art() {
        private val drift = 7 * density
        private val moves = ValueAnimator.areAnimatorsEnabled()
        private val to = RectF()
        private val next = Runnable { invalidateSelf() }

        override fun draw(canvas: Canvas) {
            val b = bounds
            if (b.isEmpty) return
            // The painting is 1180 x 2400 with 50 to spare on each side; its bottom stays at the bottom.
            val k = max(b.width() / 1080f, b.height() / 2400f)
            val t = if (moves) sin(SystemClock.uptimeMillis() % 16_000L / 16_000.0 * 2 * PI).toFloat() else 0f
            val limit = (1180 * k - b.width()) / 2
            val far = (-t * drift * 0.5f).coerceIn(-limit, limit)
            val near = (t * drift).coerceIn(-limit, limit)
            canvas.save()
            canvas.clipRect(b)
            val left = b.exactCenterX() - 590 * k
            to.set(left + far, b.bottom - 2400 * k, left + far + 1180 * k, b.bottom.toFloat())
            canvas.drawBitmap(sky, null, to, paint)
            to.set(left + near, b.bottom - trees.height * k, left + near + 1180 * k, b.bottom.toFloat())
            canvas.drawBitmap(trees, null, to, paint)
            canvas.restore()
            if (moves && isVisible) scheduleSelf(next, SystemClock.uptimeMillis() + 32)
        }

        override fun setVisible(visible: Boolean, restart: Boolean): Boolean {
            if (!visible) unscheduleSelf(next)
            return super.setVisible(visible, restart).also { if (visible) invalidateSelf() }
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity() = PixelFormat.OPAQUE
    }

    /** A heart that beats: two quick swells, then a rest. */
    private class Heart(private val picture: Bitmap) : Art(), Animatable {
        private var running = false
        private val moves = ValueAnimator.areAnimatorsEnabled()
        private val to = RectF()

        override fun draw(canvas: Canvas) {
            val at = SystemClock.uptimeMillis() % 1100 / 1100f
            val swell = { from: Float, long: Float -> if (at in from..from + long) sin((at - from) / long * PI).toFloat() else 0f }
            val half = min(bounds.width(), bounds.height()) * 0.5f * (0.82f + if (moves) 0.16f * swell(0f, 0.28f) + 0.10f * swell(0.28f, 0.30f) else 0f)
            to.set(bounds.exactCenterX() - half, bounds.exactCenterY() - half, bounds.exactCenterX() + half, bounds.exactCenterY() + half)
            canvas.drawBitmap(picture, null, to, paint)
            if (running && moves) invalidateSelf()
        }

        override fun start() {
            running = true
            invalidateSelf()
        }

        override fun stop() { running = false }
        override fun isRunning() = running
    }

    companion object {
        private const val WHITE = 0xFFFFFFFF.toInt()

        /** How much of a ribbon sticks out over its window, in dp. */
        const val RIBBON_OVER = 34

        private const val THEME = "theme"
        private const val PLAIN = "plain"
        private const val OLD_3D = "look3d"
        private const val PATH_START = "/__kindroidplus/art/"
        private val NAME = Regex("[a-z]{1,20}/[a-z0-9-]{1,30}\\.(ttf|webp)")
        private val PRESSED = LightingColorFilter(0xDCDCDC, 0)

        /** How much of each picture's edges are corners: left, top, right, bottom (the same numbers as in make.py and look.js). */
        private val CUTS = mapOf(
            "panel" to Rect(130, 116, 130, 130), "tile" to Rect(85, 76, 85, 85), "well" to Rect(44, 48, 44, 40),
            "button" to Rect(80, 56, 50, 64), "pill" to Rect(80, 64, 80, 72),
        )

        /** Pictures used in a few places at once are read once. Cleared when the theme changes. */
        private val pictures = HashMap<String, Bitmap>()
        private val faces = HashMap<String, Typeface>()

        private fun forget() = pictures.clear()
    }
}
