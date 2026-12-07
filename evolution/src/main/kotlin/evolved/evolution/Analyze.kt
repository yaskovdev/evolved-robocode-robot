package evolved.evolution

import evolved.brain.Network
import evolved.simulator.Battle
import evolved.simulator.BattleRules
import evolved.simulator.BulletPeer
import evolved.simulator.TurnListener
import java.io.File
import java.util.Collections
import java.util.IdentityHashMap
import java.util.Locale
import java.util.concurrent.atomic.LongAdder
import java.util.stream.IntStream
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.sin

val SENSOR_NAMES = listOf(
    "velocity", "energy", "gunHeat", "x", "y", "sin(heading)", "cos(heading)", "gun-body", "radar-gun",
    "distanceRemaining", "turnRemaining", "gunTurnRemaining", "radarTurnRemaining", "scanned", "scanAge",
    "enemy-gun", "enemy-radar", "enemy-body", "enemyDistance", "enemyVelocity", "enemyLateral", "enemyAdvancing",
    "enemyEnergy", "enemyEnergyDrop", "hitByBullet", "hitBearing", "hitWall", "hitRobot", "bulletHit", "bulletMissed",
)

/** The names of the inputs of [network]: the sensors, the noise if any, and the memory. */
fun inputNames(network: Network) =
    SENSOR_NAMES + (if (network.noise) listOf("noise") else listOf()) + List(network.memory) { "memory$it" }

/**
 * How much the first robot leads its target: for every shot, the angle between the bullet and the enemy and the angle
 * that linear targeting would use, `asin(lateral velocity / bullet speed)`.
 */
class ShotRecorder : TurnListener {
    val offsets = ArrayList<Double>()
    val ideals = ArrayList<Double>()
    private val seen = Collections.newSetFromMap(IdentityHashMap<BulletPeer, Boolean>())

    override fun onTurnEnded(battle: Battle) {
        val me = battle.robots[0]
        val enemy = battle.robots[1]
        for (bullet in battle.bullets) {
            if (bullet.owner === me && seen.add(bullet) && enemy.isAlive) {
                val bearing = atan2(enemy.x - me.x, enemy.y - me.y)
                var offset = (bullet.heading - bearing) % (2 * PI)
                if (offset >= PI) offset -= 2 * PI
                if (offset < -PI) offset += 2 * PI
                val lateral = enemy.velocity * sin(enemy.bodyHeading - bearing)
                offsets += offset
                ideals += asin((lateral / (20 - 3 * bullet.power)).coerceIn(-1.0, 1.0))
            }
        }
    }
}

/**
 * Studies an evolved network: its behaviour against each opponent, how much it leads the target, and how much its score
 * drops without each sensor (the weights from the sensor set to zero, as if it always read 0).
 */
fun analyze(file: File, settings: Settings) {
    val network = Network.parse(file.readText())
    val seeds = List(settings.testBattlesPerOpponent) { 1_000_000L + it }
    val opponents = settings.opponents
    val jobs = opponents.size * seeds.size
    val behaviours = arrayOfNulls<DoubleArray>(jobs)
    val shots = arrayOfNulls<ShotRecorder>(jobs)
    IntStream.range(0, jobs).parallel().forEach { i ->
        val behaviour = BehaviourRecorder(LongAdder())
        val shot = ShotRecorder()
        val listener = TurnListener { behaviour.onTurnEnded(it); shot.onTurnEnded(it) }
        val robot = networkRobot("evolved.EvolvedRobot", network)
        Battle(listOf(robot, opponents[i / seeds.size]), BattleRules(numRounds = settings.rounds), seeds[i % seeds.size], null, listener).run()
        behaviours[i] = behaviour.behaviour()
        shots[i] = shot
    }
    println("Behaviour (lead slope: 0 = aims at the enemy, 1 = linear targeting):")
    println(String.format(Locale.ROOT, "%-40s", "") + BehaviourRecorder.NAMES.joinToString("") { String.format(Locale.ROOT, "%10s", it) } + "  lead slope")
    for ((o, opponent) in opponents.withIndex()) {
        val range = o * seeds.size until (o + 1) * seeds.size
        val mean = DoubleArray(BehaviourRecorder.NAMES.size) { d -> range.sumOf { behaviours[it]!![d] } / seeds.size }
        val offsets = range.flatMap { shots[it]!!.offsets }
        val ideals = range.flatMap { shots[it]!!.ideals }
        val slope = offsets.indices.sumOf { offsets[it] * ideals[it] } / ideals.sumOf { it * it }.coerceAtLeast(1e-12)
        println(
            String.format(Locale.ROOT, "%-40s", opponent.toString().take(40)) +
                mean.joinToString("") { String.format(Locale.ROOT, "%10.2f", it) } +
                String.format(Locale.ROOT, "%12.2f", slope)
        )
    }

    val evaluator = Evaluator(settings.rounds, opponents)
    val inputs = network.inputs + 1
    val names = inputNames(network)
    val ablated = (0 until network.inputs).map { s ->
        val weights = network.weights.copyOf()
        for (j in 0 until network.hidden) {
            weights[j * inputs + 1 + s] = 0.0
        }
        networkRobot("evolved.EvolvedRobot", network.withWeights(weights))
    }
    val scores = evaluator.evaluateRobots(listOf(networkRobot("evolved.EvolvedRobot", network)) + ablated, seeds)
    val full = scores[0].average()
    println(String.format(Locale.ROOT, "\nScore %.4f; the loss without each sensor:", full))
    (0 until network.inputs).sortedByDescending { full - scores[it + 1].average() }.forEach { s ->
        println(String.format(Locale.ROOT, "%+8.4f  %s", scores[s + 1].average() - full, names[s]))
    }
}
