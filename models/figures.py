"""People of whom only a shadow is ever seen: the father on the grass and on the wall, and whoever sits or stands behind
the curtain of the kitchen. They are drawn as flat shapes in metres, x being ahead of the figure and y above its feet."""
import numpy as np

# One picture holds all the shapes of the father, so many in a row. Each is a square of CELL metres, FRONT of them ahead
# of his feet. The same numbers are in core/LastScene.kt.
CELL, FRONT, FOOT = 2.0, 1.2, 0.04
ACROSS, DOWN = 4, 2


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


# The outline of a head that looks ahead, from the nape over the crown and down the face to the throat, in heads.
PROFILE = [
    (-0.27, -0.10), (-0.31, 0.12), (-0.39, 0.32), (-0.41, 0.56), (-0.33, 0.81), (-0.14, 0.97), (0.10, 0.99), (0.29, 0.88), (0.375, 0.71),
    (0.385, 0.59), (0.37, 0.52), (0.43, 0.42), (0.485, 0.335), (0.465, 0.30), (0.385, 0.285), (0.41, 0.235), (0.40, 0.205), (0.405, 0.165), (0.37, 0.125),
    (0.385, 0.06), (0.35, 0.0), (0.26, -0.015), (0.13, 0.03), (0.09, -0.10),
]


def curve(points, steps=6):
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


def face(p, x, y, nod, high=0.225):
    """A head whose middle is at (x, y), and that looks down by [nod] degrees."""
    a = np.radians(-nod)
    q = (curve(PROFILE) - (0, 0.45)) * high
    return outline(p, q @ np.array([[np.cos(a), np.sin(a)], [-np.sin(a), np.cos(a)]]) + (x, y))


def melted(a, b, soft):
    """Both, with a round corner between them, as cloth and skin have it."""
    h = np.clip(0.5 + 0.5 * (b - a) / soft, 0, 1)
    return b + (a - b) * h - soft * h * (1 - h)


def at(x, y, long, turn):
    """The place [long] metres from here, [turn] degrees forward of straight down."""
    a = np.radians(turn)
    return x + long * np.sin(a), y - long * np.cos(a)


def leg(p, hip, thigh, knee, foot=0.0):
    x, y = hip
    kx, ky = at(x, y, 0.42, thigh)
    ax, ay = at(kx, ky, 0.40, knee)
    shin = limb(p, (x, y, 0.095), (kx, ky, 0.072), (ax, ay, 0.058))
    a = np.radians(foot)
    toe = limb(p, (ax - 0.03 * np.cos(a), ay - 0.035, 0.042), (ax + 0.17 * np.cos(a), ay - 0.045 + 0.17 * np.sin(a), 0.03))
    return melted(shin, toe, 0.03)


def can(p, hand, tip):
    """A watering can that hangs from [hand], tipped forward by [tip] degrees."""
    a = np.radians(-tip)
    q = (p - hand) @ np.array([[np.cos(a), -np.sin(a)], [np.sin(a), np.cos(a)]])
    body = flat(q, (-0.13, -0.41), (0.11, -0.41), (0.10, -0.15), (-0.11, -0.15))
    # The arch over it, open between the hand and the rim.
    arch = np.abs(oval(q, -0.01, -0.15, 0.115, 0.15)) - 0.011
    arch = np.maximum(arch, -0.15 - q[..., 1])
    back = np.abs(oval(q, -0.15, -0.26, 0.085, 0.10)) - 0.010
    back = np.maximum(back, q[..., 0] + 0.11)
    spout = limb(q, (0.10, -0.36, 0.026), (0.36, -0.11, 0.014))
    rose = flat(q, (0.345, -0.10), (0.375, -0.13), (0.455, -0.075), (0.385, 0.0))
    return np.minimum.reduce([body, arch, back, spout, rose])


