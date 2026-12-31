# The rounds, one by one

The long tables behind [AGENT_LOOP.md](../AGENT_LOOP.md): who built what, where it was merged, what reviews and the emulator found.
Every commit named here can be read with `git show`.

## First round

Six areas side by side, all from commit `78bf25a`:

| Branch | Area | Commits |
| --- | --- | --- |
| `v2-inside` | The garden at full size | `912fc22` `e26fc19` `4224cd9` |
| `v2-levels` | Rules, six more gardens, solver, stars | `f07fa01` `66ca30b` |
| `v2-objects` | Houses, plants, things and animals, from code | `07f1102` `48dad32` `72aba8a` `0154cb2` |
| `v2-sound` | Music and sounds, from code | `8b55ade` |
| `v2-touch` | The feel of the hand, signs on the beds, the solved moment | `ab25c95` `cf6270b` |
| `v2-ui` | The panel | `5f562d0` `5bb5f00` |

## Second round

Again six areas, all from commit `7a32d38`:

| Branch | Area | Commits |
| --- | --- | --- |
| `v2d-grow` | The garden that grows around the player, and moving things at true size | `03a741f` `46507d5` |
| `v2d-rays` | The sun thieves | `8cf61f5` `102cad2` |
| `v2d-real` | Finer lawn, trees and leaves | `0aa5716` `d94ec6e` `d49db60` `27e7d0c` |
| `v2d-speed` | Loading, shared pictures, a frame meter | `97f66a2` |
| `v2d-story` | The letters | `37751d6` |
| `v2d-tour` | The tour that plays itself | `b4cb74b` `02db880` |

## Third round

Five areas, all from commit `c428b2e`. The judge had asked for each of them:

| Branch | Area | Commits |
| --- | --- | --- |
| `v3-keep` | A start that waits for memory, one garden at a time on the way back, better first looks | `93f1573` `c570b21` |
| `v3-sky` | The sun's path in the sky, and the garden seen from the place of a bed | `b927bab` `94a603e` `c2c7688` |
| `v3-lesson` | The hand of light that shows the first garden | `403ecef` |
| `v3-places` | A country for each of the six places | `8b91d37` |
| `v3-sense` | Shade that is heard, and ticks of the controller | `5c01e5a` |

## Fourth round

Five agents in parallel, all from commit `95eaa43`. A strict judge had found the game clever but a little dry, its story hidden and the full-size garden empty and still:

| Branch | What it built | Commits |
| --- | --- | --- |
| `v4-swift` | A way in that starts with what stands on the table, darker edges while the garden moves, eyes at standing height for who sits, and a test that plays the first lesson | `0a24dba` |
| `v4-light` | The light of a day on the grass itself, and thin lines around the sun thieves | `e42911a` |
| `v4-pages` | The letter as a sheet beside the model, pages that step aside for the hand, a narrow strip at full size, the father's chair | `ed1ad9d` `e197f24` |
| `v4-window` | The last scene, "Four was enough" | `2b59435` |
| `v4-alive` | Wind, borders and passing birds in the full-size garden, one set for each place | `fee5890` |

## Fifth round

Again five agents in parallel. Two strict judges had found the last scene too hard to reach, the first gardens too easy, and the way in still a break:

| Branch | What it built | Last commit |
| --- | --- | --- |
| `v5-arrive` | Grass that spreads in forty pieces while the garden grows, and two bare places dressed | `7a9a246` |
| `v5-tour` | A tour that follows the story and ends with the father at dawn | `5e9170b` |
| `v5-ending` | The card that opens the last scene, and a first lesson that ends with the golden day | `1bb5df9` |
| `v5-puzzles` | Gardens 2 and 4 that ask for two moves, hints in two steps, dates that can be changed at full size | `f40baaf` |
| `v5-chair` | The father's chair, which the player sits in and moves out of the sun | `74e5171` |

## Sixth round

A small one, two agents from commit `21b48d9`. A judge who read the code had found that a trembling hand could not tap: `v6-touch` (`05fb456`) and `v6-shadow` (`fad3e33`), which gives the player a shadow.

## Seventh round

Three agents in parallel, all from commit `c9f01ed`:

