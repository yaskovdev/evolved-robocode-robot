package evolved.brain;

/**
 * Instruction set. Binary operations use both operands, unary operations and actions use only operand {@code b}
 * (which may be a constant). Actions are direct calls of the Robocode {@code AdvancedRobot} setters.
 */
public final class Op {

    public static final int ADD = 0;
    public static final int SUB = 1;
    public static final int MUL = 2;
    public static final int DIV = 3;
    public static final int MIN = 4;
    public static final int MAX = 5;
    public static final int ATAN2 = 6;
    public static final int MOV = 7;
    public static final int ABS = 8;
    public static final int NEG = 9;
    public static final int SIN = 10;
    public static final int COS = 11;
    public static final int SQRT = 12;
    public static final int NORMAL_ANGLE = 13;
    /** Reads the long-term memory: {@code dst = long[index(b)]}, see {@link Brain#index}. */
    public static final int LOAD = 14;
    /** Skips the next instruction unless {@code a < b}. */
    public static final int IF_LESS = 15;
    /** If {@code a < b}, jumps back by {@code dst + 1} instructions, while the budget of {@link Brain#STEPS} lasts. */
    public static final int BACK_IF_LESS = 16;
    /** Writes the long-term memory: {@code long[index(b)] = a}. */
    public static final int STORE = 17;
    public static final int AHEAD = 18;
    public static final int TURN_BODY = 19;
    public static final int TURN_GUN = 20;
    public static final int TURN_RADAR = 21;
    public static final int MAX_VELOCITY = 22;
    public static final int MAX_TURN_RATE = 23;
    public static final int FIRE = 24;
    public static final int ADJUST_GUN_FOR_ROBOT_TURN = 25;
    public static final int ADJUST_RADAR_FOR_GUN_TURN = 26;
    public static final int ADJUST_RADAR_FOR_ROBOT_TURN = 27;
    public static final int COUNT = 28;

    static final String[] NAMES = {
            "ADD", "SUB", "MUL", "DIV", "MIN", "MAX", "ATAN2", "MOV", "ABS", "NEG", "SIN", "COS", "SQRT",
            "NORMAL_ANGLE", "LOAD", "IF_LESS", "BACK_IF_LESS", "STORE", "AHEAD", "TURN_BODY", "TURN_GUN",
            "TURN_RADAR", "MAX_VELOCITY", "MAX_TURN_RATE", "FIRE", "ADJUST_GUN_FOR_ROBOT_TURN",
            "ADJUST_RADAR_FOR_GUN_TURN", "ADJUST_RADAR_FOR_ROBOT_TURN"
    };

    private Op() {
    }

    public static String name(int op) {
        return NAMES[op];
    }

    public static int byName(String name) {
        for (int i = 0; i < NAMES.length; i++) {
            if (NAMES[i].equals(name)) {
                return i;
            }
        }
        throw new IllegalArgumentException("Unknown op " + name);
    }

    /** True for operations that write to the destination register. */
    public static boolean writes(int op) {
        return op <= LOAD;
    }

    public static boolean isAction(int op) {
        return op > STORE;
    }
}
