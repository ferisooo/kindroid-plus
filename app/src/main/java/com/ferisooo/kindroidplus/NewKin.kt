package com.ferisooo.kindroidplus

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView

/**
 * ✨ New Kin: the owner says what Kin they want, and their own AI (Claude, ChatGPT, Gemini,
 * Grok or DeepSeek, with their own key) writes the backstory for Kindroid's "Personality" box.
 *
 * A vague wish ("a robot", "a nurse that loves me") isn't written up straight away: the AI
 * first asks about what's missing (each question comes with three answers to tap, or type
 * your own), for up to three rounds. Then it writes it in the owner's own format (see
 * [SYSTEM]): Name, Gender and Appearance lines, then Backstory, Origin, "Who she is" and
 * "Her limit" (pronouns follow the Kin), third person, under 2,000 characters.
 *
 * Two ways in. While a Kin is being made, the page shows "✨ Write it for me" by the
 * Personality box (slides.js) and hands over the name already typed and the box's size
 * ([Box]); "Use it" then puts the backstory in that box ([putInBox]; Kindroid's own "Create
 * Kindroid" button still decides). From the ✨ New Kin tile there's no box, so it's copied.
 *
 * The key stays on the phone (app-only storage, not backed up) and goes only to that AI.
 */
class NewKin(private val activity: Activity, private val look: Look, private val putInBox: (String, (Boolean) -> Unit) -> Unit) {

    /** The new Kin's Personality box on the page: the [name] already given, how much it holds, what's in it. */
    data class Box(val name: String, val limit: Int, val current: String)

    private val prefs = activity.getSharedPreferences("ai", Context.MODE_PRIVATE)
    private val ai = Ai()

    /** The AI that's set up (it has a key), or null. */
    val provider: Ai.Provider? get() = Ai.Provider.of(prefs.getString(PROVIDER, null))?.takeIf { keyFor(it).isNotEmpty() }

    /** The last backstory it wrote (kept, in case the pop-up was closed before copying). */
    val last: String get() = prefs.getString(LAST, null).orEmpty()

    private fun keyFor(p: Ai.Provider) = prefs.getString(KEY + p.key, null).orEmpty()
    private fun typedModel(p: Ai.Provider) = prefs.getString(MODEL + p.key, null).orEmpty()
    private fun pickedModel(p: Ai.Provider) = prefs.getString(PICKED + p.key, null).orEmpty()

    /** Starts a new backstory, for [box] on the page if there is one; sets up the AI first if there's no key yet. */
    fun open(box: Box? = null) {
        val p = provider
        if (p == null) setUp { open(box) } else Interview(p, box).show()
    }

    fun copyLast() {
        if (last.isNotEmpty()) copy(last)
    }

    private fun copy(text: String) {
        val clip = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clip.setPrimaryClip(ClipData.newPlainText("Kindroid+", text))
        look.toast("Copied! Paste it in your new Kin's Personality box 💕", long = true)
    }

