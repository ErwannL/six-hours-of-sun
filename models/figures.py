"""People of whom only a shadow is ever seen: the father on the grass, on the wall and against the evening, and whoever
sits or stands behind the curtain of the kitchen. They are drawn as flat shapes in metres, x being ahead of the figure
and y above its feet, or above the table for her who sits at it. python3 figures.py [folder] shows them all."""
import numpy as np

# One picture holds all the shapes of the father, so many in a row. Each is a square of CELL metres, FRONT of them ahead
# of his feet. The same numbers are in WindowScene.kt and core/LastScene.kt.
CELL, FRONT, FOOT = 2.0, 1.2, 0.04
ACROSS, DOWN = 4, 4


def limb(p, *points):
    """How far each dot of [p] is from a limb through [points] of (x, y, radius): less than nothing inside it."""
    out = np.full(p.shape[:-1], 1e9)
    for (ax, ay, ar), (bx, by, br) in zip(points, points[1:]):
        way = np.array([bx - ax, by - ay])
        t = np.clip(((p - (ax, ay)) @ way) / max(way @ way, 1e-9), 0, 1)
        out = np.minimum(out, np.hypot(*np.moveaxis(p - (ax, ay) - t[..., None] * way, -1, 0)) - (ar + (br - ar) * t))
    return out


def oval(p, x, y, rx, ry, turn=0.0):
    a = np.radians(turn)
    q = p - (x, y)
    u, v = q[..., 0] * np.cos(a) + q[..., 1] * np.sin(a), q[..., 1] * np.cos(a) - q[..., 0] * np.sin(a)
    return (np.hypot(u / rx, v / ry) - 1) * min(rx, ry)


def flat(p, *corners):
    """A shape with straight sides, its corners the way a clock goes backwards."""
    inside = np.full(p.shape[:-1], -1e9)
    for (ax, ay), (bx, by) in zip(corners, corners[1:] + corners[:1]):
        n = np.array([by - ay, ax - bx]) / np.hypot(by - ay, ax - bx)
        inside = np.maximum(inside, (p - (ax, ay)) @ n)
    return inside


def curve(points, steps=5):
    """A round line through [points], closed."""
    n, out = len(points), []
    q = np.array(points, float)
    for i in range(n):
        a, b, c, d = q[i - 1], q[i], q[(i + 1) % n], q[(i + 2) % n]
        for t in np.arange(steps) / steps:
            out.append(0.5 * (2 * b + (c - a) * t + (2 * a - 5 * b + 4 * c - d) * t * t + (3 * b - a - 3 * c + d) * t**3))
    return np.array(out)


def outline(p, points):
    """How far each dot is from the edge of the shape that [points] go around: less than nothing inside it."""
    far, inside = np.full(p.shape[:-1], 1e9), np.zeros(p.shape[:-1], bool)
    for a, b in zip(points, np.roll(points, -1, 0)):
        way, to = b - a, p - a
        t = np.clip(to @ way / max(way @ way, 1e-12), 0, 1)
        far = np.minimum(far, np.hypot(*np.moveaxis(to - t[..., None] * way, -1, 0)))
        cross = (a[1] > p[..., 1]) != (b[1] > p[..., 1])
        inside ^= cross & (p[..., 0] < (b[0] - a[0]) * (p[..., 1] - a[1]) / (b[1] - a[1] + 1e-12) + a[0])
    return np.where(inside, -far, far)


def melted(a, b, soft):
    """Both, with a round corner between them, as cloth and skin have it."""
    h = np.clip(0.5 + 0.5 * (b - a) / soft, 0, 1)
    return b + (a - b) * h - soft * h * (1 - h)


def at(x, y, long, turn):
    """The place [long] metres from here, [turn] degrees forward of straight down."""
    a = np.radians(turn)
    return x + long * np.sin(a), y - long * np.cos(a)


class Frame:
    """The measures of a part of the body that leans forward by [lean] degrees about [origin]."""

    def __init__(self, origin, lean, size=1.0):
        a = np.radians(lean)
        self.origin, self.size, self.lean = np.array(origin, float), size, lean
        self.ahead, self.up = np.array([np.cos(a), -np.sin(a)]), np.array([np.sin(a), np.cos(a)])

    def __call__(self, x, y):
        return tuple(self.origin + (self.ahead * x + self.up * y) * self.size)

    def shape(self, p, points, steps=5):
        return outline(p, np.array([self(x, y) for x, y in curve(points, steps)]))


