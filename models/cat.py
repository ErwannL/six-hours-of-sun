"""The father's old cat, in pieces that the game moves: core CatPose.kt says how. True size, in garden metres.

A cat cannot be bent out of stiff pieces alone. So there are four bodies made ahead, of which one shows: `stand` with four
legs of its own, `sit`, `lie` for a warm place, and `curl` for the shade. The head, its eyes and the tail go with all of them.
Every body looks towards -y (+z in the game) and has its origin on the ground, under its middle. The other pieces have
theirs in their joint."""
import math

from animals import eye, mark, split, tilt
from kit import *

GINGER, STRIPE, CREAM = "#E08A3C", "#A4521B", "#FBF1E0"
PINK, LID = "#C98077", "#4A2A18"

# Where the pieces are painted: apart, so that none throws its shade on another.
APART = 1.0


def fur(away, along, white=(), every=0.046, most=1.0, dark=(), size=1.0):
    """Ginger with darker bands across, one [every] so many metres on the way that [along] gives for a place (as weights of x,
    y and z, or "ring" for one that lies in a circle), and [white] places: (centre, radius). [dark] places are bands of their own. All of it is drawn for a piece that will be [size] times as large."""
    p = Paint("cat")
    move = p.node("ShaderNodeVectorMath", operation="SUBTRACT")
    p.put(move.inputs[0], p.at)
    move.inputs[1].default_value = away
    shrink = p.node("ShaderNodeVectorMath", operation="SCALE")
    p.put(shrink.inputs[0], move.outputs[0])
    shrink.inputs["Scale"].default_value = 1 / size
    at = shrink.outputs[0]
    axes = p.node("ShaderNodeSeparateXYZ")
    p.put(axes.inputs[0], at)
    x, y, z = axes.outputs
    hair = p.noise(70, 7, 0.75, at)
    broad = p.noise(9, 2, 0.5, at)
    if along == "ring":
        way = p.math("MULTIPLY", p.math("ARCTAN2", y, x), 0.105)
    else:
        way = 0.0
        for axis, weight in zip((x, y, z), along):
            way = p.math("ADD", way, p.math("MULTIPLY", axis, weight))
    # No band is quite straight, and each frays into the fur.
    turns = p.math("ADD", p.math("DIVIDE", way, every), p.math("ADD", p.math("MULTIPLY", broad, 2.2), p.math("MULTIPLY", hair, 0.30)))
    band = p.math("ADD", p.math("MULTIPLY", p.math("SINE", p.math("MULTIPLY", turns, 2 * math.pi)), 0.5), 0.5)
    faint = p.ramp(p.noise(14, 2, 0.5, at), (0.36, "#303030"), (0.58, "#FFFFFF"))
    warm = p.mix(p.ramp(broad, (0.35, "#000000"), (0.65, "#FFFFFF")), GINGER, "#EBA35A")
    colour = p.mix(p.math("MULTIPLY", p.math("MULTIPLY", p.ramp(band, (0.50, "#000000"), (0.86, "#FFFFFF")), faint), most), warm, STRIPE)
    for places, tone, soft in ((dark, STRIPE, 0.4), (white, CREAM, 0.16)):
        for centre, radius in places:
            d = p.node("ShaderNodeVectorMath", operation="DISTANCE")
            p.put(d.inputs[0], at)
            d.inputs[1].default_value = centre
            far = p.math("ADD", p.math("DIVIDE", d.outputs["Value"], radius), p.math("MULTIPLY", p.math("SUBTRACT", hair, 0.5), 2 * soft))
            colour = p.mix(p.ramp(far, (1 - soft, "#FFFFFF"), (1.0, "#000000")), colour, tone)
    colour = p.mix(0.30, colour, p.ramp(hair, (0.30, "#7A6250"), (0.62, "#FFFFFF")), "MULTIPLY")
    return p.done(colour, 0.95, hair, 0.003)


def moved(balls, away):
    return [((at[0] + away[0], at[1] + away[1], at[2] + away[2]), size, turn) for at, size, turn in balls]


def both(balls):
    """The same on the left and on the right."""
    return [((s * at[0], at[1], at[2]), size, turn) for at, size, turn in balls for s in (-1, 1)]


