// Ported from Robocode (https://github.com/robo-code/robocode), Eclipse Public License 1.0.
package evolved.simulator

import kotlin.math.abs
import kotlin.math.min

class BulletCommand(
    val power: Double,
    val isFireAssistValid: Boolean,
    val fireAssistAngle: Double,
    val bulletId: Int,
) {
    var isConsumed = false
        private set

    fun consume() {
        isConsumed = true
    }
}

/** The commands a robot sends to the battle, with the remaining amounts the battle sends back. */
class ExecCommands() {
    var bodyTurnRemaining = 0.0
    var radarTurnRemaining = 0.0
    var gunTurnRemaining = 0.0
    var distanceRemaining = 0.0
    var isAdjustGunForBodyTurn = false
    var isAdjustRadarForGunTurn = false
    var isAdjustRadarForBodyTurn = false
    var isAdjustRadarForBodyTurnSet = false
    var maxTurnRate = 0.0
        set(value) {
            field = min(abs(value), Rules.MAX_TURN_RATE_RADIANS)
        }
    var maxVelocity = 0.0
        set(value) {
            field = min(abs(value), Rules.MAX_VELOCITY)
        }
    var bullets: MutableList<BulletCommand> = ArrayList(1)
    var isScan = false

    init {
        maxVelocity = Double.MAX_VALUE
        maxTurnRate = Double.MAX_VALUE
    }

    constructor(origin: ExecCommands, fromRobot: Boolean) : this() {
        bodyTurnRemaining = origin.bodyTurnRemaining
        radarTurnRemaining = origin.radarTurnRemaining
        gunTurnRemaining = origin.gunTurnRemaining
        distanceRemaining = origin.distanceRemaining
        isAdjustGunForBodyTurn = origin.isAdjustGunForBodyTurn
        isAdjustRadarForGunTurn = origin.isAdjustRadarForGunTurn
        isAdjustRadarForBodyTurn = origin.isAdjustRadarForBodyTurn
        isAdjustRadarForBodyTurnSet = origin.isAdjustRadarForBodyTurnSet
        maxTurnRate = origin.maxTurnRate
        maxVelocity = origin.maxVelocity
        if (fromRobot) {
            bullets = origin.bullets
            isScan = origin.isScan
        }
    }
}

class RobotStatus(
    val energy: Double,
    val x: Double,
    val y: Double,
    val bodyHeading: Double,
    val gunHeading: Double,
    val radarHeading: Double,
    val velocity: Double,
    val bodyTurnRemaining: Double,
    val radarTurnRemaining: Double,
    val gunTurnRemaining: Double,
    val distanceRemaining: Double,
    val gunHeat: Double,
    val others: Int,
    val roundNum: Int,
    val numRounds: Int,
    val time: Long,
)
