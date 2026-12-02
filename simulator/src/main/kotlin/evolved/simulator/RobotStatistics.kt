// Ported from Robocode (https://github.com/robo-code/robocode), Eclipse Public License 1.0.
package evolved.simulator

/** Port of `net.sf.robocode.battle.peer.RobotStatistics` for robots without teams. */
class RobotStatistics internal constructor(private val robot: RobotPeer, private val numberOfRobots: Int) {

    private var survivalScore = 0.0
    private var lastSurvivorBonus = 0.0
    private var bulletDamageScore = 0.0
    private var bulletKillBonus = 0.0
    private var rammingDamageScore = 0.0
    private var rammingKillBonus = 0.0
    private val robotDamage = DoubleArray(numberOfRobots)

    var totalScore = 0.0
        private set
    var totalSurvivalScore = 0.0
        private set
    var totalLastSurvivorBonus = 0.0
        private set
    var totalBulletDamageScore = 0.0
        private set
    var totalBulletKillBonus = 0.0
        private set
    var totalRammingDamageScore = 0.0
        private set
    var totalRammingKillBonus = 0.0
        private set
    var totalFirsts = 0
        private set
    var totalSeconds = 0
        private set
    var totalThirds = 0
        private set

    val currentScore: Double
        get() = bulletDamageScore + rammingDamageScore + survivalScore + rammingKillBonus + bulletKillBonus +
            lastSurvivorBonus

    internal fun reset() {
        survivalScore = 0.0
        lastSurvivorBonus = 0.0
        bulletDamageScore = 0.0
        bulletKillBonus = 0.0
        rammingDamageScore = 0.0
        rammingKillBonus = 0.0
        robotDamage.fill(0.0)
    }

    internal fun generateTotals() {
        totalSurvivalScore += survivalScore
        totalLastSurvivorBonus += lastSurvivorBonus
        totalBulletDamageScore += bulletDamageScore
        totalBulletKillBonus += bulletKillBonus
        totalRammingDamageScore += rammingDamageScore
        totalRammingKillBonus += rammingKillBonus
        totalScore = totalBulletDamageScore + totalRammingDamageScore + totalSurvivalScore + totalRammingKillBonus +
            totalBulletKillBonus + totalLastSurvivorBonus
    }

    internal fun scoreSurvival() {
        survivalScore += 50
    }

    internal fun scoreLastSurvivor() {
        lastSurvivorBonus += 10 * (numberOfRobots - 1)
        totalFirsts++
    }

    internal fun scoreBulletDamage(victim: Int, damage: Double) {
        robotDamage[victim] += damage
        bulletDamageScore += damage
    }

    internal fun scoreBulletKill(victim: Int) {
        bulletKillBonus += robotDamage[victim] * 0.20
    }

    internal fun scoreRammingDamage(victim: Int) {
        robotDamage[victim] += Rules.ROBOT_HIT_DAMAGE
        rammingDamageScore += Rules.ROBOT_HIT_BONUS
    }

    internal fun scoreRammingKill(victim: Int) {
        rammingKillBonus += robotDamage[victim] * 0.30
    }

    internal fun scoreRobotDeath(enemiesRemaining: Int) {
        when (enemiesRemaining) {
            0 -> if (!robot.isWinner) {
                totalFirsts++
            }
            1 -> totalSeconds++
            2 -> totalThirds++
        }
    }
}
