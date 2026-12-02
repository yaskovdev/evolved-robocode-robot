#!/usr/bin/env bash
# Deploys the evolved robot into robocode-home and opens a battle against an opponent in the Robocode GUI.
# Usage: tools/watch.sh [opponent, default sample.Tracker] [genome file, default champions/best.genome]
# The opponent is a sample class or a RoboRumble robot from opponents/*.txt, e.g. dggp.haiku.gpBot_0.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
OPPONENT="${1:-sample.Tracker}"
GENOME="${2:-champions/best.genome}"

"$ROOT/tools/install-robocode.sh"
(cd "$ROOT" && ./gradlew -q :robot:deployRobot -Pgenome="$GENOME")

# A RoboRumble robot from opponents/*.txt (with or without version) is downloaded and copied into robocode-home.
RUMBLE="$(grep -hv '^\s*#' "$ROOT"/opponents/*.txt | cut -d, -f1 | grep -Fx -e "$OPPONENT" || true)"
if [[ -z "$RUMBLE" ]]; then
  RUMBLE="$(grep -hv '^\s*#' "$ROOT"/opponents/*.txt | cut -d, -f1 | grep -F -e "$OPPONENT " | head -1 || true)"
fi
if [[ -n "$RUMBLE" ]]; then
  "$ROOT/tools/fetch-opponents.sh"
  cp "$ROOT/opponents/jars/${RUMBLE// /_}.jar" "$ROOT/robocode-home/robots/"
  OPPONENT="$RUMBLE"
fi

cat > "$ROOT/robocode-home/battles/watch.battle" <<EOF
robocode.battleField.width=800
robocode.battleField.height=600
robocode.battle.numRounds=10
robocode.battle.gunCoolingRate=0.1
robocode.battle.rules.inactivityTime=450
robocode.battle.hideEnemyNames=false
robocode.battle.selectedRobots=evolved.EvolvedRobot 1.0*,$OPPONENT
EOF

# robocode.sh sources ./set_java_options.sh before it changes into its own directory, so it must start from there.
cd "$ROOT/robocode-home"
exec ./robocode.sh -battle battles/watch.battle
