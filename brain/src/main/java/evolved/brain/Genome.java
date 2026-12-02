package evolved.brain;

/** One program per callback context, see {@link Brain}. Has a lossless text form. */
public final class Genome {

    private static final String HEADER = "evolved-genome 1";

    public final Program[] programs;

    public Genome(Program[] programs) {
        if (programs.length != Brain.CONTEXTS) {
            throw new IllegalArgumentException("Expected " + Brain.CONTEXTS + " programs");
        }
        this.programs = programs;
    }

    public int size() {
        int size = 0;
        for (Program p : programs) {
            size += p.size();
        }
        return size;
    }

    public String format() {
        final StringBuilder sb = new StringBuilder(HEADER).append('\n');
        for (int c = 0; c < programs.length; c++) {
            final Program p = programs[c];
            sb.append("program ").append(c).append(' ').append(p.size()).append('\n');
            for (int i = 0; i < p.size(); i++) {
                final int base = i * Program.FIELDS;
                sb.append(Op.name(p.code[base])).append(' ')
                        .append(p.code[base + 1]).append(' ')
                        .append(p.code[base + 2]).append(' ')
                        .append(p.code[base + 3]).append(' ')
                        .append(p.constants[i]).append('\n');
            }
        }
        return sb.toString();
    }

    public static Genome parse(String text) {
        final String[] lines = text.trim().split("\\r?\\n");
        if (!lines[0].trim().equals(HEADER)) {
            throw new IllegalArgumentException("Not a genome");
        }
        final Program[] programs = new Program[Brain.CONTEXTS];
        int line = 1;
        for (int c = 0; c < Brain.CONTEXTS; c++) {
            final String[] header = lines[line++].trim().split(" ");
            if (!header[0].equals("program") || Integer.parseInt(header[1]) != c) {
                throw new IllegalArgumentException("Expected program " + c);
            }
            final int n = Integer.parseInt(header[2]);
            final int[] code = new int[n * Program.FIELDS];
            final double[] constants = new double[n];
            for (int i = 0; i < n; i++) {
                final String[] f = lines[line++].trim().split(" ");
                code[i * Program.FIELDS] = Op.byName(f[0]);
                code[i * Program.FIELDS + 1] = Integer.parseInt(f[1]);
                code[i * Program.FIELDS + 2] = Integer.parseInt(f[2]);
                code[i * Program.FIELDS + 3] = Integer.parseInt(f[3]);
                constants[i] = Double.parseDouble(f[4]);
            }
            programs[c] = new Program(code, constants);
        }
        return new Genome(programs);
    }

    /** Human-readable listing, for studying what the evolution has found. */
    public String describe() {
        final String[] contexts = {
                "run (every turn)", "onScannedRobot", "onHitByBullet", "onHitRobot", "onHitWall", "onBulletHit",
                "onBulletMissed", "onBulletHitBullet"
        };
        final String[][] events = {
                {},
                {"bearing", "distance", "heading", "velocity", "energy"},
                {"bearing", "bulletHeading", "bulletPower", "bulletVelocity"},
                {"bearing", "energy", "isMyFault"},
                {"bearing"},
                {"victimEnergy", "bulletHeading", "bulletPower"},
                {"bulletHeading", "bulletPower"},
                {"bulletHeading", "bulletPower", "hitBulletHeading", "hitBulletPower"},
        };
        final String[] status = {
                "x", "y", "heading", "gunHeading", "radarHeading", "velocity", "energy", "gunHeat",
                "distanceRemaining", "turnRemaining", "gunTurnRemaining", "radarTurnRemaining", "time", "others",
                "battleFieldWidth", "battleFieldHeight"
        };
        final StringBuilder sb = new StringBuilder();
        for (int c = 0; c < programs.length; c++) {
            final Program p = programs[c];
            sb.append(contexts[c]).append(":\n");
            for (int i = 0; i < p.size(); i++) {
                final int base = i * Program.FIELDS;
                final int op = p.code[base];
                final String a = source(p.code[base + 2], status, events[c], p.constants[i]);
                final String b = source(p.code[base + 3], status, events[c], p.constants[i]);
                final String text;
                if (op == Op.LOAD) {
                    text = "m" + p.code[base + 1] + " = long[" + b + "]";
                } else if (Op.writes(op)) {
                    text = "m" + p.code[base + 1] + " = " + Op.name(op).toLowerCase()
                            + "(" + (op <= Op.ATAN2 ? a + ", " : "") + b + ")";
                } else if (op == Op.IF_LESS) {
                    text = "if (" + a + " < " + b + ")";
                } else if (op == Op.BACK_IF_LESS) {
                    text = "if (" + a + " < " + b + ") go back " + (p.code[base + 1] + 1);
                } else if (op == Op.STORE) {
                    text = "long[" + b + "] = " + a;
                } else {
                    text = Op.name(op).toLowerCase() + "(" + b + ")";
                }
                sb.append("  ").append(text).append('\n');
            }
        }
        return sb.toString();
    }

    private static String source(int index, String[] status, String[] event, double constant) {
        if (index == Brain.CONSTANT) {
            return String.valueOf(constant);
        }
        if (index < Brain.MEMORY) {
            return "m" + index;
        }
        if (index < Brain.MEMORY + Brain.STATUS) {
            return status[index - Brain.MEMORY];
        }
        final int e = index - Brain.MEMORY - Brain.STATUS;
        return e < event.length ? "event." + event[e] : "0";
    }
}
