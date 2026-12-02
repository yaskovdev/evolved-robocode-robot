// Ported from Robocode (https://github.com/robo-code/robocode), Eclipse Public License 1.0.
package evolved.simulator

import evolved.simulator.host.BattleRandom
import evolved.simulator.host.Hidden
import robocode.BattleEndedEvent
import robocode.RobotDeathEvent
import robocode.RoundEndedEvent
import robocode.WinEvent
import java.util.Random

data class BattleRules(
    val width: Double = 800.0,
    val height: Double = 600.0,
    val numRounds: Int = 10,
    val gunCoolingRate: Double = 0.1,
    val inactivityTime: Long = 450,
    /** Not in Robocode: a safety net against endless rounds. Scores are taken as they are when reached. */
    val maxTurnsPerRound: Int = 20_000,
    /**
     * Whether to play the turns after the end of a round, as Robocode does to show the winner. They do not change the
     * scores, but they change the state that robots carry to the next round, so they are needed for exact replays.
     */
    val playRoundEnd: Boolean = false,
)

/** Initial position of a robot. Unlike in Robocode, the heading is in radians. */
data class RobotSetup(val x: Double, val y: Double, val heading: Double)

fun interface TurnListener {
    fun onTurnEnded(battle: Battle)
}

class RobotResult(val name: String, val score: Double, val firsts: Int, val statistics: RobotStatistics)

/**
 * A headless, single-threaded port of the classic Robocode battle (`net.sf.robocode.battle.Battle`). The robots run
 * as continuations on the thread of the battle, so the battle is deterministic for a given seed and many battles can
 * run in parallel.
 */
