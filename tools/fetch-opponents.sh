#!/usr/bin/env bash
# Downloads the RoboRumble robots listed in opponents/*.txt into opponents/jars (git-ignored).
# The robots run in-process without a sandbox: only use lists of robots you trust.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
JARS="$ROOT/opponents/jars"
mkdir -p "$JARS"

grep -hv '^\s*#' "$ROOT"/opponents/*.txt | grep , | while IFS=, read -r name url; do
  file="$JARS/${name// /_}.jar"
  if [[ -s "$file" ]]; then
    continue
  fi
  if curl -sSfL --retry 2 -o "$file.tmp" "$url" && unzip -tq "$file.tmp" >/dev/null 2>&1; then
    mv "$file.tmp" "$file"
    echo "Downloaded $name"
  else
    rm -f "$file.tmp"
    echo "FAILED: $name ($url)" >&2
  fi
done