# Heads that look ahead, in heads: (0, 0) is where the skull sits on the neck, 0.42 above the chin, which is 1 below the crown.
HER_FACE = [
    (0.30, 0.44), (0.375, 0.34), (0.398, 0.23), (0.376, 0.150), (0.420, 0.065), (0.474, -0.015), (0.452, -0.055), (0.385, -0.075),
    (0.415, -0.130), (0.378, -0.158), (0.398, -0.205), (0.350, -0.245), (0.374, -0.325), (0.325, -0.395), (0.22, -0.385), (0.10, -0.33),
    (-0.02, -0.26), (-0.20, -0.20), (-0.34, -0.05), (-0.40, 0.14), (-0.37, 0.35), (-0.24, 0.51), (-0.03, 0.585), (0.17, 0.555),
]
ODILE_FACE = [
    (0.31, 0.41), (0.372, 0.31), (0.388, 0.21), (0.368, 0.14), (0.402, 0.06), (0.448, 0.01), (0.43, -0.035), (0.372, -0.055),
    (0.398, -0.11), (0.372, -0.135), (0.388, -0.175), (0.348, -0.215), (0.36, -0.295), (0.315, -0.36), (0.21, -0.345), (0.09, -0.275),
    (-0.02, -0.22), (-0.20, -0.16), (-0.34, -0.02), (-0.385, 0.16), (-0.35, 0.36), (-0.22, 0.50), (-0.02, 0.56), (0.17, 0.53),
]
HIS_FACE = [
    (0.32, 0.42), (0.385, 0.29), (0.415, 0.20), (0.385, 0.14), (0.44, 0.05), (0.50, -0.035), (0.475, -0.08), (0.405, -0.09),
    (0.432, -0.15), (0.40, -0.165), (0.412, -0.21), (0.375, -0.245), (0.405, -0.33), (0.36, -0.41), (0.25, -0.415), (0.10, -0.35),
    (-0.02, -0.27), (-0.20, -0.22), (-0.34, -0.05), (-0.38, 0.14), (-0.34, 0.34), (-0.21, 0.48), (-0.02, 0.55), (0.17, 0.53),
]


def between(a, b, t):
    """[a] and [b], numbers or lists of them, mixed."""
    return a + (b - a) * t if np.isscalar(a) else tuple(between(x, y, t) for x, y in zip(a, b))


# A hand from the wrist on: how its palm points, and for each finger, from the thumb on, where it begins on the palm, its
# length, and the turns of its two halves against the palm. All in centimetres and degrees, forward of straight up.
OPEN = (6, ((-2.2, 2.8, 5.0, -52, -30), (-2.5, 8.2, 6.0, -13, -9), (-0.8, 8.8, 6.7, -3, 0), (0.9, 8.5, 6.1, 7, 9), (2.4, 7.4, 4.8, 20, 24)))
CURLED = (-22, ((-1.6, 2.4, 5.6, -18, -42), (-1.8, 8.0, 6.4, -58, -96), (-0.6, 8.4, 6.8, -66, -118), (0.8, 7.8, 6.4, -72, -128), (1.9, 6.8, 5.4, -52, -84)))


def hand(p, wrist, forearm, pose, size=1.0):
    """A hand at the end of a forearm that points [forearm] degrees forward of straight up."""
    turn, fingers = pose
    here = Frame(wrist, forearm + turn, 0.01 * size)
    out = limb(p, (*here(0, 0), 0.024 * size), (*here(0.1, 4.5), 0.032 * size), (*here(0, 7.0), 0.031 * size))
    for i, (x, y, long, one, two) in enumerate(fingers):
        a, b = np.radians(one), np.radians(two)
        mid = (x + np.sin(a) * long * 0.52, y + np.cos(a) * long * 0.52)
        tip = (mid[0] + np.sin(b) * long * 0.48, mid[1] + np.cos(b) * long * 0.48)
        r = (0.0118, 0.0102, 0.0105, 0.0100, 0.0088)[i] * size
        out = melted(out, limb(p, (*here(x, y - 1.5), r * 1.1), (*here(*mid), r), (*here(*tip), r * 0.8)), 0.007)
    return out


