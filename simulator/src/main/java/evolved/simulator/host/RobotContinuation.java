package evolved.simulator.host;

import jdk.internal.vm.Continuation;
import jdk.internal.vm.ContinuationScope;

/**
 * Runs the code of a robot as a one-shot delimited continuation of the JDK, on the thread of the battle. Where Robocode
 * blocks the thread of a robot until the next turn, the robot yields here, and the battle resumes it in the next turn.
 * This is what virtual threads are built on, but without a scheduler, so switching takes only some 100 ns.
 * <p>
 * Requires {@code --add-exports java.base/jdk.internal.vm=ALL-UNNAMED} at compile and run time.
 */
final class RobotContinuation {

	private static final ContinuationScope SCOPE = new ContinuationScope("robot");

	private final Continuation continuation;

	RobotContinuation(Runnable body) {
		continuation = new Continuation(SCOPE, body) {
			@Override
			protected void onPinned(Continuation.Pinned reason) {
				throw new PinnedError(reason);
			}
		};
	}

	/** Runs the robot until it yields or ends. */
	void run() {
		continuation.run();
	}

	boolean isDone() {
		return continuation.isDone();
	}

	/** Suspends the current robot until the battle resumes it. */
	static void yieldTurn() {
		Continuation.yield(SCOPE);
	}

	/**
	 * Thrown when a robot waits for the next turn where it cannot be suspended, e.g. inside a synchronized block or
	 * from a thread of its own. An error, so that robots catching exceptions do not keep trying.
	 */
	static final class PinnedError extends Error {
		PinnedError(Object reason) {
			super("The robot cannot wait for the next turn here (" + reason + "), e.g. in a synchronized block");
		}
	}
}
