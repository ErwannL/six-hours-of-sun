# How the agents work

AI agents wrote this game: Claude Code, running Claude Opus 5.6. A person set the goal, chose the direction, played it and
decided what to publish. This page takes five minutes. The long tables are in [docs/ROUNDS.md](docs/ROUNDS.md).

## The loop

```mermaid
flowchart LR
    A["<b>Audit and brief</b><br/>one agent judges the game<br/>like a strict juror.<br/>One page says who<br/>does what, and the limits"] --> C["<b>Build</b><br/>2 to 6 agents,<br/>each in its own<br/>git worktree"]
    C --> D["<b>Checks</b><br/>tests, solver, build,<br/>shadows of models"]
    D -- "no" --> C
    D -- "yes" --> F["<b>Merge and review</b><br/>another agent reads<br/>where branches meet"]
    F --> G["<b>Look</b><br/>play it in the<br/>emulator, film it,<br/>read the log"]
    G -- "what it showed" --> A
```

Eleven rounds, from 22 to 29 December 2026. The two steps that matter most are the two an agent likes to skip: somebody else
reads the code, and somebody looks at the running game.

## One feature, once round the loop

The seventh round, 28 December.

1. **Brief.** One of three agents gets the middle gardens: they need more variety, so two of them get a rule of their own, in `core`, with tests.
2. **Build.** On its branch `v7-variety` it writes a garden without numbers. You read the shadows, press "Play", and learn at sunset whether
   you were right. First the rule (`e159592`), then what one sees of it (`a0bcba3`), then the notes (`e13250b`).
3. **Checks and merge.** All tests pass. The lead agent merges it with two other branches (`668afd2`).
4. **Review.** Another agent reads the result and asks what happens if the app is closed in the middle. Such a garden could then open as solved,
   though its day had never passed. Fixed in `a2e190b`. The review finds a second way to the same mistake, from the command line (`c329fdb`), and that the page
   did not say so when a bed that was moved during the day had spoilt it (`e16f051`).
5. **Look.** The next day the build runs in the emulator. On the table all is well. At full size the strip still says how to move the sun when it
   should say that the day no longer counts: a hint for beginners came first. Fixed with a test in `7b62656`.

The tests were green before step 4 and before step 5.

## What agents got wrong, and what caught it

| What went wrong | Caught by | What stays |
| --- | --- | --- |
| In Melbourne the sun stuck at noon. The first fix (`8d6229c`) was reasonable and not enough | A second look in the emulator | The drag is computed from the player's eye (`b08bf48`) |
| Code moved things by the place of the player's head. The emulator had always given zero, so it had never been tried | A look at the log | It was taken out (`c428b2e`), and came back when another part of the SDK gave the real place (`4d2ef67`) |
| The player walked through the house and into the ground | The person, playing | Walls, trunks and beds stop the player (`4d2ef67`, `4153cdd`) |
| That fix pushed players out of the bed they had just sat down in, in ten gardens of twelve. **The build was already public** | A look at all twelve gardens, minutes later | A test sits down in every bed of every garden (`6023e34`) |
| Over Tromsø the sun never got past midnight: a pinch from afar goes as far as it points, not as far as it moves | A film of the game | A test pulls the sun through the whole day in every garden, with the head turned nine ways (`7b61eba`) |
| Two branches, each right alone: a bed that was moved left its dark foot on the lawn | The review of a merge | Reviews begin where branches meet |
| The same again: one branch let a fruit tree climb the bare end of a house, and that wall is the screen for the shadows of another | The review of the eleventh round, with a picture from Blender | The tree is left out there, and a test reads from the model that nothing else stands before the wall (`5736ff0`) |

Most of these have one cause. The tests knew about each thing, but not about two of them at once.

## What keeps it honest

- **One worktree for each agent**, one subject, and files that nobody else touches. Shared files get a few lines.
- **The solver is a referee.** An agent cannot make a garden that has no solution, needs another number of moves than it promises, or is clearly easier than
  the one before. The tests fail.
- **Budgets are tests.** Triangles, meshes and pictures are counted from the model files themselves.
- **The shadow one sees is compared with the shadow the rules count**, for each model that throws one, by `models/check.py`.
- **Doubt is written down.** Every brief asks what is proven, what is a guess, and what only the emulator can show. A real line: "One solid thing beats three
  half done. Leave out what is not solid, and say so."

## Numbers

| | |
| --- | --- |
| Rounds with agents side by side | 11, on 48 branches |
| Most agents at once | 6 |
| Kotlin | about 29,000 lines, and 11,500 lines of tests |
| Python that makes every model and sound | about 9,900 lines |
| Tests | 265 at `3fe2049`, 440 after the fifth round, 643 now |

## Try the checks

```sh
export ANDROID_HOME=/path/to/android-sdk   # platform 35
tools/check.sh quick                       # tests and build
tools/check.sh                             # and the models: needs Python with numpy and pillow
```

[docs/CODE.md](docs/CODE.md) says how to start the game in one garden, and how to read its frame rate.

## What this does not prove

- The game has never run on a real headset. Nobody has felt the ticks of the controller, or judged comfort.
- The eighth and ninth rounds were played in the emulator on 29 December. All tests were green, and it still found five faults of display and hints: texts
  cut in garden 12 and on the strip, a trunk before the player's face in Rio, a pale shed that read as a heap of boards, a sign cut to two lines, and a hint
  that stayed on a happy bed. They were fixed in `27dc03a`, `034fbe3` and `6f9336d`.
- The tenth round was played in the emulator the same evening, as build `dd104f0`. No crash. Two steps failed: a visit that was left while the garden opened came back
  only after about ten seconds, and the start command did not end a visit. The first is changed in `c1abda1`. The second is how Android treats a command that is
  given twice, and the notes now say to stop the game first. The way back to the table also stuttered for about five seconds; `f673b16` spreads that work out.
- **The eleventh round, and those two changes, have not been seen in the emulator yet.** Tests and pictures from Blender are all there is.
- `tools/check.sh` measures neither frame rate nor comfort.
- The audits are an agent's opinion. They found real faults, but they are no jury.
