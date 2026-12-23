# MindWheel for Android

The phone companion to [MindWheel](https://github.com/MadsLangkilde/mindwheel-macos) on the Mac. The Mac is the server; the phone talks to it over one TLS WebSocket on
the same network or over Tailscale. The contract is [`docs/remote-api.md`](https://github.com/MadsLangkilde/mindwheel-macos/blob/main/docs/remote-api.md) in the [MindWheel repo](https://github.com/MadsLangkilde/mindwheel-macos).

## Build

Needs JDK 21 and the Android SDK (`local.properties` with `sdk.dir`, not committed).

```sh
export JAVA_HOME=$(/usr/libexec/java_home -v 21)
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest    # JVM unit tests
```

Kotlin, Jetpack Compose and Material 3 in one `app` module (`dk.langkilde.mindwheel`), minSdk 29, targetSdk 36,
compileSdk 37 (the current AndroidX and OkHttp releases need it).

### Signing

Android only updates an app with a build signed by the same key, so every computer that builds MindWheel for the
phone (and MindWheel's own test builds there) signs with one shared key. It is never committed: the repository is
public, and the key would let anyone make an update that reads the app's data. Copy the key file to each computer
(`~/.android/mindwheel.keystore`, private to you) and point Gradle at it in `~/.gradle/gradle.properties`:

```properties
mindwheel.signing.storeFile=/Users/<you>/.android/mindwheel.keystore
# Only when the key has its own passwords or alias (the defaults are those of an Android debug key):
# mindwheel.signing.storePassword=…
# mindwheel.signing.keyAlias=…
# mindwheel.signing.keyPassword=…
```

Without the property, the computer's own debug key signs, and a phone with a build from another computer has to
uninstall it (losing its pairing) before this one installs.

## Pairing

1. On the Mac: Settings → Remote → turn it on → Show Pairing Code.
2. On the phone: Scan the QR code (or paste the `kb://pair?…` invite under "Paste the invite instead").
3. Check the 6-digit code and tap Pair. An expired or used code says so, with Scan again.

The phone can be paired with several Macs and talks to one at a time. For each it keeps the hosts, port, certificate
fingerprint, device token and the phone's own scope there, encrypted with an Android Keystore key
(`store/PairingStore.kt`; a phone paired before this moves its one Mac over by itself). It trusts only the certificate
whose SHA-256 matches that Mac's pinned fingerprint; pairing the same Mac again replaces its entry. Pair another Mac
from Connection → Pair another Mac or "Which MindWheel?"; the others stay. Switching (the MindWheel chip, or
Connection) disconnects, connects to the other Mac and starts every screen over, so nothing
of the last Mac stays on screen; not while the phone records a meeting. Removing a Mac asks first. If a Mac removes
the phone, the app goes back to pairing and offers the other Macs. The phone never asks for, receives or stores an
API key.

**Which MindWheel?** (`ui/MacChoice.kt`): with more than one place to connect to (two paired Macs, or one Mac with
several instances) the app asks first, with a card per Mac (online dot, when it was last used, its instances), the
last one used preselected. "Remember this choice" skips the question at start unless that Mac can't be reached. The
chip beside Plan | Build on every tab root (the Mac's name, or just its icon when there's no room) opens the same
choice as a sheet, as does "Choose another MindWheel" on the offline card. When to ask, the preselection and the
fallback are plain Kotlin (`MacChoice`) with tests. Each Mac instance keeps its own cache and Home layouts.

## Connection

`remote/ConnectionMachine.kt` decides what the phone shows (tested without a network): a quiet "Connecting to
<Mac>…" on the first try, "Retrying in Ns" with Retry now after a failure (backoff 1, 2, 4, 8, 15, 30 s), and after
four failed tries "Can't reach <Mac>" with the reason and what to check (same Wi-Fi or Tailscale, MindWheel open, Remote
on). It starts over and tries at once when the network changes or the app comes to the front.

Only a closed socket or a socket that has gone silent is lost connection: a slow or failed request never is. OkHttp
pings every 15 s, and a socket that sends nothing for 45 s while a request waits (`Liveness`) is closed and opened
again. Coming back from the background (`ForegroundPolicy`): after a few seconds it sends `ping` (which a busy Mac
answers at once) and moves to a fresh socket only when that goes unanswered within 4 s; after 20 s or more it opens a
fresh socket beside the old one, says hello on it and moves over (`RemoteConnection.freshSocket`), and the same
happens when the phone changes network. Answers due on the old socket still arrive there. All of it is silent: the
screens keep what they showed, and what changed is fetched again once.

**Requests** (`remote/Requests.kt`): at most 4 reads at once, the rest wait their turn; writes go one at a time, in
the order they were made. A write made while the phone reconnects waits (up to 2 minutes) and goes out once it is
connected, showing as pending in place ("Sends when connected" on a message); only one that never left the phone is
sent again, so nothing goes twice. Change events that come in bursts are folded into one refresh per screen, 0.3 s
after the last (`remote/Coalesce.kt`), and Home asks for `sessions.list` once for all its tiles.

Nothing reflows when the Mac goes away. After about 4 s actually disconnected (`OverlayGate`, counted again each time
the app comes to the front, so a blip or a reconnect after the background never shows) a translucent
blurred scrim covers the app with a small card: "Reconnecting to <Mac>…" or what else is happening, a quiet pulse,
Retry now (Start or Restart MindWheel when that helps), Choose another MindWheel when there are several, and "Your
changes are kept". It takes taps but changes nothing underneath: scroll positions, edit mode (a tile being dragged
is dropped where it is), text being typed and open sheets stay, and it fades away on reconnect. It is the one thing
that floats over content. The pairing screen still shows when nothing is paired; the Connection tile and Settings
say the state in words.

**Cache** (`remote/ResponseCache.kt`): every read the app sends (`sessions.list`, `session.get` from the start,
`tracker.items`, `action.run` of a `.list`/`.status`/`.get`… action, and so on) is kept by method and params, per Mac
instance, so one Mac's data never shows for another. A screen draws what is cached at once (a spinner only when
there is nothing), refreshes in the background and changes in place, with a thin line under the top bar while it
does. Identical reads in flight are one request; a read within 5 s of the last answer isn't sent again unless the
list is pulled; a slow old answer never overwrites a newer one. The Mac's events and every write mark what they
touch as stale. Lists and the last 8 sessions are also kept on disk, encrypted with a Keystore key
(`store/CacheFiles.kt`), never an incognito session. A session opens with what was there last time, at the place
it was left (or at the bottom when there's more), and asks only for what is new (`since`). Back from a session
keeps the list as it was.

## Permissions

| Permission | For |
|---|---|
| Camera | Scanning the pairing code |
| Microphone, notifications | Voice and live meetings, kept alive with the screen off (foreground service) |
| Nearby devices (Bluetooth) | Talking through a headset or the car |
| Screen capture (asked each meeting) | Sending screenshots to the meeting notes |
| Install unknown apps | Installing test builds; the Test screen walks you through allowing it |
| Request uninstalling apps | Removing a copy of a test app signed with another key, so its build can install (Android asks first) |

## Navigation

Plan and Build are two apps in one. A compact **Plan | Build** switch sits at the top of every tab's root; switching
changes the bottom tabs, Home and the accent colour (Plan the brand teal, Build violet, `ModeAccent` in
`ui/Theme.kt`), with a light haptic tick and a quick cross-fade. Both modes' screens and tab bars stay composed, each
in its own colours (the other mode is made ready a moment after start), so a switch builds and fetches nothing: it
fades one over the other in the draw phase, and only the switch and the top bar change colour. The hidden mode is
transparent, takes no touches or back, is left out for TalkBack, its loads wait until it shows again and its breathing
dots and shimmers rest. Each mode keeps its own selected tab and each tab its own back stack, so switching back
returns to exactly where you were; the app opens in the mode last used. When the
other mode has something that waits for you, its segment carries the count.

**Bottom tabs** (a floating glass capsule, `GlassTabBar` in `ui/GlassChrome.kt`; a `NavigationRail` from 600 dp):
Home, three places the user picks, and More. The page scrolls under it and under the glass top bar; lists pad by the
bars' heights so nothing is ever left hidden under them (`claimBars`/`scrollUnderBars`), and screens with a composer
keep it above the bar.

- Plan by default: Home · Sessions · Knowledge · Meetings · More.
- Build by default: Home · Sessions · Factories · Work · More.

The free slots take the phone's own places (Sessions, Knowledge, Meetings, Voice in Plan; Sessions, Factories, Work,
Test, Voice in Build) or any of the mode's `app.structure` sections that none of those holds (Settings → Customise…).
A tab shows a number only as a small coral badge, for things that wait for you and that its screen lists: sessions
that need you, factory questions, Build's overview session, the Inbox, and facts to approve on Knowledge. Plain totals
show nothing. **More** lists the mode's places that aren't tabs (in the Mac's order), then those that are everywhere
(Ask MindWheel, Voice, Usage, Projects, Instances, Network, Other MindWheels, Skills and plugins, All actions, People,
Tags, Private and shared), then Settings. The project picker is at the top of Home and More; the MindWheel chip in
the top bar picks the Mac.

On a tab's root the top bar has the switch, the MindWheel chip, the tab's own action (Home: Edit; Sessions: +, a new session in the mode)
and a mic that opens Ask MindWheel with live voice starting. Deeper in it has back, the screen's title and a session's
menu. No floating buttons. Connection problems and notices show under the top bar, in the layout.

`ui/PhoneNav.kt` works out the tabs, More, badges, the Sessions tab's glance and where a notification lands, and
`ui/Navigation.kt` holds where the user is (`NavState`), drawn by Navigation 3 (`ui/NavHost.kt`) and saved across
rotation and process death; both are pure and unit tested. Back:

1. pops the current tab (detail, then list, then the tab's root);
2. from another tab's root, goes to the mode's Home as it was left;
3. from Home's root, closes the app.

Tapping the tab you're on takes it back to its root, and at the root scrolls its list to the top. A notification or
link switches to its mode and tab first (More when no tab holds it), then opens the screen.

**Home** is each mode's own dashboard of tiles: 2 columns on a phone, 4 on a wide window, packed first-fit in the
user's order so there are never holes (`ui/DashboardLayout.kt`, `ui/TileGrid.kt`). Every tile comes in three sizes,
each with a fixed shape (`TileMetrics`), so a tile never changes size with its data: **small** (1×1, square: its icon,
one big number, a one-line label), **wide** (2×1, half a square high: title and number, up to 2 compact lines, "+N
more") and **large** (2×2, square: title and number, up to 6 rows with a second line, inline actions such as a
question's options, Dismiss, Allow and Always Allow, and See all). Rows only grow with large text. Tiles show more than
a number, drawn natively (`ui/TileCharts.kt`, the data shaping in `ui/TileData.kt`, tested): a small tile adds one
mini visual, a wide one a visual and a line or two, a large one the full visual with its list or legend. Needs you
stacks an icon per kind (question, refused tool, work item, factory) with how long the oldest has waited and an age
on each row; Working now has a live strip per session (a breathing dot, its step, a progress line and the time it
has run) and a ring of one segment per session that turns while any run; Factories a lane bar per factory (up next,
working, needs you, in review, done), a legend and done per day; Latest builds the last ten as squares (green worked,
red failed, violet building with a moving light); Pull requests a ring of to review, waiting, approved and changes
asked; Usage a gauge per limit; Today the working day with its meetings and a marker for now; My work and Backlog a
bar by state with the types; follow-ups and reminders new this week. **Statistics** charts what happened each day
(`stats.summary`; an older Mac's phone counts sessions and builds itself) as bars, a line, an area, a ring of each
count's share or a calendar, for one count or two, over 7 to 90 days. Values grow, sweep or roll in; only live things
loop, and nothing moves with the phone's animations off. Every chart has a spoken summary, and a visual that fills a
tile keeps whole pieces and says "+N more" rather than cut one off. A tile that has never loaded shows a shimmer in
its visual's shape. Every tile can be customised (`ui/TileOptions.kt`, drawn by `ui/TileVisualViews.kt`): its visual,
from those that fit its data (a count, a series over time, a breakdown, groups, a list, a value against a limit: number,
number and sparkline, bars, bars across, line, area, ring, gauge, segmented bar, stacked bars, dot grid, calendar,
list, progress), its colour (Auto, the mode's, or ten that read on glass in light and dark, none orange or amber), how
breakdowns are coloured (by meaning, shades, many colours), the details that apply (rows 1–8, legend, values, subtitle,
range, what it counts, which factory or app, density) and its card (glass, tinted glass, solid). The gear in edit
mode or a long press → Customise… opens a glass sheet with a live preview at the tile's size; options are kept with
the layout per mode and Mac, and the Statistics tile's older options carry over. A long press that moves drags the
tile instead. Edit lets you drag tiles into place while the
others reflow (the lifted tile grows a little and glows), cycle a tile's size small → wide → large, remove it (–) and
add others from a sheet with a preview at the real size; Reset to default is in the sheet. Layouts are kept on the phone per mode and per Mac instance, with the mode's last layout as the
fallback. The old Home card setting became tiles once. Factories and Work open with a strip of small tiles (one per
factory; pull requests, your items, the latest build) you rearrange and hide the same way, in one row or two.

## Look

Dark first: near-black ink (#0B0F12) under a faint radial glow of the mode's accent; light is a cool paper (#F6F7F8).
Plan is teal (#19A7B8 dark, #0B4F5C light), Build violet (#A78BFA dark, #6D28D9 light). What needs you is in the
mode's accent; coral is only the tiny count spark on badges; sea green is what runs, green what's done, slate what
waits; warnings are neutral or the error red, never amber or orange (`ui/Theme.kt`, contrast checked in `ThemeContrastTest`). Cards are
frosted glass (`ui/Glass.kt`): a translucent layered fill, a 1 px highlight along the top, a soft shadow; one radius
scale (`Radii`: 28 tiles, 20 cards, 14 chips). The top bar and the tab bar are real glass: what scrolls under them is
blurred (Haze, Android 12 and later; a denser tint below 12), as are sheets (the window behind blurs) and the offline
message. Icons are MindWheel's own set (`ui/MwIcons.kt`, generated from the 24 px, 1.75 stroke SVGs), not Material's. Titles, tile numbers and the mode switch are in Space Grotesk (OFL, bundled in
`res/font`, licence in `assets/licenses`); body text is the system's with tabular digits. The mode switch is a glass
capsule whose indicator springs across with a glow; badges are small coral dots with a number. In the tab bar a
liquid pill slides to the selected tab, stretching as it goes; that tab's icon turns filled, glows and grows a little. Rows
are airy with inset hairline separators, status dots glow, chips are outlined glass. Long lists, Home and the chat
fade out under the top and bottom edges once something is scrolled under them. Motion is a short spring (about a
third of a second, `ui/Motion.kt`), and snaps when the phone's animations are off: factory cards fly to their new lane
and new ones slide in; questions and their cards open in place and fold away once answered; rows that leave a list
(an answered Needs you item) fold away while the rest move up; tile numbers roll to their new value. Connection → Look switches to the wallpaper's colours on Android 12 and later.

## Screens

The **project** (the picker on Home and More): the Mac's scopes by project (the project-wide scope first), the phone's own choice
kept per Mac and independent of the Mac's unless **Switch the Mac too** is ticked (or "Make … current on the Mac");
Manage projects… opens Projects.

- **New session** (Ask MindWheel, the Sessions tab's +, the mic in the top bar): what it can do and things to try.
  Nothing is made until you write or say something; then `session.new` starts a session in the mode's space and the
  phone's project with it as the first message (in Plan an assistant session, which can do anything MindWheel can),
  and the session opens in place of this screen; every list of sessions loads again at once, so it shows there.
  Started while a factory's screen is open (New session there, or the board's ⋮ → New session
  about it), it is a Build session about that factory (`factory`, in the factory's scope). **Incognito**, switched on
  before writing anything, starts it incognito (`incognito: true`): not saved, nothing from it goes into the
  knowledge base, and it's gone when MindWheel closes on the Mac. Sessions are saved by themselves, where they
  belong; there is nothing to save or abandon.
- **A session**: an incognito one says so in a quiet line at the top. The transcript, with the steps Claude takes (commands, files read, searches) folded into one
  "Working… · n steps" row between messages, showing the latest step; tap it to see every step and command. A
  reply that asks ends with a ```` ```choices ```` block: its options are buttons that wrap (the recommended one
  filled), active only on the latest reply while the session waits for you; a tap sends that option (`choices multi`:
  tick several, then send). Older replies' options show as plain text. A ```` ```previews ```` block (pictures or
  pages of the options, for the Mac) isn't shown as text; when the Mac attaches the previews to the reply
  (`previews{id, titles}` on a `session.get` item), a card under it says "Review n options" with their titles and
  opens them as one slideshow in the in-app web view (`preview.get`, `index.html` and the slides it links to; pinch
  to zoom). That goes for every reply with `previews`, whether or not it has choices, older ones too. Without
  `previews` (an older Mac, or a reply that only links), the phone previews what the reply links to itself: Markdown
  links and images, `<…>` and bare http(s) URLs, each titled by its text (or a label before it, else the file or
  site name) and taken as a picture, a video or a page (`ReplyLinks`, tested). A "Preview n links" card under the
  reply lists them. Opening one (from the card or by tapping a link in the reply) asks "Open in the app or in the
  browser?" ("In the app" / "In Chrome", the phone's default browser by name), with "Always do this"; Connection ›
  Links changes it again (Ask / In the app / In the browser). In the app it is a slideshow (Preview screen): swipe
  or use the arrows; pictures are fetched like a browser would (its user agent, redirects, GitHub `blob`, Dropbox
  and Drive links to the file itself, `http` tried over https), told apart by their bytes rather than the type the
  site claims (`Sniffed`, tested), and pinch, double-tap and pan before the slideshow takes the gesture; an SVG or
  a picture the phone can't decode shows in a zoomable web page, and a page that comes back shows as a page.
  Videos play in a zoomable page; pages open in a web view with a loading bar and, when one fails, why and Open in
  the browser. Every web view zooms, also pages whose viewport forbids it (`WebZoom` rewrites it, tested), and
  keeps its gestures from the slideshow; the Mac's previews slideshow too. The bar on top has the title, Open in
  <browser> (also in its ⋮ menu, with Copy link), and n/N with arrows. A slide that shows one of the reply's
  options (an option's name in its title or file name) says which, and while the reply waits for an answer offers
  "Choose <option>", sent like the reply's own buttons.
  Files the reply names on the Mac (`/Users/…/x.png`, `~/…/x.html`, or a previews block's paths) are listed in the
  same card as "On the Mac: <file>", with a note that they can be viewed here once MindWheel on the Mac is updated
  (`ReplyParts.previewsOf`, tested). A session that put a question to the overview session (`asks{question, options}`) shows it in a card
  above the message box: an option's button, or anything typed, answers it (`session.send`); the card goes once the
  Mac no longer lists the question. When Claude was refused a tool, a card says
  what and offers **Allow for this session** (`session.allow`) and **Always Allow** (`session.allow_always`, for every
  session from now on; hidden when the Mac doesn't know it). Home's Needs you tile and a factory's Needs you card
  offer both too. A session that asks whether to move its work item on the board (`trackerAsk`) gets a card headed
  "Move #N on the board?" with an X that closes it without moving anything (`dismiss`), the item's title, a quiet
  line with its type, state, board column and tracker, and what happened. Its primary button moves it to the
  suggested board column ("Move to In PR (stays In Progress)": an Azure DevOps column can keep the state), else sets
  the suggested state; **Another column or state…** lists the board's columns and the type's states;
  **Leave It**; and a "Remember:" row (`session.tracker`; `remote/TrackerAsk.kt`, tested). Home's Needs you tile
  offers the primary move, Another column or state… (opens the session), Leave It and Close. A session that needs you always shows what to answer:
  its question with the options as buttons and a field for your own words, or, when the transcript holds nothing to
  answer, a card with the question the Mac sent (`question`, else `waitsFor`); never a Needs you mark on nothing. A
  yes-or-no question without options gets Yes and No (Ja and Nej in Danish). One whose last reply only ends in a
  question (`waitsForReply`) is "Waiting for your reply" in lists, quietly, not Needs you.
  The session's ⋮ menu archives it or shows it on the
  Mac; in Build it also has **Test**: one "Deliver …" per target of the session's project (`test.status`, then
  `test.deliver` with the session), or what a target still needs and the Test screen. The build installs by itself
  when it's ready. Where a usage limit stopped it shows once, as a quiet line with an hourglass. Its header says
  when a limit stopped it ("Limit · carries on 14:32") and, in Build, where its code is (In main, PR #12 open,
  Branch only…) with a sentence on what that means. Grouping and choices are `remote/ChatRows.kt` and
  `remote/ReplyParts.kt`, both tested.
- **The message box** (every session and New session): type and the button sends; empty, the button starts **live
  chat**. Live chat listens, sends what you said (`spoken: true`, so the Mac asks Claude for a short spoken answer;
  older Macs ignore it), says a short acknowledgement at once (varied, never the same twice in a row, in English or
  Danish after `voice.config`'s language), reads the reply aloud as it arrives (no Markdown or code; options read out
  briefly), and listens again. Talk over it or tap Stop to interrupt; End or the button stops it. From New session the
  first thing said starts the session. It keeps going with the screen off (the microphone notification has End). The
  turn-taking is `voice/LiveChatMachine.kt`, tested without a phone. Each state (heard so far, thinking, reading the
  reply, listening, paused) fades into the next in a place of its own, and one that lasts under a quarter of a
  second doesn't show (`voice/PhaseDisplay.kt`, tested); the list follows what grows at its end only while you are
  at the end. While a usage limit is reached every message box
  is locked: what you typed stays, sending and live chat are off, and a line above the box says when you can send
  again. A message the Mac refuses (`limited`) goes back in the box, and why shows under the top bar.
- **Sessions** (Plan): every Plan conversation, however it was started (Sessions, Research, Ideas, a discussion, a
  follow-up, a meeting, a goal, an entry, Ask), grouped by kind as on the Mac, with "needs you" and running state;
  "Older · n" and "Archived · n" folded at the bottom. Archive or restore with a swipe, a long-press, or the
  session's ⋮ menu; Undo shows in the bar at the bottom. Tapping an archived one asks "Bring “…” back?": Bring Back
  brings it back with `session.restore` and opens it (a Mac without it: `session.archive` with `archived: false`);
  if the Mac no longer has it, it leaves the list and the Mac's words show at the bottom. A conversation that lives
  elsewhere (a meeting's chat, a goal's coach, Ask) only comes out of the archive, with where it lives and Open.
  **Sessions** (Build): first **Software factories**, the factories of the phone's project (`factories.status` with
  `scope`), each with the sessions started about it (`aboutFactory`) under it; then the other sessions by project,
  helpers under their lead, each with where its code is. A session a usage limit stopped says when it carries on.
  New session opens the New session screen.
- **Home**: a dashboard: the day and how many things need you, what needs you as tiles (the Mac's `overview`), Ask
  MindWheel, quick actions (talk, meeting on the Mac or the phone, new session, all actions), the meetings still to
  come today with Start on Mac, then sessions that wait for you or are working. Each tile opens just what it counts:
  **Facts to approve** (`facts.pending`, every scope; a Mac without it gets the current scope's Proposed facts),
  follow-ups on you or waiting on others, factory questions or factories running. **Facts to approve** lists them by
  scope, each new fact or change to a fact (which one, and why) with **Approve** and **Decline** (`facts.decide`); a
  decided card goes at once and the Mac's words say what became of it.
- **Overview** (Build's start): tiles for **Need you** and **Working now**, each opening only those sessions grouped
  by project (`needsYou`; `busy` or `working`: the same rule as the count), Facts to approve, your work items and
  pull requests to review.
- **Backlog**: your or everyone's work items; open one to change state, assign, comment. New work item.
- **Voice** (More, or Home's Talk): a hands-free conversation with the brain (`voice.start`), which reaches every
  action; action cards show what was done and its data. Starting and ending fade between the start panel and the
  conversation; the state (listening, thinking, speaking, paused) crossfades in a line of fixed height, Stop and
  Resume keep their place, and what you say shows as your message from the first word.
- **More**:
  - **Update MindWheel** (also in Settings → Connection; only when `hello.features` has `update`): the Mac's running
    version, checked on open and with **Check now**; "MindWheel X is available" with its notes and **Update and
    Restart**, after asking. The progress fills the screen (downloading with a bar, checking, installing, "Restarting
    MindWheel…"), with no offline message for that restart; when the phone is back on the new version, "MindWheel is
    updated to X" and Done returns to where you were. A failure says why in plain words with Try again
    (`remote/AppUpdate.kt`, tested; `Updater.kt`).
  - **All actions**: every action of `actions.list`, by area and searchable, each with a form made from its JSON
    schema; risky ones ask first. "Every area of the Mac" lists the areas, so each is one tap away.
  - **Facts**, **Knowledge** (sections, search everything, new entries), **Discussions**, **Tags**, **People**.
  - **Follow-ups**: on you, waiting on others, or all; done, drop, note, and new ones.
  - **Meetings**: start one on the Mac (from the calendar or now) and follow it live: notes, transcription, stop,
    file. Or record on the phone. Notes and summaries by day.
  - **Meeting notes** (at the top of Meetings): every meeting's summary and the
    notes taken during it, newest first by day (`meetings.notes`). Chips filter by kind (All, Stand-up, Refinement…
    and Other), **Dates** folds out a month calendar (a tap picks a day, a tap on another makes the range,
    the next starts again), and search and **Every project** narrow it further. A note shows its summary and notes as
    Markdown; **Edit** changes them as plain text and saves only what changed (`meeting.notes.save`); a past meeting's
    screen has **Edit notes** too. A Mac without meeting notes shows none of this. Parsed and tested in
    `remote/MeetingNotes.kt`.
  - **Factories**: each factory's board as on the Mac (`factory.board`): Up next, Working, Needs you, In review
    and Done, side by side to slide through or as one list to scroll (**Lanes**/**List**, remembered). Above it,
    what it does now and what's in main; on each card, why it needs you and where its code is (in main, a pull
    request, only a branch; nothing when the Mac doesn't know). In Working a task that runs has a green dot that breathes
    (about 1.6 s, still when animations are off) and says what it does; one that waits has a slate dot and says what it
    waits for. Questions show their options as buttons, the recommended one filled, beside a field for your own
    answer; a yes-or-no question without options gets Yes and No (`remote/Answers.kt`). **Move to Done** is only on
    the item's screen, when the factory asks for it. An item's screen answers its question, opens its session, work item or pull request,
    tests its own version, tells its session to merge, or puts it back in Up next. Only the factories that work in
    the phone's project are listed (`factories.status` with `scope`, and by their `scopes[]` for a Mac that ignores
    it); with no project picked, every one. Start, pause, resume, stop; while it is finishing up, **Keep Running**
    (`factory.start`) or **Stop Now** (`factory.stop`, which then stops it at once). What was asked for shows with a
    spinner in place of the buttons until the Mac answers. New, edit, duplicate and delete with the full editor (`factory.config.*`). Its **When the code is done** is one
    choice from the Mac's `options.delivery`: a pull request you merge, one it completes once approved, merging into
    main with no pull request, or only pushing the branch (a Mac without the choice offers the three it knows).
    Checkpoints show only when they apply to that choice (their `requires` and `unless`). Sessions a factory started
    say so, and a session that needs you says why.
  - **Pull requests**, **Today**, **Reminders**, **Goals**, **Strategies**: from the Mac's actions, with the
    area's other actions a tap away.
  - **Test**: one card per app the Mac can build (`delivery/BuildProgress.kt`, tested): a line with where its latest
    build is and which build it is ("Ready to install · Build 12 · today 14:32", `delivery/BuildLabel.kt`, tested),
    then that build step by step (built on the Mac, sent here, installed), what went wrong at the step it went
    wrong, and the one thing to do next. Earlier builds carry their number and time too. A build asked for from the
    phone installs by itself; when a copy signed with another key is in the way, the card says so and offers to
    uninstall it. Earlier builds and the Mac's set-up are below, folded away. **Build from** picks a Build session's
    version, or what the Mac builds without one, as the Mac names it (`test.sources` `local.title`, e.g. "Latest main":
    it fetches the newest commit of the default branch first; an older Mac's is "The project's own copy"). While Test
    is on screen, no notice repeats what a card shows.
  - **Projects**: the Mac's projects with their locations and scopes (`projects.config.*`). New project or edit
    one: title (and id when new), locations picked by browsing the Mac's folders (`folders.list`) and named, scopes
    with the locations each works on, the scopes it also shows, the ones it reads knowledge from, and which is
    project-wide. Removing a scope deletes it on save (its entries move to the project-wide one), after asking; the
    Mac's own objections show as it words them. Parsing and checks are in `remote/ProjectsConfig.kt`.
  - **Connection**: your Macs (connected, switch, remove, pair another), voice options, wallpaper colours, and
    **Always allowed** (`tools.always_allowed`): what Claude may run in every session, in plain words ("git
    commands" for `Bash(git:*)`, other tools by name, `ToolPattern`), each with Remove (`set` with the rest).

Lists pull to refresh, load with placeholders, say what to do when empty, and offer Retry when a request fails.
Finished actions say so at the bottom of the screen (in the layout, not over it); deleting asks first. If the Mac's
MindWheel is older than the phone's, screens say "Update MindWheel on the Mac".
