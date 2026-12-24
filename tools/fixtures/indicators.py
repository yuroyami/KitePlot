"""Writes kiteplot-finance/test/fixtures/IndicatorFixtures.kt: the indicators of TA-Lib for four price series.

Run it from the root of the repository: python3 tools/fixtures/indicators.py
IndicatorFixtureTest makes the same prices with the same random numbers.
"""
import numpy as np
import talib


def numbers(seed):
    s = seed
    while True:
        s = (s * 1103515245 + 12345) % 2**31
        yield s / 2**31


def prices(k):
    r = numbers(k + 1)
    n = [30, 60, 120, 250][k]
    start = [100.0, 0.004, 27000.0, 1.1][k]
    step = [0.02, 0.05, 0.01, 0.002][k]
    close, high, low = [], [], []
    p = start
    for _ in range(n):
        o = p
        p = p * (1 + (next(r) - 0.5) * step)
        close.append(p)
        high.append(max(o, p) * (1 + next(r) * step / 4))
        low.append(min(o, p) * (1 - next(r) * step / 4))
    return np.array(high), np.array(low), np.array(close)


rows = []


def add(k, name, values):
    first = int(np.argmax(np.isfinite(values))) if np.isfinite(values).any() else len(values)
    rows.append(f"{k} {name} {first} {','.join(repr(float(v)) for v in values[first:])}")


for k in range(4):
    h, l, c = prices(k)
    for p in (5, 20):
        add(k, f"sma{p}", talib.SMA(c, p))
        add(k, f"ema{p}", talib.EMA(c, p))
    for p in (2, 14):
        add(k, f"rsi{p}", talib.RSI(c, p))
        add(k, f"atr{p}", talib.ATR(h, l, c, p))
    up, mid, low = talib.BBANDS(c, 20, 2.0, 2.0, talib.MA_Type.SMA)
    add(k, "upper", up)
    add(k, "lower", low)
    for name, args in (("macd", (12, 26, 9)), ("fast", (3, 10, 4))):
        line, signal, hist = talib.MACD(c, *args)
        add(k, name + "Line", line)
        add(k, name + "Signal", signal)
        add(k, name + "Histogram", hist)

# A string literal in Kotlin holds at most 65,535 bytes, so there is one for each series.
parts = ["\n".join(r for r in rows if r.startswith(f"{k} ")) for k in range(4)]
with open("kiteplot-finance/test/fixtures/IndicatorFixtures.kt", "w") as f:
    f.write("/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */\n\npackage io.github.yuroyami.kiteplot.finance.fixtures\n\n")
    f.write(f"/** From TA-Lib {talib.__ta_version__.decode().split()[0]}, written by tools/fixtures/indicators.py. Each line: series, indicator, first row with a value, values. */\n")
    f.write("internal val taLib: List<String> = listOf(\n")
    for p in parts:
        f.write('    """\n' + p + '\n    """,\n')
    f.write(').flatMap { it.trim().lines() }\n')
