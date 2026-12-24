"""Writes kiteplot-core/test/fixtures/BinFixtures.kt: the histograms of NumPy for 100 data sets.

Run it from the root of the repository: python3 tools/fixtures/bins.py
BinFixtureTest makes the same data sets with the same random numbers.
"""
import numpy as np


def numbers(seed):
    s = seed
    while True:
        s = (s * 1103515245 + 12345) % 2**31
        yield s / 2**31


def data(k):
    r = numbers(k + 1)
    n = 20 + int(next(r) * 480)
    scale = [0.001, 1.0, 50.0, 1e6][k % 4]
    out = []
    for _ in range(n):
        u = next(r)
        kind = (k // 4) % 4
        if kind == 0:
            shape = u
        elif kind == 1:
            shape = u * u * u
        elif kind == 2:
            shape = u + next(r) + next(r)
        else:
            shape = u - 0.5 if u < 0.7 else u + 2.0
        out.append(shape * scale)
    return np.array(out)


rows = []
for k in range(100):
    for rule in ("fd", "sturges", "scott"):
        counts, edges = np.histogram(data(k), bins=rule)
        rows.append(f"{k} {rule} {float(edges[0])!r} {float(edges[-1])!r} {','.join(map(str, counts))}")
with open("kiteplot-core/test/fixtures/BinFixtures.kt", "w") as f:
    f.write("/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */\n\npackage io.github.yuroyami.kiteplot.fixtures\n\n")
    f.write(f"/** From NumPy {np.__version__} `histogram`, written by tools/fixtures/bins.py. Each line: data set, rule, first edge, last edge, counts. */\n")
    f.write('internal val numpyBins: String = """\n' + "\n".join(rows) + '\n""".trim()\n')