def arm(p, shoulder, elbow, wrist, pose, size=1.0, sleeve=0.045):
    way = np.subtract(wrist, elbow)
    shape = limb(p, (*shoulder, sleeve * 1.25), (*elbow, sleeve), (*between(tuple(elbow), tuple(wrist), 0.72), sleeve * 0.80), (*between(tuple(elbow), tuple(wrist), 0.80), sleeve * 0.62), (*wrist, 0.023))
    return melted(shape, hand(p, wrist, np.degrees(np.arctan2(way[0], way[1])), pose, size), 0.012)


# ---------------------------------------------------------------- the two women

HER_BODY = [
    (-0.052, 0.385), (-0.112, 0.330), (-0.143, 0.235), (-0.140, 0.09), (-0.115, -0.04), (-0.122, -0.2), (0.15, -0.2), (0.135, -0.04),
    (0.158, 0.05), (0.166, 0.125), (0.140, 0.205), (0.090, 0.275), (0.052, 0.325),
]


def her(p, up=0.0):
    """She sits at the table with her chin on her hand, and [up] from 0 to 1 lifts her head and lays the hand on the curtain."""
    body = Frame((0, 0), 6 - 5 * up)
    trunk = body.shape(p, HER_BODY)
    nod = 13 - 17 * up
    seat = np.array(body(0.082 - 0.020 * up, 0.476 + 0.008 * up))
    head = Frame(seat, nod, 0.232)
    neck = limb(p, (*body(0.0, 0.30), 0.074), (*head(-0.05, -0.12), 0.055))
    out = melted(trunk, neck, 0.05)
    skull = head.shape(p, HER_FACE)
    # Soft hair, drawn back over the ear into a loose knot low at the back of the head, and what has come out of it.
    hair = head.shape(p, [(0.325, 0.36), (0.345, 0.455), (0.25, 0.575), (0.10, 0.615), (-0.06, 0.635), (-0.24, 0.575), (-0.375, 0.445), (-0.445, 0.25), (-0.44, 0.05), (-0.36, -0.08), (-0.20, -0.12), (-0.06, -0.04), (0.02, 0.10), (0.12, 0.23), (0.25, 0.32)])
    knot = np.minimum.reduce([oval(p, *head(-0.58, -0.02), 0.045, 0.040, 30 - nod), oval(p, *head(-0.63, 0.07), 0.028, 0.024, 10), oval(p, *head(-0.54, -0.13), 0.029, 0.022, -20)])
    hair = melted(hair, melted(knot, limb(p, (*head(-0.36, 0.02), 0.035), (*head(-0.52, -0.02), 0.024)), 0.01), 0.010)
    for ends in (((-0.66, 0.12), (-0.72, 0.155), (-0.77, 0.13), (-0.785, 0.08)), ((-0.42, -0.10), (-0.445, -0.20), (-0.43, -0.29), (-0.39, -0.35)), ((-0.50, -0.20), (-0.53, -0.26), (-0.525, -0.31), (-0.50, -0.34))):
        hair = np.minimum(hair, limb(p, *((*head(*e), 0.0032 - 0.0007 * i) for i, e in enumerate(ends))))
    out = melted(out, np.minimum(skull, hair), 0.018)
    # A collar that stands away from her neck a little.
    out = melted(out, limb(p, (*body(-0.055, 0.352), 0.015), (*body(0.062, 0.298), 0.014)), 0.012)
    shoulder = body(-0.012, 0.262)
    elbow = between((0.185, 0.022), (0.215, 0.105), up)
    wrist = between((0.200, 0.270), (0.345, 0.312), up)
    # The hand comes away from the chin before it opens.
    opens = np.clip(up * 1.35 - 0.35, 0, 1)
    return melted(out, arm(p, shoulder, elbow, wrist, between(CURLED, OPEN, opens), 0.94, 0.047), 0.016)


