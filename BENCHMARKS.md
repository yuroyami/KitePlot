# Benchmarks

Each row is the work of KitePlot for one frame of 800 by 400 units: scales, layout and the scene. The time to draw the scene on a screen comes on top. The last row draws pixels in plain Kotlin with no GPU.

Apple M2, JDK 25, one thread:

| Work | Time for one frame | New objects for one frame |
|---|---|---|
| First frame of a line with 1,000 points | 1.01 ms | 1652 KB |
| Pan of a line with 1,000 points | 0.35 ms | 550 KB |
| Pan of 10,000 points in three colors | 2.28 ms | 3605 KB |
| Pan of a line with 1,000,000 points | 5.54 ms | 4859 KB |
| Live frame of 8 channels at 10 kHz | 0.53 ms | 58 KB |
| Frame between two lines with 1,000 points | 1.61 ms | 2593 KB |
| Pixels of a smooth line with 1,000 points | 16.48 ms | 4859 KB |

The time is the middle value of all frames, after the JIT compiled the code. A screen with 60 frames each second has 16.7 ms for each frame.

A line with a lot of noise takes much longer to turn into pixels, up to about a second for 1,000 points. Drawing on screen and SVG output do not have this problem.

## Run them

With no other work on the machine:

```bash
./kotlin run -m benchmarks
```

A test compares the memory of each frame with `benchmarks/allocations.txt`, and fails when one grows by more than 5%. After a change that is worth its memory, write the file again:

```bash
KITEPLOT_RECORD_ALLOCATIONS=1 ./kotlin test -m benchmarks
```
