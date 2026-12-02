package evolved.simulator.host;

import java.util.Random;

/**
 * Random numbers for robots, to which the class loader of robots redirects their calls, so that battles are
 * deterministic.
 * <ul>
 * <li>{@code Math.random()} and {@code StrictMath.random()} draw from the random number generator of the battle, as
 * in Robocode 1.12, which rewrites these calls the same way, and which seeds that generator with the system property
 * {@code RANDOMSEED}. Hence, robots using them behave exactly as in Robocode.</li>
 * <li>{@code robocode.util.Utils.getRandom()} returns the generator of the battle too, as in Robocode.</li>
 * <li>{@code new java.util.Random()} gets a seed from a generator of the robot, which depends on the seed of the battle
 * and the index of the robot. Robocode does not make these deterministic.</li>
 * </ul>
 */
public final class RobotRandom {

	private static final ThreadLocal<HostingRobotProxy> CURRENT = new ThreadLocal<>();

	private RobotRandom() {
	}

	/** Replaces {@code Math.random()} and {@code StrictMath.random()}. */
	public static double random() {
		HostingRobotProxy robot = CURRENT.get();
		return robot == null ? Math.random() : robot.peer.getBattleRandom().nextDouble();
	}

	/** Replaces {@code robocode.util.Utils.getRandom()}. */
	public static Random getRandom() {
		HostingRobotProxy robot = CURRENT.get();
		return robot == null ? new Random() : robot.peer.getBattleRandom();
	}

	/** The seed for {@code new java.util.Random()}. */
	public static long nextSeed() {
		HostingRobotProxy robot = CURRENT.get();
		return robot == null ? new Random().nextLong() : robot.peer.nextRandomSeed();
	}

	static HostingRobotProxy enter(HostingRobotProxy robot) {
		HostingRobotProxy previous = CURRENT.get();
		CURRENT.set(robot);
		return previous;
	}

	static void exit(HostingRobotProxy previous) {
		CURRENT.set(previous);
	}

	static boolean isRobotRunning() {
		return CURRENT.get() != null;
	}
}
