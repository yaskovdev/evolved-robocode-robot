package evolved.brain;

/** A straight-line program. Instruction {@code i} is {@code code[4i..4i+3] = op, dst, a, b} and {@code constants[i]}. */
public final class Program {

    public static final int FIELDS = 4;

    public final int[] code;
    public final double[] constants;

    public Program(int[] code, double[] constants) {
        if (code.length != constants.length * FIELDS) {
            throw new IllegalArgumentException("Code and constants do not match");
        }
        for (int i = 0; i < constants.length; i++) {
            final int base = i * FIELDS;
            final int op = code[base];
            final int dst = code[base + 1];
            final int a = code[base + 2];
            final int b = code[base + 3];
            if (op < 0 || op >= Op.COUNT || dst < 0 || dst >= Brain.MEMORY || a < 0 || a >= Brain.SOURCES
                    || b < 0 || b > Brain.CONSTANT) {
                throw new IllegalArgumentException("Invalid instruction " + i);
            }
        }
        this.code = code;
        this.constants = constants;
    }

    public int size() {
        return constants.length;
    }
}
