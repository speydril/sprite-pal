# Architecture

## Modules

```
:app ──────────► :feature-pet ──────────► :rear-kit
  │                   │
  └──► :rear-kit      └──► :stage ──► :pet
```

| Module | Package | What it is |
|---|---|---|
| `:pet` | `app.spritepal.pet` | Pure Kotlin. Behaviour, gestures, sprite warp. |
| `:stage` | `app.spritepal.stage` | Pure Kotlin. Draws the scene into a pixel array; biomes; the HUD (pixel font, clock, bubble, tray, now-playing strip, notification list) and its layout. |
| `:rear-kit` | `app.spritepal.rear` | Android library. Everything about living on the rear display. Knows nothing about what is shown there. |
| `:feature-pet` | `app.spritepal.feature.pet` | Android library. The creature as a rear page: `PetPage`, `PetView`, sprites, `PetConfig`, and the Gradle task that packs sprite images into its assets. |
| `:app` | `app.spritepal` | The composition root (`SpritePalApplication`) and the front-screen settings UI. |

Rules: `:rear-kit` depends on no other module of this project. Nothing depends on `:app`.
`rear-kit/src/test/.../KitBoundaryTest.kt` fails the build if the kit's build file names another
module, if any kit source names the pet, stage or feature packages, or if the kit's own code uses
the word "pet". User-facing wording is the app's: the kit ships neutral strings and a neutral
icon, and `app/src/main/res/values/rear_overrides.xml` and `app/src/main/res/drawable/rear_ic_status.xml`
override them by name.

Inside `:rear-kit`:

- root package: the public API (`RearPage`, `RearAction`, `RearRegistry`, `RearKit`, `PanelConfig`
  with `PanelInfo`, `RearConfig`, `RearController`, `RearGeometry`, `SetupStatus`, `RearSignals` and
  its parts, `MediaActions`) and `RearActivity`, whose class name the shell starts and which
  therefore never moves;
- `host/`: runs in the `:rear` process beside `RearActivity` (window flags, dimming, the shell
  gesture layer and its recogniser);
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
app.spritepal/app.spritepal.rear.RearActivity --es config '<json>'`; if the task does not appear on
that display, start on the front and `am display move-stack`; then `input -d <id> keyevent
KEYCODE_WAKEUP`. Nothing else ever wakes a display, except the lock relight below.

**Showing.** `RearActivity` picks its document (launch extra, else what this process last showed,
else the saved one), creates the page `PanelConfig.pageId` names (default: the first registered),
and wraps its view in `ShellGestureLayout`. Window: show-when-locked, cutout mode always, bars
hidden, keep-screen-on only while on the rear display, MIUI double-tap opt-out. Any touch undims;
`Dimmer` dims after `dimAfterMinutes`.

**Watchdog.** Every 6 s (`WatchdogPolicy.TICK_MS`) `Watchdog.tick` asks the shell
`ensureOnRear`: moved to another display, moved back; gone, or covered by another app's visible
task, relaunched at most once per 15 s (unless the display is lent to that app, see below); never
woken. Each shell call re-checks "still on" first,
and `RearController.stop` removes the task after 1.5 s in case a relaunch was in flight.

**Lock.** On the front screen turning off, `LockRelight` notes whether the rear was lit; 0.7 s
later, if the panel is on and `stayOnWhenLocked` is set and it was lit, it ticks ignoring the
cooldown and wakes the rear if it is not on. A rear that was already dark stays dark.

**Gestures and actions.** `SwipeRecognizer` (all thresholds in `SwipeThresholds`) recognises a
quick horizontal swipe that starts where the page does not claim the touch and outside the Back
band and the bottom strip. Where the page claims it (`claimsTouch`), only a decisive flick counts
(so a big creature does not swallow the swipes); where it claims it exclusively
(`claimsTouchExclusively`, for a modal panel whose rows are flicked away), nothing does. The page gets `ACTION_CANCEL`; `PanelConfig.actionFor` gives the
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
data class RearSignals(val clock: RearClock?, val notifications: List<RearNotification>, val media: RearMedia?)
data class RearClock(val use24Hour: Boolean)
data class RearNotification(val key: String, val packageName: String, val appLabel: String, val title: String,
                            val postTime: Long, val alertTime: Long, val color: Int, val icon: RearIcon?,
                            val clearable: Boolean)                 // the system lets it be dismissed
class RearIcon(val size: Int, alpha: ByteArray)   // 24 x 24 alpha mask, alphaAt(x, y)
data class RearMedia(val packageName: String, val appLabel: String, val title: String, val artist: String,
                     val playing: Boolean, val canPlayPause: Boolean, val canNext: Boolean, val canPrevious: Boolean)
// RearPageInstance:
fun onSignals(signals: RearSignals) {}                    // default: ignore
// Media controls are actions: host.requestAction(MediaActions.PLAY_PAUSE / NEXT / PREVIOUS)
// Dismissing one: host.requestAction(NotificationActions.DISMISS, notification.key)
```