ODILE_BODY = [
    (-0.042, 0.395), (-0.090, 0.345), (-0.124, 0.250), (-0.118, 0.130), (-0.094, 0.00), (-0.104, -0.10), (-0.142, -0.22), (-0.165, -0.36), (-0.18, -0.5),
    (0.14, -0.5), (0.128, -0.32), (0.108, -0.16), (0.094, -0.02), (0.102, 0.10), (0.126, 0.180), (0.112, 0.255), (0.072, 0.320), (0.046, 0.360),
]


def odile(p, up=0.0, sway=0.0):
    """Somebody younger stands there, her hair down to her shoulders. [up] lays her hand on the curtain; [sway] is what her steps leave in her hair."""
    body = Frame((0, 0), 2 + 2 * up)
    nod = 4 + 9 * up
    out = body.shape(p, ODILE_BODY)
    head = Frame(body(0.040, 0.530), nod, 0.226)
    out = melted(out, limb(p, (*body(-0.003, 0.335), 0.052), (*head(-0.06, -0.12), 0.043)), 0.05)
    skull = head.shape(p, ODILE_FACE)
    s = sway * 0.10
    hair = head.shape(p, [(0.31, 0.37), (0.29, 0.49), (0.15, 0.595), (-0.04, 0.615), (-0.24, 0.555), (-0.385, 0.42), (-0.425, 0.24), (-0.39, 0.06), (-0.27, -0.06), (-0.12, -0.04), (-0.02, 0.10), (0.10, 0.22), (0.24, 0.27)])
    # Tied up high, and swinging.
    tail = Frame(head(-0.36, 0.40), nod * 0.4, 0.222).shape(p, [
        (0.06, 0.02), (-0.03, 0.13), (-0.16, 0.16), (-0.30 - s * 0.3, 0.06), (-0.385 - s * 0.7, -0.14), (-0.39 - s, -0.38), (-0.35 - s * 1.2, -0.60), (-0.40 - s * 1.5, -0.80),
        (-0.26 - s * 1.3, -0.72), (-0.17 - s, -0.54), (-0.15 - s * 0.7, -0.32), (-0.11 - s * 0.3, -0.12), (-0.02, -0.05),
    ])
    hair = melted(hair, tail, 0.012)
    out = melted(out, np.minimum(skull, hair), 0.012)
    shoulder = body(-0.012, 0.300)
    elbow = between(body(-0.035, 0.015), (0.170, 0.115), up)
    wrist = between(body(0.045, -0.225), (0.292, 0.318), up)
    out = melted(out, arm(p, shoulder, elbow, wrist, between((0, tuple((x, y, l, a * 0.35, b * 0.5) for x, y, l, a, b in OPEN[1])), OPEN, up), 0.88, 0.036), 0.014)
    return out


# ---------------------------------------------------------------- the father

HIS_BODY = [
    (-0.050, 0.575), (-0.112, 0.515), (-0.150, 0.395), (-0.143, 0.250), (-0.118, 0.120), (-0.140, 0.000), (-0.150, -0.125),
    (0.112, -0.135), (0.130, 0.020), (0.150, 0.160), (0.142, 0.300), (0.124, 0.410), (0.085, 0.495), (0.052, 0.545),
]
THIGH, SHIN, SOLE = 0.425, 0.415, 0.075


def leg(p, hip, thigh, shin, foot):
    """A leg in wide trousers and a heavy shoe. [thigh], [shin] and [foot] in degrees, the foot with its toes up."""
    knee = at(*hip, THIGH, thigh)
    ankle = at(*knee, SHIN, shin)
    out = limb(p, (*hip, 0.098), (*knee, 0.070), (*between(knee, ankle, 0.90), 0.063))
    shoe = Frame(ankle, -foot)
    heel, toe = shoe(-0.045, -0.045), shoe(0.165, -0.052)
    return melted(out, np.minimum(limb(p, (*heel, 0.030), (*shoe(0.05, -0.030), 0.040), (*toe, 0.024)), limb(p, (*ankle, 0.045), (*shoe(-0.01, -0.035), 0.040))), 0.02)


def lowest(thigh, shin, foot):
    """How far below his hip this leg touches the ground."""
    _, y = at(*at(0, 0, THIGH, thigh), SHIN, shin)
    shoe = Frame((0, y), -foot)
    return -min(shoe(-0.045, -0.075)[1], shoe(0.165, -0.076)[1])


