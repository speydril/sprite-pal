# Sprite Pal

A pixel-art creature that lives on the rear display of a Xiaomi 17 Pro / 18 Pro. No stats, no
upkeep: it wanders, sleeps at night and reacts when you touch it or move the phone.

Personal project. It needs [Shizuku](https://shizuku.rikka.app/) and depends on HyperOS internals,
so a system update can break it. See [On a real phone](#on-a-real-phone) for what has and has not
been checked on real hardware.

## What it does

| You | The creature |
|---|---|
| Tap it | Hops, a heart |
| Tap somewhere else | Walks over there |
| Poke it four times fast | Shakes, sulks, turns its back |
| Rub it | Sways happily, hearts and notes |
| Press and hold, then drag | Gets picked up; let go to toss it. A hard landing leaves it dizzy |
| Tilt the phone | Leans and slides to the low side |
| Shake the phone | Dizzy stars |
| Plug in the charger | Three excited hops with sparks |
| Swipe right on the back screen (a quick flick, anywhere) | Looks that way with a hop, and the phone's camera opens on the back screen. Close the camera with Back (swipe in from the right edge of the back screen) or from the front screen, and the creature is back |
| Leave it alone, lay the phone rear-down, or it's 23:00–07:00 | Curls up and sleeps; a tap wakes it |
| A message arrives | It looks up with a hop and a "!", and a frosted card peeks in under the top edge for a few seconds: the app's icon, the app and the sender. Several at once become one card ("3 new"). Tap the card for the list, flick it up to put it away. Asleep at night the creature only turns over |
| Pull down from the top edge | The notification list slides down over the frosted, dimmed scene, following your finger: each notification's app, sender and how long ago, newest first. Swipe one sideways to dismiss it, on the phone too (ones the phone won't let you clear show a pin and stay); **Clear** dismisses all that can go. Drag it back up, tap beside it or press Back to close it; it also closes by itself after 20 s |
| Play music | It sways and hums a note now and then |
| Swipe left on the back screen (a quick flick) | The music player slides in, a screen of its own: cover art, title and artist, the progress with times (drag or tap the bar to jump, where the player allows it), previous / play-pause / next; "Nothing playing" otherwise. Swipe right or press Back to return to the creature. It stays up while music plays; once the screen has dimmed with nothing playing, the creature is back by itself |

The back screen is a row of screens. The creature's world is pixel art, and the time and date sit
in its sky (24- or 12-hour, as the phone is set); the music player is the screen to its right,
with real fonts. Over either, notifications slide down in a separate, crisp layer of frosted glass: what is behind is blurred and dimmed, so
it reads in a bright snow scene at noon as in a dark cave at night, with corners matched to the
screen's own. That layer costs nothing while it is hidden. Notifications show **only which app
and who** (the notification's title, which for a chat is the sender), never the message, on the
card and in the list alike: the back of the phone faces other people. Clock, notifications and
music can each be switched off in Settings ("On the back screen"). Notifications and music need
notification access (an optional setup step); without it the creature and the clock work as
before. The phone keeps a strip along the bottom of the back screen for itself (touches that
start there never reach the app), so every button sits above it, and a pull up starts just above
it. On the creature itself only a quick, decisive pull up opens the player; a slower drag is
still a rub or a pick-up.

Swipes are set in Settings ("Swipes on the back screen"): each swipe can open the camera, wake
the back screen or do nothing. Swipe right opens the camera until you choose otherwise; the camera
is offered only on phones that have Xiaomi's camera app. Locking the phone while the camera is on
the back closes it, and the creature is what shows after the lock.

The automatic background uses the creature's primary type when available. Without type metadata,
it uses the colours of the creature's image: reds and
oranges get a volcano, blues a beach, deep greens a forest, purples a cave, greys a mountain,
pinks a blossom meadow, pale blues and whites snow, sandy browns a desert, light hovering
creatures a sea of clouds, and the rest a meadow. You can choose any scene or plain black by
hand in Settings. The sky follows the time of day in every scene. The scene drifts by a pixel or two and the creature
never stands still for long, so an always-lit OLED doesn't get a fixed image.

## Sprites

Sprites are **not** part of this project. At build time they are read from a folder next to it
(`../Gen5` by default, or `-PspriteDir=/path`): `<id>.png` files of 96×96 px with transparency,
with optional `back/`, `shiny/` and `female/` subfolders in any nesting of that order. Each
creature is a single still image; all motion is computed (see [How it moves](#how-it-moves)).

If the images you use are someone else's artwork, keep the build to yourself.

Optional names and types go in a UTF-8 `creatures.json` beside the images or in their parent
folder. Use `-PlabelsFile=/path/to/creatures.json` to choose another file. The file is keyed by
number or exact image ID. Each field on an exact ID takes precedence over the same field on the
number. `label` is English, `labelDe` is German, and `types` lists lowercase type IDs with the
primary type first. Blank names are skipped. An empty `types` array clears inherited types.

```json
{
  "0641": {"label": "Stormy", "labelDe": "Stürmchen", "types": ["flying"]},
  "0641-extra": {"types": ["electric", "flying"]}
}
```

Keep third-party metadata outside the repository and for personal sideloading.

## Build and install

```bash
./gradlew :app:assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
```

Needs JDK 17 and the Android SDK (platform 36); `local.properties` must point `sdk.dir` at it.
The release build is signed with the local debug key so it installs without any signing setup.
`assembleDebug` builds the same app plus the adb test commands described under [Layout](#layout).
With more than one device attached, pick one: `adb -s <serial> install …`.

## Setup on the phone

1. Install Shizuku and start it. Either over USB from a computer:
   ```bash
   adb shell 'P=$(pm path moe.shizuku.privileged.api | head -n1 | cut -d: -f2); $(dirname $P)/lib/arm64/libshizuku.so'
   ```
   or on the phone alone: Developer options → Wireless debugging, pair once from Shizuku's
   **Pairing** notification, then **Start**. Also turn on **USB debugging (Security settings)**.
   Shizuku does not survive a reboot: start it again after each one. The pet comes back by itself
   within a minute of Shizuku running (Sprite Pal asks the Shizuku app for it, no need to open
   either app again), but it won't light a dark rear screen on its own.
2. Open Sprite Pal. While the pet cannot go on the back it opens on the **Setup** tab; work down
   the list: allow it in Shizuku ("Allow all the time"),
   (Sprite Pal shows no notification of its own: it does not ask for the permission, so the
   one Android requires of an app that keeps running stays out of the status bar.)
3. In the system's app settings for Sprite Pal, set battery to **No restrictions** and turn on
   **Autostart**. Without Autostart HyperOS refuses to restart the app after an update or a reboot
   (`process is not permitted to auto start`).
4. **Let Xiaomi's own rear screen step aside** (the **Allow** button). This one is needed:
   otherwise locking the phone brings Xiaomi's rear screen up over the pet. Sprite Pal moves it
   aside only while the pet shows, and gives it back whenever the pet does not: when you stop
   the pet (button or tile), when the phone shuts down or restarts, and when the pet could not
   be put up for 45 s. On Android 17 the system refuses to uninstall it for the user, so "aside"
   is a suspension (`pm suspend --user 0 com.xiaomi.subscreencenter`) plus a stop; nothing is
   deleted. See [If the back screen stays empty](#if-the-back-screen-stays-empty).
5. Optional: **Notification access**, for notifications and music on the back. The setup row
   opens the system screen; turn Sprite Pal on. If the switch is greyed out (HyperOS/Android
   "restricted settings" for sideloaded apps): App info → ⋮ → **Allow restricted settings**, then
   try again.
6. Pick a creature, press **Show on back** (top right). A quick-settings tile ("Sprite Pal")
   toggles it too.

## The app

The live preview, shaped like the rear screen, and the on/off button stay at the top whatever
you do; a bar at the bottom switches between three tabs, each keeping its own scroll position
(tap the open tab again to jump to its top):

- **Creature**: the selected creature's Shiny / Female looks and favourite star, name and number
  search, a generation filter, and an All / ★ favourites / recent switch stay put above the grid. Press the
  keyboard's search key to pick that creature straight away. Long-press a creature to make it a
  favourite.
- **Settings**: size and background first (visible with the preview at full size), then what
  shows on the back (clock, notifications, music), staying on when locked and dimming, and the
  swipes.
- **Setup**: every setup step with its button (the Xiaomi row can be taken back there), and
  **Diagnostics**. The tab shows how many required steps are left. When Shizuku is not running
  (or not installed or allowed) a strip under the preview says so on every tab, with the button
  that fixes it.

Installing over USB needs **Install via USB** switched on in Developer options, and the prompt
on the phone accepted.

## If the back screen stays empty

The suspension of Xiaomi's rear screen can only be lifted from the shell: through Shizuku, or
adb. Sprite Pal lifts it whenever it sees the pet go (stop, shutdown, restart, the pet failing to
show). The one case it cannot see coming is Shizuku itself stopping while the pet is on (HyperOS
sometimes stops it when the Wi-Fi or the debugging settings change): then neither the pet nor
Xiaomi's screen can show, and the app says so in a strip under the preview. Ways back, quickest
first:

1. **Start Shizuku again** (its app → Start; wireless debugging has to be on). The pet returns
   by itself within a minute. If you want Xiaomi's screen instead, now press the pet's on/off
   button: stopping gives it back.
2. **Restart the phone** only helps if Sprite Pal was running when it shut down (it gives the
   screen back on the way down). After a hard power-off, use 1 or 3.
3. **From a computer**, with USB or wireless debugging:

       adb shell pm unsuspend --user 0 com.xiaomi.subscreencenter
       adb shell pm install-existing --user 0 com.xiaomi.subscreencenter

   and to keep Sprite Pal from moving it aside again: Setup tab → Xiaomi's own back screen →
   **Don't move it aside**, or simply stop the pet.

## On a real phone

Checked on a Xiaomi 18 Pro (model M610BB, HyperOS on Android 17), 2026-11-21:

- The pet appears on the back: `place: ok … on display 1 via direct`.
- The rear screen reports 912×596 px, a lens cutout 296 px wide and 106 px corners; those measured
  values are used.
- With Xiaomi's rear app suspended, **the pet stays through a lock** and the rear screen stays lit.
  Without it, Xiaomi's launcher covers the pet the moment the phone locks.
- The double-tap flag exists (`miuiFlags` 0x100) and is set.
- Rear process at the largest creature size: about 10% of one core, 42 MB, median frame 5 ms
  (before the idle frame-skipping work).

Not yet tried on the phone:

1. **The camera on a swipe right** (new; the start command is Xiaomi's own, measured on a 17 Pro,
   not yet on an 18 Pro): it should open on the back, stay there, and close back to the creature.
2. **Double-tap the rear screen**: it should not turn the screen off.
3. **Dimming**: after the "dim after" time the rear should dim, not the front, and a touch should
   bring it back.
4. **Tilt and face-down**: tilting should slide the creature toward the low side (if it goes the
   wrong way, the sign in `feature-pet/…/view/MotionInput.kt` `TiltFilter` is flipped for this hardware), and
   laying the phone rear-down should put it to sleep.
5. **Shake and charger** reactions.
6. **Hours later**, is the pet still there? If not, HyperOS froze the app: re-check step 3 of setup.
7. **After a reboot**: start Shizuku, and the pet should return without pressing anything.
8. **Notifications and music** (new): granting notification access on HyperOS; real chat apps'
   titles (sender names, group chats); real players (their cover art, length and position).
9. **The glance layer** (new; touch on the rear screen cannot be injected from a computer on the
   phone, so only fingers can check this). In order:
   1. Pull down from the very top edge, right of the lenses: the list should follow the finger
      with no lag, the scene behind blurring and dimming as it comes. Let go a third of the way:
      it goes back up; two thirds: it opens. Flick: it opens.
   2. Scroll a long list; then keep dragging up: it should scroll to the end and then follow the
      finger shut in the same movement.
   3. Swipe a real chat notification sideways: it fades into the edge, the ones below rise into
      its place while the finger is still down, and it is gone from the phone's own shade too.
      A pinned one gives a little and springs back. **Clear**: all that can go, go.
   4. Close by a tap in the lens column, by Back (swipe in from the right edge), and by leaving
      it alone 20 s.
   5. Have someone message you: the card peeks in (frosted, the creature visible and saying "!"
      below it), goes after about 4 s; tap one to open the list; flick one up. Several at once
      should become one "N new" card.
   6. Play music in a real player, then flick left on the back screen: the player slides in.
      Try play/pause, next, previous and dragging the bar, and watch the progress move on.
      Flick right (or Back) for the creature again; a second flick right is the camera.
   7. With every sheet closed, flick right across the creature: the camera should still open.
      With a sheet open, the same flick must do nothing.
   8. Look at the frosted layer in daylight over a bright scene and at night over a dark one:
      the text should read easily on both.

If something fails, open **Diagnostics** (Setup tab) and press **Copy**: it lists the displays, the
measured rear-screen geometry, where the pet's task is and the last shell results.
`adb logcat -s SpritePal/Rear SpritePal/Shell SpritePal/Controller` shows the same live.

## How it moves

`tools/sprite-lab` holds the experiment that decided this (run `python3 lab.py ../../../Gen5 out`
for animated comparison sheets). Three ideas were tried on 24 deliberately awkward sprites:

- **Kept: one fixed pixel row** duplicated or dropped for breathing. Same row every time, so no shimmer.
- **Kept: uniform squash and stretch about the feet**, computed on the sprite's own 96-px grid and
  only then enlarged, for hops, landings and tosses. Motion lands on whole sprite pixels.
- **Kept: leaning** by shifting rows sideways in whole pixels.
- **Dropped: blinking** by detecting eyes. A cheap rule found one or two eyes on only 211 of 649
  creatures and three or more false hits on 253.
- **Dropped: head tilt** by guessing a neck line. It tore narrow or neckless sprites.

Turning around uses the `back/` image; facing the other way is a mirror.

## Layout

| Module | What it is |
|---|---|
| `pet/` | Pure Kotlin. Behaviour (`PetSimImpl`, `Acts`), gestures, pixel warp (`Warp`). All tunables in `PetTuning.kt`. |
| `stage/` | Pure Kotlin. Draws the whole low-resolution scene into a pixel array: sky, ground, creature, particles, the clock. `./gradlew :stage:test` writes snapshot PNGs to `stage/build/snapshots/`. |
| `rear-kit/` | Getting onto the rear display and staying there, knowing nothing about pets: Shizuku shell service, watchdog, lock relight, tile, boot receiver, the host activity, signals, the gesture arbitration and the frosted glass. `RearController` is the one entry point; `RearPage`, `RearSheet` and `RearAction` are how features plug in. |
| `feature-pet/` | The creature as a rear page: `PetPage`, `PetView` (frame loop, touch, sensors), the sprite catalog, and the task that packs sprites into the APK. |
| `feature-glance/` | Notifications and music in Compose: the pull-down list and its peek card (a rear sheet), and the music player (a rear page, a swipe away from the creature). |
| `app/` | `SpritePalApplication` (registers pages, sheets and actions) and the front-screen app. |

`docs/ARCHITECTURE.md` has the process model, the settings document, the gesture map, and how to
add a rear page, a sheet or a rear action.

```bash
./gradlew test                      # everything that runs without a device
```

Debug builds also accept adb commands, useful with an emulator and a fake second screen
(`adb shell settings put global overlay_display_devices 904x572/450`):

```bash
adb shell am broadcast -n app.spritepal/.debug.DebugRearReceiver -a app.spritepal.debug.REAR \
    --es cmd start --ei display 2      # also: status | stop | push | diag | grant
adb shell am broadcast -n app.spritepal/.debug.DebugRearReceiver -a app.spritepal.debug.REAR \
    --es cmd action --es id camera     # run any registered action (camera, wake); --es arg <argument>
adb shell am broadcast -n app.spritepal/.debug.DebugRearReceiver -a app.spritepal.debug.REAR \
    --es cmd notify --es who anna      # sample notifications: anna masha li party ben pinned all; cancel
adb shell am broadcast -n app.spritepal/.debug.DebugRearReceiver -a app.spritepal.debug.REAR \
    --es cmd media-start               # a fake player (cover, length, seeking; --ez art false,
                                       # --ez seek false): media-toggle, media-stop
adb shell setprop debug.spritepal.camera com.android.settings/.Settings   # emulator: stand-in camera
```

`start` from adb needs battery set to No restrictions (`adb shell dumpsys deviceidle whitelist
+app.spritepal` on an emulator), and Shizuku hands the app its binder only once the app's screen
has been opened since Shizuku started.

## Credits

The way onto the rear display was learned from [Magic Rear](https://gitlab.com/896kb/ai-usage-companion)
by 896kb (MIT). See `NOTICE`.
