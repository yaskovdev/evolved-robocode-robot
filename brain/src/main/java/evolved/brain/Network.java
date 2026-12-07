package evolved.brain;

import java.util.Arrays;

/**
 * An evolved neural network: one hidden layer of {@code tanh} units, with {@link #memory} outputs fed back as inputs on
 * the next turn (an Elman-style memory). The weights are all the network has: the evolution finds them. Has a lossless
 * text form.
 * <p>
 * A {@link #plastic} network also learns while it fights, by a neuromodulated Hebbian rule (as in Soltoggio et al.,
 * 2008): every connection from the hidden layer to the outputs has a trace, and its weight is {@code w + alpha * trace},
 * with an evolved {@code alpha} for each connection. After each turn {@code trace += eta * m * post * pre}, kept within
 * [-1, 1], where {@code m} is a modulating unit on the hidden layer: the network itself decides when to learn. The
 * traces last for the whole battle, so the robot can adapt to the enemy round by round. With all {@code alpha} zero,
 * the network computes exactly what its fixed weights do.
 */
public final class Network {

    private static final String HEADER = "evolved-network 1";

    /** The sensors of {@link NetworkRobot}. */
    public static final int SENSORS = 30;
    /** The actuators of {@link NetworkRobot}. */
    public static final int ACTIONS = 9;
    /** The number of {@link #memory} units of a network whose text does not give it. */
    public static final int DEFAULT_MEMORY = 4;

    public final int hidden;
    public final boolean plastic;
    /** Outputs that come back as inputs on the next turn. */
    public final int memory;
    /**
     * Whether the network has a noise input: a fresh random number every turn, so that it can move unpredictably. It
     * comes right after the {@link #SENSORS}, before the memory.
     */
    public final boolean noise;
    public final int inputs;
    public final int outputs;
    /**
     * Input to hidden (with bias), then hidden to output (with bias), row by row; if {@link #plastic}, then the
     * {@code alpha} of each hidden to output weight, the modulating unit (with bias) and {@code eta}.
     */
    public final double[] weights;

    public Network(int hidden, double[] weights) {
        this(hidden, false, weights);
    }

    public Network(int hidden, boolean plastic, double[] weights) {
        this(hidden, plastic, DEFAULT_MEMORY, false, weights);
    }

    public Network(int hidden, boolean plastic, int memory, boolean noise, double[] weights) {
        if (weights.length != weightCount(hidden, plastic, memory, noise)) {
            throw new IllegalArgumentException("Expected " + weightCount(hidden, plastic, memory, noise) + " weights");
        }
        this.hidden = hidden;
        this.plastic = plastic;
        this.memory = memory;
        this.noise = noise;
        this.inputs = inputCount(memory, noise);
        this.outputs = ACTIONS + memory;
        this.weights = weights;
    }

    /** The same kind of network with other weights. */
    public Network withWeights(double[] weights) {
        return new Network(hidden, plastic, memory, noise, weights);
    }

    public static int weightCount(int hidden) {
        return weightCount(hidden, false);
    }

    public static int weightCount(int hidden, boolean plastic) {
        return weightCount(hidden, plastic, DEFAULT_MEMORY, false);
    }

    public static int weightCount(int hidden, boolean plastic, int memory, boolean noise) {
        final int outputs = ACTIONS + memory;
        final int fixed = (inputCount(memory, noise) + 1) * hidden + (hidden + 1) * outputs;
        return plastic ? fixed + (hidden + 1) * outputs + hidden + 2 : fixed;
    }

    private static int inputCount(int memory, boolean noise) {
        return SENSORS + (noise ? 1 : 0) + memory;
    }

    /** The number of Hebbian traces of a plastic network: one for each hidden to output weight. */
    public int traceCount() {
        return (hidden + 1) * outputs;
    }

    /** The weights of a plastic network that computes exactly what this one does, before it learns anything. */
    public Network toPlastic() {
        return resized(hidden, true, memory, noise);
    }