**Where they come from (main process, `signals/`).** `SignalListenerService` is a
`NotificationListenerService`; it only pokes `SignalHub`. The hub, on its own thread, reads the
active notifications, keeps those `NotificationFilter` lets through (not ongoing, foreground
service, group summary, below default importance, media, `VISIBILITY_SECRET`, from a suspended
app, or the kit's own status notification) and turns each into a `RearNotification`; one the
user cannot clear (flagged no-clear but not ongoing) is kept, with `clearable = false`. **Privacy
is enforced here:** the text, big text and messages are never read; only the app, the title
(for chats, the sender) and the times leave. `AlertTracker` keeps `alertTime` (a re-post that
alerts again bumps it, an "only alert once" refresh does not). The small icon is drawn once at
24 x 24 and only its alpha is kept (`IconMasks`, cached per resource icon). `MediaWatcher` uses
`MediaSessionManager.getActiveSessions(listener component)` (the same grant permits it),
watches every active session and reports the playing one, else the most recent. The clock part
is the phone's 24-hour setting, re-sent when it changes.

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

**Media controls.** `media.playpause`, `media.next`, `media.previous` are built-in `RearAction`s
with `needsShell = false` (they run without Shizuku, and the service does not re-check the
display after them) and `offeredForGestures = false` (not in the swipe settings). They call the
`MediaController` of the session the signals last reported.

**Dismissing a notification.** `notifications.dismiss` (`NotificationActions.DISMISS`) is built
in the same way (no shell, not offered for swipes). Its argument is a notification key; the hub
cancels it with `NotificationListenerService.cancelNotification(key)` only if that key was in
the last snapshot sent and is `clearable` (`NotificationFilter.mayDismiss`), so the rear display
can dismiss nothing it was not shown. The listener's removal callback then sends a snapshot
without it. There is no "dismiss all".

**Setup.** `SetupStatus.notificationAccess`; `RearController.openNotificationAccessSettings`
opens this app's switch (`ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS`) or the list.
Notifications and music simply show nothing without it.

**In the creature's page.** `PetView` hands signals to `HudPresenter` (`:feature-pet`, pure):
it decides the clock text, which notification is in the bubble (one that alerted after the
page first heard of it, for 5 s; a burst gives one bubble, the newest), the tray (newest first,
five and "+N", with a chevron saying it opens), whether the strip shows (playing, or paused less
than 90 s), the marquee and button feedback, and returns a `Hud` value. The stage lays it out
(`HudLayout`: sizes in screen pixels converted to world pixels, the lens column, the Back band, the bottom strip and 48 dp
touch targets that reach above it) and draws it into the world before the sleep dimming. Text
the hand-made `PixelFont` covers is drawn in it; anything else (any script, emoji) by
`AndroidHudArt` without anti-aliasing at world size. A `Hud` equal to the last one drawn makes
`Stage.wouldChange` false, so an idle scene with a clock draws once a minute.

The **notification list** is part of the same `Hud` (`HudList`, rows of `HudListRow`), decided by
`NotificationList` (`:feature-pet`, pure: open, unroll, scroll, swipe, the rows sliding out and
collapsing, auto-close) and drawn by the stage over everything else with the scene dimmed a step
behind it. A tap on the tray opens it (the tray's touch target is a full 48 dp, `HudLayout.touchTarget`
around `Stage.hudTrayRect`; the creature keeps touches outside the tray's own pixels). The panel
(`HudLayout.listBounds`) is right of the lens column, left of the Back band and above the bottom
strip; it is as tall as its rows need; the header (bell, count, close mark) and every row are a
full 48 dp tall. A row is the app's icon in its colour, the app name and age ("now", "5 min",
"2 h", "3 d") and the title: app and sender only, never the text. Drag scrolls; a sideways drag
past 40% of the row (or a flick) dismisses it: the row slides out and collapses, the page asks
for `notifications.dismiss` with its key, and the row stays hidden (from the tray too) until the
snapshot drops it, or comes back after 5 s if the phone refused. A row that is not clearable
shows a pin and does not slide. Closing: a tap on the header or anywhere outside the panel, 20 s
without a touch, the screen dimming, the display going off, nothing left in it. While it is open
the page claims every touch exclusively (`claimsTouchExclusively`), so the creature gets none and
no shell swipe starts, not even from a row flicked away;
nothing bubbles (a new notification appears at the top of the list) and the clock and tray step
aside. Opening, scrolling and swiping step at the full rate (a finger is down, or
`NotificationList.animating`); an open list nobody touches is an unchanged `Hud`, so it draws
nothing.

To try signals from a computer (debug builds):

```bash
adb shell cmd notification allow_listener app.spritepal/app.spritepal.rear.signals.SignalListenerService
adb shell am broadcast -n app.spritepal/.debug.DebugRearReceiver -a app.spritepal.debug.REAR --es cmd notify --es who anna   # masha, li, party, ben, pinned (cannot be cleared), all
adb shell am broadcast -n app.spritepal/.debug.DebugRearReceiver -a app.spritepal.debug.REAR --es cmd cancel
adb shell am broadcast -n app.spritepal/.debug.DebugRearReceiver -a app.spritepal.debug.REAR --es cmd media-start   # media-toggle, media-stop
adb shell am broadcast -n app.spritepal/.debug.DebugRearReceiver -a app.spritepal.debug.REAR --es cmd action --es id notifications.dismiss --es arg '<key>'   # the key is in the notify log line
adb logcat -s SpritePal/Signals SpritePal/Debug   # "sent ..." per snapshot; "session: next" per control
```

## Recipe: add a signal

Say, the battery level.

1. Add the field to `RearSignals` (with a default, so older snapshots still read) and to its
   `toJson`/`fromJson`; extend `RearSignalsTest`. Never put anything there a stranger behind the
   phone should not see.
2. Gather it in `SignalHub` (a receiver or callback registered in `reconcile()` only while it is
   wanted, unregistered otherwise; call `send()` on change), and add it in `SignalComposer`.
3. If the user should be able to hide it, add a switch to `PanelInfo` (default on, tolerant
   read), honour it in `SignalComposer`, and add the row to `InfoSwitches` in the app's Settings.
4. Show it: in the creature's page, `HudPresenter` turns it into a `Hud` part and the stage
   draws it (`Hud`, `HudLayout`, `HudPainter`); any other page reads it in `onSignals`.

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
   decisive flick), and from `claimsTouchExclusively` while a modal panel of its own is up.
2. Register it in `app/src/main/java/app/spritepal/SpritePalApplication.kt`:
   `RearKit.registry.register(ClockPage())`. The first page registered is the default.
3. To show it, the app puts its id in `PanelConfig.pageId` and its settings under that id in the
   document: extend `ConfigStore.rearConfig()` in `app/src/main/java/app/spritepal/data/ConfigStore.kt`
   (and the Settings UI) accordingly. The host destroys the old page and creates the new one when
   the id changes.
