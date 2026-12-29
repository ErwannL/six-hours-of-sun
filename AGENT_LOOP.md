# How the agents work

This game was written by AI agents: Claude Code, running Claude Opus 5.6. A person set the goal, chose the direction and decided what to publish.
This page says how, with the commits to check it against.

The first ten commits carry Erwann's name as author, the later ones Claude's. Claude wrote the code in both.

## The loop

```
audit -> brief -> agents, each in its own worktree -> checks -> merge -> review -> emulator -> look -> next round
```

**1. Audit.** An agent judged version 1, the first draft of version 2 (`59895d6`) and a later version 2 (`c428b2e`) as a demanding contest judge would. It marked what it had seen, what it had measured and what was only its opinion.

**2. Brief.** The findings became one short file for the building agents: the goal, the style, the commands, and the limits. Some of its real lines:

> Work ONLY in your own worktree

> Everything must be original (code, sounds, models): no downloaded assets.

> when unsure say so in your report instead of guessing silently.

**3. Worktrees.** Each agent gets its own copy of the project on its own branch, and its own part of the game:

```sh
git worktree add ../wt/sound -b v2-sound v2
```

First round, six areas side by side, all from commit `78bf25a`:

| Branch | Area | Commits |
| --- | --- | --- |
| `v2-inside` | The garden at full size | `912fc22` `e26fc19` `4224cd9` |
| `v2-levels` | Rules, six more gardens, solver, stars | `f07fa01` `66ca30b` |
| `v2-objects` | Houses, plants, things and animals, from code | `07f1102` `48dad32` `72aba8a` `0154cb2` |
| `v2-sound` | Music and sounds, from code | `8b55ade` |
| `v2-touch` | The feel of the hand, signs on the beds, the solved moment | `ab25c95` `cf6270b` |
| `v2-ui` | The panel | `5f562d0` `5bb5f00` |

A later round, again six areas, all from commit `7a32d38`:

| Branch | Area | Commits |
| --- | --- | --- |
| `v2d-grow` | The garden that grows around the player, and moving things at true size | `03a741f` `46507d5` |
| `v2d-rays` | The sun thieves | `8cf61f5` `102cad2` |
| `v2d-real` | Finer lawn, trees and leaves | `0aa5716` `d94ec6e` `d49db60` `27e7d0c` |
| `v2d-speed` | Loading, shared pictures, a frame meter | `97f66a2` |
| `v2d-story` | The letters | `37751d6` |
| `v2d-tour` | The tour that plays itself | `b4cb74b` `02db880` |

The round after it, five areas, all from commit `c428b2e`. The judge had asked for each of them:

| Branch | Area | Commits |
| --- | --- | --- |
| `v3-keep` | A start that waits for memory, one garden at a time on the way back, better first looks | `93f1573` `c570b21` |
| `v3-sky` | The sun's path in the sky, and the garden seen from the place of a bed | `b927bab` `94a603e` `c2c7688` |
| `v3-lesson` | The hand of light that shows the first garden | `403ecef` |
| `v3-places` | A country for each of the six places | `8b91d37` |
| `v3-sense` | Shade that is heard, and ticks of the controller | `5c01e5a` |

The round after it, five agents in parallel, all from commit `95eaa43`. A strict judge had found the game clever but a little dry, its story hidden and the full-size garden empty and still:

| Branch | What it built | Commits |
| --- | --- | --- |
| `v4-swift` | A way in that starts with what stands on the table, darker edges while the garden moves, eyes at standing height for who sits, and a test that plays the first lesson | `0a24dba` |
| `v4-light` | The light of a day on the grass itself, and thin lines around the sun thieves | `e42911a` |
| `v4-pages` | The letter as a sheet beside the model, pages that step aside for the hand, a narrow strip at full size, the father's chair | `ed1ad9d` `e197f24` |
| `v4-window` | The last scene, "Four was enough" | `2b59435` |
| `v4-alive` | Wind, borders and passing birds in the full-size garden, one set for each place | `fee5890` |

The fifth round, again five agents in parallel. Two strict judges had found the last scene too hard to reach, the first gardens too easy, and the way in still a break:

| Branch | What it built | Last commit |
| --- | --- | --- |
| `v5-arrive` | Grass that spreads in forty pieces while the garden grows, and two bare places dressed | `7a9a246` |
| `v5-tour` | A tour that follows the story and ends with the father at dawn | `5e9170b` |
| `v5-ending` | The card that opens the last scene, and a first lesson that ends with the golden day | `1bb5df9` |
| `v5-puzzles` | Gardens 2 and 4 that ask for two moves, hints in two steps, dates that can be changed at full size | `f40baaf` |
| `v5-chair` | The father's chair, which the player sits in and moves out of the sun | `74e5171` |