class Battle(
    entries: List<RobotEntry>,
    val rules: BattleRules = BattleRules(),
    seed: Long = System.nanoTime(),
    initialSetups: List<RobotSetup?>? = null,
    private val listener: TurnListener? = null,
) {
    internal val random: Random = BattleRandom(seed)

    // Like Robocode, draw a random setup for every given one, which is used where the given one is missing (`?`).
    private val initialSetups = initialSetups?.map { setup ->
        val x = RobotPeer.WIDTH + random.nextDouble() * (rules.width - 2 * RobotPeer.WIDTH)
        val y = RobotPeer.HEIGHT + random.nextDouble() * (rules.height - 2 * RobotPeer.HEIGHT)
        val heading = 2 * Math.PI * random.nextDouble()
        setup ?: RobotSetup(x, y, heading)
    }
    internal val robotCount = entries.size
    internal val robocodeRules: robocode.BattleRules = Hidden.RULES.createRules(
        rules.width.toInt(), rules.height.toInt(), rules.numRounds, rules.gunCoolingRate, rules.inactivityTime, false,
        SENTRY_BORDER_SIZE,
    )
    private val robotClasses = entries.map { it.loadForBattle() }
    val robots: List<RobotPeer> = uniqueNames(entries.map { it.name }).let { names ->
        entries.indices.map { i -> RobotPeer(this, i, names[i], robotClasses[i], robotSeed(seed, i)) }
    }
    val bullets = ArrayList<BulletPeer>()
    private val deathRobots = ArrayList<RobotPeer>()

    var roundNum = 0
        private set
    val numRounds: Int get() = rules.numRounds
    var time = 0
        private set
    private var totalTurns = 0
    internal val isLastRound: Boolean get() = roundNum + 1 == numRounds
    internal var activeParticipants = 0
        private set
    private var inactiveTurnCount = 0L
    private var inactivityEnergy = 0.0
    private var endTimer = 0

    /** Runs the battle, which can be done once only. */
    fun run(): List<RobotResult> {
        try {
            for (round in 0 until rules.numRounds) {
                roundNum = round
                runRound()
            }
        } finally {
            robotClasses.forEach { it.release() }
        }
        return robots.map { RobotResult(it.name, it.statistics.totalScore, it.statistics.totalFirsts, it.statistics) }
    }

    private fun runRound() {
        computeActiveRobots()
        for (robot in robots) {
            robot.initializeRound(robots, initialSetups?.getOrNull(robot.index))
        }
        computeActiveRobots()

        bullets.clear()
        inactiveTurnCount = 0
        endTimer = 0
        time = 0

        for (robot in atRandom(robots)) {
            robot.startRound()
        }

        while (true) {
            runTurn()
            listener?.onTurnEnded(this)
            // The scores of the round are final after the first turn with one robot left, so we do not have to play
            // the remaining turns of the round, during which Robocode shows the winner, unless asked to.
            if (endTimer > (if (rules.playRoundEnd) 5 * TURNS_DISPLAYED_AFTER_ENDING else 0)) {
                break
            }
            if (time >= rules.maxTurnsPerRound) {
                for (robot in robots) {
                    robot.statistics.generateTotals()
                }
                break
            }
        }
    }

    private fun runTurn() {
        time++
        totalTurns++

        for (robot in robots) {
            robot.performLoadCommands()
        }

        updateBullets()
        updateRobots()
        handleDeadRobots()

        if (oneTeamRemaining()) {
            shutdownTurn()
        }

        inactiveTurnCount++

        computeActiveRobots()

        for (robot in robots) {
            robot.publishStatus()
        }

        for (robot in atRandom(robots, wakeupOrder)) {
            if (robot.isRunning) {
                robot.wakeup()
            }
        }
    }

    private fun shutdownTurn() {
        if (endTimer == 0) {
            val roundEndedEvent = RoundEndedEvent(roundNum, time, totalTurns)
            for (robot in atRandom(robots)) {
                robot.addEvent(roundEndedEvent)
                if (robot.isAlive && !robot.isWinner && !robot.statics.isSentryRobot) {
                    robot.statistics.scoreLastSurvivor()
                    robot.isWinner = true
                    robot.addEvent(WinEvent())
                }
                robot.statistics.generateTotals()
            }
            if (isLastRound) {
                val orderedRobots = ArrayList(robots)
                orderedRobots.sortWith { a, b -> compareScores(a.statistics, b.statistics) }
                orderedRobots.reverse()
                for ((rank, robot) in orderedRobots.withIndex()) {
                    robot.statistics.rank = rank + 1
                    robot.addEvent(BattleEndedEvent(false, robot.statistics.finalResults()))
                }
            }
        }
        if (endTimer > 4 * TURNS_DISPLAYED_AFTER_ENDING) {
            for (robot in robots) {
                robot.isHalt = true
            }
        }
        endTimer++
    }

    private fun updateBullets() {
        for (bullet in atRandom(bullets, outerOrder)) {
            bullet.update(atRandom(robots, innerOrder), atRandom(bullets, bulletOrder))
            // Robocode keeps a hit bullet for a few more turns to show the explosion. It does not interact, but it
            // takes part in the shuffles, so it matters for the random number sequence.
            if (bullet.state == BulletState.INACTIVE) {
                bullets.remove(bullet)
            }
        }
    }

    private fun updateRobots() {
        val zap = inactiveTurnCount > rules.inactivityTime
        val zapEnergy = if (zap) .1 else 0.0

        for (robot in atRandom(robots, outerOrder)) {
            robot.performMove(atRandom(robots, innerOrder), zapEnergy)
        }
        for (robot in robots) {
            robot.updateAfterCollision()
        }
        for (robot in atRandom(robots, outerOrder)) {
            robot.performScan(atRandom(robots, innerOrder))
        }
    }

    private fun handleDeadRobots() {
        for (deadRobot in atRandom(deathRobots, outerOrder)) {
            deadRobot.statistics.scoreRobotDeath(robots.count { it.isAlive })
            for (robot in atRandom(robots, innerOrder)) {
                if (robot.isAlive) {
                    robot.addEvent(RobotDeathEvent(deadRobot.name))
                    robot.statistics.scoreSurvival()
                }
            }
        }
        deathRobots.clear()
    }

    private fun oneTeamRemaining(): Boolean = robots.count { it.isAlive } <= 1

    private fun computeActiveRobots() {
        activeParticipants = robots.count { it.isAlive }
    }

    internal fun registerDeathRobot(robot: RobotPeer) {
        deathRobots.add(robot)
    }

    internal fun resetInactiveTurnCount(energyLoss: Double) {
        if (energyLoss < 0) {
            return
        }
        inactivityEnergy += energyLoss
        while (inactivityEnergy >= 10) {
            inactivityEnergy -= 10
            inactiveTurnCount = 0
        }
    }

    // Reused lists for the shuffles of the turns, which saves creating them anew. A list must not be shuffled again
    // while it is iterated, so nested loops use different ones.
    private val wakeupOrder = ArrayList<RobotPeer>()
    private val outerOrder = ArrayList<Any?>()
    private val innerOrder = ArrayList<RobotPeer>()
    private val bulletOrder = ArrayList<BulletPeer>()

    private fun <T> atRandom(list: List<T>): List<T> = atRandom(list, ArrayList())

    /** Like `Collections.shuffle(ArrayList(list), random)`, with the same random numbers, but into the given list. */
    @Suppress("UNCHECKED_CAST")
    private fun <T> atRandom(list: List<T>, into: ArrayList<in T>): List<T> {
        val shuffled = into as ArrayList<T>
        shuffled.clear()
        shuffled.addAll(list)
        for (i in shuffled.size downTo 2) {
            val j = random.nextInt(i)
            shuffled[j] = shuffled.set(i - 1, shuffled[j])
        }
        return shuffled
    }
}

private const val TURNS_DISPLAYED_AFTER_ENDING = 30
private const val SENTRY_BORDER_SIZE = 100

/** Port of `RobotPeer.compareTo`. */
private fun compareScores(my: RobotStatistics, his: RobotStatistics): Int {
    var myScore = my.totalScore
    var hisScore = his.totalScore
    if (my.isInRound) {
        myScore += my.currentScore
        hisScore += his.currentScore
    }
    return if (myScore < hisScore) -1 else if (myScore > hisScore) 1 else 0
}

/** Appends " (1)", " (2)", ... to names that occur more than once, as Robocode does. */
internal fun uniqueNames(names: List<String>): List<String> {
    val counts = names.groupingBy { it }.eachCount()
    val numbers = HashMap<String, Int>()
    return names.map { name ->
        if (counts.getValue(name) > 1) {
            val number = numbers.merge(name, 1, Int::plus)
            "$name ($number)"
        } else {
            name
        }
    }
}

/** The seed of the random numbers of a robot, which is independent of the random numbers of the battle. */
private fun robotSeed(battleSeed: Long, robotIndex: Int): Long {
    var z = battleSeed + (robotIndex + 1) * -0x61c8864680b583ebL
    z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
    z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
    return z xor (z ushr 31)
}
