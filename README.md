# Six Hours of Sun

A garden puzzle for PICO OS 6 in which the shadow is the puzzle. A ten-metre garden stands as a model, 78 cm
wide, in front of you, with the sun above it on its true path. Tomatoes need six hours of direct light, ferns want
less than four, and a house in the wrong place ruins both. Pull the sun and watch the shadows move. Then move
the garden until every bed is happy, or let it grow around you and do the same at full size.

Native Kotlin on the PICO Spatial SDK: one volume for the model, one stage for the full-size garden, one game
behind both. **So far it has only been tested in the official PICO emulator, never on a headset.**

## Two minutes with it

```sh
adb install -r app-release.apk
adb shell am start -n com.erwannl.sixhours/.LaunchActivity --ez tour true
```

The tour plays the real game by itself in less than two minutes: a letter, the sun, a bed that is moved, a midnight sun,
a day in the place of the tomatoes, and somebody who comes early in the morning. Any touch stops it. Without a
command, press "Watch the tour" at the first start, or "Tour" on the "Gardens" page later. Your own game comes
back as you left it.

## Playing

- **The sun.** Drag it along its path. It carries the hour.
- **The letter.** Each garden comes with one, which opens beside the model. Take the sun or anything else and it folds
  itself away. It stands there to be read again, and opens once more with an answer when the garden is solved.
- **The garden.** Drag what can be moved. While you hold it, the grass sinks into dusk, and gold light lies
  where the sun comes: the more hours, the brighter.
- **The sun thieves.** On the model, tap a bed or press its sign. Rays show its light over the day, and labels name
  what takes it and when: "The house takes 7:15 to 16:05". The next tap turns the bed, if it can be moved.
  A shed or a fence works the same way: the first tap shows what it takes from which bed, the next one turns it.
  Standing in the full-size garden, the same tap shows the same rays, up to the roof that takes them or on to the sun. The sun's whole path is drawn
  across the sky there, golden where the bed has sun and blue where something takes it.
- **The place of a bed.** In the full-size garden, "See it as the tomatoes do" makes the garden three times larger and
  sits you down on its soil, where it fares like most of the bed. The day goes by in twelve seconds, and the sun really goes
  behind the house or the tree when the signs say so. "Stand up" brings you back. Until you have been there once, a solved
  garden offers it too: on Odile's answer, and on its page.
- **Step into the garden.** The model stands up and grows until you are in it. Drag beds and other loose things
  there too, or drag anywhere else to move the sun. "To the table" shrinks it again, with your changes.
  Where two dates count, the strip at your side has a button for each.
- **On foot.** In the full-size garden you move like a person: walls, trunks and beds stop you, and you neither fly
  nor sink into the ground. The game asks the headset where your head is, and the garden goes along instead of
  letting you through. The page with the hour comes after you when you walk away from it.
  Sit down to play if you like: whoever sits when the garden comes gets the eyes of somebody who stands.
- **The hands of your shadow.** At full size you have a shadow. Look down at it, and a small page asks once whether it may lift its hands with
  you. Say yes, and the headset asks for your leave to follow your bare hands. Then hold one between the sun and a bed: its sign says
  "your hand takes it", and the birds fall quiet. The rules do not count it. Without leave, or with controllers, the arms of the shadow hang at its side.
- **An empty view.** While you hold something, everything there is to read fades away, but the hour by the sun and the
  sign of the bed you hold. In the full-size garden a narrow strip low at your side is all there is.
- **Two gardens with a rule of their own.** In garden 3 Odile's father guards his shed. It moves only while he sleeps after lunch, from
  13:00 to 15:00, so the sun has to be pulled there first: that part of its path is thick and bright. In garden 7 there are no numbers.
  Read the shadows, then press "Play": at the end of the day the beds tell their hours. The first right day earns three stars, the second
  or third two. "Undo" and "Reset" are free in both.
- **A garden where you are one of the plants.** In garden 9, in Rio, you want something too: shade on your own head at noon. On the table a chair
  shows your place. At full size you stand before it. Pull the sun up to noon and look down: your shadow lies under your feet, no wall reaches you, and only
  the crown of the tree does. The garden can be solved from the table as well.
- **The ear.** Each place has its own voices, and they follow the sun: cicadas only in the heat of a summer's day, crickets and
  a small owl after sunset in Toulon, gulls in Tromsø, a robin where it is autumn. The wind is heard as it bends the grass.
- **Help.** "Hint" names one thing and what is wrong with the light there. Press it again to see where the thing can go. "Undo" takes back one step, and also a "Reset".

At the first start a hand of light shows the first garden, below the open letter and before there is any page: it pulls the sun, then carries the
bed, puts everything back and leaves the rest to you. Take something yourself and it lets go at once. The game saves itself and
opens where you left it.

## The gardens

There are twelve, in six places from Melbourne to Tromsø. At full size each place has a country of its own around it. Some have to work on two dates at once. A garden solved in
the fewest possible moves earns three stars, and there are always gardens open beyond the ones you have solved.

Each comes with a letter from Odile, who plans gardens, and an answer when it is solved. Together the twelve letters
tell one story, and a last one closes it. The story includes the death of a parent. In the last letter, "Look out of the window"
leads to a scene at full size, almost without words, that shows what it tells. The card "The last scene" on the "Gardens"
page opens it at any time. It gives the ending away, so it asks for a second press until all twelve are solved.
Gardens 2 to 4 offer it too once they are solved, to whoever is short of time and has not seen it yet.

