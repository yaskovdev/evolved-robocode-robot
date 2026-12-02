package evolved.validation

import evolved.brain.Genome
import evolved.simulator.Battle
import evolved.simulator.BattleRules
import evolved.simulator.RobotEntry
import evolved.simulator.RobotSetup
import evolved.simulator.SimEvolvedRobot
import evolved.simulator.sample.SittingDuck
import evolved.simulator.sample.Tracker
import robocode.control.BattleSpecification
import robocode.control.BattlefieldSpecification
import robocode.control.RobocodeEngine
import robocode.control.events.BattleAdaptor
import robocode.control.events.BattleCompletedEvent
import robocode.control.events.BattleErrorEvent
import robocode.control.events.TurnEndedEvent
import java.io.File
import java.util.Random
import kotlin.math.abs
import kotlin.math.max
import kotlin.system.exitProcess
import robocode.control.RobotSetup as RealRobotSetup

/** The state of one robot at the end of one turn. */
data class RobotState(
    val x: Double, val y: Double, val heading: Double, val gunHeading: Double, val radarHeading: Double,
    val velocity: Double, val energy: Double, val gunHeat: Double,
)

/** Robot states at the end of every turn, keyed by round and turn. */
class Trace {
    val turns = LinkedHashMap<Pair<Int, Int>, List<RobotState>>()
    val scores = ArrayList<Double>()
    val skippedTurns = ArrayList<String>()
}

class Scenario(val title: String, val robots: List<String>, val rounds: Int, val setupSeed: Long)

private val genomeFile = File(System.getProperty("genome", "champions/best.genome"))

private fun simEntry(name: String): RobotEntry = when (name) {
    "sample.Tracker" -> RobotEntry(name) { Tracker() }
    "sample.SittingDuck" -> RobotEntry(name) { SittingDuck() }
    "evolved.EvolvedRobot" -> {
        val genome = Genome.parse(genomeFile.readText())
        RobotEntry(name) { SimEvolvedRobot(genome) }
    }
    else -> error("No simulator counterpart for $name")
}

/** A start position in Robocode's units: the heading is in degrees. */
class Setup(val x: Double, val y: Double, val headingDegrees: Double) {
    // Robocode passes setups through a string and converts the heading with Math.toRadians, so do the same here.
    fun toSimulator() = RobotSetup(x, y, Math.toRadians(headingDegrees))

    fun toRobocode() = RealRobotSetup(x, y, headingDegrees)
}

/**
 * Random but reproducible start positions, so that both engines start the rounds identically. Rounded so that their
 * string form (which Robocode parses, see `Battle.initialRobotPositions`) has no exponent.
 */
private fun setups(scenario: Scenario, rules: BattleRules): List<Setup> {
    val random = Random(scenario.setupSeed)
    fun round(value: Double) = Math.round(value * 1e6) / 1e6
    return scenario.robots.indices.map {
        Setup(
            round(36 + random.nextDouble() * (rules.width - 72)),
            round(36 + random.nextDouble() * (rules.height - 72)),
            round(1 + random.nextDouble() * 358),
        )
    }
}

private fun runSimulator(scenario: Scenario, rules: BattleRules, setups: List<Setup>): Trace {
    val trace = Trace()
    val battle = Battle(scenario.robots.map(::simEntry), rules, scenario.setupSeed, setups.map { it.toSimulator() }) { b ->
        trace.turns[b.roundNum to b.time] = b.robots.map {
            RobotState(it.x, it.y, it.bodyHeading, it.gunHeading, it.radarHeading, it.velocity, it.energy, it.gunHeat)
        }
    }
    battle.run().forEach { trace.scores += it.score }
    return trace
}

private fun runRobocode(engine: RobocodeEngine, scenario: Scenario, rules: BattleRules, setups: List<Setup>): Trace {
    val trace = Trace()
    val listener = object : BattleAdaptor() {
        override fun onTurnEnded(event: TurnEndedEvent) {
            val snapshot = event.turnSnapshot
            for (robot in snapshot.robots) {
                val output = robot.outputStreamSnapshot ?: continue
                if (System.getProperty("verbose") != null && output.isNotBlank()) println("  [r${snapshot.round} t${snapshot.turn} ${robot.name}] ${output.trim()}")
                if (output.contains("skipped", ignoreCase = true)) {
                    trace.skippedTurns += "round ${snapshot.round}, turn ${snapshot.turn}, ${robot.name}"
                }
            }
            trace.turns[snapshot.round to snapshot.turn] = snapshot.robots.map {
                RobotState(
                    it.x, it.y, it.bodyHeading, it.gunHeading, it.radarHeading, it.velocity, it.energy, it.gunHeat,
                )
            }
        }

        override fun onBattleCompleted(event: BattleCompletedEvent) {
            // Unsorted results follow the order of the robot specifications.
            event.indexedResults.forEach { trace.scores += it.score.toDouble() }
        }

        override fun onBattleError(event: BattleErrorEvent) {
            System.err.println("Robocode error: ${event.error}")
        }
    }
    engine.addBattleListener(listener)
    try {
        // Looked up by class name, as the name Robocode expects includes the version, if any.
        val repository = engine.localRepository
        val specs = scenario.robots.map { className ->
            repository.firstOrNull { it.className == className } ?: error("Robocode has no robot $className")
        }.toTypedArray()
        val realSetups = setups.map { it.toRobocode() }.toTypedArray()
        val spec = BattleSpecification(
            BattlefieldSpecification(rules.width.toInt(), rules.height.toInt()), scenario.rounds,
            rules.inactivityTime, rules.gunCoolingRate, 100, false, specs, realSetups,
        )
        // Makes Robocode use `java.util.Random(seed)` for the order of robots and bullets, like the simulator.
        System.setProperty("RANDOMSEED", scenario.setupSeed.toString())
        engine.runBattle(spec, true)
    } finally {
        engine.removeBattleListener(listener)
    }
    return trace
}