def man(p, legs=((4, 2), (-4, -6)), bend=6, arm=(12, 22), tip=0, lift=None, nod=0, low=0.0, sway=0.0, holds=True):
    """[bend]: how far he leans forward. [arm]: the upper arm and the lower one. [lift]: the same for a hand with the hat."""
    hip = (0.0, 0.86 - low)
    a = np.radians(bend)
    ahead, up = np.array([np.cos(a), -np.sin(a)]), np.array([np.sin(a), np.cos(a)])

    def on(x, y):
        return tuple(np.array(hip) + ahead * x + up * y)

    chest, neck = on(0.01, 0.38), on(0.02, 0.55)
    trunk = limb(p, (*on(-0.005, 0.0), 0.125), (*on(0.025, 0.16), 0.135), (*on(-0.005, 0.36), 0.142), (*on(-0.015, 0.46), 0.105))
    trunk = melted(trunk, limb(p, (*neck, 0.075), (*on(0.03, 0.62), 0.064)), 0.05)
    # An old jacket, a little too long.
    trunk = melted(trunk, limb(p, (*on(-0.03, 0.05), 0.115), (*on(-0.045, -0.10), 0.115)), 0.04)
    body = trunk
    for thigh, knee in legs:
        body = melted(body, leg(p, hip, thigh, knee, foot=max(0, -knee - 14) * -0.6), 0.035)
    # The head looks where he goes.
    b = np.radians(bend * 0.5 + nod)
    ha, hu = np.array([np.cos(b), -np.sin(b)]), np.array([np.sin(b), np.cos(b)])
    head = np.array(on(0.045, 0.695))

    def of_head(x, y):
        return tuple(head + ha * x + hu * y)

    body = melted(body, face(p, *head, bend * 0.5 + nod), 0.02)

    def hat(place, tilt):
        x, y = place
        t = np.radians(tilt)
        side, top = np.array([np.cos(t), -np.sin(t)]), np.array([np.sin(t), np.cos(t)])
        c = np.array([x, y])
        brim = limb(p, (*(c - side * 0.215 - top * 0.022), 0.011), (*(c - side * 0.09), 0.016), (*(c + side * 0.09), 0.016), (*(c + side * 0.235 - top * 0.032), 0.011))
        crown = flat(p, tuple(c - side * 0.108), tuple(c + side * 0.108), tuple(c + side * 0.082 + top * 0.115), tuple(c - side * 0.088 + top * 0.12)) - 0.012
        return melted(brim, crown, 0.02)

    shoulder = on(-0.005, 0.47)

    def arm_of(upper, lower):
        ex, ey = at(*shoulder, 0.29, upper)
        hx, hy = at(ex, ey, 0.26, lower)
        return limb(p, (*shoulder, 0.066), (ex, ey, 0.05), (hx, hy, 0.036)), (hx, hy)

    if lift:
        shape, palm = arm_of(*lift)
        body = np.minimum(melted(body, shape, 0.02), hat((palm[0] + 0.02, palm[1] + 0.03), -28))
    else:
        body = np.minimum(body, hat(of_head(-0.004, 0.066), bend * 0.5 + nod + 3))
    shape, palm = arm_of(*arm)
    body = melted(body, shape, 0.02)
    if holds:
        body = np.minimum(body, can(p, palm, tip))
    if tip > 25:
        t = np.radians(-tip)
        q = np.array([0.42, -0.05])
        rose = np.array(palm) + (q[0] * np.cos(t) - q[1] * np.sin(t), q[0] * np.sin(t) + q[1] * np.cos(t))
        for i in range(6):
            v = 0.20 + 0.075 * i
            drops = [(rose[0] + v * s, rose[1] - 0.02 - 2.6 * s * s - 0.12 * s, 0.0045 + 0.001 * (i % 2)) for s in np.linspace(0, 0.52, 9)]
            body = np.minimum(body, limb(p, *drops))
    return body


# Four steps of his walk, the can at his side, two with water, and two in which he greets somebody.
FATHER = [
    dict(legs=((24, 14), (-20, -34)), arm=(4, 10)),
    dict(legs=((4, 1), (12, -34)), arm=(8, 14), low=-0.012),
    dict(legs=((-20, -34), (24, 14)), arm=(12, 18)),
    dict(legs=((12, -34), (4, 1)), arm=(8, 14), low=-0.012),
    dict(legs=((12, 2), (-9, -12)), bend=15, arm=(38, 72), tip=34, nod=12, low=0.01),
    dict(legs=((12, 2), (-9, -12)), bend=17, arm=(41, 76), tip=43, nod=14, low=0.01),
    dict(legs=((6, 1), (-6, -9)), bend=2, arm=(2, 6), lift=(58, 158), nod=-6),
    dict(legs=((6, 1), (-6, -9)), bend=1, arm=(2, 6), lift=(78, 172), nod=-12),
]


