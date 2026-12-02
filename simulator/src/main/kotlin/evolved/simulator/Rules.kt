// Ported from Robocode (https://github.com/robo-code/robocode), Eclipse Public License 1.0.
package evolved.simulator

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

object Rules {
    const val ACCELERATION = 1.0
    const val DECELERATION = 2.0
    const val MAX_VELOCITY = 8.0
    const val RADAR_SCAN_RADIUS = 1200.0
    const val MIN_BULLET_POWER = 0.1
    const val MAX_BULLET_POWER = 3.0
    const val MAX_TURN_RATE = 10.0
    val MAX_TURN_RATE_RADIANS = Math.toRadians(MAX_TURN_RATE)
    const val GUN_TURN_RATE = 20.0
    val GUN_TURN_RATE_RADIANS = Math.toRadians(GUN_TURN_RATE)
    const val RADAR_TURN_RATE = 45.0
    val RADAR_TURN_RATE_RADIANS = Math.toRadians(RADAR_TURN_RATE)
    const val ROBOT_HIT_DAMAGE = 0.6
    const val ROBOT_HIT_BONUS = 2 * ROBOT_HIT_DAMAGE

    fun getWallHitDamage(velocity: Double): Double = max(abs(velocity) / 2 - 1, 0.0)

    fun getBulletDamage(bulletPower: Double): Double {
        var damage = 4 * bulletPower
        if (bulletPower > 1) {
            damage += 2 * (bulletPower - 1)
        }
        return damage
    }

    fun getBulletHitBonus(bulletPower: Double): Double = 3 * bulletPower

    fun getBulletSpeed(bulletPower: Double): Double =
        20 - 3 * min(max(bulletPower, MIN_BULLET_POWER), MAX_BULLET_POWER)

    fun getGunHeat(bulletPower: Double): Double = 1 + (bulletPower / 5)
}

/** Port of `robocode.util.Utils`. */
object Angles {
    private const val TWO_PI = 2 * Math.PI
    private const val THREE_PI_OVER_TWO = 3 * Math.PI / 2
    private const val PI_OVER_TWO = Math.PI / 2
    const val NEAR_DELTA = .00001

    fun normalAbsoluteAngle(angle: Double): Double {
        val a = angle % TWO_PI
        return if (a >= 0) a else a + TWO_PI
    }

    fun normalRelativeAngle(angle: Double): Double {
        val a = angle % TWO_PI
        return if (a >= 0) {
            if (a < Math.PI) a else a - TWO_PI
        } else {
            if (a >= -Math.PI) a else a + TWO_PI
        }
    }

    fun normalRelativeAngleDegrees(angle: Double): Double {
        val a = angle % 360
        return if (a >= 0) {
            if (a < 180) a else a - 360
        } else {
            if (a >= -180) a else a + 360
        }
    }

    fun normalNearAbsoluteAngle(angle: Double): Double {
        val a = normalAbsoluteAngle(angle)
        if (isNear(a, Math.PI)) {
            return Math.PI
        } else if (a < Math.PI) {
            if (isNear(a, 0.0)) {
                return 0.0
            } else if (isNear(a, PI_OVER_TWO)) {
                return PI_OVER_TWO
            }
        } else {
            if (isNear(a, THREE_PI_OVER_TWO)) {
                return THREE_PI_OVER_TWO
            } else if (isNear(a, TWO_PI)) {
                return 0.0
            }
        }
        return a
    }

    fun isNear(value1: Double, value2: Double): Boolean = abs(value1 - value2) < NEAR_DELTA
}