def can(p, held, tip):
    """A watering can that hangs from [held], tipped forward by [tip] degrees."""
    a = np.radians(-tip)
    q = (p - held) @ np.array([[np.cos(a), -np.sin(a)], [np.sin(a), np.cos(a)]])
    body = flat(q, (-0.125, -0.40), (0.115, -0.40), (0.098, -0.16), (-0.108, -0.16)) - 0.006
    # The arch over it, open between the hand and the rim.
    arch = np.maximum(np.abs(oval(q, -0.005, -0.16, 0.102, 0.155)) - 0.010, -0.16 - q[..., 1])
    back = np.maximum(np.abs(oval(q, -0.13, -0.27, 0.080, 0.095)) - 0.009, q[..., 0] + 0.10)
    spout = limb(q, (0.10, -0.36, 0.028), (0.23, -0.25, 0.019), (0.37, -0.095, 0.014))
    stay = limb(q, (0.095, -0.18, 0.006), (0.255, -0.225, 0.006))
    rose = flat(q, (0.352, -0.088), (0.383, -0.118), (0.462, -0.070), (0.398, 0.006))
    return np.minimum.reduce([body, arch, back, spout, stay, rose])


def hat(p, place, tilt, wide=1.0):
    """A straw hat, its brim a little bent down, seen from the side at [place], the middle of its brim."""
    h = Frame(place, tilt)
    brim = limb(p, (*h(-0.205 * wide, -0.030), 0.010), (*h(-0.10, 0.002), 0.015), (*h(0.10, 0.002), 0.015), (*h(0.222 * wide, -0.034), 0.010))
    crown = h.shape(p, [(-0.108, 0.0), (0.108, 0.0), (0.100, 0.075), (0.076, 0.122), (0.028, 0.116), (-0.030, 0.128), (-0.080, 0.112), (-0.101, 0.070)])
    return melted(brim, crown, 0.015)


def man(p, legs=((4, 2, 0), (-5, -7, 0)), bend=5, arm_=(12, 20), tip=0, lift=None, nod=0, other=None, moustache=True):
    """[bend]: how far he leans forward. [arm_]: his upper arm and the lower one, with the can. [lift]: the same for the
    one with the hat, as it leaves his head, or [other] for the one that swings."""
    hip = (0.0, max(lowest(*one) for one in legs))
    body = Frame(hip, bend)
    out = body.shape(p, HIS_BODY)
    for one in legs:
        out = melted(out, leg(p, hip, *one), 0.03)
    head = Frame(body(0.052, 0.700), bend * 0.4 + nod, 0.240)
    out = melted(out, limb(p, (*body(0.0, 0.50), 0.074), (*head(-0.04, -0.14), 0.056)), 0.045)
    out = melted(out, limb(p, (*body(-0.060, 0.560), 0.017), (*body(0.062, 0.515), 0.016)), 0.015)
    face = head.shape(p, HIS_FACE)
    if moustache:
        face = np.minimum(face, limb(p, (*head(0.37, -0.105), 0.013), (*head(0.44, -0.150), 0.010)))
    face = melted(face, limb(p, (*head(-0.20, 0.05), 0.040), (*head(-0.27, -0.16), 0.030)), 0.02)
    out = melted(out, face, 0.015)
    shoulder = body(-0.010, 0.462)

    def reach(upper, lower):
        r = 0.054
        elbow = at(*shoulder, 0.300, upper)
        wrist = at(*elbow, 0.255, lower)
        fist = at(*wrist, 0.055, lower)
        return melted(limb(p, (*shoulder, r * 1.3), (*elbow, r), (*between(elbow, wrist, 0.85), r * 0.82)), limb(p, (*wrist, 0.030), (*fist, 0.036)), 0.015), fist

    if other:
        out = melted(out, reach(*other)[0], 0.015)
    if lift:
        # He holds it by the front of its brim.
        shape, fist = reach(*lift[:2])
        tilt = lift[2]
        out = np.minimum(melted(out, shape, 0.015), hat(p, Frame(fist, tilt)(-0.17, 0.035), tilt))
    else:
        out = np.minimum(out, hat(p, head(-0.01, 0.30), bend * 0.4 + nod + 4))
    shape, fist = reach(*arm_)
    out = np.minimum(melted(out, shape, 0.015), can(p, fist, tip))
    if tip > 25:
        rose = np.array(fist) + np.array([0.43, -0.035]) @ np.array([[np.cos(np.radians(-tip)), np.sin(np.radians(-tip))], [-np.sin(np.radians(-tip)), np.cos(np.radians(-tip))]])
        for i in range(6):
            v = 0.17 + 0.075 * i
            drops = [(rose[0] + v * s, rose[1] - 0.012 * i - 2.6 * s * s - 0.12 * s, 0.0045 + 0.001 * (i % 2)) for s in np.linspace(0, 0.56, 9)]
            out = np.minimum(out, limb(p, *drops))
    return out


