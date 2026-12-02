// Ported from Robocode (https://github.com/robo-code/robocode), Eclipse Public License 1.0.
package evolved.simulator

import java.util.Collections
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

class RobotEntry(val name: String, val factory: () -> BaseRobot)

fun interface TurnListener {
    fun onTurnEnded(battle: Battle)
}

class RobotResult(val name: String, val score: Double, val firsts: Int, val statistics: RobotStatistics)

/**
 * A headless, single-threaded port of the classic Robocode battle (`net.sf.robocode.battle.Battle`). The robots run
 * as coroutines, so the battle is deterministic for a given seed and many battles can run in parallel.
 */
class Battle(
    entries: List<RobotEntry>,
    val rules: BattleRules = BattleRules(),
    seed: Long = System.nanoTime(),
    initialSetups: List<RobotSetup?>? = null,
    private val listener: TurnListener? = null,
) {
    internal val random = Random(seed)

    // Like Robocode, draw a random setup for every given one, which is used where the given one is missing (`?`).
    private val initialSetups = initialSetups?.map { setup ->
        val x = RobotPeer.WIDTH + random.nextDouble() * (rules.width - 2 * RobotPeer.WIDTH)
        val y = RobotPeer.HEIGHT + random.nextDouble() * (rules.height - 2 * RobotPeer.HEIGHT)
        val heading = 2 * Math.PI * random.nextDouble()
        setup ?: RobotSetup(x, y, heading)
    }
    internal val robotCount = entries.size
    val robots: List<RobotPeer> = entries.mapIndexed { i, e -> RobotPeer(this, i, e.name, e.factory) }
    val bullets = ArrayList<BulletPeer>()
    private val deathRobots = ArrayList<RobotPeer>()

    var roundNum = 0
        private set
    val numRounds: Int get() = rules.numRounds
    var time = 0
        private set
    internal var activeParticipants = 0
        private set
    private var inactiveTurnCount = 0L
    private var inactivityEnergy = 0.0
    private var endTimer = 0

    fun run(): List<RobotResult> {
        for (round in 0 until rules.numRounds) {
            roundNum = round
            runRound()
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

        for (robot in atRandom(robots)) {
            if (robot.isRunning) {
                robot.wakeup()
            }
        }
    }

    private fun shutdownTurn() {
        if (endTimer == 0) {
            for (robot in atRandom(robots)) {
                if (robot.isAlive && !robot.isWinner) {
                    robot.statistics.scoreLastSurvivor()
                    robot.isWinner = true
                    robot.addEvent(WinEvent())
                }
                robot.statistics.generateTotals()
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
        for (bullet in atRandom(bullets)) {
            bullet.update(atRandom(robots), atRandom(bullets))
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

        for (robot in atRandom(robots)) {
            robot.performMove(atRandom(robots), zapEnergy)
        }
        for (robot in robots) {
            robot.updateAfterCollision()
        }
        for (robot in atRandom(robots)) {
            robot.performScan(atRandom(robots))
        }
    }

    private fun handleDeadRobots() {
        for (deadRobot in atRandom(deathRobots)) {
            deadRobot.statistics.scoreRobotDeath(robots.count { it.isAlive })
            for (robot in atRandom(robots)) {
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

    private fun <T> atRandom(list: List<T>): List<T> {
        val shuffled = ArrayList(list)
        Collections.shuffle(shuffled, random)
        return shuffled
    }
}

private const val TURNS_DISPLAYED_AFTER_ENDING = 30
