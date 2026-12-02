package evolved.brain;

import robocode.AdvancedRobot;
import robocode.BulletHitBulletEvent;
import robocode.BulletHitEvent;
import robocode.BulletMissedEvent;
import robocode.HitByBulletEvent;
import robocode.HitRobotEvent;
import robocode.HitWallEvent;
import robocode.ScannedRobotEvent;
import robocode.StatusEvent;

/**
 * A robot whose whole behaviour is an evolved {@link Genome}: a blank slate without any hand-written control loop.
 * {@link #run()} is not overridden, so Robocode itself executes the robot every turn, and the brain runs on the
 * {@link StatusEvent} of each turn (its TICK program) and on the other events. The same class runs in Robocode and in
 * the simulator.
 */
public class BrainRobot extends AdvancedRobot implements Actuators {

    private final Brain brain;

    /**
     * @param longTerm the long-term memory of the brain, {@link Brain#LONG_TERM} cells. Robocode creates the robot anew
     *                 every round, so it has to be the same array for all the rounds of a battle (e.g. a static field).
     */
    public BrainRobot(Genome genome, double[] longTerm) {
        brain = new Brain(genome, longTerm);
    }

    @Override
    public void onStatus(StatusEvent e) {
        updateStatus();
        brain.run(Brain.TICK, 0, 0, 0, 0, 0, this);
    }

    @Override
    public void onScannedRobot(ScannedRobotEvent e) {
        updateStatus();
        brain.run(Brain.SCANNED_ROBOT, e.getBearingRadians(), e.getDistance(), e.getHeadingRadians(), e.getVelocity(),
                e.getEnergy(), this);
    }

    @Override
    public void onHitByBullet(HitByBulletEvent e) {
        updateStatus();
        brain.run(Brain.HIT_BY_BULLET, e.getBearingRadians(), e.getBullet().getHeadingRadians(),
                e.getBullet().getPower(), e.getBullet().getVelocity(), 0, this);
    }

    @Override
    public void onHitRobot(HitRobotEvent e) {
        updateStatus();
        brain.run(Brain.HIT_ROBOT, e.getBearingRadians(), e.getEnergy(), e.isMyFault() ? 1 : 0, 0, 0, this);
    }

    @Override
    public void onHitWall(HitWallEvent e) {
        updateStatus();
        brain.run(Brain.HIT_WALL, e.getBearingRadians(), 0, 0, 0, 0, this);
    }

    @Override
    public void onBulletHit(BulletHitEvent e) {
        updateStatus();
        brain.run(Brain.BULLET_HIT, e.getEnergy(), e.getBullet().getHeadingRadians(), e.getBullet().getPower(), 0, 0,
                this);
    }

    @Override
    public void onBulletMissed(BulletMissedEvent e) {
        updateStatus();
        brain.run(Brain.BULLET_MISSED, e.getBullet().getHeadingRadians(), e.getBullet().getPower(), 0, 0, 0, this);
    }

    @Override
    public void onBulletHitBullet(BulletHitBulletEvent e) {
        updateStatus();
        brain.run(Brain.BULLET_HIT_BULLET, e.getBullet().getHeadingRadians(), e.getBullet().getPower(),
                e.getHitBullet().getHeadingRadians(), e.getHitBullet().getPower(), 0, this);
    }

    private void updateStatus() {
        brain.status(getX(), getY(), getHeadingRadians(), getGunHeadingRadians(), getRadarHeadingRadians(),
                getVelocity(), getEnergy(), getGunHeat(), getDistanceRemaining(), getTurnRemainingRadians(),
                getGunTurnRemainingRadians(), getRadarTurnRemainingRadians(), getTime(), getOthers(),
                getBattleFieldWidth(), getBattleFieldHeight());
    }
}
