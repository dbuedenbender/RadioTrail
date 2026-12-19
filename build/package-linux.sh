#!/usr/bin/env bash
# Builds a portable Linux x64 bundle (tar.gz) with Linux JavaFX natives.
# Works on Linux (CI/native) and under Git Bash on Windows (cross-assembly).
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

UNAME="$(uname -s)"
case "$UNAME" in
    MINGW*|MSYS*|CYGWIN*) WINDOWS_HOST=1; MVN="./mvnw.cmd" ;;
    *) WINDOWS_HOST=0; MVN="./mvnw" ;;
esac

VERSION="$(sed -n 's:^    <version>\([^<]*\)</version>.*:\1:p' pom.xml | head -n 1)"
if [ -z "$VERSION" ]; then
    echo "Could not determine project version from pom.xml" >&2
    exit 1
fi
NAME="RadioTrail-$VERSION-linux-x64"
STAGE="$ROOT/target/dist/$NAME"
ARCHIVE="$ROOT/target/dist/$NAME.tar.gz"

if [ "${SKIP_BUILD:-0}" != "1" ]; then
    # Windows packaging helpers are disabled with the property; on Linux they are skipped by profile activation.
    "$MVN" -B -DskipTests -Dskip.windows.packaging=true package
fi

if [ ! -f "target/RadioTrail-$VERSION.jar" ]; then
    echo "Missing target/RadioTrail-$VERSION.jar; run the Maven package phase first." >&2
    exit 1
fi

"$MVN" -B -q dependency:build-classpath "-Djavafx.platform=linux" "-Dmdep.outputFile=target/linux-classpath.txt"

rm -rf "$STAGE"
mkdir -p "$STAGE/bin" "$STAGE/lib"
cp "target/RadioTrail-$VERSION.jar" "$STAGE/"
cp LICENSE NOTICE THIRD-PARTY-NOTICES.md "$STAGE/"
cp -R licenses "$STAGE/"

if [ "$WINDOWS_HOST" = "1" ]; then
    SEP=";"
else
    SEP=":"
fi
IFS="$SEP" read -r -a JARS < target/linux-classpath.txt || true
for jar in "${JARS[@]}"; do
    jar="${jar//$'\r'/}"
    if [ "$WINDOWS_HOST" = "1" ]; then
        jar="$(cygpath -u "$jar" 2>/dev/null || echo "$jar")"
    fi
    base="$(basename "$jar")"
    case "$base" in
        *-linux.jar|jna-jpms-*.jar|jna-platform-jpms-*.jar)
            cp "$jar" "$STAGE/lib/$base"
            ;;
    esac
done

cat > "$STAGE/bin/RadioTrail" <<'LAUNCHER'
#!/bin/sh
set -eu
DIR=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)

if [ -n "${JAVA_HOME:-}" ] && [ -x "$JAVA_HOME/bin/java" ]; then
    JAVA="$JAVA_HOME/bin/java"
else
    JAVA=$(command -v java || true)
fi
if [ -z "${JAVA:-}" ]; then
    echo "RadioTrail requires Java 25 or newer (set JAVA_HOME or install java)." >&2
    exit 1
fi

exec "$JAVA" \
    --enable-native-access=javafx.graphics,javafx.web,com.sun.jna \
    --sun-misc-unsafe-memory-access=allow \
    --module-path "$DIR/lib" \
    --module io.github.dbuedenbender.radiotrail/io.github.dbuedenbender.radiotrail.App "$@"
LAUNCHER
chmod +x "$STAGE/bin/RadioTrail"

cat > "$STAGE/README-LINUX.txt" <<EOF
RadioTrail $VERSION for Linux x64 (preview bundle)
==================================================

Requirements
- Linux x64
- Java 25 or newer (JAVA_HOME or java in PATH)
- A graphical desktop session (JavaFX)

Start
  ./bin/RadioTrail

Notes
- This bundle contains the Linux JavaFX natives but no bundled Java runtime.
- The radio hardware backends (GNSS, Wi-Fi, Bluetooth, cellular) currently use
  Windows APIs. On Linux the map, exports, language switching and UI work, while
  the hardware pages report that their source is unavailable until Linux
  backends are implemented (see GitHub issue #7).
EOF

rm -f "$ARCHIVE"
tar -C "$ROOT/target/dist" -czf "$ARCHIVE" "$NAME"
echo "Created $ARCHIVE"
