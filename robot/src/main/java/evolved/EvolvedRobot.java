package evolved;

import evolved.brain.Actuators;
import evolved.brain.Brain;
import evolved.brain.Genome;
import robocode.AdvancedRobot;
import robocode.BulletHitBulletEvent;
import robocode.BulletHitEvent;
import robocode.BulletMissedEvent;
import robocode.HitByBulletEvent;
import robocode.HitRobotEvent;
import robocode.HitWallEvent;
import robocode.ScannedRobotEvent;

/**
 * A robot whose whole behaviour is an evolved {@link Genome}. Must behave exactly like {@code SimEvolvedRobot} in the
 * simulator, which the genome has been evolved in.
 */
public class EvolvedRobot extends AdvancedRobot implements Actuators {

    private static final Genome GENOME = Genome.parse(EvolvedGenome.TEXT);

    private final Brain brain = new Brain(GENOME);

    @Override
    public void run() {
        while (true) {
            updateStatus();
            brain.run(Brain.TICK, 0, 0, 0, 0, 0, this);
            execute();
        }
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
