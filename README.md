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

## Pairing

1. On the Mac: Settings → Remote → turn it on → Show Pairing Code.
2. On the phone: Scan the QR code (or paste the `kb://pair?…` invite under "Paste the invite instead").
3. Check the 6-digit code and tap Pair. An expired or used code says so, with Scan again.

The phone can be paired with several Macs and talks to one at a time. For each it keeps the hosts, port, certificate
fingerprint, device token and the phone's own scope there, encrypted with an Android Keystore key
(`store/PairingStore.kt`; a phone paired before this moves its one Mac over by itself). It trusts only the certificate
whose SHA-256 matches that Mac's pinned fingerprint; pairing the same Mac again replaces its entry. Pair another Mac
from Connection → Pair another Mac or the Mac row in the drawer; the others stay. Switching (the Mac row's menu,
once there are two, or Connection) disconnects, connects to the other Mac and starts every screen over, so nothing
of the last Mac stays on screen; not while the phone records a meeting. Removing a Mac asks first. If a Mac removes
the phone, the app goes back to pairing and offers the other Macs. The phone never asks for, receives or stores an
API key.

## Connection

`remote/ConnectionMachine.kt` decides what the phone shows (tested without a network): a quiet "Connecting to
<Mac>…" on the first try, "Retrying in Ns" with Retry now after a failure (backoff 1, 2, 4, 8, 15, 30 s), and after
four failed tries "Can't reach <Mac>" with the reason and what to check (same Wi-Fi or Tailscale, MindWheel open, Remote
on). It starts over and tries at once when the network changes or the app comes to the front. Screens wait for the
connection instead of failing; a request made while it can't reach the Mac waits a few seconds, then fails with a
sentence and Retry.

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

Everything is reached from the **drawer**, opened with the menu button at the top left (on a wide window, 840 dp
and more, it stays open beside the content). From the top:

1. **Plan | Build**, a compact switch with an icon each; the other mode carries the badges of its rows together.
2. The mode's places, as the Mac's sidebar has them (`app.structure`, in the user's order, under the Mac's
   headings): Plan's Home, Today, Planning and Work rows; Build's Overview, Factories, Testing. A row shows a number
   only as an orange badge (white, bold, 99+ at most), and only for things that wait for you and that its screen
   lists when opened: Inbox (the Inbox screen's own entries, everything in it waits to be sorted), Build's Overview
   (the overview session needs you), Factories (questions), and in the switch the sessions that need you (listed
   first in the drawer, each marked). The Mac's other counts (today's plan, open items, due reminders, facts to
   approve, sessions in all) are totals the screen doesn't pick out, so they show nothing; the Home tiles name them. Then **More** (Ask MindWheel, Voice, All actions, Strategies, Knowledge, Tags, People,
   Projects, Connection, and every area of the Mac).
3. **New session**, then the mode's sessions in the current project: every one that needs you first, then the most
   recent; **All** opens the Sessions screen with search, Older and Archived.
