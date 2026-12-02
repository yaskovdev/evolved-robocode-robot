// Ported from Robocode (https://github.com/robo-code/robocode), Eclipse Public License 1.0.
package evolved.simulator.host;

import java.util.Random;

/** The battle side of a robot, as its proxy sees it. Port of {@code net.sf.robocode.peer.IRobotPeer}. */
public interface IRobotPeer {

	void drainEnergy();

	/** Kills the robot and takes its scores, as Robocode does with a robot that cannot be started. */
	void punishCannotStart();

	void setRunning(boolean value);

	boolean isRunning();

	ExecResults waitForBattleEndImpl(ExecCommands newCommands);

	ExecResults executeImpl(ExecCommands newCommands);

	/** The random number generator of the battle, which Robocode also gives robots for {@code Math.random()}. */
	Random getBattleRandom();

	/** A seed for a {@code new java.util.Random()} created by the robot. */
	long nextRandomSeed();
}
