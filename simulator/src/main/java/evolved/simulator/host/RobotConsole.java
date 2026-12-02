package evolved.simulator.host;

import java.io.OutputStream;
import java.io.PrintStream;

/**
 * Where the output of robots goes: their {@code out} stream, and {@code System.out} and {@code System.err}, which the
 * class loader of robots redirects here. It is discarded, unless the system property {@code simulator.robotOutput} is
 * set, for debugging.
 */
public final class RobotConsole {

	private static final boolean ENABLED = System.getProperty("simulator.robotOutput") != null;

	private static final PrintStream DISCARD = new PrintStream(OutputStream.nullOutputStream()) {
		// Avoids formatting what is discarded anyway.
		@Override
		public void print(String s) {
		}

		@Override
		public void println(String s) {
		}

		@Override
		public void print(Object obj) {
		}

		@Override
		public void println(Object x) {
		}

		@Override
		public PrintStream printf(String format, Object... args) {
			return this;
		}
	};

	/** Replaces {@code System.out} in robots. */
	public static final PrintStream out = ENABLED ? System.out : DISCARD;

	/** Replaces {@code System.err} in robots. */
	public static final PrintStream err = ENABLED ? System.err : DISCARD;

	private RobotConsole() {
	}
}
