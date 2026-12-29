# The models

Everything you see in the garden is built by the Python scripts in this folder, in Blender's Python module.
Nothing is downloaded: shapes, bricks, wood grain, leaves and fur are all code.

```
python3 -m pip install bpy pillow
python3 build.py                 # everything, about ten minutes on four cores
python3 build.py tree robin      # only these
DRAFT=1 python3 build.py shed    # small textures: enough to judge a shape
python3 table.py                 # the small twins again, in a few seconds; build.py makes them too
python3 check.py                 # triangles, sizes, flicker and shadows of the finished files
```

The files go to `app/src/main/assets/models`. One unit is one garden metre. South, where the player stands, is
`-y` in Blender and `+z` in the game.

| File | What it makes |
| --- | --- |
| `kit.py` | paints made of nodes, simple shapes, baking, and writing small GLB files |
| `surfaces.py` | render, ashlar, brick and boards that repeat without a seam, for whatever is seen from a step away |
| `buildings.py` | the three houses, shed, fence and bed |
| `box.py` | the father's seed box under the garden on the table (`plot`), with its drawers, brass and lanterns, and the painted `lid` |
| `plants.py` | tree, crops and their `_sad` and `_dry` twins (`_sad` is pale and limp; ferns only ever get too much, so theirs is dry), the fruit trees at the ends of the houses, hedge, lawn with the flowers around it and `turf.png` for the table, `grass.jpg` for the full-size garden |
| `things.py` | pergola, bench, the father's chair, rain barrel, watering can, cold frame, stepping stones |
| `sky.py` | clouds, the light of the sky, the field around the garden (`meadow`), and the machinery for the country beyond it (`python3 sky.py`) |
| `lands.py` | what is in that country in each of the six places: `land_toulon` and five more (`python3 sky.py toulon`) |
| `borders.py` | what is planted around the plot in each place, in the lawn and at the foot of things: `border_toulon` and five more (`python3 borders.py`) |
| `visitors.py` | who comes by in each place: `visitor_toulon` and five more (`python3 visitors.py`) |
| `animals.py` | robin, hedgehog, bee |
| `cat.py` | the old cat |
| `hand.py` | the hand of light that shows the first garden, in metres of the room. Its shade is in its picture coordinates, so it needs no picture |
| `player.py` | the player, of whom only the shadow is ever seen (`python3 player.py look.png` also draws it under three suns), and `arm.glb`, the piece that its moving arms are made of |
| `window.py`, `figures.py` | the last scene: who is seen behind the curtain, his shadow, the kitchen with its light, four tomatoes and one in a pot (`python3 window.py`, about fifteen minutes) |
| `heap.py` | the father's things behind the house, whose shadow is a man at one hour and a woman at another (`python3 heap.py look.png` draws both before and after their hours). It also writes the two figures that `ShadowGardenTest` compares with. After a change, run that test: it reads the finished model |
| `table.py` | the twins in the folder `table`: the same shapes with pictures as fine as the table shows them |

## The rule that comes first: a true shadow

`core/Garden.kt` counts light with simple blocks: a house is 6 x 2.5 x 4.5 m, a tree is a ball of 1.5 m around a point
3.5 m up. The models fill those shapes, so that the shadow the player sees is the shadow the game counts. `check.py`
draws both shadows for 24 suns and prints how much of the area differs.

It also looks at each house from eye level, and fails if the sky shows through a crack or if anything there is painted with
fewer than 350 dots to the metre.

## How a model stays small

- `bury` throws away every triangle that no ray from outside can reach. Boxes may be piled up freely.
- Round edges are baked into the normal map instead of being modelled.
- A leaf is a shape of two to eight triangles, with a second set for its underside. Nothing is transparent. A model takes
  with it only the columns of the foliage picture that it wears.
- Whatever stands far out in the meadow is only built on the side that can be seen from the garden.
- A wall repeats a picture of one or two metres (node `wall`, and `foot` for its shaded foot). The rest of a house has a
  picture of its own, in which north and south, left and right, and all tiles of a kind share one place.
- `squeeze` writes each corner once.

Limits: tree 45,000 triangles, a crop 20,000, lawn 45,200, animals 3,000, the meadow and one land together 54,900 (without the pieces `spread_0` to `spread_4`, which only show on the way in), a house 9,500, the box 8,600, the pergola 12,000, a border 50,000, a visitor 1,700, the heap of his things 8,500, all else 8,000. Textures 1024, houses 2048.

## The six lands

The game loads one of them at a time, by latitude (`Land` in `core/Levels.kt`). High hills may only stand where the sun
is never low there: `LandTest` measures for each garden how long the hills hide the sun that the rules count, and allows a
quarter of an hour. Trees are not measured. On the other half of the earth the game turns the land about.

## Nodes the game looks for

| Model | Nodes |
| --- | --- |
| `house_*`, `cold_frame` | `glass`: painted by the game, so that lamps can be lit |
| `house_*` | `wall_shade`: a skin 4 mm before the walls. It carries the shade of eaves, shutters and sills, from the picture `house_*_shade.png` that is made with the house: `WallShade.kt` |
| `meadow` | `spread_0` to `spread_4`: pieces of meadow that come up around the small garden while it grows, from the smallest to the largest: `MeadowLand.kt` |
| `plot` | `lamps`: the glass of its lanterns, painted by the game like that of the houses; `brass`: all that is metal |
| `lid` | `east_0` to `east_3` and `west_0` to `west_3`, from the middle to the sides: `SeedBox.kt` moves them |
| `tree` | `leaves`: sways; `trunk` wears a bark that repeats; `nest_box` |
| `bed` | `bed`, and `tufts`: the grass along its foot, which moves with it |
| `lawn` | `lawn`: takes the colours of the ground, `daisies` keep their own |
| `robin` | `body`, `head`, `wing_left`, `wing_right`: origins sit in the joints; turn a wing about the game's z to flap |
| `cat` | `stand`, `sit`, `lie`, `curl`: one of them shows; `leg_fl`, `leg_fr`, `leg_bl`, `leg_br` for `stand`; `head` with `awake` or `asleep`; `tail_1` to `tail_3`, each fixed to the one before, none for `curl`. Origins sit in the joints: `CatPose.kt` |
| `bee` | `body`, `wing_left`, `wing_right` |
| `chair` | `chair`, and `hat`: hidden until the father has his shade |
| `hand` | `open`, and `pinch` while it holds something: its finger tips are at the origin |

Sizes in metres: robin 0.19 from beak to tail, cat 0.45, hedgehog 0.3, bee 0.06. On the table a robin is 1 cm long: scale it by two.
`strawberry`, `sunflower` and `mint` stand in `bed` like the first three crops, from 0.215 m up.

In a border: `sway_0` to `sway_11` and `sway_lawn`, each with its `plants_...`, which lean in the wind, `still`, and `foot_house`,
`foot_shed`, `foot_fence` and `foot_tree`, which go along with those things. In a visitor: `body`, `wing_left`, `wing_right`, and
for large birds `tip_left` and `tip_right` at the ends of the wings.
