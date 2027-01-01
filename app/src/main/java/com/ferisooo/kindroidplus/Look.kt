package com.ferisooo.kindroidplus

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.AnimationDrawable
import android.graphics.drawable.ClipDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.StateListDrawable
import android.os.Build
import android.text.SpannableString
import android.text.Spanned
import android.text.TextPaint
import android.text.style.MetricAffectingSpan
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.webkit.WebResourceResponse
import android.widget.Button
import android.widget.EditText
import android.widget.ListView
import android.widget.PopupMenu
import android.widget.ProgressBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import kotlin.math.max

/**
 * The 3D look: everything drawn from pictures rendered in Blender (tools/3d), no drawn shapes.
 * Here for the app's own screens (pop-ups, tiles, switches, the lock), and [serve] hands the
 * same pictures and letters to the page (assets/look3d.js).
 *
 * One switch ([on], "3D look" in the Kindroid+ pop-up) goes back to the flat look: every place
 * that dresses something up asks [on] first and otherwise does what it did before.
 *
 * The letters are fonts whose letters are pictures (res/font/kp_*), so their colour comes from
 * the font: [Ink] picks it. (setTextColor still counts for how see-through they are: Android's
 * own grey is see-through white, so [ink] sets a full one.)
 */
class Look(private val context: Context) {

    /** The letters' colours: the font, and the same colour for letters it doesn't have. */
    enum class Ink(val font: Int, val color: Int) {
        WHITE(R.font.kp_white, 0xFFFBF6FB.toInt()), PINK(R.font.kp_pink, 0xFFFF8FC8.toInt()),
        GREY(R.font.kp_grey, 0xFFCBC0D0.toInt()), MINT(R.font.kp_mint, 0xFF7DFF9B.toInt()),

        /** Only for the page: Kindroid's light pages (logging in, or its light theme). */
        DARK(R.font.kp_dark, 0xFF54463F.toInt())
    }

    private val prefs = context.getSharedPreferences("slides", Context.MODE_PRIVATE)

    var on: Boolean
        get() = prefs.getBoolean(ON, true)
        set(value) = prefs.edit().putBoolean(ON, value).apply()

    private fun dp(value: Int): Int = (value * context.resources.displayMetrics.density).toInt()

    fun picture(id: Int): Drawable = context.getDrawable(id)!!

