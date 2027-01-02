# Notes for Claude

**Kindroid+**: an Android app that shows kindroid.ai in a WebView, so the owner
logs in once and stays logged in, with the Kin's selfies taking turns as the
chat background (the selfie slideshow).

- Pure Kotlin, **no libraries** (no AndroidX), plain `Activity`, views built in
  code. Same setup as the owner's `ferisooo/Android-File-Hider`.
- minSdk 26, compile/target SDK 36, AGP 8.11.1, Kotlin 2.2.20, Gradle 8.14.3.
- Package `com.ferisooo.kindroidplus`. `MainActivity.kt` (the WebView, sign-in
  pop-ups, uploads, offline note, fast reopen, singleTask, lock timing, start
  over), `Slides.kt` (the 🖼 button and "Kindroid+ 💕" pop-up; the page
  bridge; the hidden gallery pass), `Lock.kt` (app lock), `MyPictures.kt`
  (own pictures), `Ai.kt` and `NewKin.kt` (✨ New Kin: a backstory written with
  the owner's own AI key), `Look.kt` (the themes, and the app's screens in them),
  `assets/slides.js` (everything on the page) and `assets/look.js` (the
  page in the theme's look).
- Kindroid's real site is **kindroid.ai** (the owner said kindroid.com; both
  are kept in the app). Login is by email code; "Sign in with Google" is
  blocked by Google inside apps.
- Code comments and UI text: short plain English for a non-technical person.

## How kindroid.ai works (from its public web code, Nov 2026)

Researched by the owner's PC session from the public JS (no login), so field
names come from code; nothing was checked against a live account.
- Next.js pages router. A Kin's chat is `/v2/chat/<kin id>`; group chats
  `/v2/chat/group/<id>`. The selfie gallery is a sheet on the chat page
  (`?gallery=1&media=photo|video`).
- Chat background: `<div class="…_backdrop" aria-hidden="true">` (absolute,
  inset 0, z-index 0) holding a div with an inline `background-image`, opacity
  and blur. Class names are CSS-module hashes that change per deploy: match by
  shape. With no background set an "ambience" div shows instead.
- Selfies: Firestore `Users/<uid>/AIs/<kin>/Selfies` (videos: `VideoSelfies`),
  ordered by `timestamp`; fields url, thumbnail_url, status, deleted,
  output_moderation_status, blocked_for_native_policy, native_sfw_policy.
  A url may be `"!enc:"` + CryptoJS AES with the uid as passphrase.
  Images on storage.kindroid.ai (storage2 is rewritten to storage).
- Login: Firebase (project kindroid-ai), kept in IndexedDB
  `firebaseLocalStorageDb` / `firebaseLocalStorage`, row
  `firebase:authUser:…` → `value.uid`, `value.stsTokenManager.accessToken`.
  REST API is api.kindroid.ai with that token as Bearer. Don't call
  `v1/view-selfies` (it marks selfies seen).
