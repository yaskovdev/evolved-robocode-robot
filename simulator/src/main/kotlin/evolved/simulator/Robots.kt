// Ported from Robocode (https://github.com/robo-code/robocode), Eclipse Public License 1.0.
package evolved.simulator

/**
 * Base class of the robots running in the simulator. Mirrors the Robocode robot API, with the blocking calls being
 * `suspend` functions, so that a battle can run many robots on one thread.
 */
abstract class BaseRobot {

    internal lateinit var proxy: RobotProxy

    internal open val isAdvanced: Boolean get() = false

    open suspend fun run() {}

    open suspend fun onStatus(e: StatusEvent) {}
    open suspend fun onScannedRobot(e: ScannedRobotEvent) {}
    open suspend fun onHitByBullet(e: HitByBulletEvent) {}
    open suspend fun onHitWall(e: HitWallEvent) {}
    open suspend fun onHitRobot(e: HitRobotEvent) {}
    open suspend fun onBulletHit(e: BulletHitEvent) {}
    open suspend fun onBulletHitBullet(e: BulletHitBulletEvent) {}
    open suspend fun onBulletMissed(e: BulletMissedEvent) {}
    open suspend fun onRobotDeath(e: RobotDeathEvent) {}
    open suspend fun onWin(e: WinEvent) {}
    open suspend fun onDeath(e: DeathEvent) {}

    internal suspend fun dispatch(event: Event) {
        when (event) {
            is StatusEvent -> onStatus(event)
            is ScannedRobotEvent -> onScannedRobot(event)
            is HitByBulletEvent -> onHitByBullet(event)
            is HitWallEvent -> onHitWall(event)
            is HitRobotEvent -> onHitRobot(event)
            is BulletHitEvent -> onBulletHit(event)
            is BulletHitBulletEvent -> onBulletHitBullet(event)
            is BulletMissedEvent -> onBulletMissed(event)
            is RobotDeathEvent -> onRobotDeath(event)
            is WinEvent -> onWin(event)
            is DeathEvent -> onDeath(event)
        }
    }

    val x: Double get() = proxy.status.x
    val y: Double get() = proxy.status.y
    val energy: Double get() = proxy.energy
    val gunHeat: Double get() = proxy.gunHeat
    val velocity: Double get() = proxy.status.velocity
    val time: Long get() = proxy.time
    val others: Int get() = proxy.status.others
    val battleFieldWidth: Double get() = proxy.peer.battle.rules.width
    val battleFieldHeight: Double get() = proxy.peer.battle.rules.height
}

/** Port of `robocode.Robot`, with angles in degrees. */
abstract class Robot : BaseRobot() {

    val heading: Double
        get() {
            var rv = 180.0 * proxy.status.bodyHeading / Math.PI
            while (rv < 0) {
                rv += 360
            }
            while (rv >= 360) {
                rv -= 360
            }
            return rv
        }
    val gunHeading: Double get() = proxy.status.gunHeading * 180.0 / Math.PI
    val radarHeading: Double get() = proxy.status.radarHeading * 180.0 / Math.PI

    suspend fun ahead(distance: Double) = proxy.move(distance)
    suspend fun back(distance: Double) = proxy.move(-distance)
    suspend fun turnRight(degrees: Double) = proxy.turnBody(Math.toRadians(degrees))
    suspend fun turnLeft(degrees: Double) = proxy.turnBody(-Math.toRadians(degrees))
    suspend fun turnGunRight(degrees: Double) = proxy.turnGun(Math.toRadians(degrees))
    suspend fun turnGunLeft(degrees: Double) = proxy.turnGun(-Math.toRadians(degrees))
    suspend fun turnRadarRight(degrees: Double) = proxy.turnRadar(Math.toRadians(degrees))
    suspend fun turnRadarLeft(degrees: Double) = proxy.turnRadar(-Math.toRadians(degrees))
    suspend fun fire(power: Double) = proxy.fire(power)
    suspend fun scan() = proxy.rescan()
    suspend fun doNothing() = proxy.execute()
    suspend fun stop() = proxy.stop(false)
    suspend fun resume() = proxy.resume()

    fun setAdjustGunForRobotTurn(independent: Boolean) = proxy.setAdjustGunForBodyTurn(independent)
    fun setAdjustRadarForGunTurn(independent: Boolean) = proxy.setAdjustRadarForGunTurn(independent)
    fun setAdjustRadarForRobotTurn(independent: Boolean) = proxy.setAdjustRadarForBodyTurn(independent)
}

/** Port of the non-blocking part of `robocode.AdvancedRobot`. */
abstract class AdvancedRobot : Robot() {

    override val isAdvanced: Boolean get() = true

    val headingRadians: Double get() = proxy.status.bodyHeading
    val gunHeadingRadians: Double get() = proxy.status.gunHeading
    val radarHeadingRadians: Double get() = proxy.status.radarHeading
    val distanceRemaining: Double get() = proxy.commands.distanceRemaining
    val turnRemainingRadians: Double get() = proxy.commands.bodyTurnRemaining
    val gunTurnRemainingRadians: Double get() = proxy.commands.gunTurnRemaining
    val radarTurnRemainingRadians: Double get() = proxy.commands.radarTurnRemaining

    suspend fun execute() = proxy.execute()

    fun setAhead(distance: Double) = proxy.setMove(distance)
    fun setBack(distance: Double) = proxy.setMove(-distance)
    fun setTurnRightRadians(radians: Double) = proxy.setTurnBody(radians)
    fun setTurnGunRightRadians(radians: Double) = proxy.setTurnGun(radians)
    fun setTurnRadarRightRadians(radians: Double) = proxy.setTurnRadar(radians)
    fun setMaxVelocity(velocity: Double) = proxy.setMaxVelocity(velocity)
    fun setMaxTurnRate(degrees: Double) = proxy.setMaxTurnRate(Math.toRadians(degrees))
    fun setFire(power: Double) = proxy.setFire(power)
}