def row(points, sizes):
    """Balls so close together that they melt into one limb through [points]."""
    found = []
    for a, b, r, q in zip(points, points[1:], sizes, sizes[1:]):
        n = max(2, math.ceil((Vector(b) - Vector(a)).length / (0.6 * min(r, q))))
        for i in range(n):
            t = i / n
            w = r + (q - r) * t
            found.append((tuple(Vector(a).lerp(Vector(b), t)), (w, w, w), None))
    return found + [(tuple(points[-1]), (sizes[-1],) * 3, None)]


def standing(away):
    balls = [
        ((0, -0.125, 0.205), (0.071, 0.084, 0.084), None),
        ((0, -0.02, 0.206), (0.077, 0.115, 0.074), None),
        ((0, 0.115, 0.208), (0.074, 0.090, 0.080), None),
        # What an old cat carries under it.
        ((0, 0.04, 0.158), (0.058, 0.11, 0.048), None),
        ((0, -0.185, 0.243), (0.056, 0.060, 0.060), tilt(-35)),
        *both([((0.024, -0.125, 0.268), (0.020, 0.036, 0.022), None)]),
    ]
    coat = fur(away, (0, 1, 0.15), white=(((0, -0.215, 0.19), 0.085), ((0, -0.05, 0.105), 0.06), ((0, 0.06, 0.10), 0.07)))
    return [melt(moved(balls, away), coat, 860, 0.008, 5)]


def leg(away, back):
    """Around its joint. The sole is 0.19 m below that."""
    if back:
        limb = row([(0, 0.0, 0.0), (0, -0.018, -0.055), (0, 0.030, -0.118), (0, 0.022, -0.160)], [0.042, 0.037, 0.024, 0.022])
        limb += [((0, -0.004, -0.004), (0.036, 0.056, 0.052), None), ((0, 0.002, -0.175), (0.027, 0.040, 0.018), None)]
    else:
        limb = row([(0, 0.0, 0.0), (0, 0.010, -0.06), (0, 0.0, -0.155)], [0.037, 0.029, 0.0235])
        limb += [((0, -0.014, -0.175), (0.027, 0.037, 0.018), None)]
    coat = fur(away, (0, 0.2, 1), white=(((0, -0.005, -0.185), 0.062),), every=0.036, most=0.8)
    return [melt(moved(limb, away), coat, 150, 0.007, 3)]


def ear(side, away, coat, pink):
    """Thin, and hollow in front. The left one has lost a corner to another cat, long ago."""
    rim = [(-0.029, -0.004), (0.029, -0.004), (0.026, 0.024), (0.013, 0.050), (0.003, 0.055), (-0.018, 0.032)]
    if side > 0:
        rim = [(-0.029, -0.004), (0.029, -0.004), (0.024, 0.026), (0.013, 0.031), (0.014, 0.044), (0.003, 0.053), (-0.018, 0.032)]
    n = len(rim)
    v = [(x, 0, z) for x, z in rim] + [(0.001, 0.021, 0.012)]
    skin = solid(v, [(n, (i + 1) % n, i) for i in range(n)], coat, smooth=True)
    # Fur all round the hollow.
    w = [(x, 0, z) for x, z in rim] + [(x * 0.62, 0.002, 0.004 + (z - 0.004) * 0.70) for x, z in rim] + [(0, 0.010, 0.018)]
    hem = solid(w, [(i, (i + 1) % n, n + (i + 1) % n, n + i) for i in range(n)], coat, smooth=True)
    inner = solid(w, [(n + i, n + (i + 1) % n, 2 * n) for i in range(n)], pink, smooth=True)
    place = Matrix.Translation(Vector(away) + Vector((side * 0.037, -0.040, 0.082))) @ (Matrix.Rotation(side * 0.30, 3, "Y") @ Matrix.Rotation(side * -0.30, 3, "Z") @ tilt(-6)).to_4x4()
    for ob in (skin, hem, inner):
        ob.matrix_world = place
    return [skin, hem, inner]


LARGER = 1.24


