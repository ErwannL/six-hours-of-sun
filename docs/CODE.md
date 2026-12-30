# Where to find what in the code

`core` (package `sixhours`) is plain Kotlin and knows neither Android nor the PICO SDK. A file there is named after its rule:
`Sun.kt`, `Garden.kt`, `Light.kt`, `Solver.kt`, `Levels.kt`, `Letters.kt`, `Walk.kt`. Most have a test of the same name.

Inside `app`, `Game.kt` holds the state, and everything else shows it or changes it:

| Files | What they do |
| --- | --- |
| `App.kt` | The volume, the stage, and the way from one to the other |
| `GardenTable.kt`, `TableHand.kt`, `Scene.kt`, `Signs.kt`, `Touch*.kt` | The model: hands, shadows, signs, the solved moment |
| `SeedBox.kt` | The box the garden stands in: the name on its enamel, its lanterns, and the lid that opens on the first look. How the lid moves is in `BoxLid.kt` in core, what comes when in `Unboxing.kt`, how one garden makes room for the next in `GardenChange.kt`, and the brass rail of the sun in `SunRail.kt` |
| `Entities.kt`, `Models.kt`, `Failures.kt` | What all of them use: materials and small shapes, the models with their memory, and how to go on without something that failed |
| `GhostHand.kt`, `UiFirstSteps.kt` | The first lesson |
| `Rays*.kt` | The sun thieves |
| `Inside*.kt`, `Sward.kt`, `Sky*.kt` | The full-size garden, its lawn, its sky and the sun's path |
| `Sway.kt`, `Greenery.kt`, `Visitors.kt`, `Nooks.kt` | What makes it live: wind, borders, birds that come by, and the dark foot of walls |
| `PlayersShadow.kt`, `PlayersHands.kt`, `HandWatch.kt` | The player's own shadow, and its hands |
| `BedView.kt` | The same garden from the place of a bed |
| `Guide.kt`, `Tour*.kt`, `ShortVisit.kt` | What leads through some gardens while the player's own game waits: the tour, and the five-minute visit |
| `Panel.kt`, `Ui*.kt` | The page beside the garden, and the strip in the full-size one |
| `LetterOnTable.kt`, `FathersChair.kt` | The letter that opens and folds, and what one answer changes |
| `Aside.kt` | Whatever steps aside while something is in hand |
| `UiRules.kt` | The two gardens with a rule of their own. The rules are in `Rules.kt` in core |
| `UiSeat.kt` | The garden where the player wants shade too. The rule is in `Seat.kt` in core |
| `Pools.kt` | The light of a day on the lawn, while something is in hand |
| `RoomDusk.kt` | The player's own room takes the hour of the garden: amber, then blue dusk. Here are the glow, the stars and the fireflies in the volume, and the fainter bowl behind the table for when there is no stage. How much, and where, is in `RoomDusk.kt` in core |
| `RoomStage.kt`, `StageKeeper.kt`, `EveningTold.kt`, `AppSeen.kt` | The dusk all around, on a stage beside the table: when it opens, how it makes way for the full-size garden, and whether the player is with the app. What follows what is in `EveningStage.kt` in core. `adb shell setprop log.tag.SixHoursBowl DEBUG` before the start leaves only the bowl |
| `WayIn.kt`, `Blinkers.kt` | The table's answer to "Step into the garden", and the edges of the view that darken while the garden moves |
| `Life.kt`, `Animals.kt`, `Sounds.kt` | Plants, animals, and sounds placed where they come from. How plants hold themselves is in `Leaves.kt` in core |
| `TheCat.kt` | The shape of the father's old cat. His mind is `OldCat.kt` in core, with the lawn as he knows it in `CatGround.kt` and his poses in `CatPose.kt` |
| `ShadeSense.kt`, `Haptics.kt` | A shadow that is heard when it comes, and the ticks of a controller |
| `WindowGarden.kt`, `WindowScene.kt` | The last scene: what the player does, and what is shown. Its days are in `LastScene.kt` in core |
| `ShadowGarden.kt`, `UiShadow.kt` | What comes after it: his things behind the house, and the card that leads there. The hours, the wall and the finding are in `HisShadow.kt` in core |

## Rules that hold everywhere

- `Game` holds the state of the puzzle. Views read it through `snapshotFlow`, so no view tells another one what has changed.
- What can be decided without the headset is decided in `core`, as a function with a test. `app` turns the answer into entities.
- Entities live on the main thread. Pictures are read and painted beside it, and nobody who leaves meanwhile loses one: `notLost { }`. A mesh or picture that every visit needs is made once: `kept(name) { }`. Both are in `Models.kt`.
- What can fail on a device (a model, a sound, the head's place) costs only itself. The log says what is missing.
- One entity change is one message to the renderer. Per-frame code tells only what has moved: `Pose`, `Hair`.

## Starting in one place

It can be started in one place, after `adb shell am force-stop com.erwannl.sixhours`, or with `am start -S`, which does the same. Without that, Android
only brings the running game to the front when the command names the same activity, and the game goes on where it was:

| Extra | What it opens |
| --- | --- |
| `--ei level 4` | Garden 4, of 12 |
| `--ei level 4 --ez solved true` | Garden 4, solved |
| `--ei level 4 --ez inside true` | Garden 4, then the way into it at full size |
| `--ez tour true` | The tour |
| `--ez visit true` | The five-minute visit |
| `--ez window true` | The last scene, "Four was enough", which is also on the "Gardens" page |
| `--ez shadow true` | His things behind the house, which is on that page once the last letter is read |

To see its frame rate every ten seconds: `adb shell setprop log.tag.SixHours DEBUG`, start the app, then `adb logcat -s SixHours`.
After each pull of the sun one line, "the sun was pulled", holds its frames against those at rest before it. What takes turns
while the sun moves is in `Smooth.kt` in core.
