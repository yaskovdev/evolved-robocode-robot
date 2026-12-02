package evolved.simulator.host;

import robocode.robotinterfaces.IBasicRobot;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.concurrent.Callable;

/** A robot class, loaded for one battle, and how to create a robot of it for each round. */
public final class RobotClass {

	private final Class<? extends IBasicRobot> type;
	private final Callable<? extends IBasicRobot> factory;
	private final Method reinitialization;
	private Runnable release = () -> {
	};

	public RobotClass(Class<? extends IBasicRobot> type, Callable<? extends IBasicRobot> factory) {
		this.type = type;
		this.factory = factory;
		Method check = null;
		try {
			check = type.getDeclaredMethod(RobotClassRewriter.CHECK);
		} catch (NoSuchMethodException e) {
			// The class has no static state.
		}
		this.reinitialization = check;
	}

	/** Loads a robot class that is created with its public constructor without parameters, as Robocode does. */
	public static RobotClass load(ClassLoader loader, String className) throws ClassNotFoundException {
		// Initialized when the battle starts, as in Robocode.
		Class<?> loaded = Class.forName(className, false, loader);
		if (!IBasicRobot.class.isAssignableFrom(loaded)) {
			throw new IllegalArgumentException(className + " is not a robot");
		}
		Class<? extends IBasicRobot> type = loaded.asSubclass(IBasicRobot.class);
		return new RobotClass(type, () -> {
			Constructor<? extends IBasicRobot> constructor = type.getConstructor();
			return constructor.newInstance();
		});
	}

	public Class<? extends IBasicRobot> getType() {
		return type;
	}

	/** Sets what to do when the battle is over, e.g. to give the class back for another battle. */
	public void onRelease(Runnable release) {
		this.release = release;
	}

	/** The battle is over, so the class is not used any more by it. */
	public void release() {
		release.run();
	}

	/** Initializes the class (runs the static initializers) for the battle. */
	void initialize() throws Throwable {
		Class.forName(type.getName(), true, type.getClassLoader());
		// A class used in an earlier battle is initialized again (see RobotClassRewriter).
		if (reinitialization != null) {
			try {
				reinitialization.invoke(null);
			} catch (InvocationTargetException e) {
				throw e.getCause();
			}
		}
	}

	IBasicRobot create() throws Exception {
		return factory.call();
	}
}
