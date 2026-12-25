#!/bin/bash
# Builds one signed zip for Maven Central with all published modules and the BOM. Central publishes one zip as a whole or
# not at all. Usage: tools/central-zip.sh <output zip>. Run tools/compile-klibs.sh first on a machine with little memory.
# KOTLIN_TOOLCHAIN_SIGNING_KEY and KOTLIN_TOOLCHAIN_SIGNING_KEY_PASSPHRASE hold the key.
set -euo pipefail
test $# = 1
mkdir -p "$(dirname "$1")"
out="$(cd "$(dirname "$1")" && pwd)/$(basename "$1")"
cd "$(dirname "$0")/.."

published=$(grep -l '//library.module-template.yaml' */module.yaml)
rm -rf build/tasks/*_packKarForMavenCentral* build/tasks/*_prepareMavenCentralBundle*
./kotlin do packKarForMavenCentral
# A module without JS, Wasm or native platforms can not be a KAR, so it keeps the standard format.
for file in $(grep -L 'kar-publish: enabled' $published); do
  ./kotlin task ":$(dirname "$file"):prepareMavenCentralBundle"
done

stage=$(mktemp -d)
# The socket of gpg needs a short path.
export GNUPGHOME=$(mktemp -d /tmp/kiteplot-gpg.XXXXXX)
trap 'gpgconf --kill all || true; rm -rf "$stage" "$GNUPGHOME"' EXIT
for zip in build/tasks/*_packKarForMavenCentral*/*.zip build/tasks/*_prepareMavenCentralBundle*/*.zip; do
  unzip -q -n "$zip" -d "$stage"
done
printf '%s' "$KOTLIN_TOOLCHAIN_SIGNING_KEY" | gpg --batch --quiet --import
python3 tools/bom.py sign "$stage"
python3 tools/bom.py check "$stage"
rm -f "$out"
(cd "$stage" && zip -q -r -X -D "$out" .)
echo "$out: $(du -h "$out" | cut -f1 | tr -d ' ')"
