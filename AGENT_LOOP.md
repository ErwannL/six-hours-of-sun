# How the agents work

This game was written by AI agents: Claude Code, running Claude Opus 5.6. A person set the goal, chose the direction and decided what to publish.
This page says how, with the commits to check it against.

The first ten commits carry Erwann's name as author, the later ones Claude's. Claude wrote the code in both.

## The loop

```
audit -> brief -> agents, each in its own worktree -> checks -> merge -> review -> emulator -> look -> next round
```

**1. Audit.** An agent judged version 1, and the first draft of version 2 (`59895d6`), as a demanding contest judge would. It marked what it had seen, what it had measured and what was only its opinion.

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

Smaller rounds before and after these fixed what reviews and the emulator had shown.
The branch names are local. The commits are in the history of `main`.

**4. Checks.** `tools/check.sh` runs what a machine can decide:

- **Tests** of the sun, the shadows, the rules and the game: 194 at commit `94f4828`.
- **The solver.** Every garden must be solvable in the number of moves we promise, and not clearly easier than the one before.
- **The build.**
- **The models.** `models/check.py` compares the shadow of each house, shed, fence and tree with the shadow the rules count. Above the limit, the check fails. Faces that may flicker only give a warning, and some models still have a few.

**5. Merge.** The lead agent brings the branches together and connects the parts. First round: `2de123d` (sound), `f1c7cd5` (levels), `20266f4` (touch), `c2490da` (inside) and `744c561` (panel, and the wiring between all six). The models went straight onto `v2`. Later round: `268af31` to `2e83669`.

**6. Review.** Another agent reads the code and ranks its findings. It says how sure it is of each: read in the code, read in the SDK, or a guess for the emulator to settle. One finding in the version 2 base: plants would stop reacting from the fourth garden on, because the game looked them up by a name that two beds shared. A second review read the merged game, and `5c27b1a` holds its fixes.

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

## What the last look measured

In the emulator, on 25 December 2026, with the release build:

- The garden stands around the player 7 to 11 seconds after the button is pressed.
- A cold start takes about 13 seconds until the garden stands on the table.
- Five trips into the garden and back: no crash, 341 MB before and 367 MB after.
- Android closed the app once for lack of memory, when it was opened just after the emulator had started. The next start worked.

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
- In the emulator, the final build was opened at full size in gardens 1, 4, 7, 9 and 12, not in all twelve.
