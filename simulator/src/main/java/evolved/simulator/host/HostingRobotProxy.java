// Ported from Robocode (https://github.com/robo-code/robocode), Eclipse Public License 1.0.
package evolved.simulator.host;

import robocode.RobotStatus;
import robocode.exception.AbortedException;
import robocode.exception.DeathException;
import robocode.exception.DisabledException;
import robocode.exception.WinException;
import robocode.robotinterfaces.IBasicRobot;
import robocode.robotinterfaces.peer.IBasicRobotPeer;

import java.io.PrintStream;

/**
 * The robot side of a robot: runs the code of the robot, which uses this as its peer. Port of
 * {@code net.sf.robocode.host.proxies.HostingRobotProxy}, where the robot runs as a {@link RobotContinuation} on the
 * thread of the battle instead of on a thread of its own.
 *
 * @author Pavel Savara (original)
 */
public abstract class HostingRobotProxy {

	protected EventManager eventManager;

	private IBasicRobot robot;
	final IRobotPeer peer;
	private final RobotClass robotClass;

	protected final RobotStatics statics;
	protected final PrintStream out = RobotConsole.out;

	private RobotContinuation continuation;

	HostingRobotProxy(RobotClass robotClass, IRobotPeer peer, RobotStatics statics) {
		this.peer = peer;
		this.statics = statics;
		this.robotClass = robotClass;
	}

	/** Creates the proxy for the type of the robot, as {@code net.sf.robocode.host.JavaHost} does. */
	public static HostingRobotProxy create(RobotClass robotClass, IRobotPeer peer, RobotStatics statics) {
		RobotFiles.installContainer();
		RobotType type = statics.getType();
		HostingRobotProxy proxy;
		if (type.isTeamRobot()) {
			proxy = new TeamRobotProxy(robotClass, peer, statics);
		} else if (type.isAdvancedRobot()) {
			proxy = new AdvancedRobotProxy(robotClass, peer, statics);
		} else if (type.isStandardRobot()) {
			proxy = new StandardRobotProxy(robotClass, peer, statics);
		} else if (type.isJuniorRobot()) {
			proxy = new JuniorRobotProxy(robotClass, peer, statics);
		} else {
			throw new IllegalArgumentException("Unknown robot type: " + robotClass.getType().getName());
		}
		proxy.loadClassBattle();
		return proxy;
	}

	/** Whether the robot has ended for this round. */
	public boolean isFinished() {
		return continuation == null || continuation.isDone();
	}

	ClassLoader robotClassLoader() {
		return robotClass.getType().getClassLoader();
	}

	public PrintStream getOut() {
		return out;
	}

	public void println(String s) {
		out.println(s);
	}

	private void println(Throwable ex) {
		ex.printStackTrace(out);
	}

	public RobotStatics getStatics() {
		return statics;
	}

	// -----------
	// battle driven methods
	// -----------

	protected abstract void initializeRound(ExecCommands commands, RobotStatus status);

	/** Prepares the round. The robot starts when it is resumed. */
	public void startRound(ExecCommands commands, RobotStatus status) {
		initializeRound(commands, status);
		continuation = new RobotContinuation(this::run);
	}

	/** Runs the robot until it waits for the next turn or ends. */
	public void resumeRobot() {
		HostingRobotProxy previous = RobotRandom.enter(this);
		try {
			continuation.run();
		} catch (Throwable t) {
			// The robot failed outside of its code, e.g. in an event handler at the end of the round. In Robocode,
			// its thread would end.
			println(t);
			peer.setRunning(false);
		} finally {
			RobotRandom.exit(previous);
		}
	}

	/** Suspends the running robot until the battle resumes it in the next turn. */
	public static void waitForNextTurn() {
		RobotContinuation.yieldTurn();
	}

	private void loadClassBattle() {
		// Initializes the class (runs static initializers) at the start of the battle, as Robocode does.
		HostingRobotProxy previous = RobotRandom.enter(this);
		try {
			robotClass.initialize();
		} catch (Throwable e) {
			println("SYSTEM: Could not load " + statics.getName() + " : ");
			println(e);
			drainEnergy();
		} finally {
			RobotRandom.exit(previous);
		}
	}

	private boolean loadRobotRound() {
		robot = null;
		try {
			robot = robotClass.create();
			if (robot == null) {
				println("SYSTEM: Skipping robot: " + statics.getName());
				return false;
			}
			robot.setOut(out);
			robot.setPeer((IBasicRobotPeer) this);
			eventManager.setRobot(robot);
		} catch (IllegalAccessException e) {
			println("SYSTEM: Unable to instantiate this robot: " + e);
			println("SYSTEM: Is your constructor marked public?");
			println(e);
			robot = null;
			return false;
		} catch (Throwable e) {
			println("SYSTEM: An error occurred during initialization of " + statics.getName());
			println("SYSTEM: " + e);
			println(e);
			robot = null;
			return false;
		}
		return true;
	}

	protected abstract void executeImpl();

	private void run() {
		if (loadRobotRound()) {
			try {
				if (robot != null) {
					peer.setRunning(true);

					// Process all events for the first turn.
					// This is done as the first robot status event must occur before the robot
					// has started running.
					eventManager.processEvents();

					// Call user code
					callUserCode();
				}
				while (peer.isRunning()) {
					executeImpl();
				}
			} catch (WinException e) {// Do nothing
			} catch (AbortedException e) {// Do nothing
			} catch (DeathException e) {
				println("SYSTEM: " + statics.getName() + " has died");
			} catch (DisabledException e) {
				drainEnergy();

				String msg = e.getMessage();
				if (msg == null) {
					msg = "";
				} else {
					msg = ": " + msg;
				}
				println("SYSTEM: Robot disabled: " + msg);
			} catch (Throwable t) {
				drainEnergy();
				println(t);
			} finally {
				waitForBattleEndImpl();
			}
		} else {
			drainEnergy();
			peer.punishCannotStart();
			waitForBattleEndImpl();
		}

		peer.setRunning(false);
	}

	private void callUserCode() {
		Runnable runnable = robot.getRobotRunnable();
		if (runnable != null) {
			runnable.run();
		}
	}

	protected abstract void waitForBattleEndImpl();

	public void drainEnergy() {
		peer.drainEnergy();
	}
}
