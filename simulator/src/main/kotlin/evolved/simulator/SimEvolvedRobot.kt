package evolved.simulator

import evolved.brain.Actuators
import evolved.brain.Brain
import evolved.brain.Genome

/**
 * The evolved robot inside the simulator. Must behave exactly like `robot/src/main/java/evolved/EvolvedRobot.java`,
 * which runs the same [Brain] in real Robocode.
 */
class SimEvolvedRobot(genome: Genome) : AdvancedRobot() {

    private val brain = Brain(genome)
    private val act = object : Actuators {
        override fun setAhead(distance: Double) = this@SimEvolvedRobot.setAhead(distance)
        override fun setTurnRightRadians(radians: Double) = this@SimEvolvedRobot.setTurnRightRadians(radians)
        override fun setTurnGunRightRadians(radians: Double) = this@SimEvolvedRobot.setTurnGunRightRadians(radians)
        override fun setTurnRadarRightRadians(radians: Double) = this@SimEvolvedRobot.setTurnRadarRightRadians(radians)
        override fun setMaxVelocity(velocity: Double) = this@SimEvolvedRobot.setMaxVelocity(velocity)
        override fun setMaxTurnRate(degrees: Double) = this@SimEvolvedRobot.setMaxTurnRate(degrees)
        override fun setFire(power: Double) {
            this@SimEvolvedRobot.setFire(power)
        }
        override fun setAdjustGunForRobotTurn(independent: Boolean) =
            this@SimEvolvedRobot.setAdjustGunForRobotTurn(independent)
        override fun setAdjustRadarForGunTurn(independent: Boolean) =
            this@SimEvolvedRobot.setAdjustRadarForGunTurn(independent)
        override fun setAdjustRadarForRobotTurn(independent: Boolean) =
            this@SimEvolvedRobot.setAdjustRadarForRobotTurn(independent)
    }

    override suspend fun run() {
        while (true) {
            updateStatus()
            brain.run(Brain.TICK, 0.0, 0.0, 0.0, 0.0, 0.0, act)
            execute()
        }
    }

    override suspend fun onScannedRobot(e: ScannedRobotEvent) {
        updateStatus()
        brain.run(Brain.SCANNED_ROBOT, e.bearingRadians, e.distance, e.headingRadians, e.velocity, e.energy, act)
    }

    override suspend fun onHitByBullet(e: HitByBulletEvent) {
        updateStatus()
        brain.run(Brain.HIT_BY_BULLET, e.bearingRadians, e.bullet.headingRadians, e.bullet.power, e.bullet.velocity, 0.0, act)
    }

    override suspend fun onHitRobot(e: HitRobotEvent) {
        updateStatus()
        brain.run(Brain.HIT_ROBOT, e.bearingRadians, e.energy, if (e.isMyFault) 1.0 else 0.0, 0.0, 0.0, act)
    }

    override suspend fun onHitWall(e: HitWallEvent) {
        updateStatus()
        brain.run(Brain.HIT_WALL, e.bearingRadians, 0.0, 0.0, 0.0, 0.0, act)
    }

    override suspend fun onBulletHit(e: BulletHitEvent) {
        updateStatus()
        brain.run(Brain.BULLET_HIT, e.energy, e.bullet.headingRadians, e.bullet.power, 0.0, 0.0, act)
    }

    override suspend fun onBulletMissed(e: BulletMissedEvent) {
        updateStatus()
        brain.run(Brain.BULLET_MISSED, e.bullet.headingRadians, e.bullet.power, 0.0, 0.0, 0.0, act)
    }

    override suspend fun onBulletHitBullet(e: BulletHitBulletEvent) {
        updateStatus()
        brain.run(
            Brain.BULLET_HIT_BULLET, e.bullet.headingRadians, e.bullet.power, e.hitBullet.headingRadians,
            e.hitBullet.power, 0.0, act,
        )
    }

    private fun updateStatus() {
        brain.status(
            x, y, headingRadians, gunHeadingRadians, radarHeadingRadians, velocity, energy, gunHeat,
            distanceRemaining, turnRemainingRadians, gunTurnRemainingRadians, radarTurnRemainingRadians,
            time.toDouble(), others.toDouble(), battleFieldWidth, battleFieldHeight,
        )
    }
}
