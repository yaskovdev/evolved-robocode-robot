package evolved.validation

import evolved.simulator.Battle
import evolved.simulator.BattleRules
import evolved.simulator.RobotEntry
import evolved.simulator.RobotSetup
import evolved.simulator.host.RobotSource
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
    val names = ArrayList<String>()
    val skippedTurns = ArrayList<String>()
}

class Scenario(val title: String, val robots: List<String>, val rounds: Int, val setupSeed: Long)

private val genomeFile = File(System.getProperty("genome", "champions/best.genome"))

private val robotsDir = File("robocode-home/robots")

/**
 * The simulator loads the very same robot classes as Robocode: the ones in its `robots` directory, where the evolved
 * robot is deployed, and the jars there.
 */
private val simEntries: Map<String, RobotEntry> by lazy {
    val sources = listOf(RobotSource.of(robotsDir)) +
        (robotsDir.listFiles { f -> f.name.endsWith(".jar") } ?: emptyArray()).sorted().map { RobotSource.of(it) }
    sources.flatMap { source ->
        RobotEntry.robotClassNames(source).map { it to RobotEntry.fromSource(source, it) }
    }.toMap()
}

private fun simEntry(className: String): RobotEntry =
    simEntries[className] ?: error("No robot $className in $robotsDir")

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
    battle.run().forEach {
        trace.scores += it.score
        trace.names += it.name
    }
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
            event.indexedResults.forEach {
                trace.scores += it.score.toDouble()
                trace.names += it.teamLeaderName
            }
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
                for (t in max(1, key.second - 2)..key.second + 1) {
                    val k = key.first to t
                    println("    $t sim  ${sim.turns[k]}\n    $t real ${real.turns[k]}")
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
    val sameNames = sim.names == real.names
    if (!sameNames) {
        println("  names: simulator ${sim.names}, Robocode ${real.names}")
    }
    return firstDivergence == null && missing == 0 && sameScores && sameNames
}

private fun angleDiff(a: Double, b: Double): Double {
    var d = (a - b) % (2 * Math.PI)
    if (d > Math.PI) d -= 2 * Math.PI
    if (d < -Math.PI) d += 2 * Math.PI
    return d
}

/** Robots compared with each other in every scenario, seed 1 to 3. */
private val PAIRS = listOf(
    listOf("sample.Tracker", "sample.SittingDuck"),
    listOf("sample.Tracker", "sample.Tracker"),
    listOf("evolved.EvolvedRobot", "sample.Tracker"),
    listOf("evolved.EvolvedRobot", "sample.SittingDuck"),
)

/** Further robots, each compared with the evolved robot and with the next robot in this list, seed 1 only. */
private val OTHERS = listOf(
    "sample.Walls", "sample.SpinBot", "sample.Crazy", "sample.RamFire", "sample.Fire", "sample.Corners",
    "sample.TrackFire", "sample.MyFirstRobot", "sample.VelociRobot", "sample.MyFirstJuniorRobot",
    "sample.PaintingRobot", "sample.Target", "sampleex.Alien",
    // RoboRumble robots (see opponents/nano.txt), deployed into robocode-home/robots by the run task.
    "dggp.haiku.gpBot_0", "jaemcrb.nano.M1Abrams", "mae.Mae1", "sheldor.nano.SabreuseNano",
    // These use Math.random(), which Robocode draws from the random number generator of the battle, too.
    "hadur117.nano.Sanara", "jk.sheldor.nano.Yatagan", "nz.jdc.nano.PralDeGuerre", "mld.jdc.nano.LittleBlackBook",
    "nz.jdc.nano.NeophytePattern", "arthord.NanoSatan", "simonton.GFNano_D", "dft.Guppy", "mz.Adept",
    "ua.kiiv.kosyak.robocode.tn1.Tn1",
)

/** Battles of more than two robots. */
private val MELEES = listOf(
    listOf("evolved.EvolvedRobot", "sample.Walls", "sample.SpinBot", "sample.Crazy", "sample.Tracker"),
)

private fun scenarios(): List<Scenario> {
    fun scenario(robots: List<String>, seed: Long) =
        Scenario("${robots.joinToString(" vs ")}, seed $seed", robots, 10, seed)
    return PAIRS.flatMap { robots -> (1L..3L).map { seed -> scenario(robots, seed) } } +
        OTHERS.map { scenario(listOf("evolved.EvolvedRobot", it), 1) } +
        OTHERS.zipWithNext().map { (a, b) -> scenario(listOf(a, b), 1) } +
        MELEES.map { scenario(it, 1) }
}

fun main() {
    val only = System.getProperty("only")
    val selected = scenarios().filter { only == null || it.title.contains(only) }
    val failed = ArrayList<String>()
    RobocodeEngine.setLogMessagesEnabled(false)
    val engine = RobocodeEngine(File("robocode-home").absoluteFile)
    try {
        for (scenario in selected) {
            println("${scenario.title} (genome ${genomeFile.path}):")
            val rules = BattleRules(numRounds = scenario.rounds, playRoundEnd = true)
            val setups = setups(scenario, rules)
            var real = runRobocode(engine, scenario, rules, setups)
            // Robocode skips the turns of robots that take too long, e.g. while the JVM warms up, which the
            // simulator does not model. Such battles are just repeated.
            for (attempt in 1..2) {
                if (real.skippedTurns.isEmpty()) break
                println("  Robocode skipped turns ${real.skippedTurns}, repeating the battle")
                real = runRobocode(engine, scenario, rules, setups)
            }
            val sim = runSimulator(scenario, rules, setups)
            if (!compare(sim, real)) {
                // Robocode itself rarely plays the same battle differently, as its robots run in threads: e.g. the
                // thread of a robot that has just died may set its isExecFinishedAndDisabled flag only after its bullet
                // has hit, which then still gives it energy. The simulator is deterministic, so the battle is played
                // again in Robocode before failing.
                val same = (1..3).any {
                    println("  repeating the battle in Robocode")
                    compare(sim, runRobocode(engine, scenario, rules, setups))
                }
                if (!same) {
                    failed += scenario.title
                }
            }
        }
    } finally {
        engine.close()
    }
    if (failed.isEmpty()) {
        println("The simulator matches Robocode in all ${selected.size} scenarios.")
    } else {
        println("The simulator differs from Robocode in ${failed.size} of ${selected.size} scenarios:")
        failed.forEach { println("  $it") }
        exitProcess(1)
    }
}
