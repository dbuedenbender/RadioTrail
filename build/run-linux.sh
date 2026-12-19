#!/usr/bin/env bash
# Builds the portable Linux bundle and starts RadioTrail (Linux x64 preview).
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

VERSION="$(sed -n 's:^    <version>\([^<]*\)</version>.*:\1:p' pom.xml | head -n 1)"
if [ -z "$VERSION" ]; then
    echo "Could not determine project version from pom.xml" >&2
    exit 1
fi
STAGE="target/dist/RadioTrail-$VERSION-linux-x64"

if [ "${SKIP_BUILD:-0}" != "1" ] || [ ! -x "$STAGE/bin/RadioTrail" ]; then
    bash build/package-linux.sh
fi

exec "$STAGE/bin/RadioTrail" "$@"
