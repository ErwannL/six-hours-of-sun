# Six Hours of Sun

A garden on your table, with the real sun above it. Tomatoes need six hours of direct light, ferns
want almost none, and a shed in the wrong place ruins both. Pick up the sun, drag it along its path
and watch the shadows move. Then move the garden until everybody is happy.

Built for PICO OS 6 in native Kotlin, as one volume that can stay open next to other apps.

## What is real in it

- The sun follows its true path for the latitude and the date: Toulon in April, Edinburgh in
  September, and Melbourne, where it stands in the north.
- The colour of the soil is the number of hours of direct light each spot gets in the day. The dark
  patches are the shadows at the hour you are holding.
- Hours are solar time. At 12:00 the sun is at its highest, whatever your clock says.
- Clouds, slopes and light through leaves are left out. A tree's crown is a solid ball.

## How it is built

| Part | What it does |
| --- | --- |
| `core` | Plain Kotlin: the sun, the shadows, the rules of the garden and the six levels. No Android. |
| `app` | The PICO Spatial SDK scene, the hand gestures and the panel. |

The core is tested on its own. One test plays 3,000 random gardens per level and fails if a level
cannot be solved or solves itself.

```sh
./gradlew :core:test
./gradlew :app:assembleDebug   # needs the Android SDK, platform 35
```

The APK lands in `app/build/outputs/apk/debug`. Install it on a PICO headset or in the PICO Emulator
with `adb install`.

## Playing

Drag the sun to look at another hour. Drag what you can move, tap it to turn it. "Undo" takes back
one drag or one turn at a time, and "Put it back" can be undone as well.

Close the game whenever you like: it opens again on the same garden, with everything where you left it.

## Sound

Every sound comes from the thing that makes it: the sun plays one note for each step of its climb, a
bed chimes when it gets the hours it wants, a shed lands with the knock of wood and a tree with a
rustle. A quiet score follows the day, from a dawn pad to a thumb piano at noon and a warm dusk, and
gains a voice as the beds become happy. Birds sing in the tree at dawn, bees visit the beds at
midday, and crickets wake in the lawn at sunset. All of it is made from scratch by
`tools/make_sounds.py`, so there is nothing to license.

## AI

The code was written with Claude Code (Claude Opus 5.6).

## Licence

MIT
