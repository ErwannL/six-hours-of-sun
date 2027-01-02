# Six Hours of Sun

**A garden puzzle for PICO OS 6 in which the shadow is the puzzle:** pull the sun across the sky, and move the garden until every bed gets the light it needs.

![The garden as a model in a room, and the same garden at full size](docs/table-and-garden.jpg)

*The same garden twice, in the PICO emulator: 78 cm wide on the table, and ten metres wide around you.*

Tomatoes need six hours of direct sun, ferns want less than four, and a house in the wrong place ruins both. There are twelve gardens in six places, from
Melbourne to Tromsø, each with its true sun. The garden stands in an old seed box, and its lid opens when you start. You can play on the model, step into it, or sit down in the place of a bed and watch the house take your light.

- **Read the light, not the numbers.** Plants hang pale with too little sun, curl up with too much, and stand up when they are happy. The hours of a bed show only when you tap it.
- **An old cat** walks to the sunniest free place on the lawn, and goes on when the shade takes him. Stroke him, and he purrs.
- **Your own room takes the hour.** Amber light fills the room towards evening, then blue dusk with stars and fireflies. One button turns it off.
- **A story in letters**, with a last scene, and one more place where the shadow is the puzzle.

[docs/PLAYING.md](docs/PLAYING.md) tells everything the game does.

Native Kotlin on the PICO Spatial SDK 6.3.4. **So far it has only run in the official PICO emulator, never on a headset.**

## Run it

With JDK 17 or newer, the Android SDK (platform 35) and an emulator or headset on `adb`:

```sh
./gradlew :app:installRelease -x lintVitalRelease
adb shell am start -S -n com.erwannl.sixhours/.LaunchActivity --ez tour true
```

The tour plays the real game by itself in less than two minutes. Any touch stops it. With `--ez visit true` you play the best of it yourself in about five. Without `--ez tour true` the game starts as for a player.

## How it is built

```mermaid
flowchart LR
    Python["<b>models/, tools/</b><br/>Python: every model<br/>and sound"] -- "GLB, WAV" --> app
    subgraph app ["app: PICO Spatial SDK and Compose"]
        Visit["<b>App.kt</b><br/>the way from one<br/>to the other"]
        Table["<b>GardenTable, Scene</b><br/>a volume: the model"]
        Inside["<b>InsideGarden, InsideScene</b><br/>a stage: the full-size garden"]
        Game["<b>Game</b><br/>the one state<br/>of the puzzle"]
        Visit --- Table
        Visit --- Inside
        Table <--> Game
        Inside <--> Game
    end
    app --> core["<b>core: plain Kotlin, no Android</b><br/>Sun, Garden, Light: who shades whom<br/>Levels, Rules, Letters<br/>Solver: hints, and proof<br/>Walk, Growing, BedView: where the eyes are"]
```

[docs/CODE.md](docs/CODE.md) lists what is in which file.

## Five decisions worth a look

1. **The rules never ask the renderer.** A bed's hours are counted in plain Kotlin, as rays against boxes and a ball, every ten minutes of the day
   ([Garden.kt](core/src/main/kotlin/sixhours/Garden.kt), [Light.kt](core/src/main/kotlin/sixhours/Light.kt)). The models are built to fill those shapes, and
   [models/check.py](models/check.py) compares both shadows under 24 suns: on average 5 to 11 % of the area differs, depending on the model.
2. **A solver that counts bits.** Whether a thing shades a bed depends only on where the one stands from the other. So each pair is worked out once, one bit for each spot
   and moment, and a whole garden is a matter of counting ([Solver.kt](core/src/main/kotlin/sixhours/Solver.kt)). It gives the hints while you wait. Tests try every solution
   of one and two moves and 100,000 random layouts in each garden ([LevelsTest.kt](core/src/test/kotlin/sixhours/LevelsTest.kt)).
3. **Never an empty room between table and garden.** A volume and a stage open and close when the system likes. So the full-size garden is made ready while the table is
   still on show, and neither goes before the other can be seen. Every wait has an end ([App.kt](app/src/main/kotlin/com/erwannl/sixhours/App.kt),
   [InsideReady.kt](app/src/main/kotlin/com/erwannl/sixhours/InsideReady.kt), [WayBack.kt](core/src/main/kotlin/sixhours/WayBack.kt)).
4. **The sun goes where the hand seems to go.** On the table a drag is measured from the player's eye, not in centimetres. At full size, where the sun may be behind you, it counts
   by angle ([`follow` and `push` in Sun.kt](core/src/main/kotlin/sixhours/Sun.kt)). A test pulls it from dawn to dusk in every garden, with the head turned nine ways.
5. **From a bed you see what the rules say.** They ask six spots of the soil, and you have one pair of eyes. So the game looks for the place in the bed from which the sun comes
   and goes most like that ([BedView.kt](core/src/main/kotlin/sixhours/BedView.kt)). [A test](app/src/test/kotlin/com/erwannl/sixhours/BedModelsTest.kt) reads the roofs from the model files
   and fails if one lets the sun through when it should not.

## Tests

```sh
./gradlew :core:test :app:testDebugUnitTest    # 708 tests, no headset needed
tools/check.sh                                 # the same, a build, and the models
```

They play whole games and the tour, solve every garden, and count the triangles, meshes and pictures of each one in the model files.

## What is not proven

- **No headset.** Comfort, hand tracking, controller ticks and frame rate on a device are all unknown. A mouse in an emulator hides much of that.
- In the emulator the full-size garden settled at 46 to 60 frames a second. Single frames on the way in took 0.12 to 0.28 seconds, and twice more than half a second. [All measurements](docs/ROUNDS.md#what-was-measured).
- The three newest changes have passed their tests but were not tried in the emulator yet: a cat who purrs when he is stroked, a button that leaves out the music and keeps the garden's own sounds, and a way back that steps aside in the last scene until the player looks for it.
- Clouds, slopes and light through leaves are left out. The fence is the worst model: under one of the 24 suns 30 % of its shadow is off.

## Who made it

AI agents wrote the code, the scripts and the texts: Claude Code, running Claude Opus 5.6. A person set the goal, chose the direction and decided what to publish.
[AGENT_LOOP.md](AGENT_LOOP.md) tells how, with commits to check it against. No AI runs inside the game.

Every model, texture and sound comes from the scripts in [models](models/README.md) and [tools](tools): none was downloaded. The app builds on the PICO Spatial SDK, AndroidX and
Kotlin, each under its own licence. The game itself is under the [MIT licence](LICENSE).