    /**
     * A network of the given shape that computes exactly what this one does: the units and inputs it adds start with
     * zero weights (a new hidden unit then outputs 0, a new memory unit always remembers 0, and nothing listens to
     * either), so an evolution can go on from this network and try the new parts. Hidden and memory units can only be
     * added, not removed.
     */
    public Network resized(int hidden, boolean plastic, int memory, boolean noise) {
        if (hidden < this.hidden || memory < this.memory || (this.plastic && !plastic) || (this.noise && !noise)) {
            throw new IllegalArgumentException("A network can only grow");
        }
        final Network to = new Network(hidden, plastic, memory, noise, new double[weightCount(hidden, plastic, memory, noise)]);
        final int[] input = new int[inputs];
        for (int i = 0; i < inputs; i++) {
            input[i] = i < SENSORS || (this.noise && i == SENSORS) ? i : i + (noise && !this.noise ? 1 : 0);
        }
        final double[] w = weights;
        final double[] v = to.weights;
        for (int j = 0; j < this.hidden; j++) {
            v[j * (to.inputs + 1)] = w[j * (inputs + 1)];
            for (int i = 0; i < inputs; i++) {
                v[j * (to.inputs + 1) + 1 + input[i]] = w[j * (inputs + 1) + 1 + i];
            }
        }
        // The hidden to output weights, then their alphas; the new memory outputs come after the old ones.
        for (int b = 0; b < (this.plastic ? 2 : 1); b++) {
            final int from = (inputs + 1) * this.hidden + b * traceCount();
            final int into = (to.inputs + 1) * hidden + b * to.traceCount();
            for (int o = 0; o < outputs; o++) {
                for (int i = 0; i <= this.hidden; i++) {
                    v[into + o * (hidden + 1) + i] = w[from + o * (this.hidden + 1) + i];
                }
            }
        }
        if (this.plastic) {
            final int from = (inputs + 1) * this.hidden + 2 * traceCount();
            final int into = (to.inputs + 1) * hidden + 2 * to.traceCount();
            for (int i = 0; i <= this.hidden; i++) {
                v[into + i] = w[from + i];
            }
            v[into + hidden + 1] = w[from + this.hidden + 1];
        }
        return to;
    }

    /** Computes {@code out} from {@code in}, both in [-1, 1]; {@code h} is scratch space of {@link #hidden} values. */
    public void forward(double[] in, double[] h, double[] out) {
        layer(weights, 0, in, inputs, h, hidden);
        layer(weights, (inputs + 1) * hidden, h, hidden, out, outputs);
    }

    /**
     * Like {@link #forward(double[], double[], double[])}, but for a plastic network: the output layer uses the
     * {@code trace} (of {@link #traceCount} values, all zero at the start of a battle), then learns. {@code effective} is
     * scratch space of {@link #traceCount} values.
     */
    public void forward(double[] in, double[] h, double[] out, double[] trace, double[] effective) {
        if (!plastic) {
            forward(in, h, out);
            return;
        }
        final double[] w = weights;
        final int n = traceCount();
        final int fixed = (inputs + 1) * hidden;
        final int alpha = fixed + n;
        layer(w, 0, in, inputs, h, hidden);
        for (int k = 0; k < n; k++) {
            effective[k] = w[fixed + k] + w[alpha + k] * trace[k];
        }
        layer(effective, 0, h, hidden, out, outputs);
        final int modulator = alpha + n;
        double sum = w[modulator];
        for (int i = 0; i < hidden; i++) {
            sum += w[modulator + 1 + i] * h[i];
        }
        final double rate = w[modulator + hidden + 1] * tanh(sum);
        if (rate == 0) {
            return;
        }
        final int row = hidden + 1;
        for (int o = 0; o < outputs; o++) {
            final double post = rate * out[o];
            final int k0 = o * row;
            trace[k0] = clamp(trace[k0] + post);
            for (int i = 0; i < hidden; i++) {
                trace[k0 + 1 + i] = clamp(trace[k0 + 1 + i] + post * h[i]);
            }
        }
    }

    private static double clamp(double value) {
        return value < -1 ? -1 : value > 1 ? 1 : value;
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
        sb.append("hidden ").append(hidden).append(plastic ? " plastic" : "");
        sb.append(memory != DEFAULT_MEMORY ? " memory " + memory : "").append(noise ? " noise\n" : "\n");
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
        boolean plastic = false;
        int memory = DEFAULT_MEMORY;
        boolean noise = false;
        for (int i = 2; i < header.length; i++) {
            if (header[i].equals("plastic")) {
                plastic = true;
            } else if (header[i].equals("noise")) {
                noise = true;
            } else if (header[i].equals("memory")) {
                memory = Integer.parseInt(header[++i]);
            } else {
                throw new IllegalArgumentException("Unknown " + header[i]);
            }
        }
        final double[] weights = new double[weightCount(hidden, plastic, memory, noise)];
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
        return new Network(hidden, plastic, memory, noise, weights);
    }
}
