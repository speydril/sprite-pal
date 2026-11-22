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
| `:stage` | `app.spritepal.stage` | Pure Kotlin. Draws the scene into a pixel array; biomes. |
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

- root package: the public API (`RearPage`, `RearAction`, `RearRegistry`, `RearKit`, `PanelConfig`,
  `RearConfig`, `RearController`, `RearGeometry`, `SetupStatus`) and `RearActivity`, whose class
  name the shell starts and which therefore never moves;
- `host/`: runs in the `:rear` process beside `RearActivity` (window flags, dimming, the shell
  gesture layer and its recogniser);
- `service/`: runs in the main process (`PanelService` and the watchdog, lock relight and action
  runner it hosts; saved state, log, diagnostics, tile, boot receiver);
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
to `PanelService`: `ACTION_CHECK` (I was moved to the main display, act now) and
`ACTION_RUN_ACTION` (run the action with this id). The main process talks to `:rear` with
package-scoped broadcasts: `RearActivity.ACTION_CONFIG` (new settings) and `ACTION_STOP`.

## The settings document

One JSON document, `RearConfig`, goes to the rear display: as the launch extra (`--es config`),
in the config broadcast, and saved by the kit (`PanelState`) for relaunches, the tile and boot.

```json
{"page": "", "dimAfterMinutes": 5, "stayOnWhenLocked": true,
 "gestures": {"swipeRight": "wake", "swipeLeft": ""},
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
band and the bottom strip. The page gets `ACTION_CANCEL`; `PanelConfig.actionFor` gives the
action for the gesture (the user's choice, or the default). If that action is available, the
page's `onGestureAction(gesture, actionId)` runs at once in `:rear` (the creature looks toward the
swipe and hops: the camera takes a moment to appear) and the action is requested from the main
process, where `ActionRunner` checks it (`ActionDispatch`: known id, available, panel on, Shizuku
ready) and runs it, one at a time. A binding to an action that is not available does nothing.
`RearAction.isAvailable(context)` (default true) also decides what Settings offers.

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

## Recipe: add a rear action

The built-in camera action, `rear-kit/src/main/java/app/spritepal/rear/service/CameraRearAction.kt`,
is the example of everything below.

1. Write the action, in the module of the feature it belongs to (a new `:feature-notes`
   depending on `:rear-kit`, say):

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
   `claimsTouch` for touches its own UI handles, so swipes there stay the page's.
2. Register it in `app/src/main/java/app/spritepal/SpritePalApplication.kt`:
   `RearKit.registry.register(ClockPage())`. The first page registered is the default.
3. To show it, the app puts its id in `PanelConfig.pageId` and its settings under that id in the
   document: extend `ConfigStore.rearConfig()` in `app/src/main/java/app/spritepal/data/ConfigStore.kt`
   (and the Settings UI) accordingly. The host destroys the old page and creates the new one when
   the id changes.
