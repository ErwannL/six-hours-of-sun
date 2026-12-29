"""Builds every model of the game: python3 -m pip install bpy pillow, then python3 build.py [names].
DRAFT=1 before it bakes small textures: good enough to look at a shape, and much faster."""
import os
import random
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from PIL import Image

import animals
import box
import buildings
import cat
import hand
import plants
import table
import things
from kit import clear, export
from surfaces import srgb

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "../app/src/main/assets/models")


def crop(make, sad):
    return lambda: make(plants.foliage_picture(), sad)


MODELS = {
    "house_toulon": buildings.toulon,
    "house_edinburgh": buildings.edinburgh,
    "house_melbourne": buildings.melbourne,
    "shed": buildings.shed,
    "fence": buildings.fence,
    "bed": buildings.bed,
    "plot": box.seed_box,
    "lid": box.lid,
    "tree": lambda: plants.tree(plants.foliage_picture()),
    "tomato": crop(plants.tomatoes, False),
    "tomato_sad": crop(plants.tomatoes, plants.PALE),
    "lettuce": crop(plants.lettuces, False),
    "lettuce_sad": crop(plants.lettuces, plants.PALE),
    "lettuce_dry": crop(plants.lettuces, plants.DRY),
    "fern": crop(plants.ferns, False),
    "fern_sad": crop(plants.ferns, plants.DRY),
    "strawberry": crop(plants.strawberries, False),
    "strawberry_sad": crop(plants.strawberries, plants.PALE),
    "strawberry_dry": crop(plants.strawberries, plants.DRY),
    "sunflower": crop(plants.sunflowers, False),
    "sunflower_sad": crop(plants.sunflowers, plants.PALE),
    "mint": crop(plants.mints, False),
    "mint_sad": crop(plants.mints, plants.PALE),
    "mint_dry": crop(plants.mints, plants.DRY),
    "hedge": lambda: plants.hedge(plants.foliage_picture()),
    "cold_frame": things.cold_frame,
    "pergola": things.pergola,
    "bench": things.bench,
    "chair": things.chair,
    "barrel": things.barrel,
    "watering_can": things.watering_can,
    "stepping_stones": things.stepping_stones,
    "robin": animals.robin,
    "cat": cat.cat,
    "hedgehog": animals.hedgehog,
    "bee": animals.bee,
    "hand": hand.hand,
    "lawn": lambda: plants.lawn(plants.foliage_picture()),
}

# The lawn as the table shows it, and the grass of the full-size garden.
PICTURES = {"turf": plants.turf_picture, "grass": plants.grass_picture}
FILES = {"turf": "turf.png", "grass": "grass.jpg"}

if __name__ == "__main__":
    os.makedirs(OUT, exist_ok=True)
    wanted = sys.argv[1:] or [*MODELS, *PICTURES]
    for name in wanted:
        random.seed(name.removesuffix("_sad").removesuffix("_dry"))
        if name in PICTURES:
            # North is at the top, as in the game.
            Image.fromarray((srgb(PICTURES[name]()) * 255).astype("uint8")).save(os.path.join(OUT, FILES[name]), quality=88)
            continue
        clear()
        parts = MODELS[name]()
        for ob in parts:
            if "shade" in ob:
                # See weathering in buildings.py.
                Image.frombytes("RGBA", (buildings.SHADE,) * 2, bytes(ob["shade"])).save(os.path.join(OUT, name + "_shade.png"), optimize=True)
        export(parts, os.path.join(OUT, name + ".glb"))
        table.twins([name])
