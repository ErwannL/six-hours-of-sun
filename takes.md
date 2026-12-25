# The takes

Fourteen takes, in this order. Build d7ba39a. Everything here was read in the code or computed with
the game's own rules; the coordinates have to be read on the screen, and are left as X Y.

## Before

```
adb install -r app-release.apk
adb shell wm size                                       # taps and swipes use these pixels, not those of the film
adb shell pm clear com.erwannl.sixhours                 # DELETES the progress in the emulator: ask first. Take 1 needs it
adb logcat -s SixHours:I                                # in a second window, open all the time
```

Find a point: `adb exec-out screencap -p > look.png` (in PowerShell: `adb shell screencap -p /sdcard/look.png`, then `adb pull /sdcard/look.png`).

**The picture.** Film the square, 1600 x 1600. The edit keeps a window of 1600 x 900 and throws the rest away:

| Takes | Rows of the film that stay | Keep free for the caption | So |
| --- | --- | --- | --- |
| Table: 01, 04, 05, 06, 13b | 400 to 1300 | 400 to 610, left 1000 px | Model, page and the arc of the sun between 610 and 1300. The camera of `table-1-resolu.jpg` is right |
| Tour, for 15 | 512 to 1412 | nothing | As it opens |
| Full size: 03, 10, 12a to 12d | 512 to 1412 | 512 to 725, left 1000 px | Head level |
| 02 | 640 to 1540 | 640 to 850, left 750 px | As for the table |
| End of 10 (shot 11) | 480 to 1380 | 480 to 610, first 3.2 s | The table must stand here when it comes back |
| **08, 09** | 240 to 1140 | 940 to 1140, left 1000 px | **Head tilted up**, see there |
| 13a | a square, about 400 to 1280 across, 320 to 1200 down | nothing | Camera so close that the page fills that square |

**One line films and moves.** It starts the film, waits, moves, and ends by itself:

```
adb shell "screenrecord --size 1600x1600 --bit-rate 24000000 --time-limit SECONDS /sdcard/NAME.mp4 & sleep 3; GESTURE; wait"
adb pull /sdcard/NAME.mp4 clips/NAME.mp4
```

GESTURE is `input swipe X1 Y1 X2 Y2 MILLISECONDS` or `input tap X Y`. If the last run found a better way to drag, use that one.
Leave 2 s of stillness at both ends. Look at each take before the next one, and check the hour in the log.
Turn or tilt the head before a film, not during it, unless a take says so. Put it back to the start afterwards.

**Sound.** screenrecord has none. Record the PC's sound during the same take, save it as `clips/NAME.wav`, and cut it so that it
starts with the picture. The edit then mixes it in by itself and keeps the music low in 1 to 4, 7, 9 to 11, 12d and 15. In 9 it matters
most: the birds sink when the sun goes. Mute everything else on the PC.

**Hide** notifications and other windows. Nothing but the emulator's picture may be in the film.

Every take but 6 and 7 starts with `adb shell am force-stop com.erwannl.sixhours`. Below, A stands for
`adb shell am start -n com.erwannl.sixhours/.LaunchActivity`. Wait until the garden stands and its sunrise is over.

## The takes

### 1. shot04.mp4: the hand of light. 40 s

- First of all, straight after `pm clear`. `A` **without any extra**, then at once the film with `--time-limit 40`. Touch nothing.
- Seen: the garden without its page, only a note. About 2.5 s after the garden stands the hand comes, closes on the sun, pulls it to 6:30 in 3 s,
  waits 1.5 s, brings it back and goes. The log says `first lesson: SHOWS_SUN`. In point: half a second after that line.
- Then press "Skip". Without this the page of garden 1 shows its lesson in the takes below.

### 2. tour.mp4: shot 15, and the safety net. 130 s

- `A --ez tour true`, then at once the film with `--time-limit 130`, no gesture. Touch nothing: any touch ends the tour.
- Shot 15 is the 7 s before "And back to the table." That is 81 s after the first caption, plus loading.
- It also holds spare takes for 1, 2, 5, 6, 7 and 11. In the tour the bed gets 8.9 hours, not 7.3.

### 3. shot13a.mp4: the letter. 12 s

- Must come before garden 3 has been read or solved.
- `A --ei level 3`. Camera close to the page. Film `--time-limit 12`, no gesture.
- Seen: the whole letter, sharp, down to "Move it while he sleeps after lunch."

### 4. shot01.mp4: hold the sun. 11 s

- `A --ei level 1`. Off camera: `input swipe` the sun to about 8:00 (the sign on the sun shows it).
- `--time-limit 11`, gesture: `input swipe` from the sun along its arc to 16:00, `6000` ms.
- Seen: the sun moves without a stop, the shadow of the house sweeps the lawn, the hour runs. The sun moves in the first frame that is used.

### 5. shot05.mp4: who takes the sun. 12 s

- `A --ei level 1`, sun at 10:00. `--time-limit 12`, gesture: `input tap` on the bed, **once**. A second tap turns it.
- Seen: rays, a glow around the house, "The house takes 7:15 to 16:05" and "The shed takes 16:05 to sunset". They stay 16 s.

### 6. shot06.mp4: move the bed, and the golden day. Shots 6 and 7. 25 s

- `A --ei level 1`. `--time-limit 25`, gesture: `input swipe` from the bed to the grass **between the house and the tree**, `7500` ms, then **nothing for 9 s**: any touch ends the golden day.
- From (1.5 m west, 0.5 m south) to (0.75 m east, 2 m north) of the middle. N on the frame shows north. The lawn is 10 m wide.
- **The sign must say 7.3 h. 6.8 h is good too: change the caption. 7.8 h or more is too far from the house: "Reset" and again**, or shot 9 has nothing to show.
- Seen: the lawn in colours of light while the bed is in hand; then petals, long shadows, the plants standing up.
- **Do not stop the app after this take.**

