#!/bin/bash
# The size of kiteplot-core and kiteplot-compose as Android code after R8, with the whole public API kept.
# The goal is 1.5 MB. R8 does not see Compose and the other libraries here, and that makes the result about 12% smaller, so the limit is 1.3 MB.
# It reads the JVM jars, so it needs no Android SDK: build them first with `./kotlin build -p jvm -m`, once for each of the two modules.
# The few files that differ on Android do not change the size in a way that matters here.
set -euo pipefail
cd "$(dirname "$0")/.."
version=8.13.19
limit=1300000
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
r8=${R8_JAR:-$work/r8.jar}
[ -f "$r8" ] || curl -sfL -o "$r8" "https://dl.google.com/dl/android/maven2/com/android/tools/r8/$version/r8-$version.jar"
home=${JAVA_HOME:-$(dirname "$(dirname "$(readlink -f "$(command -v java)")")")}
printf '%s\n' '-dontwarn **' '-ignorewarnings' '-keep public class io.github.yuroyami.kiteplot.** { public *; }' > "$work/keep.pro"
java -cp "$r8" com.android.tools.r8.R8 --release --min-api 21 --lib "$home" --output "$work" --pg-conf "$work/keep.pro" \
  build/tasks/_kiteplot-core_jarJvm/kiteplot-core-jvm.jar build/tasks/_kiteplot-compose_jarJvm/kiteplot-compose-jvm.jar > "$work/log" 2>&1 || { tail -20 "$work/log"; exit 1; }
size=$(cat "$work"/*.dex | wc -c | tr -d ' ')
echo "kiteplot-core and kiteplot-compose: $size bytes of dex, the limit is $limit"
[ "$size" -le "$limit" ]