4. **Claude usage** (the brain's name): each limit window (5-hour, weekly…) with how full it is and when it resets,
   as Claude Code last reported it (`usage.get`, kept fresh by `usage.changed`; parsed in `remote/Usage.kt`, tested).
   A Mac older than it shows nothing here.
5. **Project**: the project and scope picker (below), and the **Mac** with its connection state; its menu switches
   Macs and leads to Connection.

The top bar has one navigation button (`ui/NavButton.kt`): on a place's root (a drawer destination) it is the menu,
which opens the drawer; deeper in it is a back arrow, one level up. Its three bars turn into the arrow on the way in
and back on the way out, in the same place. On a wide window, where the drawer stays open, there is only the arrow,
when there is somewhere to go up to. Then the screen's headline, a session's own menu
(⋮) in a session, and **Ask MindWheel** (the sparkle) at the far right on every screen (on a factory's screen it
starts a Build session about that factory). Connection problems and
notices show under the top bar, in the layout. While a usage limit is reached, an amber banner with an hourglass
says so there on every screen, with the Mac's words on when it resets, until `usage.changed` says it's lifted.

`ui/Navigation.kt` holds where the user is as a pure, tested model (`NavState`), drawn by Navigation 3
(`ui/NavHost.kt`) and saved across rotation and process death. Each place picked in the drawer keeps its own
stack; Plan and Build each keep theirs. Anything opened from a screen (More, Home cards, search, a notice, a
notification) goes on top of the current place, never in place of it; a session or New session picked in the drawer
takes the place of the session on screen. System back and the predictive back gesture close the drawer first, then:

1. pop the current place (detail, then the list, then the place it was opened from, such as More);
2. from another place's root, go to the mode's start (Home in Plan, Overview in Build) as it was left;
3. right after a Plan/Build switch, from the start, go back to the mode switched from, once;
4. otherwise close the app.

Picking the place you're in takes it back to its root. On a wide window a list keeps its detail beside it; back
closes the detail first. Search boxes clear before back leaves the screen; dialogs and menus close themselves.
`DrawerModel` (in `ui/Drawer.kt`) picks the drawer's places and sessions and is unit tested.

## Look

The brand teal on warm cream, from the app icon, with a night dark theme in a soft teal tint; coral only marks what
needs you, sea green what runs, green what's done, amber what is held up but not by you (a usage limit, code not in main yet) (`ui/Theme.kt`, contrast checked in `ThemeContrastTest`). Connection → Look switches to the
wallpaper's colours on Android 12 and later.

## Screens

The **project** (in the drawer): the Mac's scopes by project (the project-wide scope first), the phone's own choice
kept per Mac and independent of the Mac's unless **Switch the Mac too** is ticked (or "Make … current on the Mac");
Manage projects… opens Projects.

- **New session** (Ask MindWheel, the drawer's New session, Home's quick action): what it can do and things to try.
  Nothing is made until you write or say something; then `session.new` starts a session in the mode's space and the
  phone's project with it as the first message (in Plan an assistant session, which can do anything MindWheel can),
  and the session opens in place of this screen; every list of sessions loads again at once, so it shows there.
  Started while a factory's screen is open (the sparkle, the drawer's New session, or the board's ⋮ → New session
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
  what and offers **Allow for this session** (`session.allow`). The session's ⋮ menu archives it or shows it on the
  Mac; in Build it also has **Test**: one "Deliver …" per target of the session's project (`test.status`, then
  `test.deliver` with the session), or what a target still needs and the Test screen. The build installs by itself
  when it's ready. Where a usage limit stopped it shows once, as an amber line with an hourglass. Its header says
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
  - **All actions**: every action of `actions.list`, by area and searchable, each with a form made from its JSON
    schema; risky ones ask first. "Every area of the Mac" lists the areas, so each is one tap away.
  - **Facts**, **Knowledge** (sections, search everything, new entries), **Discussions**, **Tags**, **People**.
  - **Follow-ups**: on you, waiting on others, or all; done, drop, note, and new ones.
  - **Meetings**: start one on the Mac (from the calendar or now) and follow it live: notes, transcription, stop,
    file. Or record on the phone. Notes and summaries by day.
  - **Meeting notes** (at the top of Meetings, and after Meetings in the drawer): every meeting's summary and the
    notes taken during it, newest first by day (`meetings.notes`). Chips filter by kind (All, Stand-up, Refinement…
    and Other), **Dates** folds out a month calendar (a tap picks a day, a tap on another makes the range,
    the next starts again), and search and **Every project** narrow it further. A note shows its summary and notes as
    Markdown; **Edit** changes them as plain text and saves only what changed (`meeting.notes.save`); a past meeting's
    screen has **Edit notes** too. A Mac without meeting notes shows none of this. Parsed and tested in
    `remote/MeetingNotes.kt`.
  - **Factories**: each factory's board as on the Mac (`factory.board`): Up next, Working, Needs you, In review
    and Done, side by side to slide through or as one list to scroll (**Lanes**/**List**, remembered). Above it,
    what it does now and what's in main; on each card, why it needs you and where its code is (in main, a pull
    request, only a branch). An item's screen answers its question, opens its session, work item or pull request,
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
  - **Connection**: your Macs (connected, switch, remove, pair another), voice options, wallpaper colours.

Lists pull to refresh, load with placeholders, say what to do when empty, and offer Retry when a request fails.
Finished actions say so at the bottom of the screen (in the layout, not over it); deleting asks first. If the Mac's
MindWheel is older than the phone's, screens say "Update MindWheel on the Mac".