    /** A picture that changes while it's pressed. */
    fun pressable(id: Int, down: Int): Drawable = StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_pressed), picture(down))
        addState(intArrayOf(), picture(id))
    }

    fun tile() = pressable(R.drawable.kp_tile, R.drawable.kp_tile_down)
    fun chip() = pressable(R.drawable.kp_chip, R.drawable.kp_chip_down)
    fun disc() = pressable(R.drawable.kp_disc, R.drawable.kp_disc_down)
    fun button(main: Boolean) =
        if (main) pressable(R.drawable.kp_button, R.drawable.kp_button_down) else pressable(R.drawable.kp_button_dark, R.drawable.kp_button_dark_down)

    /** The plum room behind the lock, the start and the "no internet" note. */
    fun backdrop(): Drawable = Cover(shared(context.resources, R.drawable.kp_backdrop))

    /** The app's heart, beating, for anything that's loading. */
    fun beat() = AnimationDrawable().apply {
        isOneShot = false
        BEAT.forEach { addFrame(picture(it), 50) }
    }

    // ---- Words ----

    fun ink(view: TextView, ink: Ink = Ink.WHITE) {
        if (!on) return
        view.typeface = context.resources.getFont(ink.font)
        view.setTextColor(ink.color)
        view.setHintTextColor(Ink.GREY.color)
        // The hint has the same letters as what's typed, unless it brings its own.
        if (view.hint != null) view.hint = inked(view.hint, Ink.GREY)
    }

    /** [words] in another ink than the rest of their line. */
    fun inked(words: CharSequence, ink: Ink): CharSequence {
        val face = context.resources.getFont(ink.font)
        return SpannableString(words.toString()).apply { setSpan(Face(face), 0, length, Spanned.SPAN_INCLUSIVE_INCLUSIVE) }
    }

    private class Face(private val face: Typeface) : MetricAffectingSpan() {
        override fun updateMeasureState(paint: TextPaint) { paint.typeface = face }
        override fun updateDrawState(paint: TextPaint) { paint.typeface = face }
    }

    // ---- Pieces ----

    /** A place to type: a hollow pressed into the pop-up. */
    fun field(box: EditText) {
        if (!on) return
        ink(box)
        box.background = picture(R.drawable.kp_well)
        box.backgroundTintList = null
        if (box.textSize > dp(16)) box.textSize = 16f
        box.highlightColor = 0x66FF6FA5
        if (Build.VERSION.SDK_INT >= 29) box.textCursorDrawable = box.textCursorDrawable?.mutate()?.apply { setTint(Ink.PINK.color) }
    }

    fun switch(s: Switch) {
        if (!on) return
        ink(s)
        s.thumbTintList = null
        s.trackTintList = null
        s.thumbDrawable = checked(R.drawable.kp_knob_on, R.drawable.kp_knob)
        s.trackDrawable = checked(R.drawable.kp_track_on, R.drawable.kp_track)
        s.showText = false
        s.switchMinWidth = dp(56)
        s.minHeight = dp(40)
        s.setPadding(dp(12), dp(2), dp(4), dp(2))
        s.background = null
    }

    private fun checked(yes: Int, no: Int) = StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_checked), picture(yes))
        addState(intArrayOf(), picture(no))
    }

    fun spinner(p: ProgressBar) {
        if (!on) return
        p.indeterminateTintList = null
        p.indeterminateDrawable = beat()
    }

    /** The loading line at the top of the page: a pink rod that grows. */
    fun line(p: ProgressBar) {
        if (!on) return
        p.progressTintList = null
        p.progressDrawable = ClipDrawable(picture(R.drawable.kp_rod), Gravity.START, ClipDrawable.HORIZONTAL)
    }

    /** A rounded, framed thumbnail. */
    fun framed(view: View) {
        if (!on) return
        view.foreground = picture(R.drawable.kp_frame)
        view.clipToOutline = true
        view.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, outline: Outline) = outline.setRoundRect(0, 0, v.width, v.height, dp(16).toFloat())
        }
    }

    // ---- Pop-ups ----

    fun dialog(activity: Activity): AlertDialog.Builder =
        AlertDialog.Builder(activity, if (on) R.style.Kp3dDialog else android.R.style.Theme_Material_Dialog_Alert)

    /** A small drop-down at [anchor]. */
    fun popup(activity: Activity, anchor: View): PopupMenu =
        PopupMenu(if (on) ContextThemeWrapper(activity, R.style.Kp3dPopup) else activity, anchor)

    /** Dresses up Android's own parts of a pop-up once it's showing: title, message, list, buttons. */
    fun dress(dialog: AlertDialog): AlertDialog {
        if (!on) return dialog
        val root = dialog.window?.decorView ?: return dialog
        val coloured = listOf(Ink.PINK, Ink.GREY, Ink.MINT).map { context.resources.getFont(it.font) }
        walk(root) { view ->
            when (view) {
                is Button, is EditText, is Switch -> {}
                is TextView -> if (view.typeface !in coloured) ink(view)
                is ListView -> {
                    view.divider = null
                    view.setSelector(android.R.color.transparent)
                    // Rows come and go as the list scrolls.
                    view.setOnHierarchyChangeListener(object : ViewGroup.OnHierarchyChangeListener {
                        override fun onChildViewAdded(parent: View, child: View) = walk(child) { if (it is TextView) ink(it) }
                        override fun onChildViewRemoved(parent: View, child: View) {}
                    })
                }
            }
        }
        for (which in intArrayOf(AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_NEUTRAL)) {
            dialog.getButton(which)?.let { b ->
                b.background = button(main = which == AlertDialog.BUTTON_POSITIVE)
                b.backgroundTintList = null
                b.stateListAnimator = null
                b.isAllCaps = false
                b.letterSpacing = 0f
                b.textSize = 14f
                b.minWidth = dp(88)
                b.minimumWidth = dp(88)
                b.minHeight = dp(46)
                b.minimumHeight = dp(46)
                b.setPadding(dp(14), dp(7), dp(14), dp(11))
                ink(b)
            }
        }
        return dialog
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
            background = picture(R.drawable.kp_chip)
            setPadding(dp(20), dp(12), dp(20), dp(15))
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

    /** Answers the page's requests for /__kindroidplus/3d/<name>: letters, emoji and surfaces. */
    fun serve(path: String): WebResourceResponse? {
        if (!path.startsWith(PATH_START)) return null
        val name = path.removePrefix(PATH_START)
        val stream = runCatching {
            val ink = Ink.entries.firstOrNull { it.name.lowercase() + ".ttf" == name }
            when {
                ink != null -> context.resources.openRawResource(ink.font)
                NAME.matches(name) -> context.assets.open("3d/$name")
                else -> null
            }
        }.getOrNull() ?: return WebResourceResponse("text/plain", "utf-8", 404, "Not Found", emptyMap(), "".byteInputStream())
        return WebResourceResponse(
            if (name.endsWith(".ttf")) "font/ttf" else "image/webp", null, 200, "OK",
            mapOf("Cache-Control" to "max-age=31536000", "Access-Control-Allow-Origin" to "*"), stream,
        )
    }

    /** A picture that fills its space, cut at the sides or the top and bottom. */
    private class Cover(private val picture: Bitmap) : Drawable() {
        private val paint = Paint(Paint.FILTER_BITMAP_FLAG)

        override fun draw(canvas: Canvas) {
            val w = bounds.width().toFloat()
            val h = bounds.height().toFloat()
            if (w <= 0 || h <= 0) return
            val scale = max(w / picture.width, h / picture.height)
            val sw = (w / scale / 2).toInt()
            val sh = (h / scale / 2).toInt()
            val cx = picture.width / 2
            val cy = picture.height / 2
            canvas.drawBitmap(picture, Rect(cx - sw, cy - sh, cx + sw, cy + sh), bounds, paint)
        }

        override fun setAlpha(alpha: Int) { paint.alpha = alpha }
        override fun setColorFilter(filter: ColorFilter?) { paint.colorFilter = filter }
        @Deprecated("Deprecated in Java")
        override fun getOpacity() = PixelFormat.OPAQUE
    }

    companion object {
        const val ON = "look3d"
        private const val PATH_START = "/__kindroidplus/3d/"
        private val NAME = Regex("[a-z-]{1,30}\\.(ttf|webp)")

        /** The backdrop is used in a few places at once: decoded once. */
        private var backdrop: Bitmap? = null

        private fun shared(resources: Resources, id: Int): Bitmap =
            backdrop ?: BitmapFactory.decodeResource(resources, id).also { backdrop = it }

        private val BEAT = intArrayOf(
            R.drawable.kp_beat_00, R.drawable.kp_beat_01, R.drawable.kp_beat_02, R.drawable.kp_beat_03,
            R.drawable.kp_beat_04, R.drawable.kp_beat_05, R.drawable.kp_beat_06, R.drawable.kp_beat_07,
            R.drawable.kp_beat_08, R.drawable.kp_beat_09, R.drawable.kp_beat_10, R.drawable.kp_beat_11,
            R.drawable.kp_beat_12, R.drawable.kp_beat_13, R.drawable.kp_beat_14, R.drawable.kp_beat_15,
            R.drawable.kp_beat_16, R.drawable.kp_beat_17, R.drawable.kp_beat_18, R.drawable.kp_beat_19,
            R.drawable.kp_beat_20, R.drawable.kp_beat_21, R.drawable.kp_beat_22, R.drawable.kp_beat_23,
        )
    }
}
