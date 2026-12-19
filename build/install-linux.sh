#!/usr/bin/env bash
# Installs the RadioTrail Linux preview bundle for the current user (no root required).
# Optional: PREFIX=/usr/local for a system-wide install, SKIP_BUILD=1 to skip packaging,
#           --uninstall to remove the installed files again.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

PREFIX="${PREFIX:-$HOME/.local}"
APP_DIR="$PREFIX/share/RadioTrail"
BIN_DIR="$PREFIX/bin"
DESKTOP_DIR="${XDG_DATA_HOME:-$PREFIX/share}/applications"

if [ "${1:-}" = "--uninstall" ]; then
    rm -rf "$APP_DIR"
    rm -f "$BIN_DIR/RadioTrail" "$DESKTOP_DIR/radiotrail.desktop"
    echo "Removed RadioTrail from $APP_DIR, $BIN_DIR/RadioTrail and $DESKTOP_DIR/radiotrail.desktop"
    exit 0
fi

VERSION="$(sed -n 's:^    <version>\([^<]*\)</version>.*:\1:p' pom.xml | head -n 1)"
if [ -z "$VERSION" ]; then
    echo "Could not determine project version from pom.xml" >&2
    exit 1
fi
STAGE="$ROOT/target/dist/RadioTrail-$VERSION-linux-x64"

if [ "${SKIP_BUILD:-0}" != "1" ] || [ ! -x "$STAGE/bin/RadioTrail" ]; then
    bash build/package-linux.sh
fi

if [ ! -d "$STAGE" ]; then
    echo "Missing Linux bundle: $STAGE" >&2
    exit 1
fi

rm -rf "$APP_DIR"
mkdir -p "$(dirname "$APP_DIR")" "$BIN_DIR" "$DESKTOP_DIR"
cp -R "$STAGE" "$APP_DIR"
cp "src/main/resources/io/github/dbuedenbender/radiotrail/icon.png" "$APP_DIR/icon.png"

printf '#!/bin/sh\nexec "%s/bin/RadioTrail" "$@"\n' "$APP_DIR" > "$BIN_DIR/RadioTrail"
chmod +x "$BIN_DIR/RadioTrail"

cat > "$DESKTOP_DIR/radiotrail.desktop" <<EOF
[Desktop Entry]
Type=Application
Name=RadioTrail
Comment=GNSS, Wi-Fi, Bluetooth and cellular signal surveying with a map
Exec="$APP_DIR/bin/RadioTrail"
Icon=$APP_DIR/icon.png
Terminal=false
Categories=Utility;Network;
EOF

if command -v update-desktop-database >/dev/null 2>&1; then
    update-desktop-database "$DESKTOP_DIR" >/dev/null 2>&1 || true
fi

echo "Installed RadioTrail $VERSION to $APP_DIR"
echo "Launcher: $BIN_DIR/RadioTrail"
echo "Desktop entry: $DESKTOP_DIR/radiotrail.desktop"
case ":$PATH:" in
    *":$BIN_DIR:"*) ;;
    *) echo "Note: $BIN_DIR is not in PATH; add it to start RadioTrail by name." ;;
esac
