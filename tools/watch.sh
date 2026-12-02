#!/usr/bin/env bash
# Deploys the evolved robot into robocode-home and opens a battle against an opponent in the Robocode GUI.
# Usage: tools/watch.sh [opponent class, default sample.Tracker] [genome file, default champions/best.genome]
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
OPPONENT="${1:-sample.Tracker}"
GENOME="${2:-champions/best.genome}"

"$ROOT/tools/install-robocode.sh"
(cd "$ROOT" && ./gradlew -q :robot:deployRobot -Pgenome="$GENOME")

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
