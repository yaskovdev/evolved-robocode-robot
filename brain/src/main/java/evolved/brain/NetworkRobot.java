package evolved.brain;

import robocode.AdvancedRobot;
import robocode.BulletHitEvent;
import robocode.BulletMissedEvent;
import robocode.HitByBulletEvent;
import robocode.HitRobotEvent;
import robocode.HitWallEvent;
import robocode.ScannedRobotEvent;

/**
 * A robot whose whole behaviour is an evolved {@link Network}. Every turn, after Robocode has delivered the events of
 * the turn, the network gets the sensors and sets all the actuators.
 * <p>
 * The sensors are scaled to about [-1, 1] and expressed in the frames of the robot (angles relative to the body, gun and
 * radar; the velocity of the enemy across and along the line to it), which is perception, not behaviour: when to move,
 * where to aim, how far to lead, when and how hard to fire is up to the network. The last scan is remembered, and the
 * position of the enemy it gives is seen from where the robot is now.
 * <p>
 * A plastic network learns into its Hebbian traces, which belong to the battle, not to the robot: Robocode makes a new
 * robot every round.
 */
public class NetworkRobot extends AdvancedRobot {

    private final Network network;
    private final double[] in;
    private final double[] hidden;
    private final double[] out;
    private final double[] trace;
    private final double[] effective;

    private boolean scanned;
    private boolean everScanned;
    private long scanTime;
    private double enemyX;
    private double enemyY;
    private double enemyHeading;
    private double enemyVelocity;
    private double enemyEnergy;
    private double enemyEnergyDrop;
    private boolean hitByBullet;
    private double hitBearing;
    private boolean hitWall;
    private boolean hitRobot;
    private boolean bulletHit;
    private boolean bulletMissed;
    private boolean noiseSeeded;
    private long noiseState;

    public NetworkRobot(Network network) {
        this(network, new double[network.traceCount()]);
    }

    /** {@code trace}: the Hebbian traces of a plastic network, of {@link Network#traceCount} values, for the battle. */
    public NetworkRobot(Network network, double[] trace) {
        this.network = network;
        this.in = new double[network.inputs];
        this.hidden = new double[network.hidden];
        this.out = new double[network.outputs];
        this.trace = trace;
        this.effective = new double[network.traceCount()];
    }

    @Override
    public void run() {
        while (true) {
            think();
            execute();
        }
    }

