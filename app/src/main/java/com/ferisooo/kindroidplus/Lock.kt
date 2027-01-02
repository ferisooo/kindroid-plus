package com.ferisooo.kindroidplus

import android.app.Activity
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.SystemClock
import android.text.InputType
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ImageSpan
import android.util.Base64
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.security.SecureRandom
import java.text.Normalizer
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import kotlin.math.hypot
import kotlin.math.min

/**
 * The app lock: a PIN, a pattern (sliding over dots) or a password, asked for when the app
 * opens and when you come back to it. Only a salted PBKDF2 hash of it is kept.
 *
 * Forgot it? "Forgot?" starts over: Kindroid+ forgets everything on this phone (the Kindroid
 * login, the lock, the AI key, pictures, settings). The Kindroid account and chats live on
 * Kindroid, so logging in again brings them back. No reinstall needed.
 */
class Lock(private val activity: Activity, private val root: FrameLayout, private val look: Look, private val startOver: () -> Unit) {

    enum class Kind(val key: String, val label: String, val noun: String) {
        PIN("pin", "PIN", "PIN"),
        PATTERN("pattern", "Pattern (slide over dots)", "pattern"),
        PASSWORD("password", "Password", "password");

        companion object {
            fun of(key: String?) = entries.firstOrNull { it.key == key }
        }
    }

    private val prefs = activity.getSharedPreferences("lock", Context.MODE_PRIVATE)

    val kind: Kind? get() = Kind.of(prefs.getString(KIND, null))

    /** How long the app can be away before it locks again. */
    val graceMs: Long get() = prefs.getLong(GRACE, 0)

    /** The lock screen on top of everything, while it's up. */
    private var screen: View? = null
    val isShowing get() = screen != null

    /** Shows the lock screen (if there's a lock). */
    fun lockNow() {
        val k = kind ?: return
        if (screen != null) return
        hideRecentsPicture(true)
        screen = pad(k, title = "🔒 Kindroid+", hint = "Enter your ${k.noun}", cancel = null, forgot = true) { secret, say ->
            check(secret, say) { ok -> if (ok) unlock() }
        }.also { root.addView(it, FrameLayout.LayoutParams(MATCH, MATCH)) }
    }

    private fun unlock() {
        val s = screen ?: return
        screen = null
        hideKeyboard(s)
        root.removeView(s)
    }

    /** The phone's back button while locked: leaves the app instead. */
    fun onBack(): Boolean {
        if (screen == null) return false
        activity.moveTaskToBack(true)
        return true
    }

    // ---- Checking ----

    /**
     * Checks [secret] off the main thread (the hash takes a moment on purpose). Five wrong
     * tries in a row mean a wait: 30 seconds, then longer each time, up to 5 minutes.
     */
    private fun check(secret: String, say: (String) -> Unit, done: (Boolean) -> Unit) {
        val waitLeft = prefs.getLong(WAIT_UNTIL, 0) - System.currentTimeMillis()
        if (waitLeft > 0) {
            say("Too many wrong tries. Wait ${(waitLeft + 999) / 1000} s.")
            done(false)
            return
        }
        val salt = prefs.getString(SALT, null)?.let { Base64.decode(it, Base64.NO_WRAP) }
        val want = prefs.getString(HASH, null)
        Thread {
            val ok = salt != null && want != null && hash(secret, salt) == want
            activity.runOnUiThread {
                if (ok) {
                    prefs.edit().putInt(WRONG, 0).apply()
                } else {
                    val wrong = prefs.getInt(WRONG, 0) + 1
                    val edit = prefs.edit().putInt(WRONG, wrong)
                    if (wrong % 5 == 0) {
                        val wait = min(30_000L shl (wrong / 5 - 1).coerceAtMost(4), 5 * 60_000L)
                        edit.putLong(WAIT_UNTIL, System.currentTimeMillis() + wait)
                        say("Too many wrong tries. Wait ${wait / 1000} s.")
                    } else {
                        say("That's not it. Try again.")
                    }
                    edit.apply()
                }
                done(ok)
            }
        }.start()
    }

