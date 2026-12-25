# Six Hours of Sun

A garden on your table, with the real sun above it. Tomatoes need six hours of direct light, ferns
want almost none, and a shed in the wrong place ruins both. Pick up the sun, drag it along its path
and watch the shadows move. Then move the garden until everybody is happy.

Built for PICO OS 6 in native Kotlin, as one volume that can stay open next to other apps.

## What is real in it

- The sun follows its true path for the latitude and the date: low over Edinburgh in September, in the
  north over Melbourne, straight overhead in Rio at Christmas, and round the clock in Tromsø in June.
- The colour of the soil is the number of hours of direct light each spot gets in the day. The dark
  patches are the shadows at the hour you are holding.
- Hours are solar time. At 12:00 the sun is at its highest, whatever your clock says.
- Clouds, slopes and light through leaves are left out. A tree's crown is a solid ball.

## The gardens

There are twelve, in six places from Melbourne to Tromsø, and each one shows something else that the sun
does. Some have to work on two dates at once. A garden solved in the fewest possible moves earns three
stars, and two more gardens than you have solved are always open. If you are stuck, a hint names one
thing and the spot to move it to.

| Crop | Direct sun it asks for |
| --- | --- |
| Tomatoes | 6 hours or more |
| Lettuce | 3 to 7 hours |
| Ferns | under 4 hours |
| Strawberries | 6 to 10 hours |
| Sunflowers | 8 hours or more |
| Mint | 3 to 6 hours |

"Your own garden" is the thirteenth, and it is open from the start. It has no goal. Pick any latitude from
80° south to 80° north and any day of the year, put in up to twelve things (houses, sheds, fences, trees and
beds of every crop), and read how many hours each bed gets. It is a way to try out a real plot before
anybody digs.

"Step into the garden" opens the garden on the table at its true size, with you standing in it.

## How it is built

| Part | What it does |
| --- | --- |
| `core` | Plain Kotlin: the sun, the shadows, the rules, the twelve gardens, the player's own one, the solver behind the hints, and saving. No Android. |
| `app` | What the player sees and touches, on the PICO Spatial SDK. |
| `models` | The Python scripts that build every model in Blender. See [models/README.md](models/README.md). |
| `tools` | The script that makes every sound. |

Inside `app`, `Game.kt` holds the state, and everything else only shows it or changes it:

| Files | What they do |
| --- | --- |
| `App.kt` | The two spaces, a volume on the table and a stage around the player, and the one game they share |
| `GardenTable.kt`, `Scene.kt`, `Signs.kt`, `Life.kt`, `Touch*.kt` | The garden on the table: hands, shadows, signs at the beds, animals |
| `Inside*.kt`, `SkyDome.kt` | The garden at its true size, under a sky that follows the sun |
| `Panel.kt`, `Ui*.kt` | The page beside the garden. `UiOwn.kt` has the pages of the player's own garden |
| `Sounds.kt` | The score and the sounds, each placed where it comes from |

The core is tested on its own. The tests hold the sun against known heights and day lengths, and check
that what each garden says about the sun is true. For every garden they try all the ways to solve it in one
move or two, and 100,000 random layouts. They fail if a garden solves itself, cannot be solved in the moves
it promises, or is clearly easier than the one before. The solver has to find its way out of any muddle, in under
three seconds a hint. The tests of `app` play whole games through `Game.kt`, without a headset.

```sh
./gradlew :core:test
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug   # needs the Android SDK, platform 35
```

The APK lands in `app/build/outputs/apk/debug`. Install it on a PICO headset or in the PICO Emulator
with `adb install`.

## Playing

Drag the sun to look at another hour. Drag what you can move, tap it to turn it. A bed
shows who takes its light while you hold it, when you tap it and when you press its sign: the next tap turns it.
"Undo" takes back one drag or one turn at a time, and "Reset" can be undone as well.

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
