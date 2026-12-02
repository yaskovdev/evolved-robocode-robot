// Ported from Robocode (https://github.com/robo-code/robocode), Eclipse Public License 1.0.
package evolved.simulator

import kotlin.math.max
import kotlin.math.min

/**
 * The robot side of a robot: what `BasicRobotProxy` and friends do on the robot thread in Robocode. Like there, it lives
 * for the whole battle, while the robot is created anew for every round, so some state (notably the interruptible
 * flags of the event manager) carries over from round to round.
 */
class RobotProxy internal constructor(internal val peer: RobotPeer) {

    lateinit var robot: BaseRobot
        internal set

    internal val eventManager = EventManager(this)
    internal var commands = ExecCommands()
    internal var status: RobotStatus = peer.status
    private var firedEnergy = 0.0
    private var firedHeat = 0.0
    private var isStopped = false
    private var saveDistanceToGo = 0.0
    private var saveAngleToTurn = 0.0
    private var saveGunAngleToTurn = 0.0
    private var saveRadarAngleToTurn = 0.0

    val time: Long get() = status.time
    val energy: Double get() = status.energy - firedEnergy
    val gunHeat: Double get() = status.gunHeat + firedHeat

    internal fun initializeRound(commands: ExecCommands, status: RobotStatus) {
        this.commands = commands
        this.status = status
        eventManager.reset()
        eventManager.add(StatusEvent(status))
    }

    internal suspend fun runRobot() {
        try {
            eventManager.processEvents()
            robot.run()
            while (true) {
                execute()
            }
        } catch (e: DeathException) {
            // The robot has died.
        } catch (e: HaltException) {
            // The round is over.
        } catch (e: Throwable) {
            peer.drainEnergy()
        }
    }

    suspend fun execute() {
        val results = peer.executeImpl(commands)
        commands = results.commands
        status = results.status
        firedEnergy = 0.0
        firedHeat = 0.0
        eventManager.add(StatusEvent(status))
        for (event in results.events) {
            eventManager.add(event)
        }
        eventManager.processEvents()
    }

    suspend fun move(distance: Double) {
        setMove(distance)
        do {
            execute()
        } while (commands.distanceRemaining != 0.0)
    }

    suspend fun turnBody(radians: Double) {
        setTurnBody(radians)
        do {
            execute()
        } while (commands.bodyTurnRemaining != 0.0)
    }

    suspend fun turnGun(radians: Double) {
        setTurnGun(radians)
        do {
            execute()
        } while (commands.gunTurnRemaining != 0.0)
    }

    suspend fun turnRadar(radians: Double) {
        setTurnRadar(radians)
        do {
            execute()
        } while (commands.radarTurnRemaining != 0.0)
    }

    suspend fun fire(power: Double) {
        setFire(power)
        execute()
    }

    suspend fun rescan() {
        val priority = EventManager.SCANNED_ROBOT_EVENT_PRIORITY
        var reset = false
        var origInterruptibleValue = false
        if (eventManager.currentTopEventPriority == priority) {
            reset = true
            origInterruptibleValue = eventManager.isInterruptible(priority)
            eventManager.setInterruptible(priority, true)
        }
        commands.isScan = true
        execute()
        if (reset) {
            eventManager.setInterruptible(priority, origInterruptibleValue)
        }
    }

    suspend fun stop(overwrite: Boolean) {
        setStop(overwrite)
        execute()
    }

    suspend fun resume() {
        setResume()
        execute()
    }

    fun setMove(distance: Double) {
        if (energy == 0.0) {
            return
        }
        commands.distanceRemaining = distance
    }

    fun setTurnBody(radians: Double) {
        if (energy > 0) {
            commands.bodyTurnRemaining = radians
        }
    }

    fun setTurnGun(radians: Double) {
        commands.gunTurnRemaining = radians
    }

    fun setTurnRadar(radians: Double) {
        commands.radarTurnRemaining = radians
    }

    fun setMaxVelocity(velocity: Double) {
        if (!velocity.isNaN()) {
            commands.maxVelocity = velocity
        }
    }

    fun setMaxTurnRate(radians: Double) {
        if (!radians.isNaN()) {
            commands.maxTurnRate = radians
        }
    }

    fun setAdjustGunForBodyTurn(value: Boolean) {
        commands.isAdjustGunForBodyTurn = value
    }

    fun setAdjustRadarForGunTurn(value: Boolean) {
        commands.isAdjustRadarForGunTurn = value
        if (!commands.isAdjustRadarForBodyTurnSet) {
            commands.isAdjustRadarForBodyTurn = value
        }
    }

    fun setAdjustRadarForBodyTurn(value: Boolean) {
        commands.isAdjustRadarForBodyTurn = value
        commands.isAdjustRadarForBodyTurnSet = true
    }

    fun setStop(overwrite: Boolean) {
        if (!isStopped || overwrite) {
            saveDistanceToGo = commands.distanceRemaining
            saveAngleToTurn = commands.bodyTurnRemaining
            saveGunAngleToTurn = commands.gunTurnRemaining
            saveRadarAngleToTurn = commands.radarTurnRemaining
        }
        isStopped = true
        commands.distanceRemaining = 0.0
        commands.bodyTurnRemaining = 0.0
        commands.gunTurnRemaining = 0.0
        commands.radarTurnRemaining = 0.0
    }

    fun setResume() {
        if (isStopped) {
            isStopped = false
            commands.distanceRemaining = saveDistanceToGo
            commands.bodyTurnRemaining = saveAngleToTurn
            commands.gunTurnRemaining = saveGunAngleToTurn
            commands.radarTurnRemaining = saveRadarAngleToTurn
        }
    }

    fun setFire(power: Double): Boolean {
        if (power.isNaN() || gunHeat > 0 || energy == 0.0) {
            return false
        }
        val firePower = min(energy, min(max(power, Rules.MIN_BULLET_POWER), Rules.MAX_BULLET_POWER))
        val topEvent = eventManager.currentTopEvent
        val command = if (topEvent is ScannedRobotEvent && topEvent.time == status.time && !robot.isAdvanced
            && status.gunHeading == status.radarHeading
        ) {
            BulletCommand(firePower, true, Angles.normalAbsoluteAngle(status.bodyHeading + topEvent.bearingRadians), 0)
        } else {
            BulletCommand(firePower, false, 0.0, 0)
        }
        firedEnergy += firePower
        firedHeat += Rules.getGunHeat(firePower)
        commands.bullets.add(command)
        return true
    }
}
