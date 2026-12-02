// Ported from Robocode (https://github.com/robo-code/robocode), Eclipse Public License 1.0.
package evolved.simulator

import evolved.simulator.host.BulletCommand
import evolved.simulator.host.BulletStatus
import evolved.simulator.host.EventQueue
import evolved.simulator.host.ExecCommands
import evolved.simulator.host.ExecResults
import evolved.simulator.host.Hidden
import evolved.simulator.host.HostingRobotProxy
import evolved.simulator.host.IRobotPeer
import evolved.simulator.host.RobotClass
import evolved.simulator.host.RobotStatics
import evolved.simulator.host.TeamMessage
import robocode.DeathEvent
import robocode.Event
import robocode.HitRobotEvent
import robocode.HitWallEvent
import robocode.RobotStatus
import robocode.ScannedRobotEvent
import robocode.SkippedTurnEvent
import robocode.WinEvent
import robocode.exception.AbortedException
import robocode.exception.DeathException
import robocode.exception.WinException
import java.awt.geom.Arc2D
import java.awt.geom.Rectangle2D
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tan

internal enum class RobotState { ACTIVE, HIT_WALL, HIT_ROBOT, DEAD }

/** The battle side of a robot. Port of `net.sf.robocode.battle.peer.RobotPeer`. */
class RobotPeer internal constructor(
    internal val battle: Battle,
    val index: Int,
    val name: String,
    robotClass: RobotClass,
    randomSeed: Long,
) : IRobotPeer {
    var x = 0.0
        private set
    var y = 0.0
        private set
    var bodyHeading = 0.0
        private set
    var gunHeading = 0.0
        private set
    var radarHeading = 0.0
        private set
    var velocity = 0.0
        private set
    var energy = 0.0
        private set
    var gunHeat = 0.0
        private set
    var isWinner = false
        internal set

    internal val statistics = RobotStatistics(this, battle.robotCount)
    internal val boundingBox = Rectangle2D.Double()
    private val scanArc = Arc2D.Double()

    internal val statics = RobotStatics(
        evolved.simulator.host.RobotType.of(robotClass.type),
        name, shortName(name), robotClass.type.name, battle.robocodeRules, index,
    )
    private val randomSeeds = Random(randomSeed)

    private var state = RobotState.ACTIVE
    private var lastHeading = 0.0
    private var lastGunHeading = 0.0
    private var lastRadarHeading = 0.0
    private var isOverDriving = false
    private var inCollision = false
    private var scan = false
    private var turnedRadarWithGun = false
    private var isExecFinishedAndDisabled = false
    private var isEnergyDrained = false

    private var isRunning = false
    internal var isHalt = false
    private var commands = ExecCommands()
    private var currentCommands: ExecCommands? = null
    internal lateinit var status: RobotStatus
    private var events = EventQueue()
    private var bulletUpdates = ArrayList<BulletStatus>()

    // Created last, as it uses the peer.
    private val proxy = HostingRobotProxy.create(robotClass, this, statics)

    val isAlive: Boolean get() = state != RobotState.DEAD
    val isDead: Boolean get() = state == RobotState.DEAD

    // -------- robot side --------

    override fun executeImpl(newCommands: ExecCommands): ExecResults {
        validateCommands(newCommands)
        if (!isExecFinishedAndDisabled) {
            // Robocode copies the commands, as the robot thread goes on changing them. Here, the robot goes on with the
            // new commands it gets back, so the copy is only needed when the robot goes on running.
            commands = if (isDead || isHalt) ExecCommands(newCommands, true) else newCommands
        }
        if (isDead) {
            isExecFinishedAndDisabled = true
            throw deathException()
        }
        if (isHalt) {
            isExecFinishedAndDisabled = true
            if (isWinner) {
                throw WinException()
            } else {
                throw AbortedException()
            }
        }
        HostingRobotProxy.waitForNextTurn()
        val shouldWait = battle.isLastRound && isWinner
        return ExecResults(
            ExecCommands(commands, false), status, readoutEvents(), readoutTeamMessages(), readoutBullets(), isHalt,
            shouldWait, false,
        )
    }

    // Created once per battle, as filling in the stack trace is costly.
    private var deathException: DeathException? = null

    private fun deathException() = deathException ?: DeathException().also { deathException = it }

    override fun waitForBattleEndImpl(newCommands: ExecCommands): ExecResults {
        if (!isHalt) {
            commands = ExecCommands(newCommands, true)
            HostingRobotProxy.waitForNextTurn()
        }
        val shouldWait = battle.isLastRound && !isWinner
        readoutTeamMessages()
        return ExecResults(
            ExecCommands(commands, false), status, readoutEvents(), emptyList(), readoutBullets(), isHalt, shouldWait,
            false,
        )
    }

    private fun validateCommands(newCommands: ExecCommands) {
        if (newCommands.maxTurnRate.isNaN()) {
            println("You cannot setMaxTurnRate to: " + newCommands.maxTurnRate)
        }
        newCommands.maxTurnRate = min(abs(newCommands.maxTurnRate), Rules.MAX_TURN_RATE_RADIANS)
        if (newCommands.maxVelocity.isNaN()) {
            println("You cannot setMaxVelocity to: " + newCommands.maxVelocity)
        }
        newCommands.maxVelocity = min(abs(newCommands.maxVelocity), Rules.MAX_VELOCITY)
    }

    private fun println(s: String) {
        proxy.println(s)
    }

    // The robot only reads what it gets, so empty lists are not created anew.

    private fun readoutEvents(): List<Event> {
        if (events.isEmpty()) return emptyList()
        val result = events
        events = EventQueue()
        return result
    }

    private fun readoutTeamMessages(): List<TeamMessage> = emptyList()

    private fun readoutBullets(): List<BulletStatus> {
        if (bulletUpdates.isEmpty()) return emptyList()
        val result = bulletUpdates
        bulletUpdates = ArrayList()
        return result
    }

    override fun setRunning(value: Boolean) {
        isRunning = value
    }

    override fun isRunning(): Boolean = isRunning

    override fun getBattleRandom(): Random = battle.random

    override fun nextRandomSeed(): Long = randomSeeds.nextLong()

    override fun punishCannotStart() {
        kill()
        statistics.setInactive()
    }

    // -------- battle side --------

    internal fun initializeRound(robots: List<RobotPeer>, setup: RobotSetup?) {
        var valid = false
        if (setup != null) {
            x = setup.x
            y = setup.y
            bodyHeading = setup.heading
            gunHeading = bodyHeading
            radarHeading = bodyHeading
            updateBoundingBox()
            valid = validSpot(robots)
        }
        if (!valid) {
            val random = battle.random
            val rules = battle.rules
            for (j in 0 until 1000) {
                val rndX = random.nextDouble()
                val rndY = random.nextDouble()
                x = WIDTH + rndX * (rules.width - 2 * WIDTH)
                y = HEIGHT + rndY * (rules.height - 2 * HEIGHT)
                bodyHeading = 2 * Math.PI * random.nextDouble()
                gunHeading = bodyHeading
                radarHeading = bodyHeading
                updateBoundingBox()
                if (validSpot(robots)) {
                    break
                }
            }
        }
        state = RobotState.ACTIVE
        isWinner = false
        velocity = 0.0
        energy = 100.0
        if (statics.isDroid) {
            energy += 20
        }
        gunHeat = 3.0
        isHalt = false
        isExecFinishedAndDisabled = false
        isEnergyDrained = false
        scan = false
        inCollision = false
        readoutEvents()
        readoutBullets()
        val newCommands = ExecCommands()
        newCommands.copyColors(commands)
        commands = newCommands
    }

    private fun validSpot(robots: List<RobotPeer>): Boolean {
        for (other in robots) {
            if (other !== this && boundingBox.intersects(other.boundingBox)) {
                return false
            }
        }
        return true
    }

    internal fun startRound() {
        statistics.reset()
        val newCommands = ExecCommands()
        newCommands.copyColors(commands)
        currentCommands = newCommands
        val others = battle.activeParticipants - (if (isAlive) 1 else 0)
        status = createStatus(newCommands, others)
        proxy.startRound(newCommands, status)
        // Robocode waits until the robot has started, i.e. waits for its first turn.
        proxy.resumeRobot()
    }

    internal fun wakeup() {
        proxy.resumeRobot()
    }

    private fun createStatus(c: ExecCommands, others: Int) = Hidden.createStatus(
        energy, x, y, bodyHeading, gunHeading, radarHeading, velocity,
        c.bodyTurnRemaining, c.radarTurnRemaining, c.gunTurnRemaining, c.distanceRemaining, gunHeat, others, 0,
        battle.roundNum, battle.numRounds, battle.time.toLong(),
    )

    internal fun performLoadCommands() {
        val c = commands
        currentCommands = c
        fireBullets(c.peekBullets())
        if (c.isScan) {
            scan = true
        }
        if (c.isMoved) {
            c.isMoved = false
        }
    }

    private fun fireBullets(bulletCommands: List<BulletCommand>) {
        var newBullet: BulletPeer? = null
        for (bulletCmd in bulletCommands) {
            if (bulletCmd.power.isNaN()) {
                println("SYSTEM: You cannot call fire(NaN)")
                continue
            }
            if (bulletCmd.isConsumed) {
                continue
            }
            if (gunHeat > 0 || energy == 0.0) {
                return
            }
            val firePower = min(energy, min(max(bulletCmd.power, Rules.MIN_BULLET_POWER), Rules.MAX_BULLET_POWER))
            updateEnergy(-firePower)
            gunHeat += Rules.getGunHeat(firePower)
            val heading = if (!turnedRadarWithGun || !bulletCmd.isFireAssistValid || statics.isAdvancedRobot) {
                gunHeading
            } else {
                bulletCmd.fireAssistAngle
            }
            newBullet = BulletPeer(this, battle, firePower, heading, x, y, bulletCmd.bulletId)
            bulletCmd.consume()
        }
        if (newBullet != null) {
            battle.bullets.add(newBullet)
        }
    }

    internal fun performMove(robots: List<RobotPeer>, zapEnergy: Double) {
        if (isDead) {
            return
        }
        state = RobotState.ACTIVE
        updateGunHeat()

        lastHeading = bodyHeading
        lastGunHeading = gunHeading
        lastRadarHeading = radarHeading
        val lastX = x
        val lastY = y

        if (!inCollision) {
            updateHeading()
        }
        updateGunHeading()
        updateRadarHeading()
        updateMovement()
        checkWallCollision()
        checkRobotCollision(robots)

        if (!scan) {
            scan = lastHeading != bodyHeading || lastGunHeading != gunHeading || lastRadarHeading != radarHeading ||
                lastX != x || lastY != y
        }
        if (isDead) {
            return
        }
        if (zapEnergy != 0.0) {
            zap(zapEnergy)
        }
    }

    internal fun performScan(robots: List<RobotPeer>) {
        if (isDead) {
            return
        }
        turnedRadarWithGun = false
        if (scan) {
            scan(lastRadarHeading, robots)
            turnedRadarWithGun = lastGunHeading == lastRadarHeading && gunHeading == radarHeading
            scan = false
        }
        currentCommands = null
        lastHeading = -1.0
        lastGunHeading = -1.0
        lastRadarHeading = -1.0
    }

    private fun checkRobotCollision(robots: List<RobotPeer>) {
        val cc = currentCommands!!
        inCollision = false
        for (otherRobot in robots) {
            if (!(otherRobot === this || otherRobot.isDead) && boundingBox.intersects(otherRobot.boundingBox)) {
                val angle = atan2(otherRobot.x - x, otherRobot.y - y)
                val movedx = velocity * sin(bodyHeading)
                val movedy = velocity * cos(bodyHeading)
                val bearing = Angles.normalRelativeAngle(angle - bodyHeading)
                if ((velocity > 0 && bearing > -PI / 2 && bearing < PI / 2) ||
                    (velocity < 0 && (bearing < -PI / 2 || bearing > PI / 2))
                ) {
                    inCollision = true
                    velocity = 0.0
                    cc.distanceRemaining = 0.0
                    x -= movedx
                    y -= movedy

                    statistics.scoreRammingDamage(otherRobot.index)
                    updateEnergy(-Rules.ROBOT_HIT_DAMAGE)
                    otherRobot.updateEnergy(-Rules.ROBOT_HIT_DAMAGE)

                    if (otherRobot.energy == 0.0) {
                        if (otherRobot.isAlive) {
                            otherRobot.kill()
                            statistics.scoreRammingKill(otherRobot.index)
                        }
                    }
                    addEvent(
                        HitRobotEvent(otherRobot.name, Angles.normalRelativeAngle(angle - bodyHeading), otherRobot.energy, true)
                    )
                    otherRobot.addEvent(
                        HitRobotEvent(name, Angles.normalRelativeAngle(PI + angle - otherRobot.bodyHeading), energy, false)
                    )
                }
            }
        }
        if (inCollision) {
            state = RobotState.HIT_ROBOT
        }
    }

    internal fun updateAfterCollision() {
        if (state == RobotState.HIT_ROBOT) {
            updateBoundingBox()
        }
    }

    private fun checkWallCollision() {
        val minX = HALF_WIDTH_OFFSET
        val minY = HALF_HEIGHT_OFFSET
        val maxX = battle.rules.width.toInt() - HALF_WIDTH_OFFSET
        val maxY = battle.rules.height.toInt() - HALF_HEIGHT_OFFSET

        var hitWall = false
        var adjustX = 0.0
        var adjustY = 0.0
        var angle = 0.0

        if (x < minX) {
            hitWall = true
            adjustX = minX - x
            angle = Angles.normalRelativeAngle(3 * PI / 2 - bodyHeading)
        } else if (x > maxX) {
            hitWall = true
            adjustX = maxX - x
            angle = Angles.normalRelativeAngle(PI / 2 - bodyHeading)
        }
        if (y < minY) {
            hitWall = true
            adjustY = minY - y
            angle = Angles.normalRelativeAngle(PI - bodyHeading)
        } else if (y > maxY) {
            hitWall = true
            adjustY = maxY - y
            angle = Angles.normalRelativeAngle(-bodyHeading)
        }

        if (hitWall) {
            addEvent(HitWallEvent(angle))
            if ((bodyHeading % (Math.PI / 2)) != 0.0) {
                val tanHeading = tan(bodyHeading)
                if (adjustX == 0.0) {
                    adjustX = adjustY * tanHeading
                } else if (adjustY == 0.0) {
                    adjustY = adjustX / tanHeading
                } else if (abs(adjustX / tanHeading) > abs(adjustY)) {
                    adjustY = adjustX / tanHeading
                } else if (abs(adjustY * tanHeading) > abs(adjustX)) {
                    adjustX = adjustY * tanHeading
                }
            }
            x += adjustX
            y += adjustY

            if (x < minX) {
                x = minX.toDouble()
            } else if (x > maxX) {
                x = maxX.toDouble()
            }
            if (y < minY) {
                y = minY.toDouble()
            } else if (y > maxY) {
                y = maxY.toDouble()
            }

            if (statics.isAdvancedRobot) {
                setEnergy(energy - Rules.getWallHitDamage(velocity), false)
            }
            updateBoundingBox()
            currentCommands!!.distanceRemaining = 0.0
            velocity = 0.0
            state = RobotState.HIT_WALL
        }
    }

    private fun updateBoundingBox() {
        boundingBox.setRect(x - HALF_WIDTH_OFFSET, y - HALF_HEIGHT_OFFSET, WIDTH.toDouble(), HEIGHT.toDouble())
    }

    internal fun addEvent(event: Event) {
        if (isRunning) {
            val queue = events
            if (queue.size > MAX_QUEUE_SIZE && !(event is DeathEvent || event is WinEvent || event is SkippedTurnEvent)) {
                println("Not adding to " + statics.shortName + "'s queue, exceeded " + MAX_QUEUE_SIZE + " events in queue.")
                queue.clear(battle.time.toLong() - MAX_EVENT_STACK)
            } else {
                queue.add(event)
            }
        }
    }

    internal fun addBulletStatus(bulletStatus: BulletStatus) {
        if (isAlive) {
            bulletUpdates.add(bulletStatus)
        }
    }

    private fun updateGunHeading() {
        val cc = currentCommands!!
        if (cc.gunTurnRemaining > 0) {
            if (cc.gunTurnRemaining < Rules.GUN_TURN_RATE_RADIANS) {
                gunHeading += cc.gunTurnRemaining
                radarHeading += cc.gunTurnRemaining
                if (cc.isAdjustRadarForGunTurn) {
                    cc.radarTurnRemaining = cc.radarTurnRemaining - cc.gunTurnRemaining
                }
                cc.gunTurnRemaining = 0.0
            } else {
                gunHeading += Rules.GUN_TURN_RATE_RADIANS
                radarHeading += Rules.GUN_TURN_RATE_RADIANS
                cc.gunTurnRemaining = cc.gunTurnRemaining - Rules.GUN_TURN_RATE_RADIANS
                if (cc.isAdjustRadarForGunTurn) {
                    cc.radarTurnRemaining = cc.radarTurnRemaining - Rules.GUN_TURN_RATE_RADIANS
                }
            }
        } else if (cc.gunTurnRemaining < 0) {
            if (cc.gunTurnRemaining > -Rules.GUN_TURN_RATE_RADIANS) {
                gunHeading += cc.gunTurnRemaining
                radarHeading += cc.gunTurnRemaining
                if (cc.isAdjustRadarForGunTurn) {
                    cc.radarTurnRemaining = cc.radarTurnRemaining - cc.gunTurnRemaining
                }
                cc.gunTurnRemaining = 0.0
            } else {
                gunHeading -= Rules.GUN_TURN_RATE_RADIANS
                radarHeading -= Rules.GUN_TURN_RATE_RADIANS
                cc.gunTurnRemaining = cc.gunTurnRemaining + Rules.GUN_TURN_RATE_RADIANS
                if (cc.isAdjustRadarForGunTurn) {
                    cc.radarTurnRemaining = cc.radarTurnRemaining + Rules.GUN_TURN_RATE_RADIANS
                }
            }
        }
        gunHeading = Angles.normalAbsoluteAngle(gunHeading)
    }

    private fun updateHeading() {
        val cc = currentCommands!!
        var normalizeHeading = true
        val turnRate = min(
            cc.maxTurnRate,
            (.4 + .6 * (1 - (abs(velocity) / Rules.MAX_VELOCITY))) * Rules.MAX_TURN_RATE_RADIANS
        )
        if (cc.bodyTurnRemaining > 0) {
            if (cc.bodyTurnRemaining < turnRate) {
                bodyHeading += cc.bodyTurnRemaining
                gunHeading += cc.bodyTurnRemaining
                radarHeading += cc.bodyTurnRemaining
                if (cc.isAdjustGunForBodyTurn) {
                    cc.gunTurnRemaining = cc.gunTurnRemaining - cc.bodyTurnRemaining
                }
                if (cc.isAdjustRadarForBodyTurn) {
                    cc.radarTurnRemaining = cc.radarTurnRemaining - cc.bodyTurnRemaining
                }
                cc.bodyTurnRemaining = 0.0
            } else {
                bodyHeading += turnRate
                gunHeading += turnRate
                radarHeading += turnRate
                cc.bodyTurnRemaining = cc.bodyTurnRemaining - turnRate
                if (cc.isAdjustGunForBodyTurn) {
                    cc.gunTurnRemaining = cc.gunTurnRemaining - turnRate
                }
                if (cc.isAdjustRadarForBodyTurn) {
                    cc.radarTurnRemaining = cc.radarTurnRemaining - turnRate
                }
            }
        } else if (cc.bodyTurnRemaining < 0) {
            if (cc.bodyTurnRemaining > -turnRate) {
                bodyHeading += cc.bodyTurnRemaining
                gunHeading += cc.bodyTurnRemaining
                radarHeading += cc.bodyTurnRemaining
                if (cc.isAdjustGunForBodyTurn) {
                    cc.gunTurnRemaining = cc.gunTurnRemaining - cc.bodyTurnRemaining
                }
                if (cc.isAdjustRadarForBodyTurn) {
                    cc.radarTurnRemaining = cc.radarTurnRemaining - cc.bodyTurnRemaining
                }
                cc.bodyTurnRemaining = 0.0
            } else {
                bodyHeading -= turnRate
                gunHeading -= turnRate
                radarHeading -= turnRate
                cc.bodyTurnRemaining = cc.bodyTurnRemaining + turnRate
                if (cc.isAdjustGunForBodyTurn) {
                    cc.gunTurnRemaining = cc.gunTurnRemaining + turnRate
                }
                if (cc.isAdjustRadarForBodyTurn) {
                    cc.radarTurnRemaining = cc.radarTurnRemaining + turnRate
                }
            }
        } else {
            normalizeHeading = false
        }

        if (normalizeHeading) {
            bodyHeading = if (cc.bodyTurnRemaining == 0.0) {
                Angles.normalNearAbsoluteAngle(bodyHeading)
            } else {
                Angles.normalAbsoluteAngle(bodyHeading)
            }
        }
    }

    private fun updateRadarHeading() {
        val cc = currentCommands!!
        if (cc.radarTurnRemaining > 0) {
            if (cc.radarTurnRemaining < Rules.RADAR_TURN_RATE_RADIANS) {
                radarHeading += cc.radarTurnRemaining
                cc.radarTurnRemaining = 0.0
            } else {
                radarHeading += Rules.RADAR_TURN_RATE_RADIANS
                cc.radarTurnRemaining = cc.radarTurnRemaining - Rules.RADAR_TURN_RATE_RADIANS
            }
        } else if (cc.radarTurnRemaining < 0) {
            if (cc.radarTurnRemaining > -Rules.RADAR_TURN_RATE_RADIANS) {
                radarHeading += cc.radarTurnRemaining
                cc.radarTurnRemaining = 0.0
            } else {
                radarHeading -= Rules.RADAR_TURN_RATE_RADIANS
                cc.radarTurnRemaining = cc.radarTurnRemaining + Rules.RADAR_TURN_RATE_RADIANS
            }
        }
        radarHeading = Angles.normalAbsoluteAngle(radarHeading)
    }

    private fun updateMovement() {
        val cc = currentCommands!!
        var distance = cc.distanceRemaining
        if (distance.isNaN()) {
            distance = 0.0
        }
        velocity = getNewVelocity(velocity, distance)

        if (Angles.isNear(velocity, 0.0) && isOverDriving) {
            cc.distanceRemaining = 0.0
            distance = 0.0
            isOverDriving = false
        }
        if (Math.signum(distance * velocity) != -1.0) {
            isOverDriving = getDistanceTraveledUntilStop(velocity) > abs(distance)
        }
        cc.distanceRemaining = distance - velocity

        if (velocity != 0.0) {
            x += velocity * sin(bodyHeading)
            y += velocity * cos(bodyHeading)
            updateBoundingBox()
        }
    }

    private fun getDistanceTraveledUntilStop(velocity: Double): Double {
        var distance = 0.0
        var v = abs(velocity)
        while (v > 0) {
            v = getNewVelocity(v, 0.0)
            distance += v
        }
        return distance
    }

    private fun getNewVelocity(velocity: Double, distance: Double): Double {
        if (distance < 0) {
            return -getNewVelocity(-velocity, -distance)
        }
        val maxVelocity = currentCommands!!.maxVelocity
        val goalVel = if (distance == Double.POSITIVE_INFINITY) {
            maxVelocity
        } else {
            min(getMaxVelocity(distance), maxVelocity)
        }
        if (velocity >= 0) {
            return max(velocity - Rules.DECELERATION, min(goalVel, velocity + Rules.ACCELERATION))
        }
        return max(velocity - Rules.ACCELERATION, min(goalVel, velocity + maxDecel(-velocity)))
    }

    private fun updateGunHeat() {
        gunHeat -= battle.rules.gunCoolingRate
        if (gunHeat < 0) {
            gunHeat = 0.0
        }
    }

    private fun scan(lastRadarHeading: Double, robots: List<RobotPeer>) {
        if (statics.isDroid) {
            return
        }
        var startAngle = lastRadarHeading
        var scanRadians = radarHeading - startAngle

        if (scanRadians < -PI) {
            scanRadians += 2 * PI
        } else if (scanRadians > PI) {
            scanRadians -= 2 * PI
        }

        startAngle -= PI / 2
        startAngle = Angles.normalAbsoluteAngle(startAngle)

        val r = Rules.RADAR_SCAN_RADIUS
        scanArc.setArc(x - r, y - r, 2 * r, 2 * r, 180.0 * startAngle / PI, 180.0 * scanRadians / PI, Arc2D.PIE)

        for (otherRobot in robots) {
            if (!(otherRobot === this || otherRobot.isDead) && intersects(scanArc, otherRobot.boundingBox)) {
                val dx = otherRobot.x - x
                val dy = otherRobot.y - y
                val angle = atan2(dx, dy)
                val dist = Math.hypot(dx, dy)
                addEvent(
                    ScannedRobotEvent(
                        otherRobot.name, otherRobot.energy, Angles.normalRelativeAngle(angle - bodyHeading), dist,
                        otherRobot.bodyHeading, otherRobot.velocity, otherRobot.statics.isSentryRobot,
                    )
                )
            }
        }
    }

    private fun intersects(arc: Arc2D, rect: Rectangle2D): Boolean {
        val start = arc.startPoint
        return rect.intersectsLine(arc.centerX, arc.centerY, start.x, start.y) || arc.intersects(rect)
    }

    private fun zap(zapAmount: Double) {
        if (energy == 0.0) {
            kill()
            return
        }
        energy -= abs(zapAmount)
        if (energy < .1) {
            energy = 0.0
            val cc = currentCommands!!
            cc.distanceRemaining = 0.0
            cc.bodyTurnRemaining = 0.0
        }
    }

    override fun drainEnergy() {
        setEnergy(0.0, true)
        isEnergyDrained = true
    }

    internal fun updateEnergy(delta: Double) {
        if ((!isExecFinishedAndDisabled && !isEnergyDrained) || delta < 0) {
            setEnergy(energy + delta, true)
        }
    }

    private fun setEnergy(newEnergy: Double, resetInactiveTurnCount: Boolean) {
        if (resetInactiveTurnCount && energy != newEnergy) {
            battle.resetInactiveTurnCount(energy - newEnergy)
        }
        energy = newEnergy
        if (energy < .01) {
            energy = 0.0
            commands.distanceRemaining = 0.0
            commands.bodyTurnRemaining = 0.0
        }
    }

    internal fun kill() {
        battle.resetInactiveTurnCount(10.0)
        if (isAlive) {
            addEvent(DeathEvent())
            battle.registerDeathRobot(this)
            battle.bullets.add(BulletPeer(this, battle, 1.0, 0.0, x, y, 0, isExplosion = true))
        }
        updateEnergy(-energy)
        state = RobotState.DEAD
    }

    internal val robotProxy: HostingRobotProxy get() = proxy

    internal fun publishStatus() {
        val others = battle.activeParticipants - (if (isDead) 0 else 1)
        status = createStatus(commands, others)
    }

    companion object {
        const val WIDTH = 36
        const val HEIGHT = 36
        private const val HALF_WIDTH_OFFSET = WIDTH / 2
        private const val HALF_HEIGHT_OFFSET = HEIGHT / 2
        private const val MAX_QUEUE_SIZE = 256
        private const val MAX_EVENT_STACK = 2

        private fun shortName(name: String): String = name.substring(name.lastIndexOf('.', name.indexOf(' ').let { if (it < 0) name.length else it }) + 1)

        private fun getMaxVelocity(distance: Double): Double {
            val decelTime = max(1.0, Math.ceil((Math.sqrt((4 * 2 / Rules.DECELERATION) * distance + 1) - 1) / 2))
            if (decelTime == Double.POSITIVE_INFINITY) {
                return Rules.MAX_VELOCITY
            }
            val decelDist = (decelTime / 2.0) * (decelTime - 1) * Rules.DECELERATION
            return ((decelTime - 1) * Rules.DECELERATION) + ((distance - decelDist) / decelTime)
        }

        private fun maxDecel(speed: Double): Double {
            val decelTime = speed / Rules.DECELERATION
            val accelTime = (1 - decelTime)
            return min(1.0, decelTime) * Rules.DECELERATION + max(0.0, accelTime) * Rules.ACCELERATION
        }
    }
}