### 7. shot08.mp4: the path in the sky. 30 s

- Goes on from take 6. Press "Step into the garden" and wait until the garden stands. The page with "Back to the table" is a little to the right.
- `--time-limit 30`, gesture: `input tap` on the bed, once. Then **turn the head right, about 90 degrees to the south, and up, about 30**: this may be on film, but must be done in 6 s. Hold it still for 8 s. The path fades when the rays go, 16 s after the tap.
- Seen: the roof along the lower part of the picture, and above it the sun's path: gold, blue over the roof (11:06 to 14:56), gold, a short blue for the shed (15:16 to 16:26), gold.
- In point: when the head is still.

### 8. shot09.mp4: the place of the tomatoes. THE HIGH POINT. 24 s

- Goes on from take 7. Head back to the start, then **up about 25 degrees**, no turn. The button "See it as the tomatoes do" must still be in the lower part of the square.
- `--time-limit 24`, gesture: `input tap` on that button. Then touch nothing for 18 s: the day starts by itself.
- What comes: sky closed 0.35 s, the hour runs to sunrise 0.45 s, sky opens 0.55 s, then the day, 12 s. The house stands straight ahead.
- Seen: the sun comes in from the left at the top, goes behind the roof 5.0 s after the day has begun, and comes out on the right at 8.1 s. The page says "In the sun", then "The house takes the sun", with the hours so far. The caption must not hide the sun or the page: it is at the bottom left.
- If the sun is above the picture, tilt higher and do it again: "Stand up again", then the same button. If the button is then out of the picture, press it first and tilt up while the sky is closed.
- In point: half a second before the tap, so that the second caption comes as the sun goes. Check it: the tap at 0.5 s, the sun gone at about 6.9 s, back at about 10.0 s. Move the caption in `edit.py` to the true second.
- Take it twice. If one take of the whole film has to be perfect, it is this one.

### 9. shot02.mp4 and shot03.mp4: into the garden, and the shade arrives. 45 s and 12 s

- `A --ei level 1 --ez inside true`, then **at once** the film shot02 with `--time-limit 45`. Touch nothing.
- Seen: the table in the room, the model stands up, grows, the room fades, we stand in the garden. Nothing black, no jump. The growing takes 4.6 s.
- Then, off camera: `input swipe` from the empty sky until the log says `inside: let go of the sun ... at 6.5 h`. The bed is in the light.
- shot03, `--time-limit 12`, gesture: `input swipe` from the empty sky to 8:30, `6000` ms.
- Seen: bed, its sign and the house. At about 7:15 the shade reaches the bed and the sign turns to "in the shade now". It says 1.3 h in the whole day.

### 10. shot10.mp4: move it at true size, and back. Shots 10 and 11. 25 s

- `A --ei level 1 --ez inside true`. Wait until we stand in the garden. Find three places first: the bed, the grass on the north side, and "Back to the table".
- `--time-limit 25`, gesture, all in one line: `input swipe BED GRASS 6500; sleep 3; input tap BACK`
- Seen: the bed goes over the grass, its sign turns green. The garden shrinks to a seed (2.7 s and a blink), and the table grows from a seed with the bed **where we put it**.
  Never two gardens, never an empty room for more than a blink. If there is, stop the cut before it, and tell the coordinator.

### 11. shot12a.mp4, shot12b.mp4, shot12c.mp4: three arrivals. 30 s each

- Turn the head first, then start and film at once with `--time-limit 30`, no gesture:

| Take | Start | Head | Seen |
| --- | --- | --- | --- |
| shot12a | `A --ei level 2 --ez inside true` | 35 degrees left | Edinburgh: stone house and tree, behind them the wall and the dark crag |
| shot12b | `A --ei level 9 --ez inside true` | 45 degrees right | Rio: the beds and the tree, behind them palms, the bay and the round rock at the right |
| shot12c | `A --ei level 4 --ez inside true` | 25 degrees left | Melbourne: the house with its verandah, dry fields, gum trees |

- In point: 1.5 s before the garden has stopped growing. So each shot is half arrival, half view.
- If a house hides the land, turn a little further. At other hours the game may choose another place to stand: leave the sun at 10:00.

### 12. shot12d.mp4: Tromsø at midnight. 14 s

- `A --ei level 11 --ez inside true`. Turn the head **right, about 110 degrees, to the north**: water, a red boathouse at the left.
- Off camera: `input swipe` from the empty sky, more than once, until the log says `... at 22 h`. The sun then stands at the left, low over the water.
- `--time-limit 14`, gesture: `input swipe` from the empty sky to the right, `7000` ms, to about 2:00.
- Seen: the sun goes down to three degrees at 0:00 and up again. It never touches the horizon.

### 13. shot13b.mp4: your own garden. 15 s

- `A --ei level 1`. Off camera: "Gardens", "More", "Your own garden", "Put in" a house and a bed of tomatoes, "Hours", then "Place and day".
- `--time-limit 15`, gesture: `input swipe LAT1 LAT2 5000`
- Seen: the latitude moves and the shadows with it.

### 14. Spare: 4, once more

- If the hand of light was not whole in take 1: `pm clear` and again. This deletes the progress, so do it last.

## After

1. All files into `clips/`, then `python3 edit.py list`: nothing may say MISSING or provisional.
2. Set the in points in the table of `edit.py` (they are guesses until now) and, if needed, the crop.
3. `python3 edit.py stills`, look at `stills/sheet1.jpg` to `sheet3.jpg`, then `python3 edit.py film final.mp4`.
4. If the head of the repository has moved: `python3 edit.py evidence`, and run `tools/check.sh quick` again as it asks.
