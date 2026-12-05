package evolved.brain;

/**
 * An evolved neural network: one hidden layer of {@code tanh} units, with {@link #MEMORY} outputs fed back as inputs on
 * the next turn (an Elman-style memory). The weights are all the network has: the evolution finds them. Has a lossless
 * text form.
 */
public final class Network {

    private static final String HEADER = "evolved-network 1";

    /** The sensors of {@link NetworkRobot}. */
    public static final int SENSORS = 30;
    /** The actuators of {@link NetworkRobot}. */
    public static final int ACTIONS = 9;
    /** Outputs that come back as inputs on the next turn. */
    public static final int MEMORY = 4;
    public static final int INPUTS = SENSORS + MEMORY;
    public static final int OUTPUTS = ACTIONS + MEMORY;

    public final int hidden;
    /** Input to hidden (with bias), then hidden to output (with bias), row by row. */
    public final double[] weights;

    public Network(int hidden, double[] weights) {
        if (weights.length != weightCount(hidden)) {
            throw new IllegalArgumentException("Expected " + weightCount(hidden) + " weights");
        }
        this.hidden = hidden;
        this.weights = weights;
    }

    public static int weightCount(int hidden) {
        return (INPUTS + 1) * hidden + (hidden + 1) * OUTPUTS;
    }

    /** Computes {@code out} from {@code in}, both in [-1, 1]; {@code h} is scratch space of {@link #hidden} values. */
    public void forward(double[] in, double[] h, double[] out) {
        final double[] w = weights;
        int k = 0;
        for (int j = 0; j < hidden; j++) {
            double sum = w[k++];
            for (int i = 0; i < INPUTS; i++) {
                sum += w[k++] * in[i];
            }
            h[j] = tanh(sum);
        }
        for (int o = 0; o < OUTPUTS; o++) {
            double sum = w[k++];
            for (int j = 0; j < hidden; j++) {
                sum += w[k++] * h[j];
            }
            out[o] = tanh(sum);
        }
    }

    private static final double LN2_HI = 6.93147180369123816490e-01;
    private static final double LN2_LO = 1.90821492927058770002e-10;
    private static final double INV_LN2 = 1.44269504088896338700e+00;

    /**
     * {@code tanh} within 4e-16 of {@link Math#tanh}, but about 1.7 times faster: {@code Math.tanh} is plain Java code
     * in recent JDKs, and it takes a fifth of the time of the evolution. Only arithmetic, so the same on every JVM.
     */
    public static double tanh(double x) {
        final double y = -2 * Math.abs(x);
        if (y < -40) {
            return x < 0 ? -1 : 1;
        }
        // e^y = 2^k e^r with |r| <= ln(2) / 2, where the Taylor series of degree 12 is exact to the last bit or so.
        final long k = Math.round(y * INV_LN2);
        final double r = (y - k * LN2_HI) - k * LN2_LO;
        final double p = 1 + r * (1 + r * (1.0 / 2 + r * (1.0 / 6 + r * (1.0 / 24 + r * (1.0 / 120 + r * (1.0 / 720
                + r * (1.0 / 5040 + r * (1.0 / 40320 + r * (1.0 / 362880 + r * (1.0 / 3628800 + r * (1.0 / 39916800
                + r * (1.0 / 479001600))))))))))));
        final double e = p * Double.longBitsToDouble((k + 1023) << 52);
        final double t = (1 - e) / (1 + e);
        return x < 0 ? -t : t;
    }

    public String format() {
        final StringBuilder sb = new StringBuilder(HEADER).append('\n');
        sb.append("hidden ").append(hidden).append('\n');
        for (int i = 0; i < weights.length; i++) {
            sb.append(weights[i]).append(i % 10 == 9 || i == weights.length - 1 ? '\n' : ' ');
        }
        return sb.toString();
    }

    public static boolean isNetwork(String text) {
        return text.trim().startsWith(HEADER);
    }

    public static Network parse(String text) {
        final String[] lines = text.trim().split("\\r?\\n");
        if (!lines[0].trim().equals(HEADER)) {
            throw new IllegalArgumentException("Not a network");
        }
        final String[] header = lines[1].trim().split(" ");
        if (!header[0].equals("hidden")) {
            throw new IllegalArgumentException("Expected the number of hidden units");
        }
        final int hidden = Integer.parseInt(header[1]);
        final double[] weights = new double[weightCount(hidden)];
        int k = 0;
        for (int l = 2; l < lines.length; l++) {
            for (String value : lines[l].trim().split(" +")) {
                if (!value.isEmpty()) {
                    weights[k++] = Double.parseDouble(value);
                }
            }
        }
        if (k != weights.length) {
            throw new IllegalArgumentException("Expected " + weights.length + " weights, got " + k);
        }
        return new Network(hidden, weights);
    }
}