The sixth round was small, two agents from commit `21b48d9`. A judge who read the code had found that a trembling hand could not tap: `v6-touch` (`05fb456`) and `v6-shadow` (`fad3e33`), which gives the player a shadow.

The seventh round, three agents in parallel, all from commit `c9f01ed`:

| Branch | What it built | Last commit |
| --- | --- | --- |
| `v7-truth` | From the place of a bed, the sun goes when the signs say it goes. A solved garden offers that place on its page | `337ddb7` |
| `v7-speed` | Less work in every frame, and a headset that stays slow is spared small shadows, then some birds | `e6eb9ee` |
| `v7-variety` | Two gardens with a rule of their own: a shed that moves only while he sleeps, and a day without numbers | `e13250b` |

A review of the merged code (`a2e190b` to `e16f051`) found that a garden without numbers could open as solved before its day had passed. The builds of these two rounds have not been looked at in the emulator yet.

Smaller rounds before and after these fixed what reviews and the emulator had shown.
The branch names are local. The commits of the first two tables are in the history of `main`, those of the later ones on the branch `v2`.

**4. Checks.** `tools/check.sh` runs what a machine can decide:

- **Tests** of the sun, the shadows, the rules and the game: 265 at commit `3fe2049`, 358 after the review of the fourth round, 440 after the fifth, 541 now.
- **The solver.** Every garden must be solvable in the number of moves we promise, and not clearly easier than the one before.
- **The build.**
- **The models.** `models/check.py` compares the shadow of each house, shed, fence and tree with the shadow the rules count. Above the limit, the check fails. Faces that may flicker only give a warning, and some models still have a few.

**5. Merge.** The lead agent brings the branches together and connects the parts. First round: `2de123d` (sound), `f1c7cd5` (levels), `20266f4` (touch), `c2490da` (inside) and `744c561` (panel, and the wiring between all six). The models went straight onto `v2`. Later round: `268af31` to `2e83669`. The round after: `586128d` (sky), `09b018e` (sense), `0aa7593` (lesson) and `d2c53bb` (places). `v3-keep` came first and needed no merge. Fourth round: `cc761e9` (light), `93e73c7` (pages), `df7be5f` (window) and `6dd6d99` (alive), after `v4-swift`.

**6. Review.** Another agent reads the code and ranks its findings. It says how sure it is of each: read in the code, read in the SDK, or a guess for the emulator to settle. One finding in the version 2 base: plants would stop reacting from the fourth garden on, because the game looked them up by a name that two beds shared. A second review read the merged game, and `5c27b1a` holds its fixes. After the round from `c428b2e` a review mended four things: waits that could have had no end (`a1309ca`), two tables that both wanted the hand of light (`6851ff1`), too much loading for the tour (`9813312`), and sounds that did not follow a player into a bed (`d9fd0b0`). The review of the fourth round looked above all at where two branches meet. It found, among others, that a bed left its dark foot on the lawn when it was moved, and that somebody on a chair would have sat too low in the last scene.

**7. Look.** The app is installed in the official PICO emulator, played and photographed. The agent looks at the pictures and reads the log. What it sees goes into the next round.

## Why step 7 exists

A person can follow these with `git show`.

Version 1:

| Commit | What the emulator showed | What changed |
| --- | --- | --- |
| `511cc18` | The app stopped at launch: the system opened a window the app had not declared | The volume is declared in the manifest |
| `8be8ce7` | The ground was upside down, a white sheet stood behind the garden, the panel hid the beds | The table is tipped, the panel stands beside it |
| `c19b908` | A crash on the way to the next garden | Fixed, and the app can be started in any garden |
| `8d6229c` | In Melbourne the sun stuck, then jumped | The sun follows what the player sees |
| `b08bf48` | It still turned back at noon in Melbourne | The drag is computed in perspective, from the player's eye |

The last two rows are one bug. The first fix was reasonable and not enough. Only another look showed that.

Version 2:

