**He gets four tomatoes a year. You hold the sun. Find out why.**

Odile plans gardens for a living. Her father plants his tomatoes behind the house, in the shade, and will not move them. She sends you small models of her gardens, because you see what she misses.

You pull the sun along its true path, the shadows turn, and you move beds, sheds and trees until every plant gets its hours. Then the model grows until you stand in the garden, with the same sun still in your hand. **The shadow is the puzzle.**

## What you do

- **Hold the sun.** Every shadow turns with your hand, and the sun carries the hour.
- **Find the sun thieves.** Tap a bed: rays show its light over the day, and labels name what takes it. "The house takes 7:15 to 16:05."
- **Step into the garden.** The grass spreads, the model grows around you, and you stand in it at true size. The sun still follows your hand, and you can still move the beds.
- **See it as the tomatoes do.** Take the place of a bed. The garden is three times larger, a day passes in twelve seconds, and the sun goes behind the roof above you.
- **Travel.** Twelve gardens in six places. In Melbourne the noon sun stands in the north, so what you have just learned turns around. In Tromsø in June the sun never sets. Three gardens must work on two dates: change the date, and the sun glides across to the other season.
- **Find him some shade.** One garden has her father's chair in it, with his hat. Sit down, and the sun is in your eyes. Move the chair until it is not.
- **Read the letters.** One comes with each garden. Together they tell one story about a daughter and her father, and the last one explains the tomatoes. It includes the death of a parent.
- **See the last scene.** It opens from a card on the Gardens page. You stand at the kitchen window, and see for yourself why he planted them there.
- **Make your own garden,** at almost any latitude, on any day of the year.

## Why it has to be spatial

A shadow is a question of depth. On the table you lean in and look behind the house. At full size the question changes from "where is the shadow?" to "am I standing in it?" In the place of a bed it is "who took my sun?", and you look up to find the answer.

## How we built it

Native Kotlin on the PICO Spatial SDK 6.3.4: a volumetric window for the model, a stage for the full-size garden, and one game behind both.

- The sun is computed from latitude and date. A bed's hours are counted every ten minutes, from sunrise to sunset.
- A solver gives the hints and guards the gardens. Tests fail if a garden cannot be solved or promises the wrong number of moves.
- You walk like a person: the house, the trunk and the beds stop you, and nobody floats.
- Models and sounds come from our own Python scripts, the models through Blender. We downloaded none.
- 440 automated tests. Some play whole games without a headset.

## How we used AI

**AI agents wrote this game.** Claude Code, running Claude Opus 5.6, wrote the code, the models, the sounds, the tests, the letters and the draft of this text. Erwann set the goal, played it, and decided what to change and publish. No AI runs inside the app.

We work in rounds. One agent marks the last version as a strict contest judge would. Its findings become a brief. Several agents build in parallel, each on its own branch. Another reviews the merged code. Then an agent plays the game in the PICO emulator, looks at the pictures, and what it sees goes into the next round.

That last step finds what tests cannot. In Melbourne the sun turned back at noon when you dragged it. In Tromsø it stuck at 22:31. Every test had passed. Now a test pulls the sun through the day in every garden.

[AGENT_LOOP.md](https://github.com/ErwannL/six-hours-of-sun/blob/main/AGENT_LOOP.md) describes the loop, with commits to check it against.

## What we have not done

We have tested in the official PICO emulator only, never on a headset. Comfort, reach and hand tracking still have to be tuned on a device. The sun is true, but clouds, slopes and light through leaves are left out.

## Try it in three minutes

Get the APK from [the game's page](https://erwannl.github.io/six-hours-of-sun/). No account, no network access. We suggest the controller.

1. `adb install -r six-hours-of-sun.apk`, then open it. The garden stands after a few seconds.
2. A hand of light shows the first move. Pull the sun, then drag the tomatoes out of the shade, between the house and the tree.
3. Tap the bed to see who takes its light.
4. Press **Step into the garden**. Drag anywhere to move the sun.
5. Press **See it as the tomatoes do**, and look up.

**To watch it play itself**, stop the app and run:

`adb shell am start -n com.erwannl.sixhours/.LaunchActivity --ez tour true`

**To open a garden**, stop the app and add its number. Melbourne is 4, Tromsø is 11:

`adb shell am start -n com.erwannl.sixhours/.LaunchActivity --ei level 4`

**To go straight to the last scene** (it gives the ending away):

`adb shell am start -n com.erwannl.sixhours/.LaunchActivity --ez window true`
