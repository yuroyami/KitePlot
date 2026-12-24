# Benchmarks

Each row is the work of KitePlot for one frame of 800 by 400 units: scales, layout and the scene. The time to draw the scene on a screen comes on top. The last row draws pixels in plain Kotlin with no GPU.

Apple M2, JDK 25, one thread:

| Work | Time for one frame | New objects for one frame |
|---|---|---|
| First frame of a line with 1,000 points | 0.17 ms | 227 KB |
| Pan of a line with 1,000 points | 0.06 ms | 84 KB |
| Pan of 10,000 points in three colors | 0.18 ms | 376 KB |
| Pan of a line with 1,000,000 points | 1.82 ms | 397 KB |
| Live frame of 8 channels at 10 kHz | 0.33 ms | 59 KB |
| Frame between two lines with 1,000 points | 0.05 ms | 174 KB |
| Pixels of a smooth line with 1,000 points | 9.73 ms | 4859 KB |

The time is the middle value of all frames, after the JIT compiled the code. A screen with 60 frames each second has 16.7 ms for each frame.

A line with a lot of noise takes much longer to turn into pixels, up to about a second for 1,000 points. Drawing on screen and SVG output do not have this problem.

## Large data on the web

A web page has one thread, so a plot with more than 20,000 rows reads its data in slices between the frames of the page. For a line of 1,000,000 rows from lambdas, the longest step took 3.0 ms in headless Chromium with Wasm, on a cloud server and not on the M2.

## Size

| Android code after R8 | Size |
|---|---|
| `kiteplot-core` and `kiteplot-compose`, with every public declaration kept | 1.21 MB |
| Only `Plot`, the spec and all 2D marks | 0.65 MB |

Compose, `kotlinx-datetime` and `kotlinx-serialization-json` are not in these numbers. `tools/dex-size.sh` guards the first row in CI. It runs R8 without those libraries, which gives a smaller number, 1.07 MB, so it fails above 1.3 MB. That stands for the goal of 1.5 MB.

## Run them

With no other work on the machine:

```bash
./kotlin run -m benchmarks
./kotlin run -m benchmarks -- "pan of"   # only the rows with this text
```

A test compares the memory of each frame with `benchmarks/allocations.txt`, and fails when one grows by more than 5%. After a change that is worth its memory, write the file again. The test turns off escape analysis, so its numbers are the same in every run and higher than those above:

```bash
KITEPLOT_RECORD_ALLOCATIONS=1 ./kotlin test -m benchmarks
```