| Branch | What it built | Last commit |
| --- | --- | --- |
| `v7-truth` | From the place of a bed, the sun goes when the signs say it goes. A solved garden offers that place on its page | `337ddb7` |
| `v7-speed` | Less work in every frame, and a headset that stays slow is spared small shadows, then some birds | `e6eb9ee` |
| `v7-variety` | Two gardens with a rule of their own: a shed that moves only while he sleeps, and a day without numbers | `e13250b` |

A review of the merged code (`a2e190b` to `e16f051`) found that a garden without numbers could open as solved before its day had passed. In the emulator the round
worked, but for one message at full size (`7b62656`).

## Eighth round

Five agents in parallel, all from commit `c035479`. Each got one part of the game: the first five minutes, what is
read, gardens 8 to 11, the sound, and the picture:

| Branch | What it built | Commits |
| --- | --- | --- |
| `v8-minutes` | A quicker first lesson, and the way to the bed's place and to the last scene opened earlier | `010a345` `e2fc26d` |
| `v8-words` | Larger words, shorter texts, one green button on a page, and a test for size, contrast and colour | `921417e` `c99e69a` `cf16d19` `19b280b` `dfe6ff3` |
| `v8-middle` | A chair in Rio: the player wants shade too | `3c7bf95` `ed61c7a` `1f0e379` |
| `v8-sound` | Voices of their own for each place, and a wind that is heard as it is seen | `3f32ccd` `8a652a0` `dc11f09` |
| `v8-looks` | A lawn that is grass, and soft shade under eaves and shutters | `f1b9161` `a07fa99` |

Brought together at `6360322`. A review of the merged code found four things: the finer lawn was painted again for every step of a hand that
drags a shed (`f9abde0`), a letter that was read again could not be read to its end (`85e2695`), at full size nobody was told before letting go that
nothing can stand on the chair in Rio (`c5d2726`), and two houses that loaded side by side left a picture in memory (`99e08fb`). After that one agent drew every page and read it for cut words (`df81d14`, merged at `b1b9b17`). It was played in
the emulator together with the ninth.

## Ninth round

Three agents, and then two more, on what judges had said: hands that a mouse hides, a slow way in, and too much to read.

| Branch | What it built | Commits |
| --- | --- | --- |
| `v9-hands` | The player's shadow lifts its hands with them | `139d715` `1f103e4` |
| `v9-arrive` | A lighter way in | `80f8d6d` `a3c8af4` `536ff85` |
| `v9-code` | Code and notes that read faster | `3170d53` `ba01705` `4ee8a61` `2dfd9dc` `81d6269` |
| `v9-within` | Garden 7 understood from inside, and hints that name a place | `c2aebb0` `6c169da` `aaa89eb` |
| `v9-trim` | One bar and one number for each bed, half the tools | `e0e6756` |

A review fixed two more hints (`3a85379`, `c8a0686`). The emulator then showed five faults of display and hints, fixed in `27dc03a`, `034fbe3` and `6f9336d`.

## Tenth round

Three agents, on frames, on people with little time, and on what comes after the last letter.

| Branch | What it built | Commits |
| --- | --- | --- |
| `v10-smooth` | A pulled sun tells the headset a third of what it did, land that comes late comes softly, and the music waits for a quiet moment | `11c9ef1` `29c0641` `f91e327` `45419ee` |
| `v10-visit` | The visit of five minutes, and no numbers while something is carried | `ebe35a3` `0e937a0` `6cd8737` |
| `v10-shadow` | His things behind the house, whose shadow is somebody at the right hour | `fece945` `23f2e0e` |

A review of the three together is `dd104f0`: the last scene had lost its shadows, because the shadow map of a garden that never changes its size was zero metres wide.
A fourth trial, the shadow of the small garden on the player's own table, was not taken.

## Eleventh round

Three agents, on what judges like in other games: a precious object, somebody alive in it, and fewer figures.

| Branch | What it built | Commits |
| --- | --- | --- |
| `v11-treasure` | The garden stands in a seed box with a painted lid, and the sun runs on a rail of brass | `9578a1e` `eaeaf6f` `2e97714` |
| `v11-living` | Plants that show how their day is, the father's old cat, and hours only when asked | `d5dc8fb` `78f1859` `1ad1b0a` `142d90d` `b6b398f` |
| `v11-dusk` | The player's own room takes the hour | `dd9cd59` `1cb9636` |

