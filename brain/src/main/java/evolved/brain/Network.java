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
            h[j] = Math.tanh(sum);
        }
        for (int o = 0; o < OUTPUTS; o++) {
            double sum = w[k++];
            for (int j = 0; j < hidden; j++) {
                sum += w[k++] * h[j];
            }
            out[o] = Math.tanh(sum);
        }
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
