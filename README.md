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
| A message arrives | A speech bubble by its head with the app's icon and the sender, for a few seconds; it looks up with a hop and a "!". Then the message rests as a small icon under the clock until you clear it. Asleep at night it only turns over |
| Tap the icons under the clock | A list opens over the dimmed scene: each notification's app, sender and how long ago, newest first; drag to scroll. Swipe one sideways to dismiss it, on the phone too (ones the phone won't let you clear show a pin and stay). Tap outside the list or its header to close it; it also closes by itself after 20 s, or when the back screen dims |
| Play music | The song shows in the sky and play/pause/skip buttons appear along the bottom; it sways and hums a note now and then |

The time and date sit in the sky (24- or 12-hour, as the phone is set), drawn in the scene's
own pixel style. Notifications show **only which app and who** (the notification's title, which
for a chat is the sender), never the message, in the bubble and the list alike: the back of the
phone faces other people. Clock,
notifications and music can each be switched off in Settings ("On the back screen").
Notifications and music need notification access (an optional setup step); without it the
creature and the clock work as before. The buttons react to taps just above the bottom edge of
the back screen too, since the phone keeps the very bottom strip for itself.

Swipes are set in Settings ("Swipes on the back screen"): each swipe can open the camera, wake
the back screen or do nothing. Swipe right opens the camera until you choose otherwise; the camera
is offered only on phones that have Xiaomi's camera app. Locking the phone while the camera is on
the back closes it, and the creature is what shows after the lock.

The scene behind it is chosen to suit the creature, from the colours of its own image: reds and
oranges get a volcano, blues a beach, deep greens a forest, purples a cave, greys a mountain,
pinks a blossom meadow, pale blues and whites snow, sandy browns a desert, light hovering
creatures a sea of clouds, and the rest a meadow. Colour is all it goes by, so some picks will
look wrong (an orange fish lands by the volcano); any scene, or plain black, can be chosen by
hand in Settings. The sky follows the time of day in every scene. The scene drifts by a pixel or two and the creature
never stands still for long, so an always-lit OLED doesn't get a fixed image.

## Sprites

Sprites are **not** part of this project. At build time they are read from a folder next to it
(`../Gen5` by default, or `-PspriteDir=/path`): `<id>.png` files of 96×96 px with transparency,
with optional `back/`, `shiny/` and `female/` subfolders in any nesting of that order. Each
creature is a single still image; all motion is computed (see [How it moves](#how-it-moves)).

If the images you use are someone else's artwork, keep the build to yourself.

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
   once Shizuku is running, but it won't light a dark rear screen on its own.
2. Open Sprite Pal and work down the setup list: allow it in Shizuku ("Allow all the time"),
   allow notifications (the "pet is on" notification is what keeps the app alive).
3. In the system's app settings for Sprite Pal, set battery to **No restrictions** and turn on
   **Autostart**. Without Autostart HyperOS refuses to restart the app after an update or a reboot
   (`process is not permitted to auto start`).
4. **Move Xiaomi's rear app aside.** This one is needed: otherwise locking the phone brings
   Xiaomi's own rear screen up over the pet. On Android 17 the system refuses to uninstall it for
   the user, so it is suspended instead (`pm suspend --user 0 com.xiaomi.subscreencenter`) and
   stopped. Nothing is deleted. While it is suspended Xiaomi's rear screen (clock, widgets) does
   not appear at all; **Restore** lifts the suspension.
5. Optional: **Notification access**, for notifications and music on the back. The setup row
   opens the system screen; turn Sprite Pal on. If the switch is greyed out (HyperOS/Android
   "restricted settings" for sideloaded apps): App info → ⋮ → **Allow restricted settings**, then
   try again.
6. Pick a creature, press **Show on back**. A quick-settings tile ("Sprite Pal") toggles it too.

Installing over USB needs **Install via USB** switched on in Developer options, and the prompt
on the phone accepted.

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
   titles (sender names, group chats); real players (play/pause/skip, the strip appearing);
   whether taps in the bottom strip reach the buttons at all (the targets also reach above it).
9. **The notification list** (new): opening it from the tray, scrolling, swiping a real chat
   app's notification away (it should vanish from the phone's shade too), that the right edge of
   the list is clear of the system's Back gesture, and that a tap in the lens column closes it.

If something fails, open **Diagnostics** in the app and press **Copy**: it lists the displays, the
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
| `stage/` | Pure Kotlin. Draws the whole low-resolution scene into a pixel array: sky, ground, creature, particles. `./gradlew :stage:test` writes snapshot PNGs to `stage/build/snapshots/`. |
| `rear-kit/` | Getting onto the rear display and staying there, knowing nothing about pets: Shizuku shell service, watchdog, lock relight, tile, boot receiver, the host activity, shell swipes. `RearController` is the one entry point; `RearPage` and `RearAction` are how features plug in. |
| `feature-pet/` | The creature as a rear page: `PetPage`, `PetView` (frame loop, touch, sensors), the sprite catalog, and the task that packs sprites into the APK. |
| `app/` | `SpritePalApplication` (registers pages and actions) and the front-screen app. |

`docs/ARCHITECTURE.md` has the process model, the settings document, and how to add a rear page or
a rear action.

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
    --es cmd media-start               # a fake player: media-toggle, media-stop
adb shell setprop debug.spritepal.camera com.android.settings/.Settings   # emulator: stand-in camera
```

`start` from adb needs battery set to No restrictions (`adb shell dumpsys deviceidle whitelist
+app.spritepal` on an emulator), and Shizuku hands the app its binder only once the app's screen
has been opened since Shizuku started.

## Credits

The way onto the rear display was learned from [Magic Rear](https://gitlab.com/896kb/ai-usage-companion)
by 896kb (MIT). See `NOTICE`.
