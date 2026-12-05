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
        layer(weights, 0, in, INPUTS, h, hidden);
        layer(weights, (INPUTS + 1) * hidden, h, hidden, out, OUTPUTS);
    }

    /**
     * Computes {@code out[j] = tanh(w[j0] + w[j0 + 1] * in[0] + ...)}, with {@code j0 = offset + j * (n + 1)}, adding up
     * the terms of each unit in this order, but four units at a time: a single chain of additions waits for each of
     * them, while four independent chains keep the processor busy.
     */
    private static void layer(double[] w, int offset, double[] in, int n, double[] out, int units) {
        final int row = n + 1;
        int j = 0;
        for (; j + 3 < units; j += 4) {
            final int k0 = offset + j * row;
            final int k1 = k0 + row;
            final int k2 = k1 + row;
            final int k3 = k2 + row;
            double s0 = w[k0];
            double s1 = w[k1];
            double s2 = w[k2];
            double s3 = w[k3];
            for (int i = 1; i <= n; i++) {
                final double x = in[i - 1];
                s0 += w[k0 + i] * x;
                s1 += w[k1 + i] * x;
                s2 += w[k2 + i] * x;
                s3 += w[k3 + i] * x;
            }
            out[j] = tanh(s0);
            out[j + 1] = tanh(s1);
            out[j + 2] = tanh(s2);
            out[j + 3] = tanh(s3);
        }
        for (; j < units; j++) {
            final int k = offset + j * row;
            double sum = w[k];
            for (int i = 1; i <= n; i++) {
                sum += w[k + i] * in[i - 1];
            }
            out[j] = tanh(sum);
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
