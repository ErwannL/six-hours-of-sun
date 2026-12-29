# r21: only what changed since r20
Log: `adb logcat -s SixHours`. Always start with `am start -S`. Save RESULTS.md after each step.
Before online:
1. First start (app data cleared, then the save restored): ms of "the box is there", "everything is there", "it stands". r20 was 5.2 s and 12.3 s; wanted under 9 s. A tap during the sunrise hurries it.
2. `--ei level 11`: closed box, then all at once. Nothing empty.
3. Change of garden (next, back, "Gardens", fast presses): the old garden sinks, the page goes blank, then page and garden together. The last one asked for wins. Never old house with new words, never no house. Start the tour in garden 1 and tap while it changes to another garden: the house must still stand 10 s later.
4. The dusk now fills the whole room (normal setting). Pull to sunset and back to noon; it opens about 1 s after the garden stands: any visible jump or lost pinch then? Step inside at dusk, return, again with fast presses; the dusk must be there after the return (log "the stage of the evening: ..."). Home button and back; close the table at dusk; put the table away (minimise) at dusk: the room must be bright again within 1.5 s. Do other apps' windows stay?
5. Frame rate: table at rest and pulled, noon and dusk, whole-room dusk on and with `setprop log.tag.SixHoursBowl DEBUG` (bowl only).
6. Last scene `--ez window true`: three nights: no empty sky, cat on its bench, no "not complete" in the log.
7. Return to the table from garden 3: longest frame (r20 0.29 s, limit 0.2).
8. Tour `--ez tour true`: a press within 3 s, and again while it plays, stops it. Page in garden 1: "Pull the edge to turn it" not cut.
9. Five minutes of normal play from garden 1 to 3, then one entry and return in 10 and 12: no crash.