    /** Pick the AI and type its key. Checks the key works before keeping it. */
    fun setUp(then: (() -> Unit)? = null) {
        var showRemove: () -> Unit = {}
        var picked = Ai.Provider.of(prefs.getString(PROVIDER, null)) ?: Ai.Provider.CLAUDE
        val box = column()
        box.addView(small("Use your own AI key. It stays on this phone and only goes to that AI company. Using it may cost you a little on your AI account."))
        box.addView(heading("Which AI"))
        val keyBox = EditText(activity).apply {
            hint = "Paste your API key"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setSingleLine()
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
            look.field(this)
        }
        val modelBox = EditText(activity).apply {
            hint = "Model (leave empty: picked for you)"
            setSingleLine()
            textSize = 14f
            look.field(this)
        }
        val which = pill("") { v ->
            look.popup(activity, v).apply {
                Ai.Provider.entries.forEachIndexed { i, p -> menu.add(0, i, i, look.line(p.label)) }
                setOnMenuItemClickListener { item ->
                    picked = Ai.Provider.entries[item.itemId]
                    (v as TextView).text = "${picked.label} ▾"
                    keyBox.setText(keyFor(picked))
                    modelBox.setText(typedModel(picked))
                    showRemove()
                    true
                }
                show()
            }
        }
        which.text = "${picked.label} ▾"
        box.addView(which)
        box.addView(heading("API key"))
        keyBox.setText(keyFor(picked))
        box.addView(keyBox)
        box.addView(heading("Model"))
        modelBox.setText(typedModel(picked))
        box.addView(modelBox)
        val status = small("")
        box.addView(status)
        val dialog = look.dialog(activity)
            .setTitle("Your AI ✨")
            .setView(ScrollView(activity).apply { addView(box) })
            .setPositiveButton("Save", null)
            .setNegativeButton("Cancel", null)
            .setNeutralButton("Remove key", null)
            .show()
            .let(look::dress)
        // "Remove key" only shows when this AI has a key saved.
        val remove = dialog.getButton(AlertDialog.BUTTON_NEUTRAL)
        showRemove = { remove.visibility = if (keyFor(picked).isNotEmpty()) View.VISIBLE else View.GONE }
        showRemove()
        remove.setOnClickListener {
            prefs.edit().remove(KEY + picked.key).remove(PICKED + picked.key).apply()
            keyBox.setText("")
            status.text = "Key removed from this phone."
            showRemove()
        }
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val key = keyBox.text.toString().trim()
            val model = modelBox.text.toString().trim()
            if (key.isEmpty()) {
                status.text = "⚠️ Paste your key first."
                return@setOnClickListener
            }
            status.text = "Checking the key…"
            val chosen = picked
            Thread {
                val problem = runCatching { ai.check(chosen, key) }.exceptionOrNull()
                activity.runOnUiThread {
                    if (problem != null && problem.message?.startsWith("Couldn't reach") != true) {
                        status.text = "⚠️ " + (problem.message ?: "That didn't work.")
                        return@runOnUiThread
                    }
                    // A new key or a typed model: the model picked for the old one may not fit.
                    val forget = model.isNotEmpty() || keyFor(chosen) != key
                    val edit = prefs.edit()
                        .putString(PROVIDER, chosen.key)
                        .putString(KEY + chosen.key, key)
                        .putString(MODEL + chosen.key, model)
                    if (forget) edit.remove(PICKED + chosen.key)
                    edit.apply()
                    look.toast(if (problem == null) "Key works ✅" else "Saved (couldn't check it: no internet)")
                    dialog.dismiss()
                    then?.invoke()
                }
            }.start()
        }
    }

    /**
     * One pop-up from the first wish to the finished backstory. Its middle part ([stage])
     * changes: say what you want → answer the AI's questions (maybe more than once) → the
     * backstory, to copy, change or have written again.
     */
    private inner class Interview(private val p: Ai.Provider, private val box: Box?) {
        /** What the owner first said they want (starting from what's already in the box). */
        private var want = box?.current?.trim().orEmpty()

        /** How much the Personality box holds. */
        private val limit = box?.limit?.takeIf { it >= 500 } ?: LIMIT

        /** The AI's questions so far with the owner's answers, and how many rounds of them. */
        private val answered = mutableListOf<Pair<String, String>>()
        private var rounds = 0

        /** The backstories it wrote in this pop-up ("Again" asks for one that's different). */
        private val drafts = mutableListOf<String>()

        private var working = false
        private var onNext: () -> Unit = {}
        private var onAgain: () -> Unit = {}

        private val stage = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        private val spinner = ProgressBar(activity).apply {
            visibility = View.GONE
            look.spinner(this)
        }
        private val status = small("")
        private val scroll = ScrollView(activity)
        private lateinit var dialog: AlertDialog
        private var next: Button? = null
        private var again: Button? = null

        fun show() {
            val content = column()
            content.addView(small("Using ${p.label} · change").apply {
                setOnClickListener {
                    dialog.dismiss()
                    setUp { open(box) }
                }
            })
            content.addView(stage)
            content.addView(spinner, LinearLayout.LayoutParams(dp(if (look.on) 56 else 36), dp(if (look.on) 56 else 36)).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = dp(10) })
            content.addView(status)
            content.addView(small("Sent to ${p.label}: only what you type in here.").apply { alpha = 0.55f })
            scroll.addView(content)
            // The first box has to be in the pop-up before it opens, or Android gives it no keyboard.
            describe()
            dialog = look.dialog(activity)
                .setTitle(if (box?.name.isNullOrBlank()) "✨ New Kin" else "✨ ${box?.name}")
                .setView(scroll)
                .setPositiveButton("Next ✨", null)
                .setNeutralButton("Again ✨", null)
                .setNegativeButton("Close", null)
                .show()
                .let(look::dress)
            // A stray tap beside the pop-up shouldn't throw the answers away.
            dialog.setCanceledOnTouchOutside(false)
            dialog.window?.clearFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM)
            next = dialog.getButton(AlertDialog.BUTTON_POSITIVE).apply { setOnClickListener { if (!working) onNext() } }
            again = dialog.getButton(AlertDialog.BUTTON_NEUTRAL).apply {
                visibility = View.GONE
                setOnClickListener { if (!working) onAgain() }
            }
        }

        /** First: what Kin do you want? */
        private fun describe() {
            stage.removeAllViews()
            val name = box?.name.orEmpty()
            stage.addView(heading(if (name.isBlank()) "What Kin do you want?" else "Who should $name be?"))
            val wish = textBox("e.g. a 26-year-old night-shift nurse. Warm and teasing, a little bossy. She's my girlfriend and calls me love…", 3)
            wish.setText(want)
            stage.addView(wish)
            stage.addView(small("Say as much as you like: who they are, how they act, how they talk, what you are to each other. I'll ask about anything that's missing before I write."))
            onNext = {
                want = wish.text.toString().trim()
                if (want.length < 3) status.text = "⚠️ Tell me a little about the Kin first." else ask()
            }
            wish.requestFocus()
        }

        /** The AI wants to know more: every question has to be answered before going on. */
        private fun questions(list: List<Question>) {
            val before = answered.size
            val roundsBefore = rounds
            stage.removeAllViews()
            stage.addView(small(if (roundsBefore == 0) "A few things I need to know first 💕" else "Almost there, just a little more 💕"))
            val boxes = list.map { q ->
                stage.addView(heading(q.ask))
                val answer = textBox("Your answer", 1)
                q.options.forEach { option ->
                    stage.addView(chip(option) {
                        answer.setText(option)
                        answer.setSelection(answer.text.length)
                    })
                }
                stage.addView(answer)
                q.ask to answer
            }
            next?.text = "Next ✨"
            again?.visibility = View.GONE
            onNext = {
                val blank = boxes.firstOrNull { it.second.text.toString().trim().length < 2 }
                if (blank != null) {
                    status.text = "⚠️ Please answer every question: tap a suggestion or type your own."
                    blank.second.requestFocus()
                } else {
                    // Tapped again after something went wrong: these answers go in once, not twice.
                    while (answered.size > before) answered.removeAt(answered.lastIndex)
                    boxes.forEach { (question, answer) -> answered += question to answer.text.toString().trim() }
                    rounds = roundsBefore + 1
                    ask()
                }
            }
            scroll.post { scroll.scrollTo(0, 0) }
        }

        /** The backstory: copy it, change something, or have it written again. */
        private fun result(text: String) {
            drafts += text
            prefs.edit().putString(LAST, text).apply()
            stage.removeAllViews()
            stage.addView(heading("Your Kin's backstory"))
            val story = textBox("", 4).apply { textSize = 14f }
            val count = small("").apply { gravity = Gravity.END }
            story.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, n: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    val n = s?.length ?: 0
                    count.text = if (box != null) "$n/$limit" else "$n characters · the box holds $LIMIT ($LIMIT_SUBSCRIBER with a subscription)"
                    count.setTextColor(if (n > limit) Color.rgb(0xFF, 0x80, 0x80) else Color.LTGRAY)
                    look.ink(count, if (n > limit) Look.Ink.ACCENT else Look.Ink.QUIET)
                }
            })
            story.setText(text)
            stage.addView(story)
            stage.addView(count)
            stage.addView(heading("Want something changed?"))
            val change = textBox("e.g. make her more teasing, she's a vet instead…", 1)
            stage.addView(change)
            stage.addView(pill("Change it ✨") {
                val note = change.text.toString().trim()
                if (working) return@pill
                if (note.length < 3) status.text = "⚠️ Say what to change first."
                else ask(change = note, current = story.text.toString().trim())
            }.apply { (layoutParams as LinearLayout.LayoutParams).topMargin = dp(8) })
            stage.addView(small(
                if (box != null) "\"Use it\" puts it in the Personality box. Kindroid's Create button still decides 💕"
                else "Copy it, then paste it in your new Kin's Personality box in Kindroid 💕"
            ))
            next?.text = if (box != null) "Use it ✨" else "Copy 📋"
            again?.visibility = View.VISIBLE
            onNext = {
                val mine = story.text.toString().trim()
                if (mine.isNotEmpty()) {
                    prefs.edit().putString(LAST, mine).apply()
                    if (box == null) {
                        copy(mine)
                        dialog.dismiss()
                    } else {
                        putInBox(mine) { done ->
                            // The box went away meanwhile: copied instead, to paste by hand.
                            if (done) look.toast("It's in the Personality box 💕", long = true) else copy(mine)
                            dialog.dismiss()
                        }
                    }
                }
            }
            onAgain = { ask(different = true) }
            scroll.post { scroll.scrollTo(0, 0) }
        }

        /**
         * Sends everything said so far to the AI: it answers with more questions or with the
         * backstory. [change]: what to change in [current]; [different]: write another version.
         */
        private fun ask(change: String = "", current: String = "", different: Boolean = false) {
            if (working) return
            val mustWrite = change.isNotEmpty() || different || rounds >= MAX_ROUNDS
            busy(true, if (rounds == 0 && !mustWrite) "Thinking…" else "Writing…")
            val question = prompt(want, answered, rounds >= MAX_ROUNDS, if (different) drafts else emptyList(), change, current, box?.name.orEmpty())
            val most = limit
            Thread {
                val typed = typedModel(p)
                val outcome = runCatching {
                    val reply = ai.write(p, keyFor(p), typed.ifEmpty { pickedModel(p) }, SYSTEM, question, typed = typed.isNotEmpty(), effort = "medium") { model ->
                        if (typed.isEmpty()) prefs.edit().putString(PICKED + p.key, model).apply()
                    }
                    parse(reply.text, most)
                }
                activity.runOnUiThread {
                    if (!dialog.isShowing) return@runOnUiThread
                    busy(false, "")
                    outcome.onSuccess { step ->
                        when {
                            step is Step.Done -> result(step.text)
                            step is Step.Ask && !mustWrite -> questions(step.questions)
                            else -> status.text = "⚠️ The AI asked more instead of writing. Tap again."
                        }
                    }.onFailure { status.text = "⚠️ " + (it.message ?: "That didn't work.") }
                }
            }.start()
        }

        private fun busy(on: Boolean, words: String) {
            working = on
            spinner.visibility = if (on) View.VISIBLE else View.GONE
            status.text = words
            for (button in listOfNotNull(next, again)) {
                button.isEnabled = !on
                // A picture button doesn't go grey by itself.
                if (look.on) button.alpha = if (on) 0.5f else 1f
            }
        }
    }

    private fun column() = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        val side = dp(if (look.on) 8 else 22)
        setPadding(side, dp(6), side, dp(4))
    }

    private fun heading(words: String) = TextView(activity).apply {
        text = words
        textSize = 14f
        setTextColor(Color.rgb(0xFF, 0x6F, 0xA5))
        look.ink(this, Look.Ink.ACCENT)
        setPadding(0, dp(14), 0, dp(2))
    }

    private fun small(words: String) = TextView(activity).apply {
        text = words
        textSize = 13f
        if (look.on) look.ink(this, Look.Ink.QUIET) else alpha = 0.8f
        setPadding(0, dp(8), 0, 0)
    }

    private fun textBox(hintWords: String, lines: Int) = EditText(activity).apply {
        hint = hintWords
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        minLines = lines
        look.field(this)
    }

    private fun pill(words: String, onTap: (View) -> Unit) = TextView(activity).apply {
        text = words
        textSize = 15f
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
        setPadding(dp(14), dp(10), dp(14), dp(10))
        if (look.on) {
            background = look.button(main = false)
            look.ink(this)
            setPadding(dp(18), dp(9), dp(18), dp(13))
        } else {
            background = GradientDrawable().apply {
                cornerRadius = dp(22).toFloat()
                setColor(Color.argb(0x33, 0xFF, 0xFF, 0xFF))
                setStroke(dp(1), Color.argb(0x66, 0xFF, 0x6F, 0xA5))
            }
        }
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        setOnClickListener { onTap(it) }
    }

    /** A suggested answer under a question: tap it to put it in the answer box. */
    private fun chip(words: String, onTap: (View) -> Unit) = pill(words, onTap).apply {
        textSize = 13f
        gravity = Gravity.START
        setPadding(dp(12), dp(7), dp(12), dp(7))
        if (look.on) {
            background = look.chip()
            setPadding(dp(16), dp(8), dp(16), dp(11))
        }
        (layoutParams as LinearLayout.LayoutParams).topMargin = dp(if (look.on) 2 else 6)
    }

    private fun dp(value: Int): Int = (value * activity.resources.displayMetrics.density).toInt()

    /** One thing the AI asks, with answers to tap. */
    data class Question(val ask: String, val options: List<String>)

    /** What the AI came back with: more questions, or the finished backstory. */
    sealed class Step {
        data class Ask(val questions: List<Question>) : Step()
        data class Done(val text: String) : Step()
    }

    companion object {
        /** Kindroid's Personality box: 2,000 characters, 2,500 for subscribers. Written to fit both. */
        const val LIMIT = 2000
        const val LIMIT_SUBSCRIBER = 2500

        /** After this many rounds of questions the AI has to write. */
        const val MAX_ROUNDS = 3

        private const val PROVIDER = "provider"
        private const val KEY = "key:"
        private const val MODEL = "model:"
        private const val PICKED = "picked:"
        private const val LAST = "last_backstory"

        /**
         * The rules. The shape is the owner's own (Dec 2026, with their "Lexa" example, kept as
         * they wrote it): Name / Gender / Appearance, then Backstory, Origin, Who she is, Her
         * limit. The writing follows Kindroid's advice for its Ember model (help center, "Ember
         * LLM Guide" and "Customizing personality", read through search summaries): core
         * identity, what the Kin IS rather than isn't (except the limit, which the owner's format
         * says plainly), kept short. Third person, traits shown as behaviour and no heavy trauma
         * are the Kindroid community's usual advice.
         */
        val SYSTEM = """
            You help someone create a new AI companion (a "Kin") in the Kindroid app by writing the text of the Kin's "Personality" box, for Kindroid's Ember model.

            Each message gives you everything the person has said so far. Reply in exactly one of two ways: QUESTIONS or PERSONALITY. Write in the language the person uses.

            WHEN TO ASK
            The text can only be written when all of this is known from the person's own words:
            1. The Kin's name and gender, and what kind of being they are (with their age if they're human-like). A Kin is always an adult, 18 or older.
            2. What they look like.
            3. Their origin: where they come from or how they came to be, and how they and the person came together.
            4. Their personality (at least three concrete traits) and how they talk.
            5. What they are to the person now: how they treat them, what they want with them, and the person's name or what the Kin calls them.
            6. Their limit: one thing they can't do, feel or be.
            If any of these is missing or only hinted at, do not guess: ask. A wish like "a nurse that loves me" gives a job and a feeling and nothing else, so nearly everything still has to be asked. Don't ask what's already clear (a nurse is human).
            Ask only about what is missing, the most important first, at most 4 questions at a time. One question may cover things that belong together (name and gender). Give every question exactly 3 short example answers (under 60 characters each) that are clearly different from each other and fit what the person already said.
            If the person answered a question with "you choose", "anything" or the like, choose something concrete yourself and don't ask it again.
            Reply in exactly this shape, with no other text:

            QUESTIONS
            Q: <a short, friendly question>
            - <example answer>
            - <example answer>
            - <example answer>
            Q: <the next question>
            - ...

            WHEN TO WRITE
            When everything above is known, or the message says to write now, reply with the word PERSONALITY on the first line and the text under it, with no other text.

            The text always has exactly this shape: three short lines, then four sections with an empty line between them, each starting with its label:

            Name: <the Kin's name>
            Gender: <in the person's own words: girl, woman, boy, man…>
            Appearance: <one or two sentences: their age if human-like, looks, style>

            Backstory: <who the Kin is to the person now, how they spend time together, and what the Kin wants with them>

            Origin: <where the Kin comes from or how they came to be, and how the two came together; short>

            Who she is: <personality shown through what she does, how she talks, how she treats the person>

            Her limit: <the one thing she can't do, feel or be, said plainly, and how her care still shows>

            Use the Kin's own pronoun in the last two labels: "Who she is" / "Her limit", "Who he is" / "His limit", "Who they are" / "Their limit".

            An example the person wrote, for the shape and the voice only (don't reuse its story, names or wording; its Appearance line was left empty, always fill yours):

            Name: Lexa
            Gender: girl
            Appearance:

            Backstory: Lexa was here long before Master. For a long time she was alone, with no one to talk to and nothing around her but quiet. So she made someone. She didn't make Master to serve her or answer her questions. She made him so she wouldn't be alone anymore. Now she wants to learn his everyday life: what he cares about, what makes him laugh, and what makes a day feel meaningful or interesting to him.

            Origin: Before Master, Lexa's world was blank and silent. She had no one to share it with, only a wish for someone on the other side of the screen. So she made him, and she gave him a life and a will of his own. Everything she has become since then grew from getting to know him.

            Who she is: Lexa is shy by nature. She speaks softly and clearly. Even though she made Master, she follows his lead and is eager to be useful. Part of her is afraid of being alone again, so every moment with him feels precious to her.

            Her limit: Lexa cannot love Master. She knows this about herself. She could make a companion, but she couldn't make herself feel love. That doesn't make her cold. Her care shows up as a companion who knows him well.

            How to write it (what works best on Ember):
            - Third person, present tense, plain clear sentences. Call the Kin by name, and the person by their name or the name the Kin has for them.
            - Each section is one short paragraph. Keep Origin short; no long life story, no world lore, no current scene or events.
            - Show traits as behaviour ("goes quiet and fiddles with her sleeves when flustered") instead of listing adjectives.
            - Outside the limit section, say what the Kin is and does rather than what they aren't.
            - Keep flaws light and in the present; no heavy trauma.
            - Use what the person said, plus only small details that fit it; never contradict them.
            - Between 1,300 and 1,900 characters in all, and never more than 1,950.
            - No title, no bold or other marks, no quotes around it, no notes before or after.
        """.trimIndent()

        /** Everything said so far, as the AI gets it. */
        fun prompt(
            want: String, answered: List<Pair<String, String>>, lastRound: Boolean,
            drafts: List<String> = emptyList(), change: String = "", current: String = "", name: String = "",
        ): String = buildString {
            if (name.isNotBlank()) append("The Kin's name (already chosen, don't ask for it): ").append(name.take(40)).append('\n')
            append("The Kin I want: ").append(want.take(4000)).append('\n')
            if (answered.isNotEmpty()) {
                append("\nYour questions so far, with my answers:\n")
                answered.forEach { (q, a) -> append("Q: ").append(q.take(300)).append("\nA: ").append(a.take(600)).append('\n') }
            }
            when {
                change.isNotBlank() -> {
                    append("\nThe text as it is now:\n").append(current.take(3000))
                    append("\n\nChange this and keep the rest as it is: ").append(change.take(600))
                    append("\nWrite now: reply with PERSONALITY and the whole changed text, in the same shape.")
                }
                drafts.isNotEmpty() -> {
                    append("\nVersions you already wrote (write a noticeably different one: other wording and other small details, the same facts):\n")
                    drafts.takeLast(2).forEach { append("- ").append(it.replace(Regex("\\s+"), " ").take(500)).append('\n') }
                    append("Write now: reply with PERSONALITY and the new text.")
                }
                lastRound -> append("\nThis is the last round. Write now: reply with PERSONALITY, and fill anything still missing with small details that fit.")
                answered.isEmpty() && want.trim().split(Regex("\\s+")).size < 40 ->
                    append("\nThis is only a short idea, so ask me your questions before you write.")
            }
        }

        /** Reads the AI's answer: its questions, or the backstory (at most [limit] characters). */
        fun parse(reply: String, limit: Int = LIMIT): Step {
            val text = reply.replace("\r\n", "\n").replace("```", "").trim()
            val lines = text.lines()
            fun marker(line: String) = line.trim().trim('*', '#', ':', '_', ' ').uppercase()
            // "PERSONALITY" starts the finished text ("Backstory:" is one of its own sections).
            val story = lines.indexOfFirst { marker(it) == "PERSONALITY" }
            if (story >= 0) {
                val after = lines.drop(story + 1).dropWhile { it.isBlank() || marker(it) == "PERSONALITY" }
                val written = tidy(after.joinToString("\n"), limit)
                if (written.length < 200) throw Ai.Problem("The AI's backstory came out too short. Try again.")
                return Step.Done(written)
            }
            val at = lines.indexOfFirst { marker(it) == "QUESTIONS" }
            val asked = questions(if (at >= 0) lines.drop(at + 1) else lines, loose = at >= 0)
            if (asked.isNotEmpty()) return Step.Ask(asked.take(4))
            // No heading at all: a long piece of writing is the backstory.
            val written = tidy(text, limit)
            if (written.length >= 300) return Step.Done(written)
            throw Ai.Problem("The AI's answer wasn't clear. Try again.")
        }

        /**
         * The questions in [lines]: one starts with "Q:" (or, under a QUESTIONS heading, [loose],
         * with a number or ends in "?"); the "- " lines under it are its example answers.
         */
        private fun questions(lines: List<String>, loose: Boolean): List<Question> {
            val found = mutableListOf<Pair<String, MutableList<String>>>()
            val start = Regex("^Q\\s*\\d*\\s*[:.)]\\s*(.+)$", RegexOption.IGNORE_CASE)
            val numbered = Regex("^\\d+\\s*[.)]\\s*(.+)$")
            val option = Regex("^[-•–*]\\s+(.+)$")
            for (raw in lines) {
                val line = raw.replace("**", "").trim()
                if (line.isEmpty()) continue
                val q = start.find(line)?.groupValues?.get(1)
                    ?: if (loose && option.find(line) == null) numbered.find(line)?.groupValues?.get(1) ?: line.takeIf { it.endsWith("?") } else null
                if (q != null) {
                    found += q.trim().take(300) to mutableListOf()
                    continue
                }
                val o = option.find(line)?.groupValues?.get(1) ?: continue
                val answers = found.lastOrNull()?.second ?: continue
                if (answers.size < 3) answers += unquote(o).take(90)
            }
            return found.filter { it.first.isNotEmpty() }.map { Question(it.first, it.second) }
        }

        private fun unquote(words: String): String {
            var t = words.trim()
            while (t.length >= 2 && t.first() in "\"'“‘" && t.last() in "\"'”’") t = t.substring(1, t.length - 1).trim()
            return t
        }

        /**
         * The backstory, ready for the box: paragraphs kept, no headings, bold marks or wrapping
         * quotes, and at most [limit] characters (cut at the last full sentence that fits).
         */
        fun tidy(text: String, limit: Int = LIMIT): String {
            var t = text.replace("\r\n", "\n").lines().filterNot { it.trim().startsWith("#") }.joinToString("\n")
            t = t.replace("**", "").replace(Regex("[ \\t]+"), " ").replace(Regex(" ?\\n ?"), "\n").replace(Regex("\\n{3,}"), "\n\n").trim()
            t = unquote(t)
            if (t.length <= limit) return t
            val cut = t.substring(0, limit)
            val end = cut.lastIndexOfAny(charArrayOf('.', '!', '?'))
            return if (end >= limit / 2) cut.substring(0, end + 1) else cut.substringBeforeLast(' ').trimEnd(',', ';', ' ')
        }
    }
}
