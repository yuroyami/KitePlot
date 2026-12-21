# KitePlot

A 2D and 3D plotting library for Kotlin Multiplatform.

<sub>AI tools write much of the code, tests and documentation in this project, under the
direction and review of its author.</sub>

[![Kotlin](https://img.shields.io/badge/Kotlin-2.5.0-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Status](https://img.shields.io/badge/status-specification-lightgrey)](https://github.com/yuroyami/KitePlot/issues)
[![License](https://img.shields.io/badge/license-Apache--2.0-blue)](LICENSE)

## State

KitePlot is at the specification stage. The repository holds the build setup and one module with no plotting code.
Nothing is published to Maven Central yet.

The specification and the plan are in the [issues](https://github.com/yuroyami/KitePlot/issues).

## Modules

| Module | What it does | Targets |
|---|---|---|
| `kiteplot-core` | The core in plain Kotlin. It holds only the `ExperimentalKitePlotApi` marker now. | 17: JVM, Android, iOS, macOS, tvOS, watchOS, Linux, Windows, JS, wasmJs, wasmWasi |

## Build

KitePlot builds with the Kotlin Toolchain. The `kotlin` script in the repository downloads it on the first run.

```sh
./kotlin build -p jvm
./kotlin check abi
```

[CONTRIBUTING.md](CONTRIBUTING.md) holds the rules for a change.

## License

Apache-2.0. See [LICENSE](LICENSE).

Related: [KiteCanvas](https://github.com/yuroyami/KiteCanvas) puts pixels and drawings on the screen of every platform.
