package evolved.evolution

import evolved.simulator.Battle
import evolved.simulator.BulletPeer
import evolved.simulator.TurnListener
import java.util.Collections
import java.util.IdentityHashMap
import java.util.concurrent.atomic.LongAdder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sign
import kotlin.math.sin

/**
 * The behaviour of the first robot of a battle, as numbers of about the same scale (0..1, or -1..1), for the novelty
 * search: what the robot does, not how well it does.
 */
class BehaviourRecorder(private val turns: LongAdder) : TurnListener {

    private var observed = 0
    private var speed = 0.0
    private var reverse = 0.0
    private var distance = 0.0
    private var wall = 0.0
    private var orbit = 0.0
    private var shots = 0
    private var power = 0.0
    private var aimError = 0.0
    private var lead = 0.0
    private val seen = Collections.newSetFromMap(IdentityHashMap<BulletPeer, Boolean>())

    override fun onTurnEnded(battle: Battle) {
        turns.increment()
        val me = battle.robots[0]
        val enemy = battle.robots[1]
        if (!me.isAlive || !enemy.isAlive) {
            return
        }
        observed++
        speed += abs(me.velocity) / 8
        if (me.velocity < 0) {
            reverse++
        }
        val dx = enemy.x - me.x
        val dy = enemy.y - me.y
        distance += hypot(dx, dy) / 1000
        wall += min(min(me.x, battle.rules.width - me.x), min(me.y, battle.rules.height - me.y)) / 300
        // Robocode's angles: 0 is north, clockwise.
        val bearing = atan2(dx, dy)
        orbit += abs(sin(bearing - me.bodyHeading))
        for (bullet in battle.bullets) {
            if (bullet.owner === me && seen.add(bullet)) {
                shots++
                power += bullet.power / 3
                val offset = normalRelativeAngle(bullet.heading - bearing)
                aimError += min(abs(offset) / 0.5, 1.0)
                // Positive when the bullet goes ahead of the enemy, to where it moves: leading the target.
                val lateral = enemy.velocity * sin(enemy.bodyHeading - bearing)
                lead += (offset * sign(lateral) / 0.5).coerceIn(-1.0, 1.0)
            }
        }
    }

    fun behaviour(): DoubleArray {
        val n = observed.coerceAtLeast(1).toDouble()
        val s = shots.coerceAtLeast(1).toDouble()
        return doubleArrayOf(
            speed / n, reverse / n, distance / n, wall / n, orbit / n,
            min(shots / n * 10, 1.0), power / s, aimError / s, lead / s,
        )
    }

    companion object {
        val NAMES = listOf("speed", "reverse", "distance", "wall", "orbit", "fire_rate", "power", "aim_error", "lead")
    }
}

private fun normalRelativeAngle(angle: Double): Double {
    var a = angle % (2 * PI)
    if (a >= PI) a -= 2 * PI
    if (a < -PI) a += 2 * PI
    return a
}

/**
 * Novelty (Lehman and Stanley, 2011): the mean distance of a behaviour to its nearest neighbours among the population
 * and an archive of past behaviours.
 */
fun novelty(behaviours: Array<DoubleArray>, archive: List<DoubleArray>, k: Int): DoubleArray {
    val all = behaviours.toList() + archive
    return DoubleArray(behaviours.size) { i ->
        val distances = DoubleArray(all.size) { j ->
            var sum = 0.0
            for (d in behaviours[i].indices) {
                val diff = behaviours[i][d] - all[j][d]
                sum += diff * diff
            }
            Math.sqrt(sum)
        }
        distances.sort()
        // The first distance is to itself.
        (1..min(k, distances.size - 1)).sumOf { distances[it] } / min(k, distances.size - 1).coerceAtLeast(1)
    }
}
