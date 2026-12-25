"""Builds every model of the game: python3 -m pip install bpy pillow, then python3 build.py [names].
DRAFT=1 before it bakes small textures: good enough to look at a shape, and much faster."""
import os
import random
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import numpy as np
from PIL import Image

import animals
import buildings
import plants
import things
from kit import clear, export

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
    "plot": buildings.plot,
    "tree": lambda: plants.tree(plants.foliage_picture()),
    "tomato": crop(plants.tomatoes, False),
    "tomato_sad": crop(plants.tomatoes, True),
    "lettuce": crop(plants.lettuces, False),
    "lettuce_sad": crop(plants.lettuces, True),
    "fern": crop(plants.ferns, False),
    "fern_sad": crop(plants.ferns, True),
    "strawberry": crop(plants.strawberries, False),
    "strawberry_sad": crop(plants.strawberries, True),
    "sunflower": crop(plants.sunflowers, False),
    "sunflower_sad": crop(plants.sunflowers, True),
    "mint": crop(plants.mints, False),
    "mint_sad": crop(plants.mints, True),
    "hedge": lambda: plants.hedge(plants.foliage_picture()),
    "cold_frame": things.cold_frame,
    "pergola": things.pergola,
    "bench": things.bench,
    "barrel": things.barrel,
    "watering_can": things.watering_can,
    "stepping_stones": things.stepping_stones,
    "robin": animals.robin,
    "cat": animals.cat,
    "hedgehog": animals.hedgehog,
    "bee": animals.bee,
    "lawn": lambda: plants.lawn(plants.foliage_picture()),
}

if __name__ == "__main__":
    os.makedirs(OUT, exist_ok=True)
    wanted = sys.argv[1:] or [*MODELS, "turf"]
    for name in wanted:
        random.seed(name.removesuffix("_sad"))
        if name == "turf":
            px = np.clip(plants.turf_picture(), 0, 1)
            srgb = np.where(px <= 0.0031308, px * 12.92, 1.055 * px ** (1 / 2.4) - 0.055)
            Image.fromarray((srgb * 255).astype("uint8")).save(os.path.join(OUT, "turf.png"))
            continue
        clear()
        export(MODELS[name](), os.path.join(OUT, name + ".glb"))
