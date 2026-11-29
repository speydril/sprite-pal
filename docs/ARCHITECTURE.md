# Architecture

## Modules

```
:app ──┬──► :feature-pet ───┬──► :rear-kit
       │                    └──► :stage ──► :pet
       ├──► :feature-glance ────► :rear-kit
       └──► :rear-kit
```

Two layers on the rear display, from two feature modules that know nothing of each other:
the creature's pixel world (`:feature-pet`, a **page**, with the clock in its sky) and, over it,
a native **glance layer** in frosted glass with real fonts (`:feature-glance`, **sheets**:
notifications pulled down from the top edge, music pulled up from the bottom). The kit hosts
both; only `:app` puts them side by side.

| Module | Package | What it is |
|---|---|---|
| `:pet` | `app.spritepal.pet` | Pure Kotlin. Behaviour, gestures, sprite warp. |
| `:stage` | `app.spritepal.stage` | Pure Kotlin. Draws the scene into a pixel array; biomes; the HUD (the pixel font and the clock) and its layout. |
| `:rear-kit` | `app.spritepal.rear` | Android library. Everything about living on the rear display: host activity, watchdog, shell, signals, and the three extension points (pages, sheets, actions) with the gesture arbitration and the glass they share. Knows nothing about what is shown there. |
| `:feature-pet` | `app.spritepal.feature.pet` | Android library. The creature as a rear page: `PetPage`, `PetView`, sprites, `PetConfig`, its reactions to signals, and the Gradle task that packs sprite images into its assets. |
| `:feature-glance` | `app.spritepal.feature.glance` | Android library (Compose). The glance layer: `NotificationShade` (a sheet: pull-down list, peek card on arrival) and `MusicPage` (a page of the deck: the player, one swipe from the home page). |
| `:app` | `app.spritepal` | The composition root (`SpritePalApplication`) and the front-screen settings UI. |

Rules: `:rear-kit` depends on no other module of this project. `:feature-glance` depends on the
kit only; `:feature-pet` and `:feature-glance` never name each other. Nothing depends on `:app`.
`rear-kit/src/test/.../KitBoundaryTest.kt` fails the build if the kit's build file names another
module, if any kit source names the pet, stage or feature packages, or if the kit's own code uses
the word "pet"; `feature-glance/src/test/.../GlanceBoundaryTest.kt` fails it if the glance module
depends on anything but the kit, names a package of the creature's modules, or if `:feature-pet`
names the glance module. User-facing wording is the app's: the kit ships neutral strings and a neutral
icon, and `app/src/main/res/values/rear_overrides.xml` and `app/src/main/res/drawable/rear_ic_status.xml`
override them by name.

Inside `:rear-kit`:

- root package: the public API (`RearPage`, `RearSheet` with `RearSheetInstance`, `RearSheetHost`
  and `SheetEdge`, `RearAction`, `RearRegistry`, `RearKit`, `PanelConfig` with `PanelInfo`,
  `RearConfig`, `RearController`, `RearGeometry`, `RearGlass`, `SetupStatus`, `RearSignals` and its
  parts, `FreshNotifications`, `MediaActions`, `NotificationActions`) and `RearActivity`, whose
  class name the shell starts and which therefore never moves;
- `host/`: runs in the `:rear` process beside `RearActivity` (window flags, dimming; the root view
  `ShellGestureLayout`, which routes every touch through `TouchArbiter`; `SheetLayer` with the
  sheets and the peek card; the deck of pages: `Deck`, `PageDeck`; `SheetPhysics`; the glass: `PageFrame`, `GlassFrame`);
- `service/`: runs in the main process (`PanelService` and the watchdog, lock relight and action
  runner it hosts; saved state, log, diagnostics, tile, boot receiver);
