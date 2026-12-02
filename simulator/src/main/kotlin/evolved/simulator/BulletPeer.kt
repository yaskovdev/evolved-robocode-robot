// Ported from Robocode (https://github.com/robo-code/robocode), Eclipse Public License 1.0.
package evolved.simulator

import evolved.simulator.host.BulletStatus
import robocode.Bullet
import robocode.BulletHitBulletEvent
import robocode.BulletHitEvent
import robocode.BulletMissedEvent
import robocode.HitByBulletEvent
import java.awt.geom.Line2D
import kotlin.math.cos
import kotlin.math.sin

internal enum class BulletState(val isActive: Boolean) {
    FIRED(true), MOVING(true), HIT_VICTIM(false), HIT_BULLET(false), HIT_WALL(false), EXPLODED(false), INACTIVE(false)
}

/** Port of `net.sf.robocode.battle.peer.BulletPeer`. */
class BulletPeer internal constructor(
    val owner: RobotPeer,
    private val battle: Battle,
    val power: Double,
    val heading: Double,
    x: Double,
    y: Double,
    private val bulletId: Int,
    /** Whether this is Robocode's `ExplosionPeer`: the explosion of a dead robot, shown as a fake bullet. */
    private val isExplosion: Boolean = false,
) {
    var x = x
        private set
    var y = y
        private set
    private var lastX = x
    private var lastY = y
    private var victim: RobotPeer? = null
    internal var state = if (isExplosion) BulletState.EXPLODED else BulletState.FIRED
        private set
    private var frame = 0
    private val boundingLine = Line2D.Double()

    val isActive: Boolean get() = state.isActive
    val velocity: Double get() = Rules.getBulletSpeed(power)

    private fun checkBulletCollision(bullets: List<BulletPeer>) {
        for (b in bullets) {
            if (b !== this && b.owner !== owner && b.isActive && intersect(b.boundingLine)) {
                state = BulletState.HIT_BULLET
                frame = 0
                x = lastX
                y = lastY

                b.state = BulletState.HIT_BULLET
                b.frame = 0
                b.x = b.lastX
                b.y = b.lastY

                owner.addEvent(BulletHitBulletEvent(createBullet(), b.createBullet()))
                b.owner.addEvent(BulletHitBulletEvent(b.createBullet(), createBullet()))
                break
            }
        }
    }

    // Enemy names are never hidden, so all robots see the same bullet.
    private fun createBullet() = Bullet(heading, x, y, power, owner.name, victim?.name, isActive, bulletId)

    private fun intersect(line: Line2D.Double): Boolean {
        val x1 = line.x1
        val x2 = line.x2
        val x3 = boundingLine.x1
        val x4 = boundingLine.x2
        val y1 = line.y1
        val y2 = line.y2
        val y3 = boundingLine.y1
        val y4 = boundingLine.y2

        val dx13 = (x1 - x3)
        val dx21 = (x2 - x1)
        val dx43 = (x4 - x3)
        val dy13 = (y1 - y3)
        val dy21 = (y2 - y1)
        val dy43 = (y4 - y3)

        val dn = dy43 * dx21 - dx43 * dy21

        val ua = (dx43 * dy13 - dy43 * dx13) / dn
        val ub = (dx21 * dy13 - dy21 * dx13) / dn

        return (ua >= 0 && ua <= 1) && (ub >= 0 && ub <= 1)
    }

    private fun checkRobotCollision(robots: List<RobotPeer>) {
        for (otherRobot in robots) {
            if (!(otherRobot === owner || otherRobot.isDead) && otherRobot.boundingBox.intersectsLine(boundingLine)) {
                state = BulletState.HIT_VICTIM
                frame = 0
                victim = otherRobot

                val damage = Rules.getBulletDamage(power)
                var score = damage
                if (score > otherRobot.energy) {
                    score = otherRobot.energy
                }
                otherRobot.updateEnergy(-damage)

                owner.statistics.scoreBulletDamage(otherRobot.index, score)

                if (otherRobot.energy <= 0 && otherRobot.isAlive) {
                    otherRobot.kill()
                    owner.statistics.scoreBulletKill(otherRobot.index)
                }

                owner.updateEnergy(Rules.getBulletHitBonus(power))

                otherRobot.addEvent(
                    HitByBulletEvent(Angles.normalRelativeAngle(heading + Math.PI - otherRobot.bodyHeading), createBullet())
                )
                owner.addEvent(BulletHitEvent(otherRobot.name, otherRobot.energy, createBullet()))

                if (otherRobot.boundingBox.contains(lastX, lastY)) {
                    x = lastX
                    y = lastY
                }
                break
            }
        }
    }

    private fun checkWallCollision() {
        val rules = battle.rules
        if ((x - RADIUS <= 0) || (y - RADIUS <= 0) || (x + RADIUS >= rules.width) || (y + RADIUS >= rules.height)) {
            state = BulletState.HIT_WALL
            frame = 0
            owner.addEvent(BulletMissedEvent(createBullet()))
        }
    }

    internal fun update(robots: List<RobotPeer>, bullets: List<BulletPeer>) {
        frame++
        if (isExplosion) {
            x = owner.x
            y = owner.y
            updateBulletState()
            return
        }
        if (isActive) {
            updateMovement()
            checkWallCollision()
            if (isActive) {
                checkRobotCollision(robots)
            }
            if (isActive) {
                checkBulletCollision(bullets)
            }
        }
        updateBulletState()
        owner.addBulletStatus(BulletStatus(bulletId, x, y, victim?.name, isActive))
    }

    private fun updateBulletState() {
        when (state) {
            BulletState.FIRED -> if (frame > 0) {
                state = BulletState.MOVING
            }
            BulletState.HIT_BULLET, BulletState.HIT_VICTIM, BulletState.HIT_WALL, BulletState.EXPLODED ->
                if (frame >= (if (isExplosion) ROBOT_EXPLOSION_LENGTH else EXPLOSION_LENGTH)) {
                    state = BulletState.INACTIVE
                }
            else -> {}
        }
    }

    private fun updateMovement() {
        lastX = x
        lastY = y
        val v = velocity
        x += v * sin(heading)
        y += v * cos(heading)
        boundingLine.setLine(lastX, lastY, x, y)
    }

    private companion object {
        const val EXPLOSION_LENGTH = 17
        const val ROBOT_EXPLOSION_LENGTH = 71
        const val RADIUS = 3
    }
}
