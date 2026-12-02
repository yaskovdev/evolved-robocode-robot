#!/usr/bin/env bash
# Downloads the classic Robocode and unpacks it into ./robocode-home (git-ignored).
# The real engine is used only to validate the simulator and the evolved robots.
set -euo pipefail

VERSION="${ROBOCODE_VERSION:-1.12.0}"
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
HOME_DIR="$ROOT/robocode-home"

if [[ -f "$HOME_DIR/libs/robocode.jar" ]]; then
  echo "Robocode is already installed in $HOME_DIR"
  exit 0
fi

TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT
curl -sSfL -o "$TMP/setup.jar" \
  "https://github.com/robo-code/robocode/releases/download/v$VERSION/robocode-$VERSION-setup.jar"
mkdir -p "$HOME_DIR"
unzip -q -o "$TMP/setup.jar" -x 'META-INF/*' 'net/*' -d "$HOME_DIR"
echo "Robocode $VERSION installed in $HOME_DIR"