def larger(parts, away):
    """Real cats have a smaller head. From a metre away nobody would see where such a one looks."""
    for ob in parts:
        ob.matrix_world = Matrix.Translation(away) @ Matrix.Scale(LARGER, 4) @ Matrix.Translation(-Vector(away)) @ ob.matrix_world
    return parts


def head(away):
    """Around the end of the neck: the skull is before and above that."""
    balls = [
        ((0, -0.044, 0.040), (0.064, 0.058, 0.054), None),
        *both([((0.034, -0.054, 0.020), (0.036, 0.036, 0.032), None)]),
        *both([((0.0125, -0.096, 0.021), (0.0175, 0.017, 0.0145), None)]),
        ((0, -0.088, 0.030), (0.017, 0.022, 0.015), None),
        ((0, -0.088, 0.009), (0.017, 0.016, 0.012), None),
        ((0, -0.004, 0.010), (0.044, 0.040, 0.042), None),
    ]
    # Bands from the brow to the nape, one behind each eye, and the white of his chin and cheeks.
    brow = []
    for s in (-1, 0, 1):
        for k in range(13):
            x, y = s * (0.019 + 0.0017 * k), 0.034 - 0.0068 * k
            brow.append(((x, -0.044 - y, 0.040 + 0.052 * math.sqrt(max(0, 1 - (x / 0.064) ** 2 - (y / 0.058) ** 2))), 0.0112 if s else 0.0090))
    brow += [((s * (0.056 + 0.004 * k), -0.066 + 0.020 * k, 0.040 - 0.004 * k), 0.0105) for s in (-1, 1) for k in (0, 0.4, 0.8, 1.2, 1.6, 2)]
    coat = fur(away, (1, 0, 0), white=(((0, -0.112, 0.012), 0.050), ((0, -0.085, -0.02), 0.045)), every=0.030, most=0.0, size=LARGER, dark=brow)
    pink, dark = plain(PINK, 0.7, name="pink"), plain("#2B1A12", 0.6, name="mouth")
    parts = [melt(moved(balls, away), coat, 560, 0.0052, 4)]
    for s in (-1, 1):
        parts += ear(s, away, coat, pink)
    a = Vector(away)
    parts.append(solid([a + Vector(p) for p in ((-0.0085, -0.1135, 0.0345), (0.0085, -0.1135, 0.0345), (0, -0.1155, 0.0255), (0, -0.108, 0.038))], [(0, 2, 1), (0, 1, 3)], pink))
    parts.append(solid([a + Vector(p) for p in ((-0.0012, -0.1150, 0.026), (0.0012, -0.1150, 0.026), (0, -0.1140, 0.0145))], [(0, 2, 1)], dark))
    white = plain("#FFFDF6", 0.5, name="whisker")
    for s in (-1, 1):
        for k, up in enumerate((0.012, 0.0, -0.012)):
            foot, tip = Vector((s * 0.022, -0.108, 0.022 - 0.003 * k)), Vector((s * 0.088, -0.098 + 0.006 * k, 0.026 + 1.5 * up))
            v = [a + foot + Vector((0, 0, 0.0011)), a + foot - Vector((0, 0, 0.0011)), a + tip]
            parts.append(solid(v, [(0, 1, 2), (2, 1, 0)], white))
    return larger(parts, away)


def awake(away):
    """Round amber eyes with a slit, each a shallow dome that sits in the face."""
    a = Vector(away)
    parts = []
    tones = [plain("#2A170C", 0.3, name="rim"), plain("#D7A62B", 0.12, name="amber"), plain("#0B0705", 0.05, name="slit"), plain("#FFFFFF", 0.1, name="glint")]
    for s in (-1, 1):
        turn = Matrix.Rotation(s * 0.42, 3, "Z") @ tilt(8)
        for k, (wide, high, out, tone) in enumerate(((0.0185, 0.0170, 0.0, 0), (0.0160, 0.0145, 0.0018, 1), (0.0058, 0.0128, 0.0030, 2))):
            ring = [(wide * math.cos(t), 0.0, high * math.sin(t)) for t in (2 * math.pi * i / 10 for i in range(10))]
            v = [(x, -out + 0.003, z) for x, _, z in ring] + [(0, -out - 0.0022, 0)]
            ob = solid(v, [(i, (i + 1) % 10, 10) for i in range(10)], tones[tone], smooth=True)
            ob.matrix_world = Matrix.Translation(a + Vector((s * 0.0315, -0.0935, 0.0500))) @ turn.to_4x4()
            parts.append(ob)
        g = solid([(-0.0028, -0.0062, 0.0035), (0.0022, -0.0062, 0.0035), (0.0022, -0.0060, 0.0080), (-0.0028, -0.0060, 0.0080)], [(0, 1, 2, 3)], tones[3])
        g.matrix_world = Matrix.Translation(a + Vector((s * 0.0315 + 0.004, -0.0935, 0.0505))) @ turn.to_4x4()
        parts.append(g)
    return larger(parts, away)


