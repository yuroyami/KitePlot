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