def facing(p, lift=0.0):
    """He stands and looks at whoever sees him. [lift] from 0 to 1 takes his hat off and holds it up."""
    hip = 0.905
    out = outline(p, curve([(-0.070, hip + 0.560), (-0.165, hip + 0.525), (-0.222, hip + 0.455), (-0.215, hip + 0.300), (-0.180, hip + 0.120), (-0.190, hip - 0.130), (0.190, hip - 0.130), (0.180, hip + 0.120), (0.215, hip + 0.300), (0.222, hip + 0.455), (0.165, hip + 0.525), (0.070, hip + 0.560)]))
    for s in (-1, 1):
        out = melted(out, limb(p, (s * 0.090, hip - 0.02, 0.098), (s * 0.105, 0.48, 0.076), (s * 0.115, 0.11, 0.068)), 0.02)
        out = melted(out, limb(p, (s * 0.115, 0.055, 0.050), (s * 0.150, 0.030, 0.042)), 0.02)
    lean = 5 * lift
    head = Frame((0.0, hip + 0.560), lean)
    out = melted(out, limb(p, (*head(0, -0.06), 0.074), (*head(0, 0.10), 0.062)), 0.05)
    skull = head.shape(p, [(0.0, 0.045), (0.048, 0.062), (0.071, 0.112), (0.083, 0.185), (0.080, 0.245), (0.045, 0.287), (0, 0.297), (-0.045, 0.287), (-0.080, 0.245), (-0.083, 0.185), (-0.071, 0.112), (-0.048, 0.062)])
    for s in (-1, 1):
        skull = melted(skull, oval(p, *head(s * 0.083, 0.175), 0.015, 0.028), 0.012)
    out = melted(out, skull, 0.02)

    # The can hangs from the hand on this side, its spout away from him.
    elbow, wrist = (-0.285, hip + 0.175), (-0.285, hip - 0.075)
    out = melted(out, limb(p, (-0.188, hip + 0.452, 0.066), (*elbow, 0.054), (*wrist, 0.040)), 0.02)
    out = np.minimum(out, limb(p, (*wrist, 0.030), (wrist[0], wrist[1] - 0.05, 0.037)))
    mirrored = p.copy()
    mirrored[..., 0] = -p[..., 0]
    out = np.minimum(out, can(mirrored, (-wrist[0], wrist[1] - 0.055), 0))

    # The other hand goes to the brim, and then up and out with the hat in it.
    turns = [(24, 6), (115, 231), (112, 207), (114, 194)]
    k = min(int(lift * 3), 2)
    upper, lower = between(turns[k], turns[k + 1], lift * 3 - k)
    ex, ey = at(0.188, hip + 0.452, 0.30, upper)
    wx, wy = at(ex, ey, 0.255, lower)
    fx, fy = at(wx, wy, 0.05, lower)
    out = melted(out, limb(p, (0.188, hip + 0.452, 0.066), (ex, ey, 0.054), (*between((ex, ey), (wx, wy), 0.85), 0.044)), 0.02)
    out = melted(out, limb(p, (wx, wy, 0.030), (fx, fy, 0.036)), 0.012)
    if lift < 0.4:
        return np.minimum(out, hat(p, head(0, 0.232), lean, 1.05))
    return np.minimum(out, hat(p, Frame((fx, fy), 14)(0.03, 0.05), 14, 1.05))


