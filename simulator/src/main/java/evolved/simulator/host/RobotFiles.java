package evolved.simulator.host;

import net.sf.robocode.core.ContainerBase;
import net.sf.robocode.security.IThreadManagerBase;

import java.io.File;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.lang.reflect.Member;
import java.lang.reflect.Method;

/**
 * File access of robots. Robots get a data directory that does not exist, so that they find no data, and what they
 * write with {@code robocode.RobocodeFileOutputStream} is discarded. Hence, robots keep no data between battles, which
 * would make battles depend on each other.
 * <p>
 * {@code RobocodeFileOutputStream} asks the container of Robocode for its file streams, so a container is installed
 * for that, which passes on to the one of Robocode, if any, for all threads but the ones running simulated robots.
 */
final class RobotFiles {

	private static final File DATA_ROOT = new File(System.getProperty("java.io.tmpdir"), "evolved-simulator-no-robot-data");

	private RobotFiles() {
	}

	static File dataDirectory(String fullClassName) {
		return new File(DATA_ROOT, fullClassName);
	}

	static synchronized void installContainer() {
		if (!(ContainerBase.instance instanceof SimulatorContainer)) {
			ContainerBase.instance = new SimulatorContainer(ContainerBase.instance);
		}
	}

	private static final class SimulatorContainer extends ContainerBase {

		private final ContainerBase robocode;
		private final IThreadManagerBase threadManager = new ThreadManager();
		// Made accessible here, as the robot threads of Robocode may not do so.
		private final Method getBaseComponent;

		SimulatorContainer(ContainerBase robocode) {
			this.robocode = robocode;
			try {
				getBaseComponent = ContainerBase.class.getDeclaredMethod("getBaseComponent", Class.class);
				getBaseComponent.setAccessible(true);
			} catch (NoSuchMethodException e) {
				throw new IllegalStateException(e);
			}
		}

		@Override
		protected <T> T getBaseComponent(Class<T> type) {
			if (RobotRandom.isRobotRunning() && type == IThreadManagerBase.class) {
				return type.cast(threadManager);
			}
			if (robocode == null) {
				return null;
			}
			try {
				return type.cast(getBaseComponent.invoke(robocode, type));
			} catch (ReflectiveOperationException e) {
				throw new IllegalStateException(e);
			}
		}
	}

	private static final class ThreadManager implements IThreadManagerBase {

		@Override
		public boolean isSafeThread() {
			return false;
		}

		@Override
		public FileOutputStream createRobotFileStream(String fileName, boolean append) {
			return new DiscardingFileOutputStream();
		}

		@Override
		public void checkRobotFileWrite(File file) {
		}

		@Override
		public void checkRobotFileRead(File file) {
		}

		@Override
		public void denyRobotFileAccess(Object file, String action) {
			throw new SecurityException("Preventing " + action + " of " + file);
		}

		@Override
		public void checkRobotThreadStop(Thread thread) {
		}

		@Override
		public ClassLoader getRobotClassLoader() {
			return null;
		}

		@Override
		public void denyRobotSystemIn() {
			throw new SecurityException("Robots cannot read System.in");
		}

		@Override
		public boolean checkRobotReflection(Member member, boolean isWrite) {
			return true;
		}
	}

	private static final class DiscardingFileOutputStream extends FileOutputStream {

		DiscardingFileOutputStream() {
			super(new FileDescriptor());
		}

		@Override
		public void write(int b) {
		}

		@Override
		public void write(byte[] b) {
		}

		@Override
		public void write(byte[] b, int off, int len) {
		}

		@Override
		public void flush() {
		}

		@Override
		public void close() {
		}
	}
}
