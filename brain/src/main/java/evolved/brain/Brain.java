package evolved.brain;

/**
 * Executes an evolved {@link Genome}: a register machine with one program per Robocode callback.
 * <p>
 * Registers: {@link #MEMORY} persistent memory cells (the only writable ones), then the robot status as returned by the
 * Robocode getters, then the raw fields of the event being handled. Nothing is pre-processed: the evolution has to
 * discover by itself what the values mean and what to remember.
 */
public final class Brain {

    public static final int TICK = 0;
    public static final int SCANNED_ROBOT = 1;
    public static final int HIT_BY_BULLET = 2;
    public static final int HIT_ROBOT = 3;
    public static final int HIT_WALL = 4;
    public static final int BULLET_HIT = 5;
    public static final int BULLET_MISSED = 6;
    public static final int BULLET_HIT_BULLET = 7;
    public static final int CONTEXTS = 8;

    public static final int MEMORY = 16;
    public static final int STATUS = 16;
    public static final int EVENT = 5;
    public static final int SOURCES = MEMORY + STATUS + EVENT;
    /** Operand {@code b} equal to this value means "use the constant of the instruction". */
    public static final int CONSTANT = SOURCES;

    /** Size of the long-term memory, which {@link Op#LOAD} and {@link Op#STORE} address by a computed index. */
    public static final int LONG_TERM = 256;
    /** At most this many instructions run per callback once {@link Op#BACK_IF_LESS} has jumped back. */
    public static final int STEPS = 1024;

    private static final double LIMIT = 1e9;

    private final Genome genome;
    private final double[] r = new double[SOURCES];
    private final double[] longTerm;

    /**
     * @param longTerm the long-term memory of {@link #LONG_TERM} cells. The robot keeps it for a whole battle, while
     *                 the registers start from zero every round.
     */
    public Brain(Genome genome, double[] longTerm) {
        if (longTerm.length != LONG_TERM) {
            throw new IllegalArgumentException("Long-term memory must have " + LONG_TERM + " cells");
        }
        this.genome = genome;
        this.longTerm = longTerm;
    }

    /** Values of the Robocode getters, in radians where Robocode offers radians. */
    public void status(double x, double y, double heading, double gunHeading, double radarHeading, double velocity,
                       double energy, double gunHeat, double distanceRemaining, double turnRemaining,
                       double gunTurnRemaining, double radarTurnRemaining, double time, double others,
                       double battleFieldWidth, double battleFieldHeight) {
        final double[] r = this.r;
        int i = MEMORY;
        r[i++] = x;
        r[i++] = y;
        r[i++] = heading;
        r[i++] = gunHeading;
        r[i++] = radarHeading;
        r[i++] = velocity;
        r[i++] = energy;
        r[i++] = gunHeat;
        r[i++] = distanceRemaining;
        r[i++] = turnRemaining;
        r[i++] = gunTurnRemaining;
        r[i++] = radarTurnRemaining;
        r[i++] = time;
        r[i++] = others;
        r[i++] = battleFieldWidth;
        r[i] = battleFieldHeight;
    }

    public void run(int context, double e0, double e1, double e2, double e3, double e4, Actuators act) {
        final double[] r = this.r;
        int e = MEMORY + STATUS;
        r[e++] = e0;
        r[e++] = e1;
        r[e++] = e2;
        r[e++] = e3;
        r[e] = e4;

        final Program p = genome.programs[context];
        final int[] code = p.code;
        final double[] k = p.constants;
        final double[] mem = longTerm;
        final int n = k.length;
        int steps = 0;
        for (int i = 0; i < n; i++) {
            steps++;
            final int base = i * Program.FIELDS;
            final int op = code[base];
            final int b = code[base + 3];
            final double x = r[code[base + 2]];
            final double y = b == CONSTANT ? k[i] : r[b];
            final double v;
            switch (op) {
                case Op.ADD: v = x + y; break;
                case Op.SUB: v = x - y; break;
                case Op.MUL: v = x * y; break;
                case Op.DIV: v = Math.abs(y) < 1e-9 ? x : x / y; break;
                case Op.MIN: v = Math.min(x, y); break;
                case Op.MAX: v = Math.max(x, y); break;
                case Op.ATAN2: v = Math.atan2(x, y); break;
                case Op.MOV: v = y; break;
                case Op.ABS: v = Math.abs(y); break;
                case Op.NEG: v = -y; break;
                case Op.SIN: v = Math.sin(y); break;
                case Op.COS: v = Math.cos(y); break;
                case Op.SQRT: v = Math.sqrt(Math.abs(y)); break;
                case Op.NORMAL_ANGLE: v = normalRelativeAngle(y); break;
                case Op.LOAD: v = mem[index(y)]; break;
                case Op.IF_LESS:
                    if (!(x < y)) {
                        i++;
                    }
                    continue;
                case Op.BACK_IF_LESS:
                    if (x < y && steps < STEPS) {
                        i = Math.max(i - code[base + 1] - 1, 0) - 1;
                    }
                    continue;
                case Op.STORE: mem[index(y)] = x; continue;
                case Op.AHEAD: act.setAhead(y); continue;
                case Op.TURN_BODY: act.setTurnRightRadians(y); continue;
                case Op.TURN_GUN: act.setTurnGunRightRadians(y); continue;
                case Op.TURN_RADAR: act.setTurnRadarRightRadians(y); continue;
                case Op.MAX_VELOCITY: act.setMaxVelocity(y); continue;
                case Op.MAX_TURN_RATE: act.setMaxTurnRate(y); continue;
                case Op.FIRE: act.setFire(y); continue;
                case Op.ADJUST_GUN_FOR_ROBOT_TURN: act.setAdjustGunForRobotTurn(y > 0); continue;
                case Op.ADJUST_RADAR_FOR_GUN_TURN: act.setAdjustRadarForGunTurn(y > 0); continue;
                case Op.ADJUST_RADAR_FOR_ROBOT_TURN: act.setAdjustRadarForRobotTurn(y > 0); continue;
                default: throw new IllegalStateException("Unknown op " + op);
            }
            r[code[base + 1]] = v != v ? 0 : v > LIMIT ? LIMIT : v < -LIMIT ? -LIMIT : v;
        }
    }

    /** The cell of the long-term memory for a value: its integer part modulo {@link #LONG_TERM}. */
    static int index(double value) {
        return Math.floorMod((int) value, LONG_TERM);
    }

    /** Same as {@code robocode.util.Utils.normalRelativeAngle}. */
    static double normalRelativeAngle(double angle) {
        final double twoPi = 2 * Math.PI;
        return (angle %= twoPi) >= 0 ? (angle < Math.PI) ? angle : angle - twoPi
                : (angle >= -Math.PI) ? angle : angle + twoPi;
    }
}
