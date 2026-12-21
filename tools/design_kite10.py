"""Design the Kite10 categorical palette.

The script picks 10 colors from an OKLCH grid. It maximizes the smallest OKLab distance between any two
colors, measured with normal vision and under simulated protanopia, deuteranopia and tritanopia (Machado,
Oliveira and Fernandes 2009, severity 1.0, applied in linear sRGB).

Each palette also has a luminance band, so every color has a contrast of at least 3 to 1 against its
background (WCAG 2.x, 1.4.11): white for the light palette, #121212 for the dark one.

Run: python3 -I tools/design_kite10.py
It prints the two palettes and the smallest distance of each. The result is deterministic.
"""
import math

MACHADO = {
    "protan": [[0.152286, 1.052583, -0.204868], [0.114503, 0.786281, 0.099216], [-0.003882, -0.048116, 1.051998]],
    "deutan": [[0.367322, 0.860646, -0.227968], [0.280085, 0.672501, 0.047413], [-0.011820, 0.042940, 0.968881]],
    "tritan": [[1.255528, -0.076749, -0.178779], [-0.078411, 0.930809, 0.147602], [0.004733, 0.691367, 0.303900]],
}


def to_linear(c):
    return c / 12.92 if c <= 0.04045 else ((c + 0.055) / 1.055) ** 2.4


def from_linear(c):
    return c * 12.92 if c <= 0.0031308 else 1.055 * c ** (1 / 2.4) - 0.055


def oklch_to_linear(L, C, h):
    a = C * math.cos(math.radians(h))
    b = C * math.sin(math.radians(h))
    l_ = L + 0.3963377774 * a + 0.2158037573 * b
    m_ = L - 0.1055613458 * a - 0.0638541728 * b
    s_ = L - 0.0894841775 * a - 1.2914855480 * b
    l, m, s = l_ ** 3, m_ ** 3, s_ ** 3
    return (4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s,
            -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s,
            -0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s)


def linear_to_oklab(r, g, b):
    l = 0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b
    m = 0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b
    s = 0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b
    cb = lambda v: math.copysign(abs(v) ** (1 / 3), v)
    l, m, s = cb(l), cb(m), cb(s)
    return (0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s,
            1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s,
            0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s)


def quantize(rgb):
    # Round to 8-bit sRGB, as the palette ships, and back to linear.
    srgb = [round(from_linear(c) * 255) for c in rgb]
    return srgb, [to_linear(c / 255) for c in srgb]


def views(lin):
    out = [linear_to_oklab(*lin)]
    for mtx in MACHADO.values():
        sim = [max(0.0, min(1.0, sum(mtx[i][j] * lin[j] for j in range(3)))) for i in range(3)]
        out.append(linear_to_oklab(*sim))
    return out


def luminance(lin):
    return 0.2126 * lin[0] + 0.7152 * lin[1] + 0.0722 * lin[2]


def candidates(y_lo, y_hi):
    out = []
    # A floor on lightness keeps out near-black browns that read as dirt, not as a series color.
    for L in [x / 1000 for x in range(400, 951, 25)]:
        for C in [x / 1000 for x in range(60, 261, 20)]:
            for h in range(0, 360, 6):
                lin = oklch_to_linear(L, C, h)
                if min(lin) < -1e-6 or max(lin) > 1 + 1e-6:
                    continue
                srgb, q = quantize([max(0.0, min(1.0, c)) for c in lin])
                y = luminance(q)
                if y_lo <= y <= y_hi:
                    out.append((srgb, views(q)))
    return out


def dist(u, v):
    return min(math.dist(a, b) for a, b in zip(u, v))


def design(y_lo, y_hi, n=10):
    pool = candidates(y_lo, y_hi)
    # Seed with the most saturated blue in the band, a calm first series color.
    seed = max(pool, key=lambda c: (c[0][2] - max(c[0][0], c[0][1])))
    chosen = [seed]
    while len(chosen) < n:
        chosen.append(max(pool, key=lambda c: min(dist(c[1], x[1]) for x in chosen)))
    # Swap passes: replace a color when that raises the smallest distance.
    def score(s):
        return min(dist(s[i][1], s[j][1]) for i in range(len(s)) for j in range(i))
    improved = True
    while improved:
        improved = False
        for i in range(1, n):
            best = score(chosen)
            for c in pool:
                trial = chosen[:i] + [c] + chosen[i + 1:]
                s = score(trial)
                if s > best + 1e-9:
                    chosen, best, improved = trial, s, True
    return chosen, score(chosen)


def contrast(y1, y2):
    hi, lo = max(y1, y2), min(y1, y2)
    return (hi + 0.05) / (lo + 0.05)


if __name__ == "__main__":
    white = 1.0
    dark = luminance([to_linear(0x12 / 255)] * 3)
    # Contrast of 3 to 1: against white, Y <= 1.05 / 3 - 0.05; against #121212, Y >= 3 * (Ydark + 0.05) - 0.05.
    light, light_min = design(0.0, white_limit := 1.05 / 3 - 0.05 - 0.002)
    darkp, dark_min = design(3 * (dark + 0.05) - 0.05 + 0.002, 0.9)
    for name, pal, m in (("light", light, light_min), ("dark", darkp, dark_min)):
        print(name, "min distance %.4f" % m)
        print("  " + ", ".join("0x%02X%02X%02X" % tuple(c[0]) for c in pal))
