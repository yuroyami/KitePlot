"""Writes kiteplot-geo/test/fixtures/ProjectionFixtures.kt: the maps of PROJ for 1,000 places, 100 for each projection.

Run it from the root of the repository: python3 tools/fixtures/projections.py
ProjectionFixtureTest makes the same places with the same random numbers.
"""
import pyproj

PROJECTIONS = [
    "eqc +lat_ts=30 +lon_0=10", "merc +lon_0=-100", "eqearth +lon_0=150", "natearth", "robin +lon_0=20",
    "aea +lon_0=-96 +lat_0=23 +lat_1=29.5 +lat_2=45.5", "lcc +lon_0=134 +lat_0=-25 +lat_1=-18 +lat_2=-36",
    "ortho +lon_0=-100 +lat_0=40", "stere +lon_0=20 +lat_0=50", "aeqd +lon_0=20 +lat_0=-50",
]


def numbers(seed):
    s = seed
    while True:
        s = (s * 1103515245 + 12345) % 2**31
        yield s / 2**31


rows = []
for k, name in enumerate(PROJECTIONS):
    p = pyproj.Proj(f"+proj={name} +R=1")
    r = numbers(k + 1)
    out = []
    for _ in range(100):
        lon = next(r) * 360 - 180
        lat = next(r) * 180 - 90
        x, y = p(lon, lat)
        out.append("-" if x == float("inf") else f"{x!r},{y!r}")
    rows.append(f"{name.split()[0]} {' '.join(out)}")
with open("kiteplot-geo/test/fixtures/ProjectionFixtures.kt", "w") as f:
    f.write("/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */\n\npackage io.github.yuroyami.kiteplot.geo.fixtures\n\n")
    f.write(f"/** From PROJ {pyproj.proj_version_str}, written by tools/fixtures/projections.py. Each line: projection, then x and y of 100 places, or - for a place off the map. */\n")
    f.write('internal val projPlaces: String = """\n' + "\n".join(rows) + '\n""".trim()\n')
