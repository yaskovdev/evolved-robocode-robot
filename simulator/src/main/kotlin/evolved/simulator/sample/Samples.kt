// Ports of sample robots from Robocode (https://github.com/robo-code/robocode), Eclipse Public License 1.0.
package evolved.simulator.sample

import evolved.simulator.AdvancedRobot
import evolved.simulator.Angles
import evolved.simulator.HitRobotEvent
import evolved.simulator.Robot
import evolved.simulator.ScannedRobotEvent
import evolved.simulator.WinEvent

/** Port of `sample.SittingDuck`: it does nothing (the original only counts battles in a data file). */
class SittingDuck : AdvancedRobot()

/** Port of `sample.Tracker`. */
class Tracker : Robot() {
    private var count = 0
    private var gunTurnAmt = 0.0
    private var trackName: String? = null

    override suspend fun run() {
        trackName = null
        setAdjustGunForRobotTurn(true)
        gunTurnAmt = 10.0
        while (true) {
            turnGunRight(gunTurnAmt)
            count++
            if (count > 2) {
                gunTurnAmt = -10.0
            }
            if (count > 5) {
                gunTurnAmt = 10.0
            }
            if (count > 11) {
                trackName = null
            }
        }
    }

    override suspend fun onScannedRobot(e: ScannedRobotEvent) {
        if (trackName != null && e.name != trackName) {
            return
        }
        if (trackName == null) {
            trackName = e.name
        }
        count = 0
        if (e.distance > 150) {
            gunTurnAmt = Angles.normalRelativeAngleDegrees(e.bearing + (heading - radarHeading))
            turnGunRight(gunTurnAmt)
            turnRight(e.bearing)
            ahead(e.distance - 140)
            return
        }

        gunTurnAmt = Angles.normalRelativeAngleDegrees(e.bearing + (heading - radarHeading))
        turnGunRight(gunTurnAmt)
        fire(3.0)

        if (e.distance < 100) {
            if (e.bearing > -90 && e.bearing <= 90) {
                back(40.0)
            } else {
                ahead(40.0)
            }
        }
        scan()
    }

    override suspend fun onHitRobot(e: HitRobotEvent) {
        trackName = e.name
        gunTurnAmt = Angles.normalRelativeAngleDegrees(e.bearing + (heading - radarHeading))
        turnGunRight(gunTurnAmt)
        fire(3.0)
        back(50.0)
    }

    override suspend fun onWin(e: WinEvent) {
        repeat(50) {
            turnRight(30.0)
            turnLeft(30.0)
        }
    }
}