| Crop | Direct sun it asks for |
| --- | --- |
| Tomatoes | 6 hours or more |
| Lettuce | 3 to 7 hours |
| Ferns | under 4 hours |
| Strawberries | 6 to 10 hours |
| Sunflowers | 8 hours or more |
| Mint | 3 to 6 hours |

"Your own garden" has no goal and is open from the start. Pick a latitude from 80° south to 80° north and a day of the
year, put in up to twelve things, and read how many hours each bed gets.

## What is true, and what is simplified

- The sun's path is computed from latitude and date, in solar time: at 12:00 the sun is at its highest.
- A bed's hours are counted every ten minutes from sunrise to sunset, at several spots of the bed.
- Clouds, slopes and light through leaves are left out.
- The rules count simple shapes: a house is a block, a tree's crown a ball, a fence a solid wall. The detailed models
  are built to fill them. `models/check.py` compares both shadows for 24 suns: on average 5 to 11 % of the area
  differs, depending on the model. The worst single case is the fence, with 30 %.
- From the place of a bed you see the sun from one point, and the rules count six. On average the two disagree for a
  quarter of an hour a day, mostly while half of the bed is in the sun, and the page says so. Houses are up to 12 % higher in that view, so that
  their eaves hide what the rules say they hide.

## How it is built

| Part | What it does |
| --- | --- |
| `core` | Plain Kotlin, no Android: sun, shadows, rules, gardens, letters, the solver behind the hints, the script of the tour, saving |
| `app` | What the player sees, hears and touches, on the PICO Spatial SDK |
| `models` | Python scripts that build every model in Blender. See [models/README.md](models/README.md) |
| `tools` | The script that makes every sound, [what to listen for](tools/LISTENING.md), and `check.sh`, which runs all checks |

Inside `app`, `Game.kt` holds the state, and everything else shows it or changes it:

| Files | What they do |
| --- | --- |
| `App.kt` | The volume, the stage, and the way from one to the other |
| `GardenTable.kt`, `Scene.kt`, `Signs.kt`, `Touch*.kt` | The model: hands, shadows, signs, the solved moment |
| `GhostHand.kt`, `UiFirstSteps.kt` | The first lesson |
| `Rays*.kt` | The sun thieves |
| `Inside*.kt`, `Sward.kt`, `Sky*.kt` | The full-size garden, its lawn, its sky and the sun's path |
| `Sway.kt`, `Greenery.kt`, `Visitors.kt`, `Nooks.kt` | What makes it live: wind, borders, birds that come by, and the dark foot of walls |
| `PlayersShadow.kt`, `PlayersHands.kt`, `HandWatch.kt` | The player's own shadow, and its hands |
| `BedView.kt` | The same garden from the place of a bed |
| `Tour*.kt` | The tour |
| `Panel.kt`, `Ui*.kt` | The page beside the garden, and the strip in the full-size one |
| `LetterOnTable.kt`, `FathersChair.kt` | The letter that opens and folds, and what one answer changes |
| `Aside.kt` | Whatever steps aside while something is in hand |
| `UiRules.kt` | The two gardens with a rule of their own. The rules are in `Rules.kt` in core |
| `UiSeat.kt` | The garden where the player wants shade too. The rule is in `Seat.kt` in core |
| `Pools.kt` | The light of a day on the lawn, while something is in hand |
| `WayIn.kt`, `Blinkers.kt` | The table's answer to "Step into the garden", and the edges of the view that darken while the garden moves |
| `Life.kt`, `Animals.kt`, `Sounds.kt` | Plants, animals, and sounds placed where they come from |
| `ShadeSense.kt`, `Haptics.kt` | A shadow that is heard when it comes, and the ticks of a controller |
| `WindowGarden.kt`, `WindowScene.kt` | The last scene: what the player does, and what is shown. Its days are in `LastScene.kt` in core |

No model, texture or sound was downloaded: all come from the scripts in `models` and `tools`.

## Build and test

Needs the Android SDK, platform 35.

```sh
./gradlew :core:test :app:testDebugUnitTest   # 552 tests, no headset needed
./gradlew :app:assembleRelease                  # app/build/outputs/apk/release/app-release.apk
```

The tests hold the sun against known heights and day lengths, and check what the gardens say about it. For every garden they
try all solutions of one or two moves and 100,000 random layouts. They fail if a garden cannot be solved, promises
the wrong number of moves, or is clearly easier than the one before. They also play whole games and the tour.

It can be started in one place, after `adb shell am force-stop com.erwannl.sixhours`:

| Extra | What it opens |
| --- | --- |
| `--ei level 4` | Garden 4, of 12 |
| `--ei level 4 --ez inside true` | Garden 4, then the way into it at full size |
| `--ez tour true` | The tour |
| `--ez window true` | The last scene, "Four was enough", which is also on the "Gardens" page |

To see its frame rate every ten seconds: `adb shell setprop log.tag.SixHours DEBUG`, start the app, then `adb logcat -s SixHours`.

## AI

AI agents wrote the code, the scripts and the texts: Claude Code, running Claude Opus 5.6. A person set the goal, chose the
direction and decided what to publish. No AI runs inside the game. [AGENT_LOOP.md](AGENT_LOOP.md) describes the
work, with commits to check it against.

## Licence

MIT