    private void think() {
        final double pi = Math.PI;
        final double x = getX();
        final double y = getY();
        final double heading = getHeadingRadians();
        final double gunHeading = getGunHeadingRadians();
        final double radarHeading = getRadarHeadingRadians();
        final double[] in = this.in;
        in[0] = getVelocity() / 8;
        in[1] = getEnergy() / 100;
        in[2] = getGunHeat() / 3;
        in[3] = 2 * x / getBattleFieldWidth() - 1;
        in[4] = 2 * y / getBattleFieldHeight() - 1;
        in[5] = Math.sin(heading);
        in[6] = Math.cos(heading);
        in[7] = Brain.normalRelativeAngle(gunHeading - heading) / pi;
        in[8] = Brain.normalRelativeAngle(radarHeading - gunHeading) / pi;
        in[9] = Math.tanh(getDistanceRemaining() / 100);
        in[10] = clamp(getTurnRemainingRadians() / pi);
        in[11] = clamp(getGunTurnRemainingRadians() / pi);
        in[12] = clamp(getRadarTurnRemainingRadians() / pi);
        if (everScanned) {
            final double bearing = Math.atan2(enemyX - x, enemyY - y);
            final double across = enemyHeading - bearing;
            in[13] = scanned ? 1 : 0;
            in[14] = Math.min(getTime() - scanTime, 30) / 30.0;
            in[15] = Brain.normalRelativeAngle(bearing - gunHeading) / pi;
            in[16] = Brain.normalRelativeAngle(bearing - radarHeading) / pi;
            in[17] = Brain.normalRelativeAngle(bearing - heading) / pi;
            in[18] = clamp(Math.hypot(enemyX - x, enemyY - y) / 1000);
            in[19] = enemyVelocity / 8;
            in[20] = enemyVelocity * Math.sin(across) / 8;
            in[21] = enemyVelocity * Math.cos(across) / 8;
            in[22] = enemyEnergy / 100;
            in[23] = clamp(enemyEnergyDrop / 3);
        } else {
            for (int i = 13; i <= 23; i++) {
                in[i] = 0;
            }
            in[14] = 1;
        }
        in[24] = hitByBullet ? 1 : 0;
        in[25] = hitByBullet ? hitBearing / pi : 0;
        in[26] = hitWall ? 1 : 0;
        in[27] = hitRobot ? 1 : 0;
        in[28] = bulletHit ? 1 : 0;
        in[29] = bulletMissed ? 1 : 0;
        int memoryStart = Network.SENSORS;
        if (network.noise) {
            if (!noiseSeeded) {
                noiseSeeded = true;
                noiseState = Double.doubleToLongBits(x) * 31 + Double.doubleToLongBits(y) * 17 + Double.doubleToLongBits(heading)
                        + getRoundNum();
            }
            in[memoryStart++] = 2 * nextNoise() - 1;
        }
        System.arraycopy(out, Network.ACTIONS, in, memoryStart, network.memory);

        network.forward(in, hidden, out, trace, effective);

        setAhead(out[0] * 100);
        setTurnRightRadians(out[1] * pi);
        setTurnGunRightRadians(out[2] * pi);
        setTurnRadarRightRadians(out[3] * pi);
        setMaxVelocity((out[4] + 1) * 4);
        if (out[5] > 0) {
            setFire(out[5] * 3);
        }
        setAdjustGunForRobotTurn(out[6] > 0);
        setAdjustRadarForGunTurn(out[7] > 0);
        setAdjustRadarForRobotTurn(out[8] > 0);

        scanned = false;
        enemyEnergyDrop = 0;
        hitByBullet = false;
        hitWall = false;
        hitRobot = false;
        bulletHit = false;
        bulletMissed = false;
    }

    /**
     * A uniform random number in [0, 1) from SplitMix64, seeded on the first turn of each round from where the robot
     * starts, which is random in Robocode and in the simulator follows from the seed of the battle: the battles stay
     * reproducible, yet the enemy cannot predict the noise.
     */
    private double nextNoise() {
        long z = noiseState += 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        z ^= z >>> 31;
        return (z >>> 11) * 0x1.0p-53;
    }

    private static double clamp(double value) {
        return value < -1 ? -1 : value > 1 ? 1 : value;
    }

    @Override
    public void onScannedRobot(ScannedRobotEvent e) {
        final double bearing = getHeadingRadians() + e.getBearingRadians();
        if (everScanned) {
            enemyEnergyDrop = enemyEnergy - e.getEnergy();
        }
        scanned = true;
        everScanned = true;
        scanTime = getTime();
        enemyX = getX() + e.getDistance() * Math.sin(bearing);
        enemyY = getY() + e.getDistance() * Math.cos(bearing);
        enemyHeading = e.getHeadingRadians();
        enemyVelocity = e.getVelocity();
        enemyEnergy = e.getEnergy();
    }

    @Override
    public void onHitByBullet(HitByBulletEvent e) {
        hitByBullet = true;
        hitBearing = e.getBearingRadians();
    }

    @Override
    public void onHitWall(HitWallEvent e) {
        hitWall = true;
    }

    @Override
    public void onHitRobot(HitRobotEvent e) {
        hitRobot = true;
    }

    @Override
    public void onBulletHit(BulletHitEvent e) {
        bulletHit = true;
    }

    @Override
    public void onBulletMissed(BulletMissedEvent e) {
        bulletMissed = true;
    }
}