    private fun hash(secret: String, salt: ByteArray): String {
        val spec = PBEKeySpec(Normalizer.normalize(secret, Normalizer.Form.NFC).toCharArray(), salt, ITERATIONS, 256)
        val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        spec.clearPassword()
        return Base64.encodeToString(bytes, Base64.NO_WRAP)
    }

    private fun save(k: Kind, secret: String, grace: Long) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        Thread {
            val h = hash(secret, salt)
            activity.runOnUiThread {
                prefs.edit()
                    .putString(KIND, k.key)
                    .putString(SALT, Base64.encodeToString(salt, Base64.NO_WRAP))
                    .putString(HASH, h)
                    .putInt(LENGTH, if (k == Kind.PIN) secret.length else 0)
                    .putLong(GRACE, grace)
                    .putInt(WRONG, 0)
                    .remove(WAIT_UNTIL)
                    .apply()
                hideRecentsPicture(true)
                look.toast("App lock is on 🔒")
            }
        }.start()
    }

    /** With a lock on, the recent-apps list shows no picture of the chat (Android 13+). */
    private fun hideRecentsPicture(hide: Boolean) {
        if (Build.VERSION.SDK_INT >= 33) activity.setRecentsScreenshotEnabled(!(hide && kind != null))
    }

    // ---- Setting it up ----

    /** The 🔒 choice in the Kindroid+ pop-up: off, PIN, pattern or password, and when it locks. */
    fun settings() {
        val current = kind
        val names = arrayOf("Off") + Kind.entries.map { it.label } + arrayOf("When it locks…")
        look.dialog(activity)
            .setTitle("🔒 App lock" + (current?.let { ": ${it.label}" } ?: ": off"))
            .setItems(names) { _, which ->
                when (which) {
                    0 -> if (current != null) confirmThen("Enter your ${current.noun} to turn the lock off") { turnOff() }
                    names.size - 1 -> chooseGrace()
                    else -> {
                        val k = Kind.entries[which - 1]
                        if (current != null) confirmThen("Enter your current ${current.noun} first") { choose(k) } else choose(k)
                    }
                }
            }
            .setNegativeButton("Close", null)
            .show()
            .let(look::dress)
    }

    private fun chooseGrace() {
        val options = listOf(0L to "Right away", 60_000L to "After 1 minute away", 5 * 60_000L to "After 5 minutes away")
        val now = options.indexOfFirst { it.first == graceMs }.coerceAtLeast(0)
        look.dialog(activity)
            .setTitle("Lock when I leave the app")
            .setSingleChoiceItems(options.map { it.second }.toTypedArray(), now) { d, which ->
                prefs.edit().putLong(GRACE, options[which].first).apply()
                d.dismiss()
            }
            .show()
            .let(look::dress)
    }

    private fun turnOff() {
        prefs.edit().clear().apply()
        hideRecentsPicture(false)
        look.toast("App lock is off")
    }

    /** Asks for the current lock, then does [then]. */
    private fun confirmThen(hint: String, then: () -> Unit) {
        val k = kind ?: return then()
        var page: View? = null
        page = pad(k, title = "🔒 Kindroid+", hint = hint, cancel = { close(page) }, forgot = true) { secret, say ->
            check(secret, say) { ok ->
                if (ok) {
                    close(page)
                    then()
                }
            }
        }
        root.addView(page, FrameLayout.LayoutParams(MATCH, MATCH))
    }

    /** Pick the new one twice, then save it. */
    private fun choose(k: Kind) {
        var page: View? = null
        val first = when (k) {
            Kind.PIN -> "Choose a PIN (4 to 12 numbers)"
            Kind.PATTERN -> "Draw a pattern (join at least 4 dots)"
            Kind.PASSWORD -> "Choose a password (at least 4 characters)"
        }
        var chosen: String? = null
        page = pad(k, title = "New ${k.noun}", hint = first, cancel = { close(page) }, forgot = false, setup = true) { secret, say ->
            val problem = when {
                k == Kind.PIN && secret.length !in 4..12 -> "Use 4 to 12 numbers."
                k == Kind.PATTERN && secret.split('-').size < 4 -> "Join at least 4 dots."
                k == Kind.PASSWORD && secret.codePointCount(0, secret.length) < 4 -> "Use at least 4 characters."
                else -> null
            }
            when {
                problem != null -> say(problem)
                chosen == null -> {
                    chosen = secret
                    say("Now once more to be sure")
                }
                chosen == secret -> {
                    close(page)
                    save(k, secret, graceMs)
                }
                else -> {
                    chosen = null
                    say("They didn't match. Start again: $first")
                }
            }
        }
        root.addView(page, FrameLayout.LayoutParams(MATCH, MATCH))
    }

    private fun close(page: View?) {
        page ?: return
        hideKeyboard(page)
        root.removeView(page)
    }

    private fun forgot() {
        look.dialog(activity)
            .setTitle("Forgot it?")
            .setMessage(
                "You can start over: Kindroid+ forgets everything on this phone (your Kindroid login, the lock, " +
                    "your AI key, your pictures and settings).\n\nYour Kindroid account and chats are safe on Kindroid. " +
                    "Just log in again after."
            )
            .setPositiveButton("Start over") { _, _ -> startOver() }
            .setNegativeButton("Cancel", null)
            .show()
            .let(look::dress)
    }

    // ---- The screen ----

    /**
     * A full screen for typing the lock: [title], a [hint] line that also shows problems,
     * the PIN pad, pattern or password box, and Cancel / Forgot? when asked for.
     * [entered] gets what was typed or drawn, and a way to say something back.
     */
    private fun pad(
        k: Kind, title: String, hint: String, cancel: (() -> Unit)?, forgot: Boolean, setup: Boolean = false,
        entered: (String, (String) -> Unit) -> Unit,
    ): View {
        val page = FrameLayout(activity).apply {
            setBackgroundColor(BACKGROUND)
            if (look.on) background = look.backdrop()
            isClickable = true // nothing under it can be touched
            isFocusable = true
        }
        val column = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(24), dp(24), dp(24), dp(24))
        }
        if (look.on) {
            // A light window in the forest, with a heart on top and the title on its ribbon.
            column.background = look.panel(HEART + Look.RIBBON_OVER)
            column.setPadding(dp(22), 0, dp(22), dp(20))
            column.addView(ImageView(activity).apply { setImageDrawable(look.beat()) }, LinearLayout.LayoutParams(dp(HEART), dp(HEART)))
            column.addView(look.ribbon(activity, title))
        } else {
            column.addView(text(title, 24f, Color.WHITE))
        }
        val line = text(hint, 15f, Color.argb(0xCC, 0xFF, 0xFF, 0xFF)).apply { setPadding(0, dp(if (look.on) 4 else 10), 0, dp(if (look.on) 8 else 18)) }
        column.addView(line)
        val say: (String) -> Unit = { line.text = it }
        when (k) {
            Kind.PIN -> pinPad(column, if (setup) 0 else prefs.getInt(LENGTH, 0)) { entered(it, say) }
            Kind.PATTERN -> column.addView(PatternView(activity, look) { entered(it, say) }, (if (look.on) 264 else 280).let { LinearLayout.LayoutParams(dp(it), dp(it)) })
            Kind.PASSWORD -> passwordBox(column) { entered(it, say) }
        }
        val bottom = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        if (cancel != null) bottom.addView(link("Cancel") { cancel() })
        if (forgot) bottom.addView(link("Forgot?") { forgot() })
        column.addView(bottom)
        // Every line as wide as its own words: the ones with a set width (the heart, the password
        // box) would squeeze the others to theirs.
        for (i in 0 until column.childCount) column.getChildAt(i).let { line ->
            if (line.layoutParams.width == MATCH) line.layoutParams.width = ViewGroup.LayoutParams.WRAP_CONTENT
        }
        page.addView(ScrollingCenter(activity, column), FrameLayout.LayoutParams(MATCH, MATCH))
        return page
    }

    /** Centres the lock's column, and lets it scroll if the keyboard leaves too little room. */
    private class ScrollingCenter(context: Context, child: View) : android.widget.ScrollView(context) {
        init {
            isFillViewport = true
            addView(FrameLayout(context).apply {
                addView(child, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
            }, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
    }

    /** Dots for what's typed, then 1-9, ⌫, 0, ✓. A saved PIN opens as soon as its length is typed. */
    private fun pinPad(column: LinearLayout, length: Int, done: (String) -> Unit) {
        val typed = StringBuilder()
        val dots = text("", 26f, ACCENT).apply { minHeight = dp(40) }
        fun show() {
            dots.text = when {
                typed.isEmpty() -> " "
                look.on -> beads(typed.length)
                else -> "●".repeat(typed.length).toList().joinToString(" ")
            }
        }
        show()
        column.addView(dots)
        val keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "⌫", "0", "✓")
        keys.chunked(3).forEach { row ->
            val line = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
            row.forEach { key ->
                line.addView(TextView(activity).apply {
                    text = key
                    textSize = 26f
                    gravity = Gravity.CENTER
                    setTextColor(Color.WHITE)
                    background = if (look.on) look.disc(paper = key[0].isDigit().not()) else GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(Color.argb(0x22, 0xFF, 0xFF, 0xFF))
                    }
                    look.ink(this, if (key[0].isDigit()) Look.Ink.BRIGHT else Look.Ink.WORDS, title = true)
                    // (The round button's shadow is under it, so its middle is a little higher.)
                    if (look.on) setPadding(0, 0, 0, dp(4))
                    setOnClickListener {
                        when (key) {
                            "⌫" -> if (typed.isNotEmpty()) typed.setLength(typed.length - 1)
                            "✓" -> if (typed.isNotEmpty()) { done(typed.toString()); typed.clear() }
                            else -> if (typed.length < 12) typed.append(key)
                        }
                        show()
                        if (length > 0 && typed.length == length) {
                            done(typed.toString())
                            typed.clear()
                            show()
                        }
                    }
                }, if (look.on) LinearLayout.LayoutParams(dp(74), dp(76)).apply { setMargins(dp(7), dp(2), dp(7), dp(2)) }
                else LinearLayout.LayoutParams(dp(72), dp(72)).apply { setMargins(dp(10), dp(8), dp(10), dp(8)) })
            }
            column.addView(line)
        }
    }

    /** [n] little round buttons in a row: how many numbers are typed. */
    private fun beads(n: Int): CharSequence = SpannableStringBuilder().apply {
        repeat(n) {
            if (it > 0) append(" ")
            append("●")
            val bead = look.dot(lit = true).apply { setBounds(0, 0, dp(18), dp(19)) }
            setSpan(ImageSpan(bead, ImageSpan.ALIGN_BOTTOM), length - 1, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    private fun passwordBox(column: LinearLayout, done: (String) -> Unit) {
        val box = EditText(activity).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
            hint = "Password"
            setSingleLine()
            look.field(this)
        }
        val send = {
            val t = box.text.toString()
            if (t.isNotEmpty()) {
                box.setText("")
                done(t)
            }
        }
        box.setOnEditorActionListener { _, action, event ->
            if (action == EditorInfo.IME_ACTION_DONE || event?.keyCode == KeyEvent.KEYCODE_ENTER) { send(); true } else false
        }
        column.addView(box, LinearLayout.LayoutParams(dp(260), ViewGroup.LayoutParams.WRAP_CONTENT))
        column.addView(link("Open") { send() }.apply {
            if (look.on) {
                background = look.button(main = true)
                look.ink(this, Look.Ink.BRIGHT, title = true)
                setPadding(dp(34), dp(10), dp(34), dp(14))
            }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { if (look.on) topMargin = dp(12) })
        box.post {
            box.requestFocus()
            (activity.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showSoftInput(box, 0)
        }
    }

    /** 3 by 3 dots: slide a finger over them. Gives the dots in order, like "0-4-8-5". */
    private class PatternView(context: Context, look: Look, private val done: (String) -> Unit) : View(context) {
        private val picked = mutableListOf<Int>()
        private var fingerX = -1f
        private var fingerY = -1f
        private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(0x88, 0xFF, 0xFF, 0xFF) }
        private val on = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ACCENT }
        private val path = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ACCENT
            strokeWidth = resources.displayMetrics.density * 5
            strokeCap = Paint.Cap.ROUND
            alpha = 0xCC
        }

        // The theme's round buttons, and the band that joins them (null: plain dots and lines).
        private val bead = if (look.on) look.dot(lit = false) else null
        private val beadOn = if (look.on) look.dot(lit = true) else null
        private val band = if (look.on) look.band() else null
        private val smooth = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

        private fun line(canvas: Canvas, ax: Float, ay: Float, bx: Float, by: Float) {
            val r = band ?: return canvas.drawLine(ax, ay, bx, by, path)
            val half = resources.displayMetrics.density * 6
            canvas.save()
            canvas.translate(ax, ay)
            canvas.rotate(Math.toDegrees(kotlin.math.atan2(by - ay, bx - ax).toDouble()).toFloat())
            canvas.drawBitmap(r, null, RectF(0f, -half, hypot(bx - ax, by - ay), half), smooth)
            canvas.restore()
        }

        private fun ball(canvas: Canvas, x: Float, y: Float, half: Float, lit: Boolean) {
            val p = (if (lit) beadOn else bead) ?: return
            p.setBounds((x - half).toInt(), (y - half).toInt(), (x + half).toInt(), (y + half).toInt())
            p.draw(canvas)
        }

        private fun center(i: Int): Pair<Float, Float> {
            val cell = min(width, height) / 3f
            return (i % 3 + 0.5f) * cell to (i / 3 + 0.5f) * cell
        }

        override fun onDraw(canvas: Canvas) {
            val r = min(width, height) / 3f
            for (i in 1 until picked.size) {
                val (ax, ay) = center(picked[i - 1])
                val (bx, by) = center(picked[i])
                line(canvas, ax, ay, bx, by)
            }
            if (picked.isNotEmpty() && fingerX >= 0) {
                val (ax, ay) = center(picked.last())
                line(canvas, ax, ay, fingerX, fingerY)
                ball(canvas, fingerX, fingerY, r * 0.11f, lit = true)
            }
            for (i in 0 until 9) {
                val (x, y) = center(i)
                if (bead != null) ball(canvas, x, y, r * if (i in picked) 0.26f else 0.19f, i in picked)
                else canvas.drawCircle(x, y, r * if (i in picked) 0.14f else 0.09f, if (i in picked) on else dot)
            }
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    picked.clear()
                    parent?.requestDisallowInterceptTouchEvent(true)
                    hit(e.x, e.y)
                }
                MotionEvent.ACTION_MOVE -> hit(e.x, e.y)
                MotionEvent.ACTION_UP -> {
                    fingerX = -1f
                    if (picked.isNotEmpty()) done(picked.joinToString("-"))
                    postDelayed({ picked.clear(); invalidate() }, 300)
                }
                MotionEvent.ACTION_CANCEL -> {
                    fingerX = -1f
                    picked.clear()
                }
            }
            invalidate()
            return true
        }

        private fun hit(x: Float, y: Float) {
            fingerX = x
            fingerY = y
            val r = min(width, height) / 3f * 0.35f
            for (i in 0 until 9) {
                if (i in picked) continue
                val (cx, cy) = center(i)
                if (hypot(x - cx, y - cy) <= r) {
                    picked += i
                    performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
                }
            }
        }
    }

    private fun text(words: String, size: Float, color: Int) = TextView(activity).apply {
        text = words
        textSize = size
        gravity = Gravity.CENTER
        setTextColor(color)
        look.ink(this)
    }

    private fun link(words: String, onTap: () -> Unit) = TextView(activity).apply {
        text = words
        textSize = 16f
        setTextColor(ACCENT)
        setPadding(dp(18), dp(18), dp(18), dp(10))
        look.ink(this, Look.Ink.ACCENT)
        setOnClickListener { onTap() }
    }

    private fun hideKeyboard(v: View) {
        (activity.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(v.windowToken, 0)
    }

    private fun dp(value: Int): Int = (value * activity.resources.displayMetrics.density).toInt()

    companion object {
        /** The heart on top of the lock's window, in dp. */
        private const val HEART = 76

        private const val KIND = "kind"
        private const val SALT = "salt"
        private const val HASH = "hash"
        private const val LENGTH = "length"
        private const val GRACE = "grace_ms"
        private const val WRONG = "wrong"
        private const val WAIT_UNTIL = "wait_until"
        private const val ITERATIONS = 120_000
        private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        private val BACKGROUND = Color.rgb(0x12, 0x10, 0x16)
        private val ACCENT = Color.rgb(0xFF, 0x6F, 0xA5)

        @Suppress("unused")
        private fun now() = SystemClock.elapsedRealtime()
    }
}