| Commit | What the emulator showed | What changed |
| --- | --- | --- |
| `7f12a72` | The room came back when the player walked a few steps in the full-size garden | The stage is opened in mixed style |
| `344a441`, `7a32d38` | An empty room, then black, on the way into the garden | It is made ready while the table is on show, and the table stays until the garden can be seen |
| `4931ee8` | At full size the beds could not be taken, and the page with the way back was missing | Pages are hidden by scale, and touch shapes are set again after the growing |
| `bcc4181`, `17fce77` | An empty room on the way back, and more than one table | The small garden stays until the table stands, and only one table is kept |
| `c428b2e` | The emulator reported the head at zero every time, so code that used its place could not be tried | That code is taken out |
| `c570b21` | Android closed the first launch after a boot, and two gardens showed at once on the way back | Large models wait until the table stands and memory is there. The small garden shrinks to a seed before the table grows from one. |
| `445b254` | From a bed the first look was a door and nothing else, and the table opened at the ceiling for a player who had looked up | The first look goes to the edge of what takes the sun, and the table waits until the eyes are down |
| `4d2ef67`, `4153cdd` | The player tried it and walked through the house, the tree and the ground | Walls, trunks and beds stop the player, and nobody flies |
| `6023e34` | Since then ten gardens pushed the player out of the bed they had just sat down in, and the page was seen from behind | That bed no longer stops them, and a test sits down in every bed of every garden |
| `f7048f5` | Signs were mirrored for a player behind them, and a page said "In the sun" while its hours stood still | The signs turn to the player, and the page says when only the leaves have sun |
| `1789d28`, `46ccf4d` | The player tried it again and became a dwarf or a giant, since a mouse moves the head up and down. On film, a bed turned pale when one pointed at it | In the emulator the eyes stay at the height of a person. A bed at full size keeps its colours |
| `7b61eba` to `3fe2049` | On film, the sun over Tromsø stuck at 22:31 and never got past midnight. The emulator's hand does not turn with the head, and a hand that pinches from afar goes as far as it points, not as far as it moves | A pull at full size counts by angle and by where the player looks. A test pulls the sun from one end of the day to the other in every garden, with the head turned nine ways |
| `c0a2435` to `bd63baa` | On film, blue fog took the place of the ground while the garden grew, the strip with the hour left the picture after a bed was moved, a tap turned a bed, and in the last scene the button for the way back hung out of view | A meadow spreads around the small garden, the strip only goes where it is seen, and what hangs near the player is placed for the eyes that were measured in the emulator |
| `f1ca665`, `304a548` | A date changed at full size: the sun jumped, then it glided but stood still for up to 0.8 seconds first | What is heavy is made before the glide or after it. The wait is now 0.07 and 0.21 seconds in the two gardens that were filmed |

The row about the bed was found minutes after the build had gone public. The tests knew about walls and about beds, but not about both at once.
Only the look at all twelve gardens showed it.

## What the last look measured

In the emulator, on 27 December 2026, with the build `4314662`.

- The garden stands around the player 5 to 6 seconds after the button is pressed, once the app is warm, and 8 to 9 seconds the first time.
- The way back to the table takes 3.4 to 3.7 seconds.
- Frames a second, settled: 41 to 52 with the model, 46 to 53 at full size, about 60 in the last scene. The longest frame on arrival took between 121 and 259 milliseconds in five gardens.
- Memory: 318 to 352 MB.
- The build that is public now, `304a548`, was looked at once more: the way in and back, the change of dates in two gardens, the whole tour, the last scene and a cold start. No crash. The first way in after a start took 10 seconds that time, later ones 7.
- No crash: five gardens in and back, the tour, and the last scene twice, once untouched and once with the pot carried by the hand.
- Android can close the app if it is opened within seconds after the emulator has booted, for lack of memory. The next launch works.

## Run the checks

```sh
export ANDROID_HOME=/path/to/android-sdk
tools/check.sh          # everything
tools/check.sh quick    # without the models
```

The models need Python with `numpy` and `pillow`. On Windows, use Git Bash.

To look at one garden, stop the app before each start:

```sh
./gradlew :app:assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
adb shell am force-stop com.erwannl.sixhours
adb shell am start -n com.erwannl.sixhours/.LaunchActivity --ei level 4                    # garden 4
adb shell am start -n com.erwannl.sixhours/.LaunchActivity --ei level 1 --ez inside true   # garden 1 at full size
adb shell am start -n com.erwannl.sixhours/.LaunchActivity --ez tour true                  # the tour
```

The frame rate goes to the log every ten seconds. The release build needs a switch first, set before the app starts:

```sh
adb shell setprop log.tag.SixHours DEBUG
adb logcat -s SixHours
```

## What this does not prove

- The game has not been tried on a real headset.
- `tools/check.sh` does not measure frame rate or comfort.
- Nobody has felt the ticks of the controller, or judged the sounds by ear on a device.
- Whoever runs at a wall faster than a person walks can see into it for up to half a second.