/** Prints how the traces differ and returns whether they are the same. */
private fun compare(sim: Trace, real: Trace): Boolean {
    var compared = 0
    var maxDiff = 0.0
    var firstDivergence: Pair<Int, Int>? = null
    for ((key, simStates) in sim.turns) {
        val realStates = real.turns[key] ?: continue
        compared++
        for ((s, r) in simStates.zip(realStates)) {
            val diff = listOf(
                s.x - r.x, s.y - r.y, angleDiff(s.heading, r.heading), angleDiff(s.gunHeading, r.gunHeading),
                angleDiff(s.radarHeading, r.radarHeading), s.velocity - r.velocity, s.energy - r.energy,
                s.gunHeat - r.gunHeat,
            ).maxOf { abs(it) }
            maxDiff = max(maxDiff, diff)
            if (diff > 1e-6 && firstDivergence == null) {
                firstDivergence = key
                println("  first divergence at round ${key.first}, turn ${key.second}:\n    sim  $s\n    real $r")
                if (System.getProperty("verbose") != null) {
                    for (t in max(1, key.second - 3)..key.second + 2) {
                        val k = key.first to t
                        println("    $t sim  ${sim.turns[k]}\n    $t real ${real.turns[k]}")
                    }
                }
            }
        }
    }
    val missing = sim.turns.keys.count { it !in real.turns }
    println("  compared $compared turns ($missing simulator turns not in the real trace), max difference $maxDiff")
    if (real.skippedTurns.isNotEmpty()) {
        println("  Robocode skipped turns (not modelled by the simulator): ${real.skippedTurns}")
    }
    // Robocode reports scores rounded to integers.
    val sameScores = sim.scores.size == real.scores.size &&
        sim.scores.zip(real.scores).all { (a, b) -> abs(a - b) <= 0.5 }
    println("  scores: simulator ${sim.scores}, Robocode ${real.scores}")
    return firstDivergence == null && missing == 0 && sameScores
}

private fun angleDiff(a: Double, b: Double): Double {
    var d = (a - b) % (2 * Math.PI)
    if (d > Math.PI) d -= 2 * Math.PI
    if (d < -Math.PI) d += 2 * Math.PI
    return d
}

fun main() {
    val pairs = listOf(
        listOf("sample.Tracker", "sample.SittingDuck"),
        listOf("sample.Tracker", "sample.Tracker"),
        listOf("evolved.EvolvedRobot", "sample.Tracker"),
        listOf("evolved.EvolvedRobot", "sample.SittingDuck"),
    )
    val scenarios = pairs.flatMap { robots ->
        (1L..3L).map { seed -> Scenario("${robots.joinToString(" vs ")}, seed $seed", robots, 10, seed) }
    }
    val failed = ArrayList<String>()
    RobocodeEngine.setLogMessagesEnabled(false)
    val engine = RobocodeEngine(File("robocode-home").absoluteFile)
    try {
        val only = System.getProperty("only")
        for (scenario in scenarios.filter { only == null || it.title.contains(only) }) {
            println("${scenario.title} (genome ${genomeFile.path}):")
            val rules = BattleRules(numRounds = scenario.rounds, playRoundEnd = true)
            val setups = setups(scenario, rules)
            val real = runRobocode(engine, scenario, rules, setups)
            val sim = runSimulator(scenario, rules, setups)
            if (!compare(sim, real)) {
                failed += scenario.title
            }
        }
    } finally {
        engine.close()
    }
    if (failed.isEmpty()) {
        println("The simulator matches Robocode in all ${scenarios.size} scenarios.")
    } else {
        println("The simulator differs from Robocode in ${failed.size} of ${scenarios.size} scenarios: $failed")
        exitProcess(1)
    }
}
