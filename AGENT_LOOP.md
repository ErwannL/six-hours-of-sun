# How the agents work

This game was written by AI agents: Claude Code, running Claude Opus 5.6. A person set the goal, chose the direction and decided what to publish.
This page says how, with the commits to check it against.

## The loop

```
goal -> audit -> brief -> agents, each in its own worktree -> review -> tests -> merge -> emulator -> look -> next brief
```

**1. Audit.** Before version 2, an agent judged version 1 as a demanding contest judge would. It listed what was weak and marked what it had seen, what it had measured and what was only its opinion.

**2. Brief.** The findings became one short file that every agent reads first: the goal, the style, the commands, and the limits. Some of its real lines:

> Work ONLY in your own worktree

> Everything must be original (code, sounds, models): no downloaded assets.

> when unsure say so in your report instead of guessing silently.

**3. Worktrees.** Each agent gets its own copy of the project on its own branch, and a list of the files it owns:

```sh
git worktree add ../wt/sound -b v2-sound v2
```

Six areas were built side by side, all from commit `78bf25a`:

| Branch | Area | Commits |
| --- | --- | --- |
| `v2-inside` | The garden at full size | `912fc22` `e26fc19` `4224cd9` |
| `v2-levels` | Rules, six more gardens, solver, stars | `f07fa01` `66ca30b` |
| `v2-objects` | Houses, plants, things and animals, from code | `07f1102` `48dad32` `72aba8a` `0154cb2` |
| `v2-sound` | Music and sounds, from code | `8b55ade` |
| `v2-touch` | The feel of the hand, signs on the beds, the solved moment | `ab25c95` `cf6270b` |
| `v2-ui` | The panel | `5f562d0` `5bb5f00` |

**4. Review.** Another agent read the version 2 base and changed nothing. It ranked its findings and said how sure it was of each: read in the code, read in the SDK, or a guess for the emulator to settle. One finding: plants would stop reacting from the fourth garden on, because the game looked them up by a name that two beds shared.

**5. Checks.** `tools/check.sh` runs what a machine can decide:

- **Tests** of the sun, the shadows, the rules and the game.
- **The solver.** Every garden must be solvable in the number of moves we promise, and harder than the one before.
- **The build.**
- **The models.** `models/check.py` compares the shadow of each model with the shadow the rules count. Above the limit, the check fails. Faces that may flicker only give a warning.

**6. Merge.** The lead agent brings the branches together and connects the parts: `2de123d` (sound), `f1c7cd5` (levels), `20266f4` (touch), `c2490da` (inside) and `744c561` (panel, and the wiring between all six). A second round brought the garden of your own, the animals and the fixes of a code review. The models went straight onto `v2`.

**7. Look.** The app is installed in the official PICO emulator, played and photographed. The agent looks at the pictures. What it sees goes into the next round.

## Why step 7 exists

These come from version 1. A person can follow them with `git show`:

| Commit | What the emulator showed | What changed |
| --- | --- | --- |
| `511cc18` | The app stopped at launch: the system opened a window the app had not declared | The volume is declared in the manifest |
| `8be8ce7` | The ground was upside down, a white sheet stood behind the garden, the panel hid the beds | The table is tipped, the panel stands beside it |
| `c19b908` | A crash on the way to the next garden | Fixed, and debug builds can open any garden directly |
| `8d6229c` | In Melbourne the sun stuck, then jumped | The sun follows what the player sees |
| `b08bf48` | It still turned back at noon in Melbourne | The drag is computed in perspective, from the player's eye |

The last two rows are one bug. The first fix was reasonable and not enough. Only another look showed that.

## Run the checks

```sh
export ANDROID_HOME=/path/to/android-sdk
tools/check.sh          # everything
tools/check.sh quick    # without the models
```

The models need Python with `numpy` and `pillow`. On Windows, use Git Bash.

To look at one garden, with a debug build:

```sh
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am force-stop com.erwannl.sixhours
adb shell am start -n com.erwannl.sixhours/.LaunchActivity --ei level 4
adb shell am start -n com.erwannl.sixhours/.LaunchActivity --ei level 1 --ez inside true   # full size; stop the app first
adb shell am start -n com.erwannl.sixhours/.LaunchActivity --ez tour true   # the tour that plays itself; stop the app first
```

## What this does not prove

- The game has not been tried on a real headset.
- The checks do not measure frame rate or comfort.
- Version 2 at `744c561` had passed its tests and its build, but had not yet been looked at in the emulator. [Replace this line with what the first look found, and the commit that fixed it.]