The review found one fault where branches met: a fruit tree from `eaeaf6f` climbed the wall on which the shadows of his things fall (`5736ff0`). It also changed what the
emulator had shown of the tenth round: a visit that is left while the garden opens (`c1abda1`), and all that was loaded in one go at the way back (`f673b16`).
The emulator has not shown this round yet.

## Between the rounds

Smaller rounds before and after these fixed what reviews and the emulator had shown.
The branch names are local. Every commit named on this page is in the history of this branch.

## Where the branches were merged

The lead agent brings the branches together and connects the parts. First round: `2de123d` (sound), `f1c7cd5` (levels), `20266f4` (touch), `c2490da` (inside) and `744c561` (panel, and the wiring between all six). The models went straight onto `v2`. Second round: `268af31` to `2e83669`. Third round: `586128d` (sky), `09b018e` (sense), `0aa7593` (lesson) and `d2c53bb` (places). `v3-keep` came first and needed no merge. Fourth round: `cc761e9` (light), `93e73c7` (pages), `df7be5f` (window) and `6dd6d99` (alive), after `v4-swift`. Eighth round: `e2aed97` (words), `edbbe47` (middle), `44a6974` (sound) and `9557f15` (looks), after `v8-minutes`. Tenth round: `e7507a7` (visit) and `af15b4a` (shadow), after `v10-smooth`. Eleventh round: `e2eaf36` (living) and `c3c6c7f` (dusk), after `v11-treasure`.

## What the reviews found

Another agent reads the code and ranks its findings. It says how sure it is of each: read in the code, read in the SDK, or a guess for the emulator to settle. One finding in the version 2 base: plants would stop reacting from the fourth garden on, because the game looked them up by a name that two beds shared. A second review read the merged game, and `5c27b1a` holds its fixes. After the round from `c428b2e` a review mended four things: waits that could have had no end (`a1309ca`), two tables that both wanted the hand of light (`6851ff1`), too much loading for the tour (`9813312`), and sounds that did not follow a player into a bed (`d9fd0b0`). The review of the fourth round looked above all at where two branches meet. It found, among others, that a bed left its dark foot on the lawn when it was moved, and that somebody on a chair would have sat too low in the last scene.

## What the emulator showed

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

## What was measured

All of it in the emulator, on a PC. None of it says what a headset will do.

On 30 December 2026, with the builds `26ed4ac` and `5b83d79`, which went public that day:

- The table: 60 frames a second at rest and 52 while the sun is pulled. That was measured with the build before them. Full-size gardens: 56 to 57.
- Eleven minutes of play with ten changes of garden and the way into gardens 2, 3, 10 and 12, then three more changes. No crash.
- A cold start: 7.1 seconds. The way back from garden 3 still holds one picture for 0.23 to 0.25 seconds.
- The evening in the room after the Home button, four times: twice it came back by itself after about 4 seconds, twice only after a touch.

On 29 December 2026, with the seventh round, while the PC had only 0.4 GB of memory free:

- Garden 12 at full size: 44 frames a second on arrival, 56 to 60 settled.
- The way in: 14.0 seconds the first time after an install, 8.6 to 9.6 after a restart, 5.5 to 6.5 later.
- The longest frame on the way in: 176 to 274 milliseconds, but once 742 (garden 2) and once 595 (garden 11). The log counts none of that as work of the game's own frame loop.
- A cold start: 3.4 seconds. No crash.

On 27 December 2026, with the build `4314662`:

- The garden stands around the player 5 to 6 seconds after the button is pressed, once the app is warm, and 8 to 9 seconds the first time.
- The way back to the table takes 3.4 to 3.7 seconds.
- Frames a second, settled: 41 to 52 with the model, 46 to 53 at full size, about 60 in the last scene. The longest frame on arrival took between 121 and 259 milliseconds in five gardens.
- Memory: 318 to 352 MB.
- The build `304a548`, which went public that day, was looked at once more: the way in and back, the change of dates in two gardens, the whole tour, the last scene and a cold start. No crash. The first way in after a start took 10 seconds that time, later ones 7.
- No crash: five gardens in and back, the tour, and the last scene twice, once untouched and once with the pot carried by the hand.
- Android can close the app if it is opened within seconds after the emulator has booted, for lack of memory. The next launch works.
