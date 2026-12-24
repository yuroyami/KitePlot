# Writes kiteplot-core/test/fixtures/TickFixtures.kt: the ticks of R `labeling::extended` for 200 ranges.
# Run it from the root of the repository: Rscript tools/fixtures/ticks.R
library(labeling)
set.seed(42)
rows <- character()
for (i in 1:200) {
  size <- 10^sample(-6:9, 1)
  from <- signif(runif(1, -1, 1) * size, 6)
  to <- signif(from + runif(1, 0.01, 4) * size, 6)
  m <- sample(3:10, 1)
  t <- extended(from, to, m)
  rows <- c(rows, sprintf("%.6g %.6g %d %.12g %.12g %d", from, to, m, t[1], t[2] - t[1], length(t)))
}
out <- c(
  "/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */", "",
  "package io.github.yuroyami.kiteplot.fixtures", "",
  sprintf("/** From R labeling %s, written by tools/fixtures/ticks.R. Each line: from, to, count, first tick, step, number of ticks. */", packageVersion("labeling")),
  "internal val extendedTicks: String = \"\"\"", rows, "\"\"\".trim()")
dir.create("kiteplot-core/test/fixtures", showWarnings = FALSE)
writeLines(out, "kiteplot-core/test/fixtures/TickFixtures.kt")