def grid(wide, high, left, low, dots):
    x = left + (np.arange(int(wide * dots)) + 0.5) / dots
    y = low + (np.arange(int(high * dots)) + 0.5) / dots
    return np.stack(np.meshgrid(x, y[::-1]), -1)


def soft(shape, edge):
    """1 inside, 0 outside, and in between over [edge] metres."""
    t = np.clip(0.5 - shape / edge, 0, 1)
    return t * t * (3 - 2 * t)


def father(dots=192):
    """All his shapes in one picture, white where he is."""
    p = grid(CELL, CELL, FRONT - CELL, -FOOT, dots)
    cells = [soft(man(p, **pose), 0.035) for pose in FATHER]
    return np.concatenate([np.concatenate(cells[i * ACROSS : (i + 1) * ACROSS], 1) for i in range(DOWN)])


def woman(p, looks_up=0.0, stands=False):
    """Seen from the side, from the waist up. She sits, with her hair in a knot, or somebody stands who has her profile."""
    lean = 5 if stands else 9 - 7 * looks_up
    a = np.radians(lean)
    ahead, up = np.array([np.cos(a), -np.sin(a)]), np.array([np.sin(a), np.cos(a)])
    high = 1.02 if stands else 0.62

    def on(x, y):
        return tuple(np.array((0.0, high)) + ahead * x + up * y)

    body = limb(p, (*on(0, -0.12), 0.135), (*on(0.01, 0.1), 0.105), (*on(0.005, 0.26), 0.12), (*on(-0.01, 0.365), 0.088))
    body = melted(body, limb(p, (*on(-0.005, 0.42), 0.056), (*on(0.02, 0.54), 0.05)), 0.05)
    nod = np.radians(14 - 20 * looks_up) if not stands else np.radians(20 - 22 * looks_up)
    ha, hu = np.array([np.cos(nod), -np.sin(nod)]), np.array([np.sin(nod), np.cos(nod)])
    head = np.array(on(0.045, 0.625))

    def of_head(x, y):
        return tuple(head + ha * x + hu * y)

    skull = face(p, *head, np.degrees(nod), 0.215)
    hair = oval(p, *of_head(-0.026, 0.035), 0.088, 0.092, -np.degrees(nod))
    if stands:
        # Tied together at the neck.
        hair = melted(hair, limb(p, (*of_head(-0.09, -0.02), 0.03), (*of_head(-0.135, -0.13), 0.034), (*of_head(-0.12, -0.21), 0.012)), 0.03)
        ex, ey = at(*on(0.0, 0.36), 0.27, 8)
        hx, hy = at(ex, ey, 0.25, 48)
    else:
        hair = melted(hair, oval(p, *of_head(-0.105, 0.005), 0.05, 0.048), 0.012)
        ex, ey = at(*on(0.0, 0.34), 0.25, 14)
        hx, hy = at(ex, ey, 0.25, 70)
    body = melted(body, melted(skull, hair, 0.01), 0.02)
    return melted(body, limb(p, (*on(0.0, 0.35), 0.055), (ex, ey, 0.045), (hx, hy, 0.03)), 0.05)


if __name__ == "__main__":
    import sys

    from PIL import Image

    Image.fromarray((255 - father() * 200).astype("uint8")).save(sys.argv[1] + "/father.png")
    p = grid(1.3, 1.6, -0.65, 0.5, 400)
    three = [soft(woman(p, 0), 0.01), soft(woman(p, 1), 0.01), soft(woman(p, 0.2, True), 0.01)]
    Image.fromarray((255 - np.concatenate(three, 1) * 200).astype("uint8")).save(sys.argv[1] + "/woman.png")