# Eight parts of two steps, the can at his side. Of each leg the thigh, the shin and the foot; it changes sides in the middle.
_HALF = [((25, 17, 14), (-21, -39, -30)), ((19, 5, 0), (-9, -58, -44)), ((7, -3, 0), (13, -47, -18)), ((-6, -13, 0), (27, -8, 6))]
FATHER = [dict(legs=one if i < 4 else one[::-1], arm_=(9 + 4 * np.cos(i * np.pi / 4), 17 + 5 * np.cos(i * np.pi / 4)), other=(-20 * np.cos(i * np.pi / 4), 14 - 20 * np.cos(i * np.pi / 4))) for i, one in enumerate(_HALF + _HALF)]
# Two with water, and two in which he greets somebody beside him.
FATHER += [
    dict(legs=((13, 3, 0), (-10, -14, 0)), bend=15, arm_=(36, 70), tip=33, nod=12, other=(20, 60)),
    dict(legs=((13, 3, 0), (-10, -14, 0)), bend=17, arm_=(39, 74), tip=41, nod=14, other=(24, 62)),
    dict(legs=((6, 1, 0), (-7, -10, 0)), bend=1, arm_=(4, 12), lift=(88, 152, -14), nod=-6),
    dict(legs=((6, 1, 0), (-7, -10, 0)), bend=-1, arm_=(4, 12), lift=(112, 158, -26), nod=-12),
]


def grid(wide, high, left, low, dots):
    x = left + (np.arange(round(wide * dots)) + 0.5) / dots
    y = low + (np.arange(round(high * dots)) + 0.5) / dots
    return np.stack(np.meshgrid(x, y[::-1]), -1)


def soft(shape, edge):
    """1 inside, 0 outside, and in between over [edge] metres."""
    t = np.clip(0.5 - shape / edge, 0, 1)
    return t * t * (3 - 2 * t)


def sheet(cells, across=ACROSS):
    return np.concatenate([np.concatenate(cells[i : i + across], 1) for i in range(0, len(cells), across)])


def father(dots=176, edge=0.030):
    """All his shapes in one picture, 1 where he is. In the last row he looks at the player."""
    p = grid(CELL, CELL, FRONT - CELL, -FOOT, dots)
    cells = [soft(man(p, **pose), edge) for pose in FATHER]
    return sheet(cells + [soft(facing(p, lift), edge * 0.7) for lift in (0.0, 1 / 3, 2 / 3, 1.0)])


# How many shapes of her there are, from the chin on her hand to the hand on the curtain, and how many of Odile, who comes to the window.
HERS, ODILES = 16, 9


def curtain(wide, high, dots=256 / 1.3):
    """Everybody behind the curtain in one picture, five in a row, as the garden sees them, looking to the left. 1 is as dark as they get."""
    cells = []
    p = grid(wide, high, -wide / 2, 0, dots)

    def here(x, y, size):
        q = np.empty_like(p)
        q[..., 0], q[..., 1] = -(p[..., 0] - x) / size, (p[..., 1] - y) / size
        return q

    def cloth(shape, size):
        # Sharp where she is, and a little light that goes around her.
        return 0.90 * soft(shape * size, 0.016) + 0.10 * soft(shape * size - 0.004, 0.075)

    for i in range(HERS):
        t = i / (HERS - 1)
        cells.append(cloth(her(here(0.135, 0.0, 1.5), t * t * (3 - 2 * t)), 1.5))
    for i in range(ODILES):
        # Three with her steps in them, and then the hand.
        t = max(0.0, (i - 2) / (ODILES - 3))
        cells.append(cloth(odile(here(0.055, 0.35, 1.24), t * t * (3 - 2 * t), sway=(1.0, -1.0, 0.0)[i] if i < 3 else 0), 1.24))
    return sheet(cells, 5)


if __name__ == "__main__":
    import sys

    from PIL import Image

    Image.fromarray((235 - father() * 200).astype("uint8")).save(sys.argv[1] + "/father.png")
    Image.fromarray((235 - curtain(1.3, 1.3) * 200).astype("uint8")).save(sys.argv[1] + "/curtain.png")
