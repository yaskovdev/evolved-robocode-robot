// Ported from Robocode (https://github.com/robo-code/robocode), Eclipse Public License 1.0.
package evolved.simulator

/** The bullet as robots see it in events. */
class Bullet(
    val headingRadians: Double,
    val x: Double,
    val y: Double,
    val power: Double,
    val name: String?,
    val victim: String?,
) {
    val velocity: Double get() = Rules.getBulletSpeed(power)
}

sealed class Event(val priority: Int, val isCritical: Boolean = false) : Comparable<Event> {
    var time = 0L

    override fun compareTo(other: Event): Int {
        val timeDiff = (time - other.time).toInt()
        if (timeDiff != 0) {
            return timeDiff
        }
        return other.priority - priority
    }
}

class StatusEvent(val status: RobotStatus) : Event(99)

class ScannedRobotEvent(
    val name: String,
    val energy: Double,
    val bearingRadians: Double,
    val distance: Double,
    val headingRadians: Double,
    val velocity: Double,
) : Event(10) {
    val bearing: Double get() = bearingRadians * 180.0 / Math.PI

    override fun compareTo(other: Event): Int {
        val res = super.compareTo(other)
        if (res != 0) {
            return res
        }
        if (other is ScannedRobotEvent) {
            return (distance - other.distance).toInt()
        }
        return 0
    }
}

class HitByBulletEvent(val bearingRadians: Double, val bullet: Bullet) : Event(20) {
    val bearing: Double get() = bearingRadians * 180.0 / Math.PI
}

class HitWallEvent(val bearingRadians: Double) : Event(30) {
    val bearing: Double get() = bearingRadians * 180.0 / Math.PI
}

class HitRobotEvent(
    val name: String,
    val bearingRadians: Double,
    val energy: Double,
    val isMyFault: Boolean,
) : Event(40) {
    val bearing: Double get() = bearingRadians * 180.0 / Math.PI

    override fun compareTo(other: Event): Int {
        val res = super.compareTo(other)
        if (res != 0) {
            return res
        }
        if (other is HitRobotEvent) {
            return (if (isMyFault) -1 else 0) - (if (other.isMyFault) -1 else 0)
        }
        return 0
    }
}

class BulletHitEvent(val name: String, val energy: Double, val bullet: Bullet) : Event(50)

class BulletHitBulletEvent(val bullet: Bullet, val hitBullet: Bullet) : Event(55)

class BulletMissedEvent(val bullet: Bullet) : Event(60)

class RobotDeathEvent(val name: String) : Event(70)

class WinEvent : Event(100, isCritical = true)

class DeathEvent : Event(-1, isCritical = true)

// Like in Robocode, these are errors, so that robot code catching exceptions does not swallow them.
class DeathException : Error(null, null, false, false)

class DisabledException : Error(null, null, false, false)

/** Thrown when the robot is halted at the end of a round. */
class HaltException : Error(null, null, false, false)

internal class EventInterruptedException : Error(null, null, false, false)