def asleep(away):
    """Two lines that smile."""
    lid = plain(LID, 0.9, name="lid")
    parts = []
    for s in (-1, 1):
        arc = []
        for k in range(6):
            t = math.pi * k / 5
            x = 0.0165 * math.cos(t)
            arc.append(Vector(away) + Vector((s * 0.0300 + x, -0.0975 + (s * x) * 0.45 + 0.002 * abs(k - 2.5), 0.0480 - 0.0062 * math.sin(t))))
        parts.append(tube(arc, [0.0012, 0.0022, 0.0026, 0.0026, 0.0022, 0.0012], lid, 4))
    return larger(parts, away)


# How long each piece of the tail is, and how thick at its ends.
TAIL = 0.105
THICK = ((0.026, 0.0235), (0.0235, 0.021), (0.021, 0.015))


def tail(away, n):
    a, b = THICK[n]
    skin = row([(0, 0, 0), (0, TAIL * (0.92 if n == 2 else 1), 0)], [a, b])
    coat = fur(away, (0, 1, 0), every=0.034, white=(), most=1.0) if n < 2 else fur(away, (0, 1, 0), every=0.2, most=0.0, white=(((0, 0.115, 0), 0.055),))
    return [melt(moved(skin, away), coat, 90, 0.007, 2)]


def sitting(away):
    balls = [
        ((0, 0.075, 0.085), (0.082, 0.092, 0.082), None),
        ((0, 0.040, 0.150), (0.073, 0.085, 0.085), None),
        ((0, -0.020, 0.215), (0.062, 0.064, 0.082), tilt(18)),
        ((0, -0.052, 0.272), (0.047, 0.047, 0.055), tilt(12)),
        ((0, -0.070, 0.200), (0.046, 0.040, 0.070), None),
        *both([((0.060, 0.030, 0.070), (0.036, 0.078, 0.064), None)]),
        *both([((0.074, -0.052, 0.016), (0.021, 0.042, 0.016), None)]),
    ]
    for s in (-1, 1):
        balls += row([(s * 0.036, -0.070, 0.200), (s * 0.031, -0.090, 0.10), (s * 0.029, -0.092, 0.024)], [0.033, 0.024, 0.020])
        balls.append(((s * 0.029, -0.108, 0.016), (0.023, 0.034, 0.016), None))
    coat = fur(away, (0, 0.75, -0.65), white=(((0, -0.115, 0.225), 0.075), ((0, -0.115, 0.165), 0.06), ((-0.029, -0.115, 0.02), 0.055), ((0.029, -0.115, 0.02), 0.055), ((-0.074, -0.075, 0.012), 0.042), ((0.074, -0.075, 0.012), 0.042)))
    return [melt(moved(balls, away), coat, 1300, 0.008, 4)]