- `signals/`: runs in the main process: the notification listener, the media session watcher,
  `SignalHub` that gathers and sends signals, the media control actions (see [Signals](#signals));
- `shell/`: Shizuku (`ShizukuBridge` in the main process, `RearUserService` in the shell process,
  `IRearService.aidl` between them, `ShellParsers` for command output).

## Processes

| Process | Started by | Runs |
|---|---|---|
| main (`app.spritepal`) | the launcher, the tile, the boot receiver, a request from `:rear` | the settings UI, `RearController`, `PanelService` (watchdog, lock relight, actions), `ShizukuBridge` |
| `:rear` | the shell (`am start --display`) | `RearActivity` and the page it shows |
| `:rear_shell` (uid 2000) | Shizuku, when the main process binds | `RearUserService`: `am`, `pm`, `input` as argv lists |

`SpritePalApplication.onCreate` runs in main and in `:rear`, so both have the same registry. The
shell process is not an Android app process: no `Application`, only the class Shizuku loads.

The `:rear` process never talks to Shizuku. It asks the main process with `startService` intents
to `PanelService`: `ACTION_CHECK` (I was moved to the main display, act now),
`ACTION_RUN_ACTION` (run the action with this id, and this argument if any; see
[actions](#lifecycle)) and `ACTION_REQUEST_SIGNALS` (send me the current signals). The main process talks to `:rear` with package-scoped broadcasts:
`RearActivity.ACTION_CONFIG` (new settings), `ACTION_SIGNALS` (new signals) and `ACTION_STOP`.

The main process also hosts `SignalListenerService`, bound by the system (not by us) whenever
the user has granted notification access.

## The settings document

One JSON document, `RearConfig`, goes to the rear display: as the launch extra (`--es config`),
in the config broadcast, and saved by the kit (`PanelState`) for relaunches, the tile and boot.

```json
{"page": "", "dimAfterMinutes": 5, "stayOnWhenLocked": true,
 "gestures": {"swipeRight": "wake", "swipeLeft": ""},
 "info": {"clock": true, "notifications": true, "music": true},
 "pages": {"pet": {"spriteId": "0025", "shiny": false, "female": false, "worldScale": 3, "background": "auto"}}}
```

The kit reads the top-level keys (`PanelConfig`). Each page gets its own entry of `pages` as JSON
text and nothing else. Every field has a default, unknown fields are ignored, values are clamped.

`gestures` holds what the user chose: an action id, or `""` for an explicit "nothing". A gesture
with no key was never chosen and runs its `ShellGesture.defaultActionId` when that action is
registered and available (swipe right: `camera`, as on Xiaomi's own rear screen). Builds before the
camera wrote nothing for "Nothing", so their `"gestures":{}` reads as never chosen.

Older builds saved one flat document (`{"spriteId": ..., "dimAfterMinutes": ..., ...}`). A
document without `pages` is read as that: the panel keys are where they always were, and the rest
becomes the default page's settings (`RearConfig.fromJson(json, legacyPageId)`). The app's
`ConfigStore` keeps `PanelConfig` and `PetConfig` under their own keys and reads the old flat
`config_json` when they are missing; it leaves the old key in place.

## Lifecycle

**Start.** `RearController.start(context, config)` saves "on" and the document and starts
`PanelService` with "wake". Its first tick calls `place`: `am start --display <id> -n
app.spritepal/app.spritepal.rear.RearActivity --es config '<json>'`; if the panel is not up after
that, the fallback clears what is left and starts afresh: locked (HyperOS refuses starts aimed at
the rear then) without naming a display, moving the task over with `am display move-stack`;
unlocked, aimed at the rear again, because the display-less start lands on the main display for
half a second, in front of the owner. Then `input -d <id> keyevent KEYCODE_WAKEUP`. Nothing else
ever wakes a display, except the lock relight below. An activity that finds itself on the main
display with the phone unlocked steps back at once (`RearActivity.checkPlacement`) and the
watchdog moves its task to the rear.

**Showing.** `RearActivity` picks its document (the launch extra if it carries this app's launch
token, since the activity is exported and anyone can start it: `RearLaunchConfig.sign` /
`trusted`; else what this process last showed,
else the saved one), creates the home page `PanelConfig.pageId` names (default: the first registered; the other
pages of the deck are created when swiped to), puts its view in `ShellGestureLayout` and creates every registered sheet's instance (see
[Sheets](#sheets)). Window: show-when-locked, cutout mode always, bars
hidden, keep-screen-on only while on the rear display, MIUI double-tap opt-out. Any touch undims;
`Dimmer` dims after `dimAfterMinutes`.

**Watchdog.** Every 6 s (`WatchdogPolicy.TICK_MS`; every 60 s while the front screen is off and
the rear display dark, and at once when either lights up) `Watchdog.tick` asks the shell
`ensureOnRear`: moved to another display, moved back; gone, or covered by another app's visible
task, relaunched at most once per 15 s (unless the display is lent to that app, see below); never
woken. Each shell call re-checks "still on" first,
and `RearController.stop` removes the task after 1.5 s in case a relaunch was in flight.

**Xiaomi's own rear screen.** Its launcher (`com.xiaomi.subscreencenter`) comes up over the panel
at every lock, so it has to be out of the way while the panel shows; but "aside" is a suspension
that outlasts a reboot and only the shell can lift, and with it aside and no panel the rear
display has nothing to show. `service/XiaomiRearScreen` therefore ties it to the panel
(`plan`, pure): aside while the panel shows and the owner allows it
(`RearController.setXiaomiAside`, kept in `PanelState`), back otherwise. `settle` is called by
the watchdog after every tick (showing; or not, once the panel has failed to come up for
`WatchdogPolicy.GIVE_BACK_AFTER_MS`), by `RearController.stop`, by `PanelService` on
`ACTION_SHUTDOWN` (the shell is still there then), and when Shizuku comes back while the panel is
off. Not covered: Shizuku dying under a running panel; the app then says so
(`backScreenEmpty` in the front app's `UiLogic`).

**Lock.** On the front screen turning off, `LockRelight` notes whether the rear was lit; 0.7 s
later, if the panel is on and `stayOnWhenLocked` is set and it was lit, it ticks ignoring the
cooldown and wakes the rear if it is not on. A rear that was already dark stays dark.

**Gestures and actions.** Every touch on the rear display goes first to `TouchArbiter`
(`host/`, pure, unit-tested in `SheetHostLogicTest`), which decides whose it is; the gesture map
is under [Sheets](#gesture-map). Page touches may become a shell swipe: `SwipeRecognizer` (all
thresholds in `SwipeThresholds`) recognises a quick horizontal swipe that starts outside the Back
band and the bottom strip. Where the page claims the touch (`claimsTouch`), only a decisive flick
counts (so a big creature does not swallow the swipes); where it claims it exclusively
(`claimsTouchExclusively`, for something dragged sideways on purpose: the player's progress bar),
nothing does. Touches on a sheet, beside an open sheet or on the peek card never become a swipe.
The page gets `ACTION_CANCEL`. A swipe first moves along the **deck**: the registered pages stand
side by side in registration order (`host/Deck.kt`, pure; `host/PageDeck.kt` owns the live
pages), the page follows the finger, so a swipe left slides in the page to the right. The home
page (`PanelConfig.pageId`, default the first registered) lives as long as the panel and is only
hidden (`View.INVISIBLE`) while another shows; any other page is created when swiped to and
destroyed once it has slid away. Back leads home, and so does a dimmed display unless the page
showing says it is still worth a look (`holdsDeck`: the player while music plays). Only where no
page lies in the swipe's direction does it run an action: `PanelConfig.actionFor` gives the
action for the gesture (the user's choice, or the default). If that action is available, the
page's `onGestureAction(gesture, actionId)` runs at once in `:rear` (the creature looks toward the
swipe and hops: the camera takes a moment to appear) and the action is requested from the main
process, where `ActionRunner` checks it (`ActionDispatch`: known id, available, panel on, Shizuku
ready) and runs it, one at a time. A binding to an action that is not available does nothing.
`RearAction.isAvailable(context)` (default true) also decides what Settings offers.

**Action arguments.** A page may say what an action should act on:
`RearHost.requestAction(actionId: String, argument: String? = null)`. The argument travels in the
same intent and reaches `RearAction.run(scope: RearActionScope, argument: String?)`, whose default
calls the plain `run(scope)`, so actions that take none are unchanged (gestures never pass one).
It is checked where it arrives, in the main process (`ActionDispatch.argumentOk`): at most
`RearAction.MAX_ARGUMENT_LENGTH` (512) characters, not blank, no control characters, no broken
surrogate pair; a request with a bad argument is refused as a whole (`action <id>: refused, bad
argument`), never run without it. The argument is not logged.

**Lending the display.** An action that shows another app on the rear (the camera) calls
`scope.lendRear(guests, onReturn)` before starting it. `guests` are the packages that count as
that app (camera and gallery). Each watchdog tick passes them to the shell's `ensureOnRear`: while
only guests show on the rear display, nothing is touched (`ensure: guest in front, lent`); any
other app covering the panel is recovered as usual, lent or not. The policy is `RearLend`, pure
and unit-tested:

| Event | Lend | `onReturn` |
|---|---|---|
| A guest seen in front, then no longer (the user closed it) | ends | runs once, after that tick |
| No guest within 15 s (it failed to start) | ends | does not run |
| Phone locked | ends | runs, before the lock's tick: the guest is closed and the panel is what shows after the lock |
| Panel stopped | dropped | does not run: the guest is left as the user has it |
| Another app covers the panel | the panel is recovered; that hides the guest, which ends the lend | runs |

The camera's `onReturn` is the shell's `closeCamera`: `am stack remove` for every root task that
holds only the camera's tasks (its front-screen half included; a root shared with another app is
left alone), then `am kill`. The lend's progress is logged under `SpritePal/Controller`
(`lend: ...`).

**Stop.** `RearController.stop` saves "off", broadcasts `ACTION_STOP` (the activity finishes),
stops the service, and removes any leftover task from the shell side.

## Signals

Live facts about the phone that any page may show, gathered by the kit (which still knows
nothing about what a page does with them):

```kotlin
data class RearSignals(val clock: RearClock?, val notifications: List<RearNotification>, val media: RearMedia?,
                       val notificationsEnabled: Boolean)   // false: switched off in Settings, not just none
data class RearClock(val use24Hour: Boolean)
data class RearNotification(val key: String, val packageName: String, val appLabel: String, val title: String,
                            val postTime: Long, val alertTime: Long, val color: Int, val icon: RearIcon?,
                            val clearable: Boolean)                 // the system lets it be dismissed
class RearIcon(val size: Int, alpha: ByteArray)   // 48 x 48 alpha mask (deflated in transit), alphaAt(x, y)
data class RearMedia(val packageName: String, val appLabel: String, val title: String, val artist: String,
                     val playing: Boolean, val canPlayPause: Boolean, val canNext: Boolean, val canPrevious: Boolean,
                     val durationMs: Long, val positionMs: Long, val speed: Float,
                     val positionUpdatedAt: Long,           // SystemClock.elapsedRealtime: the same in every process
                     val canSeek: Boolean, val artwork: RearArtwork?) {
    fun positionAt(nowElapsedMs: Long): Long              // extrapolated; no per-second messages needed
}
data class RearArtwork(val path: String, val version: String) { fun open(cacheDir: File): File? }
class FreshNotifications { fun update(current: List<RearNotification>): List<RearNotification> } // what just arrived
// RearPageInstance and RearSheetInstance:
fun onSignals(signals: RearSignals) {}                    // default: ignore
// Media controls are actions: host.requestAction(MediaActions.PLAY_PAUSE / NEXT / PREVIOUS),
//   host.requestAction(MediaActions.SEEK, positionMs.toString())
// Dismissing one: host.requestAction(NotificationActions.DISMISS, notification.key)
// Dismissing all that were shown: host.requestAction(NotificationActions.DISMISS_ALL)
```

**Where they come from (main process, `signals/`).** `SignalListenerService` is a
`NotificationListenerService`; it only pokes `SignalHub`. The hub, on its own thread, reads the
active notifications, keeps those `NotificationFilter` lets through (not ongoing, foreground
service, group summary, below default importance, media, `VISIBILITY_SECRET`, from a suspended
app, or the kit's own status notification) and turns each into a `RearNotification`; one the
user cannot clear (flagged no-clear but not ongoing) is kept, with `clearable = false`. **Privacy
is enforced here:** the text, big text and messages are never read; only the app, the title
(for chats, the sender) and the times leave, so nothing on the rear display (list, peek card)
can show more. `AlertTracker` keeps `alertTime` (a re-post that alerts again bumps it, an "only
alert once" refresh does not). The small icon is drawn once at 48 x 48 (sharp at the size a card
shows it) and only its alpha is kept (`IconMasks`, cached per resource icon), deflated in the
snapshot (a few hundred bytes each). `MediaWatcher` uses
`MediaSessionManager.getActiveSessions(listener component)` (the same grant permits it),
watches every active session and reports the playing one, else the most recent, with its length,
position, speed (0 unless really playing), the time of that position and whether it seeks. The
clock part is the phone's 24-hour setting, re-sent when it changes.

**Cover art** cannot travel in JSON. `ArtworkStore` (main process) takes the session's bitmap
(album art, art, or display icon), scales it to at most 256 px, writes it once as WebP into
`cacheDir/rear-artwork/` (written aside, then renamed) and sends its path and a version (a
checksum); writing a new cover, or the session going, deletes every other file there. A track
whose title, size and an 8 x 8 sample of its pixels are unchanged is not written again (players
hand over a fresh bitmap with every read). The `:rear` process is the same app and reads the
file; `RearArtwork.open` accepts only a file directly inside that folder.

**How they travel.** As the settings do: one compact JSON snapshot (`RearSignals.toJson`, a few
kB with icons) in a package-scoped broadcast (`RearActivity.ACTION_SIGNALS`), sent only when it
differs from the last one; a page that was just created gets the last one this process received
at once and asks for the current one (`PanelService.requestSignals`). Bursts are coalesced
(200 ms for notifications, 60 ms for media).

**When they flow.** Only while the panel is on: `PanelService` switches the hub on in `onCreate`
and off in `onDestroy`. Off, the hub drops its state, stops watching media and the clock
setting, and returns at once from listener callbacks (the system keeps delivering those as long
as access is granted; `requestUnbind` would stop that too, but a failed `requestRebind` would
silently kill the feature until a reboot, so it is not used). What the user switched off in
`PanelInfo` (Settings: Clock / Notifications / Music, all on by default) is not gathered at all
and arrives as absent.

**Media controls.** `media.playpause`, `media.next`, `media.previous` and `media.seek` are
built-in `RearAction`s with `needsShell = false` (they run without Shizuku, and the service does
not re-check the display after them) and `offeredForGestures = false` (not in the swipe
settings). They call the `MediaController` of the session the signals last reported. `media.seek`
takes the position in ms as its argument, decimal digits only (`MediaSeek.parse`: anything else
is refused), clamped to the track, and only for a session that advertises seeking.

**Dismissing a notification.** `notifications.dismiss` (`NotificationActions.DISMISS`) is built
in the same way (no shell, not offered for swipes). Its argument is a notification key; the hub
cancels it with `NotificationListenerService.cancelNotification(key)` only if that key was in
the last snapshot sent and is `clearable` (`NotificationFilter.mayDismiss`), so the rear display
can dismiss nothing it was not shown. The listener's removal callback then sends a snapshot
without it. `notifications.dismissall` (`NotificationActions.DISMISS_ALL`, no argument) cancels
the clearable ones of the last snapshot sent (`NotificationFilter.dismissibleKeys`) in one
`cancelNotifications` call: what the rear display listed, nothing that arrived since, nothing
that cannot be cleared.

**Setup.** `SetupStatus.notificationAccess`; `RearController.openNotificationAccessSettings`
opens this app's switch (`ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS`) or the list.
Notifications and music simply show nothing without it.

**In the creature's page.** `PetView` hands signals to `HudPresenter` (`:feature-pet`, pure),
which decides the clock text (12- or 24-hour, as the phone is set), and to `SignalReactions`,
which decides what the creature does about them: a perk-up (hop and "!", toward where the peek
card appears) when `FreshNotifications` says something just arrived, and a sway with hummed notes
while music plays. The stage lays the clock out (`HudLayout`: right of the lens column, clear of
the rounded corner) and draws it into the world before the sleep dimming, in the hand-made
`PixelFont`. A `Hud` equal to the last one drawn makes `Stage.wouldChange` false, so an idle scene
with a clock draws once a minute. Notifications and music themselves are not drawn in the world:
they belong to the glance layer (below).

**In the glance layer.** `:feature-glance` reads the same signals: the shade (a sheet) lists the
notifications and peeks for fresh ones (its own `FreshNotifications`), the player (a page of the
deck) follows `media`. See [Sheets](#sheets).

To try signals from a computer (debug builds):

```bash
adb shell cmd notification allow_listener app.spritepal/app.spritepal.rear.signals.SignalListenerService
adb shell am broadcast -n app.spritepal/.debug.DebugRearReceiver -a app.spritepal.debug.REAR --es cmd notify --es who anna   # masha, li, party, ben, pinned (cannot be cleared), all
adb shell am broadcast -n app.spritepal/.debug.DebugRearReceiver -a app.spritepal.debug.REAR --es cmd cancel
adb shell am broadcast -n app.spritepal/.debug.DebugRearReceiver -a app.spritepal.debug.REAR --es cmd media-start   # cover, length, moving position, seeking; --ez art false, --ez seek false; media-toggle, media-stop
adb shell am broadcast -n app.spritepal/.debug.DebugRearReceiver -a app.spritepal.debug.REAR --es cmd action --es id notifications.dismiss --es arg '<key>'   # the key is in the notify log line
adb logcat -s SpritePal/Signals SpritePal/Debug   # "sent ..." per snapshot; "session: next" / "session: seek 83000" per control
```

## Sheets

The third extension point, beside pages and actions: a native view that slides over the page
from one edge and follows the finger (`rear-kit/.../RearSheet.kt`).

```kotlin
enum class SheetEdge { TOP, BOTTOM }
interface RearSheet { val id: String; val edge: SheetEdge; fun create(host: RearSheetHost): RearSheetInstance }
interface RearSheetInstance {
    val canOpen: Boolean                          // read when a touch starts: is there anything to open?
    fun onSignals(signals: RearSignals) {}
    fun onGeometry(geometry: RearGeometry?) {}
    fun createView(context: Context): View        // built as it starts to open, dropped once closed
    fun onViewDestroyed() {}
    fun onOpened() {}; fun onClosed() {}
    fun canScrollTowardEdge(): Boolean = false    // a list not at its end keeps the drag, then hands it over
    fun onPeekGone() {}
    fun onDestroy() {}
}
interface RearSheetHost : RearHost {
    fun open(); fun close(); val isOpen: Boolean
    fun peek(durationMs: Long, content: (Context) -> View): Boolean   // false: cannot show now
    fun withdrawPeek()
}
// RearPageInstance gains: fun onCovered(covered: Boolean) {}
```

Registered like pages (`RearRegistry.register(sheet)`), at most one per edge, lower-case ids.
The instances live as long as the page and get every signal (to know `canOpen`, to peek); a
sheet's **view exists only while it is open or moving**, a peek only for its few seconds. Closed and hidden, a sheet is its instance and nothing else: no view,
no composition, no frame callback, no timer.

**What the host does** (`host/SheetLayer`, `host/ShellGestureLayout`):

- lays the view out in the free column (right of the lens column plus a gutter, left of the Back
  band), as wide as the column and as tall as it measures, against its edge; measures it the
  moment it is built, so the first frame already knows how far it travels;
- moves it with the finger 1:1 (`SheetDrag`: counted from where the finger was when the sheet
  was where it is, so no jump and no dead zone; a rubber band past fully open) and settles it by
  position and velocity on release (`SheetSettle`: a fling of 450 dp/s goes its way, otherwise
  where it would coast to in 0.12 s, half way decides) with a damped `Spring` (a hair of
  overshoot opening, none closing), stepped on Choreographer frames only while it moves; a touch
  catches a settling sheet;
- **frosts the page** with the sheet's progress: `PageFrame` (which holds the page view) gets a
  `RenderEffect`, blur (22 dp) chained with a colour matrix (brightness down to 42 %, saturation
  up 25 %), from 32 cached steps; removed entirely when closed;
- closes it on a drag back toward its edge (from the content once it cannot scroll that way, or
  from beside it), a tap beside the content, Back (an `OnBackInvokedCallback` registered only
  while a sheet is open; the Back key too), `RearSheet.AUTO_CLOSE_MS` (20 s) without a touch,
  the display dimming, or the activity stopping / the display going off (at once);
- tells the page `onCovered(true)` as a sheet starts to open and `false` once it is closed; the
  page gets no touches meanwhile (the creature freezes its frame: nobody sees it under the frost);
- puts the peek away while a sheet is open; at most one sheet open at a time;
- builds a sheet's view already on touch-down when that touch could become its pull (top band,
  lower part, the peek), so building it happens while the finger travels the slop;
  dropped again if no pull comes.

**The peek** is a small frosted card under the top edge, in the free column, for `durationMs`
(the shade uses 4 s): it springs in, stays while touched (and 1.5 s after the finger lifts), and
retracts. A sheet that peeks again while its card is up keeps the card, restarts its time and
updates the content itself (the shade coalesces arrivals into "3 new"). Never over an open or
moving sheet; not while the display is dimmed (at 2 % brightness nobody would see it and it would
only cost; the creature's "!" still fires); not while the display is off.

**Glass.** `RearGlass` is the material, shared by host and sheets: what is behind is blurred and
darkened (colour kept lively), a faint white veil, a hairline brighter at the top; radii follow
the display's own corner radius (a pane: the display's radius less the gutter, as concentric
corners do; a card about 60 % of that). Under a sheet the whole page is frosted, and the sheet's
cards add only the veil and the hairline. The peek floats over the *sharp* page: it is a
`GlassFrame`, which draws the page behind just its own bounds, blurred, from a
`RenderNode` that `PageFrame` records the page into, only while a frame is up (and re-records a
frame in the same vsync the page draws, via `onDescendantInvalidated`). So a new notification
peeks in frosted glass while the creature's "!" stays in plain view.

**Costs** (emulator, `dumpsys gfxinfo` of `:rear`): sheets hidden: the window holds the page and
nothing else, and the creature's frame rate is what it was before this layer existed; a shade
open and idle: 0 frames; the player page while playing: 1 frame a second (the position is
extrapolated from the snapshot and redrawn only when the shown second changes), and the creature
behind it, hidden, draws nothing. Building a sheet's view: about 100 ms the first time in a process (Compose loading),
about 25 ms after that, hidden by building on touch-down.

### Gesture map

All positions as on the phone (912 x 596 px: lens column x < 296, Back band the rightmost 63 px,
the system's strip the bottom 97 px). Thresholds in `PullThresholds` and `SwipeThresholds`.

| Starts | Movement | Result |
|---|---|---|
| Top band (32 dp), right of the lenses, left of the Back band | down, 8 dp more down than sideways, without holding still first | the shade follows the finger; on release settles open or shut |
| The peek card | tap / drag down / flick up | opens the shade / pulls the shade with the finger / puts the card away |
| Anywhere outside the Back band and the strip, sheets closed | quick horizontal flick (64 dp in 400 ms; on the creature twice as far, 250 ms) | the next page that way slides in (left, from the creature: the player; right, from the player: the creature); at the end of the row, the swipe's action (right, from the creature: the camera) |
| The player's progress bar | sideways | scrub (where the player seeks): never a page change |
| The Back band | Back | closes the open sheet, else leads to the home page; never closes the panel |
| Anywhere, sheets closed | tap, rub, press-and-hold-drag | the creature, as before |
| The open shade's content | sideways | a card is swiped (past 55 % it goes at once; let go past 32 % or flung, it goes) |
| The open shade's content | up | the list scrolls while it can, then the shade follows the finger shut |
| Beside an open sheet (lens column included) | tap / drag toward its edge | closes / follows the finger shut |
| A sheet still settling | any touch | catches it |
| Any touch on glass | quick horizontal flick | nothing: never the camera |
| The Back band or the system's strip | anything | no pull, no swipe (the system's) |

## Recipe: add a signal

Say, the battery level.

1. Add the field to `RearSignals` (with a default, so older snapshots still read) and to its
   `toJson`/`fromJson`; extend `RearSignalsTest`. Never put anything there a stranger behind the
   phone should not see.
2. Gather it in `SignalHub` (a receiver or callback registered in `reconcile()` only while it is
   wanted, unregistered otherwise; call `send()` on change), and add it in `SignalComposer`.
3. If the user should be able to hide it, add a switch to `PanelInfo` (default on, tolerant
   read), honour it in `SignalComposer`, and add the row to `InfoSwitches` in the app's Settings.
4. Show it: a page or a sheet reads it in `onSignals`. Something to glance at belongs in a
   sheet (`:feature-glance`); something that is part of the creature's world (as the clock is),
   in `HudPresenter` and the stage (`Hud`, `HudLayout`, `HudPainter`).

## Recipe: add a rear action

The built-in camera action, `rear-kit/src/main/java/app/spritepal/rear/service/CameraRearAction.kt`,
is the example of everything below.

1. Write the action, in the module of the feature it belongs to (a new `:feature-notes`
   depending on `:rear-kit`, say):

   An action that needs to know what to act on overrides `run(scope, argument)` too (see
   [action arguments](#lifecycle); `DismissNotificationAction` in `signals/` is the example).

   ```kotlin
   object OpenNotesAction : RearAction {
       override val id = "notes"                        // stored in settings: never change it
       override val labelRes = R.string.action_notes    // shown in Settings > Swipes
       // Offered only where it can work; a PackageManager lookup is fine (add a <queries> entry).
       override fun isAvailable(context: Context) = hasNotesApp(context)
       override suspend fun run(scope: RearActionScope): String {
           // Before the app covers the panel: these packages may sit over it; when they leave,
           // or on a lock, onReturn tidies up after them.
           scope.lendRear(setOf(NOTES_PACKAGE)) { s -> s.shell { it.closeNotes() }.getOrElse { "failed: ${it.message}" } }
           return scope.shell { it.startNotes(scope.displayId) }.getOrElse { "failed: ${it.message}" }
       }
   }
   ```

2. If it needs a shell power the service does not have, add one narrow method to
   `rear-kit/src/main/aidl/app/spritepal/rear/shell/IRearService.aidl` and implement it in
   `rear-kit/src/main/java/app/spritepal/rear/shell/RearUserService.kt` with `run("am", ...)`
   (argv, never `sh -c`; the component or intent fixed in the service, not passed in).
3. Register it in `app/src/main/java/app/spritepal/SpritePalApplication.kt`:
   `RearKit.registry.register(OpenCameraAction)`.

It now appears in Settings under both swipes wherever it is available. `RearKit.registry.actions`
is the list. The kit registers `wake` and `camera` itself. A gesture's default for users who never
chose is `ShellGesture.defaultActionId`. A page may acknowledge a swipe in `onGestureAction`.

To try an action from a computer (debug builds):
`adb shell am broadcast -n app.spritepal/.debug.DebugRearReceiver -a app.spritepal.debug.REAR --es cmd action --es id <id>`.
The emulator has no camera; `adb shell setprop debug.spritepal.camera com.android.settings/.Settings`
makes a debug build open Settings as a stand-in (release builds ignore the property).

## Recipe: add a rear page

1. In its own module (depending on `:rear-kit`), implement `RearPage` and `RearPageInstance`;
   `feature-pet/src/main/java/app/spritepal/feature/pet/PetPage.kt` is the example. Give it a
   stable `id`; read its settings in `onConfig(json)` tolerantly; return true from
   `claimsTouch` for touches its own UI handles, so swipes there stay the page's (but for a
   decisive flick), and from `claimsTouchExclusively` for what is dragged sideways on purpose (a
   progress bar). Pause expensive animation in `onCovered(true)` (a sheet frosts the page and
   nobody sees it move) and while its view is not shown (the home page is kept, hidden, while
   another page shows). `feature-glance/.../music/MusicPageInstance.kt` is a Compose example.
2. Register it in `app/src/main/java/app/spritepal/SpritePalApplication.kt`:
   `RearKit.registry.register(ClockPage())`. It joins the deck at that place in the row: a
   swipe away from its neighbours, no further wiring. The first page registered is the home
   page by default. Override `inDeck(panel)` if it should only be there under some settings,
   and `holdsDeck` if it should stay up on a dimmed display.
3. Its settings go under its id in the document: extend `ConfigStore.rearConfig()` in
   `app/src/main/java/app/spritepal/data/ConfigStore.kt` (and the Settings UI) accordingly. To
   make it the home page instead, the app puts its id in `PanelConfig.pageId`; the host
   destroys the old home page and creates the new one when that changes.

## Recipe: add a sheet

`feature-glance/src/main/java/app/spritepal/feature/glance/GlanceSheets.kt` and its `shade/` and
`music/` packages are the examples.

1. In a feature module depending on `:rear-kit` (it may use Compose: `HostedComposeView` in
   `:feature-glance` shows how to compose only while attached, in the rear host's plain
   Activity), implement `RearSheet` with a stable lower-case `id` and the `edge` it pulls from
   (one sheet per edge), and its `RearSheetInstance`:
   - keep state that must outlive the view in the instance (it gets `onSignals` all the time);
     answer `canOpen`;
   - build the content in `createView` (transparent around what it draws; use the `RearGlass`
     colours and `RearGlass.of(geometry, ...)` sizes so it is the same glass); drop references
     in `onViewDestroyed`;
   - keep touch targets out of the system's bottom strip (`geometry.bottomStripPx`) and at least
     48 dp; return `canScrollTowardEdge()` true while a list of yours would scroll toward the edge;
   - close yourself with `host.close()` when there is nothing left to show; use `host.peek` if
     the sheet has something to announce.
2. Register it in `app/src/main/java/app/spritepal/SpritePalApplication.kt`:
   `RearKit.registry.register(MySheet())`.

The host does the rest: the pull, the frost, closing, Back, the timers, the covered page.
