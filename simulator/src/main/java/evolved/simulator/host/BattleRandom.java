package evolved.simulator.host;

import java.util.Random;

/**
 * A {@link Random} that gives the same numbers as {@code java.util.Random}, which Robocode uses, but is faster, as it
 * is not thread-safe: a battle and its robots run on one thread.
 */
public final class BattleRandom extends Random {

	private static final long MULTIPLIER = 0x5DEECE66DL;
	private static final long ADDEND = 0xBL;
	private static final long MASK = (1L << 48) - 1;

	private long state;

	public BattleRandom(long seed) {
		super(seed);
		state = (seed ^ MULTIPLIER) & MASK;
	}

	@Override
	public synchronized void setSeed(long seed) {
		super.setSeed(seed);
		state = (seed ^ MULTIPLIER) & MASK;
	}

	@Override
	protected int next(int bits) {
		state = (state * MULTIPLIER + ADDEND) & MASK;
		return (int) (state >>> (48 - bits));
	}
}