def lying(away):
    """On his right side, as long as he can make himself, with his belly to +x."""
    balls = [
        ((0.000, -0.130, 0.066), (0.072, 0.088, 0.064), None),
        ((0.004, -0.010, 0.066), (0.078, 0.120, 0.064), None),
        ((0.000, 0.125, 0.062), (0.074, 0.092, 0.062), None),
        ((0.004, -0.215, 0.062), (0.047, 0.060, 0.046), None),
        ((0.052, 0.020, 0.040), (0.045, 0.100, 0.036), None),
        ((0.040, 0.130, 0.070), (0.062, 0.050, 0.046), tilt(-20, "Z")),
    ]
    balls += row([(0.050, -0.165, 0.035), (0.125, -0.205, 0.024), (0.190, -0.262, 0.020)], [0.032, 0.022, 0.019])
    balls += row([(0.050, -0.140, 0.070), (0.130, -0.150, 0.056), (0.185, -0.168, 0.030)], [0.032, 0.022, 0.019])
    balls += row([(0.050, 0.150, 0.032), (0.125, 0.175, 0.024), (0.155, 0.250, 0.019), (0.170, 0.290, 0.018)], [0.040, 0.026, 0.019, 0.018])
    balls += row([(0.060, 0.120, 0.080), (0.140, 0.120, 0.052), (0.185, 0.185, 0.030), (0.215, 0.215, 0.022)], [0.040, 0.027, 0.020, 0.018])
    balls += [((0.202, -0.278, 0.018), (0.022, 0.030, 0.017), tilt(38, "Z")), ((0.203, -0.174, 0.024), (0.031, 0.022, 0.017), None)]
    paws = ((0.205, -0.285, 0.018), (0.212, -0.176, 0.022), (0.172, 0.305, 0.018), (0.228, 0.228, 0.020))
    coat = fur(away, (0.25, 1, 0), white=(((0.098, -0.02, 0.045), 0.060), ((0.098, 0.05, 0.045), 0.060), ((0.075, -0.115, 0.05), 0.052), ((0.055, -0.215, 0.05), 0.045), *((p, 0.055) for p in paws)))
    return [melt(moved(balls, away), coat, 1450, 0.0078, 4)]


def curled(away):
    """In a ring, his tail round himself."""
    balls = []
    for i in range(9):
        a = math.radians(-35 + i * 27)
        r, thick = 0.105, 0.075 + 0.018 * math.sin(math.pi * i / 8)
        balls.append(((r * math.cos(a), r * math.sin(a), thick * 0.92), (thick, thick, thick * 0.95), None))
    balls += [((-0.13, -0.03, 0.075), (0.085, 0.1, 0.08), None), ((0, 0, 0.045), (0.09, 0.09, 0.045), None), ((0.1, -0.1, 0.066), (0.05, 0.05, 0.046), None)]
    balls += row([(0.105, -0.165, 0.022), (0.02, -0.178, 0.020)], [0.023, 0.021])
    for i in range(14):
        a = math.radians(188 + i * 7.2)
        r = 0.208 - 0.0008 * i
        t = 0.026 - 0.0006 * i
        balls.append(((r * math.cos(a), r * math.sin(a), 0.026), (t, t, t), None))
    coat = fur(away, "ring", white=(((0.02, -0.185, 0.02), 0.055), ((0.0, -0.215, 0.026), 0.045)), every=0.044)
    return [melt(moved(balls, away), coat, 1250, 0.0085, 4)]


def cat():
    """Nodes: the bodies `stand`, `sit`, `lie` and `curl`, then `leg_fl`, `leg_fr`, `leg_bl` and `leg_br` (front and back, his
    left and right), `head`, `awake` and `asleep` (his eyes, around the same joint), `tail_1` to `tail_3`."""
    made = [
        ("stand", standing), ("sit", sitting), ("lie", lying), ("curl", curled),
        ("leg_fl", lambda at: leg(at, False)), ("leg_fr", lambda at: leg(at, False)), ("leg_bl", lambda at: leg(at, True)), ("leg_br", lambda at: leg(at, True)),
        ("head", head), ("awake", awake), ("asleep", asleep),
        *((f"tail_{n + 1}", lambda at, n=n: tail(at, n)) for n in range(3)),
    ]
    places = [((i % 5) * APART, (i // 5) * APART, 0.0) for i in range(len(made))]
    whole = [mark(join(make(at), name), i) for i, ((name, make), at) in enumerate(zip(made, places))]
    ob = bake(join(whole, "cat"), 1024, reach=0.10, shade=0.7, normal_pixels=512)
    parts = split(ob, [(name, at) for (name, _), at in zip(made, places)])
    for part in parts:
        part.location = (0, 0, 0)
    return parts
