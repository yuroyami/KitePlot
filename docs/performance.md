# Performance

--8<-- "BENCHMARKS.md:2"

## Keep a plot fast

- Build a spec once for each change of the data. A zoom or a pan reuses the work that depends only on the data.
- Give KitePlot arrays for large data. See [Large data](big-data.md).
- Use `stream` for live data. A new sample does not build a new spec.
- Pass `animate = false` for a plot that changes many times each second.