- **App Check** (reCAPTCHA Enterprise, auto refresh): Firestore answers 403
  without it (build 4 on the owner's phone). The page's own token is in
  IndexedDB `firebase-app-check-database` / `firebase-app-check-store`
  (keyPath compositeKey, value {token, expireTimeMillis}); it goes along as
  `X-Firebase-AppCheck`. Never try to mint one.
- The gallery's query: orderBy timestamp desc, limit 12 (startAfter for more),
  sometimes a tags filter; database "(default)".
- The Firestore read works with the App Check pass (the PC session checked it
  logged in, build 7). Selfie `url`s open ("!enc:") to bare storage **paths**
  ("users/<uid>/…/<id>.jpg"): Kindroid's resolver puts them on
  `https://storage.kindroid.ai/` (http(s) stays, storage2 → storage). Builds
  4-7 dropped them (found 0); `fullUrl` fixes it, and `lighter` asks Kindroid's
  resizer (`/cdn-cgi/image/width=1080,fit=scale-down,format=auto/<path>`).
- Scene setting: the location-pin button (aria-label "Scene setting") opens the
  "Set the scene" sheet; a React-controlled `<textarea maxlength=160
  placeholder="location, attire, activity, time, etc.">` (or the "Suggested
  scene" `…_suggestion-input`), saved only by Kindroid's Save button (POST
  api.kindroid.ai/v1/update-info {ai_id, current_scene}). Filled with the
  native value setter + an "input" event.
- Sheets are `[role=dialog]` / `[aria-modal]` and add no history entry.
- Kin settings ("Personality" tab, sheet on the chat page): React-controlled
  textareas by id, no auto-save ("Save Personality" footer, POST
  v1/update-info with the changed fields): kin-backstory-v2 (Personality,
  2500 subscriber / 2000), kin-memory-v2 (Key Memories, 1000 / 500),
  kin-developed-self-v2 (800), kin-durable-facts-v2 (1200),
  kin-ongoing-context-v2 (800), kin-directive-v2 (250),
  kin-example-message-v2 (750), kin-additional-context-v2 (5000 / 2500),
  kin-scene-v2 (160), kin-call-directive-v2, kin-away-directive-v2.
- Message box: `<textarea class="…_input" aria-label="Message" maxlength=4000>`;
  on phones Enter is a newline, sending is the right-hand button ("Send
  message"). The wand ("Suggest a message") is Kindroid's own reply suggestion.
- VideoSelfies: video_url (+ image_url poster), same "!enc:" + path; mp4/webm on
  storage.kindroid.ai with CORS and range requests. The owner's Kins had none
  (Nov 2026), so videos are untested against real data.
- Message bubbles (CSS module, e.g. `DSWNqq_bubble`): `…_bubble-self`
  (background `var(--chat-message-color-self, var(--color-cta))`, #964f43 dark)
  and `…_bubble-other` (`var(--chat-message-color-other,
  var(--chat-message-surface-other))`, near black), `…_bubble-bare` for media
  and voice notes, `…_bubble-wrap` around them. Kindroid has no see-through
  bubbles: its background presets (Balanced / Focused / Immersive) only set
  background opacity, blur and a fade of the top of the message list.

## Selfie slideshow

`assets/slides.js` runs on every Kindroid page (once per page, at commit and
finish; it ticks every second and follows the SPA's moves). In a Kin's chat it
reads the selfies with Firestore's REST API (`runQuery`, 100 a page, up to
1000, read only) using the page's own login, drops the ones Kindroid's gallery
hides, opens `!enc:` addresses (its own MD5 + the browser's AES-CBC), and
crossfades them in a layer of its own inside Kindroid's backdrop (copying the
chosen background's opacity and blur onto an inner `dim` layer over solid
black: the owner saw Kindroid's own background "ghost" through when the whole
box copied the opacity, build 14). It sends the page's App Check pass
(waits up to a minute for a fresh one), asks 100 at a time with only the
fields it needs, and if that's turned down (400/403) asks exactly like the
gallery (12 at a time, whole documents, up to 300). Backup: while the photo
gallery is open (a "Generate Photo Selfie" button), the big pictures around it
are kept in localStorage `kp-selfies:<kin>` (newest first, Next.js `/_next/image`
addresses unwrapped) and used when the list can't be read; a turned-down read
waits 5 minutes before asking again.
When the list can't be read the page asks the app (`needGallery`) to look
through the gallery itself: `Slides.gatherFrom` opens
`/v2/chat/<kin>?gallery=1&media=photo` in a hidden WebView behind the real one
(drawn, so it loads like it's on screen; never leaves kindroid.ai, no sound,
no pop-ups) running slides.js in "gather" mode: it scrolls the gallery's
scroller to the bottom again and again and keeps what it shows (a new one goes
right after the known one before it), done after 12 s with nothing new, 150 s,
or (for a Kin looked through before) 24 known ones in a row. At most every 6 h
per Kin (prefs `gathered_at:<kin>`), stopped when the app leaves.
Speeds 1 s to 5 min (ticks every 250 ms; the crossfade is under half a slide).
While a sheet is open the page tells the app (`bridge.sheet`): the 🖼 button
hides and back runs `__kpCloseSheet` (Escape, then a close button, then
history.back) instead of leaving the chat. WebView debugging is turned off.
**See-through message boxes** (drop-down "Boxes": Solid / See-through 55%
(default) / Very see-through 25% / Invisible (no colour, edge or shadow; the
words get a 1-2 px black outline all round, a big dark glow hugging them and
weight 600, and the slideshow picture is a little darker (`dim`'s opacity × 0.8
over the black box, the same as `brightness(0.8)` without a filter), since white words were hard to read on
bright skin (owner, builds 16 and 17); a dark radial "cloud" behind the box was
tried and looked like a smudge). With any see-through choice (not Solid) the
owner's own words are mint green (#7dff9b) and the Kin's soft pink (#ff8fc8),
on the bubble and its p/span/em/i/strong/b/a (owner's ask, build 18);
no blur, the owner found the blur made it look blurry):
a <style id="kp-bubbles">
that mixes the bubble's own colour with transparent, matched by
`[class*="_bubble-self"]` / `-other`, not bare or wrap ones. Random (every one once before repeats),
newest or oldest first; 5 s to 5 min. It reads the list again every 10 min.
`Slides.kt`: settings in prefs "slides" (on, order, seconds, button_at), read
by the page through a bridge with a made-up name per run; the page reports
what it found, shown at the bottom of the settings pop-up. The 🖼 button shows
only in a Kin's chat, sits at the right edge and can be dragged up or down.
Tested in headless Chromium on a pretend chat page (fake Firestore, CryptoJS
values, md5 against Node), not against the real site.

## What the slideshow shows (build 9)

Each Kin's photos ("Selfies") and video selfies ("VideoSelfies") are read
newest first in one go (no per-order lists; "oldest" turns the list round),
plus my pictures. Items are `{kind: photo|video, url, poster, key, at}`;
`itemsFor` picks what the "Show" choice (photos / videos / my pictures) and
"⭐ Favorites only" allow (no favorites starred: all show), sorted by `at`.
A video slide is a muted, looping `<video>` in the layer (poster as its
background), loaded to `canplay` first (15 s at most), shown at least one play
(up to a minute); the old layer's video is stopped and taken out after the
fade. Favorites: `localStorage kp-favs:<kin>` (keys are the picture's own
address); `__kpOpenFavorites` is a page overlay (role=dialog, so the 🖼 button
hides and back = Escape closes it) with every item, tap to star;
`__kpStarCurrent` stars the one showing. My pictures (`MyPictures.kt`): picked
with the Photo Picker (Android 13+) or the file picker, copied into
files/mine/<uuid>.jpg (≤ 2048 px, turned upright), served to the page by
`shouldInterceptRequest` at https://kindroid.ai/__kindroidplus/mine/<name>,
listed through `bridge.myPictures()` (re-read when `mineGen` changes).

## 📌 Wallpaper: one video (or picture) instead of the slideshow (build 19)

The owner asked to set a generated video as the chat background (Kindroid only allows
photos; its video menu has no such choice, owner's screenshot Dec 2026). Kindroid's menu for
a video selfie (a sheet of tiles: Delete video, Copy debug logs, Add Tags, Extend Video, Rerun
Video, View prompt, Share to profile, Copy seed, Save to device, Copy prompt, then "Hide") gets
one more tile: `wallpaperTile` finds it by its words (XPath for text nodes with "elete", then
"Delete video" and at least 2 other menu words close by), copies Kindroid's own "Save to device"
tile (link, ids and disabled taken off, the icon swapped for lucide's "image" with the same
class and size, words "Set as wallpaper" / "Remove wallpaper") and puts it right after the last
tile. Its touches stop there (the sheet never sees them). Which video: what was tapped just before
the menu opened (`taps`, kept when the menu first shows), looking outward from it for one video
or one big picture (`mediaNear`), matched to the Kin's video list by storage path (the file or
its still, `storagePath` unwraps `/_next/image` and `cdn-cgi/image`); else the biggest video on
screen, the last one that played, an id in the gallery's address, or the Kin's only video; a
video not in the list is used by its own https address. Then Kindroid's "Hide" is clicked.
Kept per Kin in localStorage `kp-wall:<kin>` ({kind, url, poster, key, id, mine}); `itemsFor`
then gives just that one (whatever Show / Favorites say) and a single item is never shown
again, so a video loops on. The app is told (`bridge.wallpaper("on" | "off" | "missing")`):
"on" turns the slideshow switch on. Also: 📌 on every item of the ⭐ screen (sets it and closes),
"📌 Keep the one showing as wallpaper" in the ⭐ Favorites tile (`__kpPinCurrent`), and the Show
tile reads "📌 Wallpaper" with "Back to the slideshow" (`__kpUnpin`). Tested in headless
Chromium on a pretend menu (pieces of words, a thumbnail's ⋯, `/_next/image` stills), not
against the real site.

## 🎬 Smooth video motion (builds 24-26, switch under the slideshow one, on by default)

The owner asked for videos at 60 fps. A `<video>` only shows the file's own frames, so
`attachSmooth` blends them: two canvases over the video in its layer (object-fit cover, like
the video); on each new frame (`requestVideoFrameCallback`) it's drawn on the spare canvas,
which goes on top and fades in (Web Animations, linear, over the time between frames, so it runs
on the compositor), while the other one is set fully showing underneath. Output is one frame
behind. The frame rate comes from `mediaTime` / `presentedFrames` steps (middle of the last 15)
and goes to the app (`fps` in the report: "🎬 This video: N frames a second, smoothed to 60 ✨").
Off, not supported, or 45+ fps: the canvases hide and the plain video shows. Videos also drop
the `blur()` copied from Kindroid's background (other filters stay): blurring a playing video
can make the phone skip frames. Taken out with the video (`clearLayer` → `detachSmooth`).
Tested in headless Chromium with a 15 fps webm (15 measured, 67 ms fades, canvases take turns).

**Loop** (build 26): the video keeps its plain `loop`, and when it starts again (`mediaTime`
goes back) its last frame, still on the top canvas, is copied to a third "tail" canvas on top
(z 3) that fades out in 250 ms (`LOOP_FADE_MS`, ease-out) over the start. Build 25 used two
copies of the video with a 0.9 s crossfade before the end: the owner found it slow and the chat
glitchy, so it's gone (one video, one decoder). Frames are drawn at most 1280 px
(`MOST_PX`) on solid canvases (`alpha: false`, contexts kept). Smoothing off: plain loop, no
fade. `detachSmooth` takes all three canvases out (a left-behind tail per slide was caught in
testing). Tested: a 2 s, 15 fps webm faded each time at 0.01 s into the start, 3 canvases per video.

**Fit** (build 28): the owner found videos zoomed in (cover cut the sides off on a tall phone)
and liked how they looked with the keyboard open (shorter chat, whole width). `fitMedia` (each
tick and on resize): when the box is taller than the video (cutting > 3% off the sides) the
video, its smoothing canvases and the still under it use `contain` (middle); otherwise `cover`
at 50% 30% as before. The bands get `addFill`: a 40 px wide canvas with the video's first frame
(drawn once, canvas `filter` blur, 45% black over it) stretched under the video, shown only with
`contain`; `clearLayer` takes it out. Photos still fill the screen. Tested in headless Chromium
(400x800 with a 320x480 video: contain + fill; 400x420: cover, fill hidden).

## 🎨 The themes (Jan 2027, "Theme" row in the 🖼 pop-up, pink by default)

The owner's asks: "make this project 2D non flat but also non 3D. no svg, shapes or vexes
[vectors]. only high quality assets you can find online not coding your own assets", "no
realistic assets!", and warm themes from red, yellow, blue, pink, green, orange and rainbow.
So: ready-made, hand-drawn raster art (soft, layered, glossy), recoloured per theme, nothing
drawn or rendered by us and no photos. It replaced the Blender 3D look (builds 33-34; in git
history before this). Prefs "slides", `theme` (a key of `Look.Theme`, or `plain` = exactly the
flat look from before; someone who had switched `look3d` off gets plain). Every place asks
`look.on` first.
- **Art** (`assets/art/<theme>/*.webp`, shared by app and page, 4 pixels to a dp): made by
  `tools/art/make.py` from CC0 packs on OpenGameArt: pzUH's "Free Game GUI" (windows, ribbon,
  buttons, ticks, white signs) and "Casual Game Button Pack" (pills, discs, message boxes),
  DeadKir's "Cartoon backgrounds" (the forest). It cuts them, recolours in OKLab, calms the
  shine and darkens boxes until their words stand out (`readable`). Boxes are 9-slice: the cut
  sizes are in three places that must agree (make.py's `nine`, `Look.CUTS`, look.js's `CUTS`).
  `art/icons` are Noto emoji pictures by code, `art/signs` the kit's white signs (`-dark`: brown,
  for light pages), `art/fonts` Fredoka (titles, buttons), Nunito 600 / 800 and Noto Color Emoji
  (10.7 MB, most of the APK's 14 MB; one file, so joined emoji work). Credits and licenses:
  `assets/art/LICENSES.txt`. opengameart.org can't be reached from the sandbox; Hugging Face's
  `nyuuzyou/OpenGameArt-CC0` dataset has the packs.
- **Colours**: defined once, in `Look.Theme` (the page gets them through `settings().look`);
  make.py has its own main / deep / paper / night, and the same `me` / `kin` words.
  Pink and rainbow keep the owner's mint words and pink Kin words in see-through boxes.
- **App** (`Look.kt`): own drawables `Slab` (9-slice), `Single`, `Panel`, `Forest` (sky and trees
  drift apart a little; still when the phone's animations are off), `Heart` (loading). Pop-ups:
  `look.dialog(activity)….show().let(look::dress)` (title on a ribbon that sticks out over the
  window, lists dressed through a wrapped adapter so their height is right), drop-downs
  `look.popup` with lines through `look.line` (their window has to be a resource:
  `drawable-xxxhdpi/menu_<theme>.9.png`, styles `ArtPopup.*`), notes `look.toast`. New text:
  `look.ink(view, ink)`. Things always on screen dress again through `look.changed`.
- **Page** (`look.js`, run by `Slides.inject` after slides.js, not in the hidden gallery page):
  one style `kp-look` (fonts and colours by overriding Kindroid's own `--v2-…` values on <html>,
  the forest at night as `--v2-page-gradient`, message boxes as `border-image`s, solid / -55 / -25
  by the "Boxes" choice, none for Invisible) and marks `data-kpl` (buttons: pill / card-<kind>-R,
  typing boxes: well-<kind>-R; kind: main = Kindroid's main colour, night, paper = light) and
  `data-kpl-icon`. Buttons in a colour of their own (a red Delete) are left alone. Kindroid's line
  icons are known by a hash of their shapes (`ICONS`, from its public code) and get a Noto picture
  or a sign; ones not in the table stay lines, hearts and stars only change once filled in. Looks
  the page over at most once a second, when something changed. Plain takes everything off again.
  The app serves the files at `/__kindroidplus/art/<folder>/<name>` (`Look.serve`).
- **The app's icon**: Noto's sparkling heart on the pink forest (made by make.py `shared`).
- Tested: pretend chat and sheet pages with Kindroid's real CSS in headless Chromium (every
  theme, all "Boxes" choices, dark and light, ⭐ screen, New Kin pill, pictures forbidden, theme
  changed and plain while open: the page's HTML is back exactly as it was; 2 ms of work a second
  with 600 messages at a quarter of the speed), the real kindroid.ai front and login pages (no
  login), and the app's screens drawn with Robolectric (Android 8, 14, 16; not in the project).
  Not in a real chat or on a phone.

## 🔒 App lock (`Lock.kt`)

PIN (4-12 numbers; a saved one opens as soon as its length is typed), pattern
(3x3 dots, at least 4) or password (at least 4 characters, NFC). Only a salted
PBKDF2-HMAC-SHA256 hash (120,000 rounds) in prefs "lock". Five wrong tries:
wait 30 s, doubling up to 5 min (kept across restarts). It locks at start and
when the app comes back after being away (right away, or after 1 / 5 minutes),
not after the app's own pickers (`awayForPicker`). The lock screen is a view on
top of everything; pop-up windows can't open over it; with a lock the
recent-apps picture is hidden (Android 13+). "Forgot?" = start over: clears the
page's storage, cookies, WebStorage, all prefs and my pictures, then recreates
(the Kindroid account is untouched; log in again).

## ✨ New Kin: a backstory from what the owner wants (`NewKin.kt`, Dec 2026)

Two ways in:
- **While a Kin is being made** (build 31; the owner's screenshot showed nothing
  there, since the 🖼 button only shows in a chat with no sheet open): the last
  step is a sheet over the Kins list titled "Craft <name>'s personality", with
  "Generate personality & greeting", a "Personality *" box (counter "0/2500",
  placeholder "Their history, traits, how they speak..."), a "Kindroid
  Greeting *" box (0/750), a footer with "Create Kindroid" and "Tie a persona".
  slides.js (`newKinBox`: the "Craft …'s personality" title, pieced together
  from React's separate text nodes, or a "Create Kindroid" button; then the
  textarea with that placeholder, else the one with maxlength ≥ 2000) puts a
  pill "✨ Write it for me" (`#kp-new-kin`, on `document.body`) in the box's
  title row left of its counter (`counterOf`); it follows the sheet's scroll and
  hides when the row is covered or scrolled away (`elementFromPoint`). Never in
  a Kin's settings (no title, no Create button), where the owner wanted no
  pills. A tap → `bridge.newKin({name, limit, current})`; the pop-up then knows
  the name (not asked again), starts from what's in the box, and "Use it ✨"
  fills the box (`__kpPutBackstory`: native value setter + "input"; copied
  instead if the box is gone). Kindroid's "Create Kindroid" still decides.
- **The ✨ New Kin tile** in the 🖼 pop-up ("Write a backstory…", "Copy the last
  backstory", "Your AI and key…"): no box there, so the result is copied.

The owner picks Claude, ChatGPT, Gemini, Grok
or DeepSeek and pastes a key (prefs "ai", app-only storage, allowBackup off;
checked by listing models, which costs nothing). One pop-up, three stages:
1. "What Kin do you want?" (free text).
2. The AI's questions, when the wish is vague ("a robot", "a nurse that loves
   me"): each with three answers to tap or a box to type in; every one must be
   answered. At most 3 rounds (`MAX_ROUNDS`), then it has to write.
3. The backstory in a box to edit, with a counter, "Change it ✨" (say what to
   change), "Again ✨" (a different version) and "Use it ✨" / "Copy 📋". The
   last one is kept (prefs "ai", `last_backstory`).

Each step is one stateless call: `prompt` sends the wish, every question and
answer so far, and what's asked for now; the AI answers `QUESTIONS` ("Q:" lines
with "- " example answers) or `PERSONALITY` + the text (not "BACKSTORY": that's
one of the text's own sections), read by `parse` (forgiving about bold marks,
numbers, code fences, a missing heading). The AI must know before writing: name,
gender and kind of being (age if human-like, always adult), looks, origin and
how they came together, 3+ traits and how they talk, what they are to the owner
now and what the Kin calls them, and their limit.

**The owner's format** (build 32, their "Lexa" example is in `SYSTEM` word for
word, for shape and voice only):
`Name:` / `Gender:` (their words: girl, boy…) / `Appearance:` lines, then
paragraphs `Backstory:` (who the Kin is to the owner now, what they want),
`Origin:` (short), `Who she is:` and `Her limit:` (one thing the Kin can't do,
feel or be, said plainly; labels follow the Kin's pronoun: he / His, they /
Their). Writing rules from Kindroid's help center for its Ember model ("Ember
LLM Guide", "Customizing personality", read only as search summaries because
kindroid.ai is blocked in the sandbox) plus the community's usual advice: core
identity, third person present tense, traits shown as behaviour, what the Kin IS
rather than isn't (except the limit), no heavy trauma, 1,300-1,900 characters
(the box holds 2,000, or 2,500 for subscribers; `tidy` cuts at a sentence under
the box's size). Build 30-31 wrote plain paragraphs without labels.

The earlier AI ideas (✨ Ideas pills on the scene and Kin settings boxes,
"💬 What to say?" over the message box, `Ideas.kt`) were removed at the owner's
ask in build 29, which also wiped a saved key once; they're in git history.

`Ai.kt`: plain HttpURLConnection, never through the page. Claude: Messages API,
`claude-opus-5-5`, effort from the caller (medium for backstories),
`fallbacks: "default"` with beta `server-side-fallback-2026-07-01`,
anthropic-version 2026-10-21, refusal → plain words. ChatGPT / Grok / DeepSeek:
chat completions (no token limits; temperature 1.3 only on DeepSeek, the others
refuse sampling settings). Gemini: generateContent with `x-goog-api-key`,
thoughts left out. For the non-Claude ones the model is picked from the key's
own model list (`pickModel`: newest general one), remembered, and picked again
if it goes away; a typed model is never swapped.
Tested on the JVM (`parse`, `tidy`, `prompt`) and with stand-in Claude models
given the real prompts (a vague wish got 4 questions with 3 answers each; with
the answers in, a 1,364-character text in the owner's format, "Who he is" / "His
limit" for a boy); the pill in
headless Chromium on a pretend "Craft stella's personality" sheet (place, tap,
filling the box, scrolling, not in a Kin's settings). Not against a real key or
the real site, and the pop-up itself only on the phone.

## While the Kin's menu is open

From the PC session's build 10 and 15 tests: the 🖼 button also hides
while the Kin's menu has the chat card peeked aside (`[class*="_card-peeked"]`,
`bridge.cover`; back there is left as Kindroid has it). While the Kin's menu is open (chat card peeked), the
slideshow box turns plain dark (`darkenForMenu`: Kindroid's black, pictures
hidden, videos paused, no new slides): the owner's screenshot showed the menu's
words unreadable over a selfie. The PC session's emulator lost its Kindroid login after
updating 7 → 10, but only "Forgot?" touches the login in this app and it wipes
everything (other site data was still there), so the cause wasn't found here.

## The chat's bars (Bars tile: Slim / Clear / Hide, all on by default)

The 🖼 pop-up is a grid of same-size tiles, 3 a row (`tile`, `menu`; a short
last row is padded): Order, Speed, Boxes / Show, ⭐ Favorites, 📱 Pictures /
✨ New Kin, Bars, 🔒 Lock.
From kindroid.ai (mapped and tried live by the PC session): top
`…_header-overlay > header.…_row-wallpaper` (dark glass, 44 px buttons), bottom
`…_input-overlay > …_wrapper-wallpaper > …_bar` (Message box, + / wand / mic,
"Chatting as"); both overlay a full-height list that keeps room for them
itself (a ResizeObserver on the composer). `<style id="kp-bars">`: Slim (less
padding, 36 px buttons and avatar), Clear (no glass or blur, words and icons
with a shadow, buttons a faint dark disc), and `html.kp-bars-away` slides both
off with the separate CSS `translate` (adds to Kindroid's own keyboard lift).
Clear by look (build 27; the owner's screenshot showed both bars still dark with Clear on, so
Kindroid's parts had probably changed: the header is now a rounded card with a grab handle, the
bottom a rounded card): `clearBars` finds the bars from what's in them (the header overlay's
`<header>` or a wide `<header>` near the top; the Message box), goes out while it's still only a
bar (`barRoot`: under 45% of the screen high, no bubbles / backdrop / the other bar), adds both
overlays, and marks anything at least 60% of the screen wide and 20 px high that paints a
colour, gradient, backdrop blur or shadow, itself or its ::before / ::after
(`data-kp-clear="x b a"`); the kp-bars style makes those see-through. Small things (round
buttons, grab handle, "Chatting as") keep their look. Once a second; Clear off takes the marks off.
`barsTick`: away after 4 s without a touch; never while typing (focus or text
in the Message box, `kb-open`, composer data-attributes), recording, a reply
coming (button labels), attachments, a sheet or the Kin's menu; a new message
brings them back; while away a tap brings them back and is swallowed (it
doesn't open a message), a scroll leaves them away; the 🖼 button hides
with them.

Back (`__kpBack`, from `Slides.back`): closes a sheet (`__kpCloseSheet`) or the
Kin's menu (its own `…_card-tap-close` on the peeked chat card, else Escape,
then history.back); only when nothing was open does the app go back a page or
hide (build 15 hid the app from the Kin's menu). The app's own pop-ups take the
window focus (`onWindowFocusChanged` → `Slides.hold` → `__kpHold`): the bars
stay while one is open (they used to slide away behind the 🖼 pop-up and the
next tap was swallowed). While away, nothing inside the bars takes a touch.

## Shorter voice bars

Kindroid's voice player (module eArjsW_: `…_card` in a `…_voice-drawer` with
···, ▷, the waveform `[role=slider][aria-label="Seek voice audio"]`, 0:00)
fills the bubble; bars are counted from the waveform's width (ResizeObserver,
width/6). `<style id="kp-voice">` fixes the waveform at 140 px (the card stops
growing); seeking uses the slider's own size. Always on.

## Building

- **CI** (`.github/workflows/build.yml`) builds a release APK on every push to
  `main` or `claude/**` and publishes release `build-N`. Phone download link:
  https://github.com/ferisooo/kindroid-plus/releases/latest/download/KindroidPlus.apk
- Signed with `app/debug.keystore` (password `android`) on every build, so new
  APKs install over old ones and the login is kept. Don't replace it.
- In the cloud sandbox: with dl.google.com allowed (it was in Jan 2027), get
  Google's command line tools, `platforms;android-36` and `build-tools;35.0.0`,
  then `ANDROID_HOME=… ./gradlew assembleRelease` works (under a minute). The app's
  screens can be drawn without a phone with Robolectric 4.16 (NATIVE graphics, in a copy
  outside the project; `android.useAndroidX=true` in that copy, and when Maven Central answers 429,
  `robolectric.dependency.repo.url` = Google's mirror maven-central.storage-download.googleapis.com/maven2). Without the SDK, to
  check the Kotlin compiles: Kotlin 2.2.20's `kotlinc` (JetBrains' GitHub releases) and
  `org.robolectric:android-all` 16-robolectric-* from Maven Central, then
  `kotlinc -jvm-target 17 -Xnullability-annotations=@android.annotation:ignore -cp android-all.jar -d out app/src/main/java/**/*.kt`.
  Resource and layout problems only show in the CI build or on the phone.
- kindroid.ai and storage.kindroid.ai can be reached from the sandbox since Jan 2027 (the owner
  allowed them), public pages only: the owner tests what's behind the login on the phone.
