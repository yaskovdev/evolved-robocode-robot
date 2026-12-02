// Ported from Robocode (https://github.com/robo-code/robocode), Eclipse Public License 1.0.
package evolved.simulator.host;

import net.sf.robocode.peer.IRobotStatics;
import robocode.BattleRules;

/**
 * The properties of a robot that do not change during a battle. Port of {@code net.sf.robocode.host.RobotStatics} for
 * robots without teams.
 */
public final class RobotStatics implements IRobotStatics {

	private final RobotType type;
	private final String name;
	private final String shortName;
	private final String fullClassName;
	private final BattleRules battleRules;
	private final int robotIndex;
	private final String annonymousName;

	public RobotStatics(RobotType type, String name, String shortName, String fullClassName, BattleRules battleRules,
			int robotIndex) {
		this.type = type;
		this.name = name;
		this.shortName = shortName;
		this.fullClassName = fullClassName;
		this.battleRules = battleRules;
		this.robotIndex = robotIndex;
		this.annonymousName = "#" + robotIndex;
	}

	public RobotType getType() {
		return type;
	}

	public String getAnnonymousName() {
		return annonymousName;
	}

	public boolean isJuniorRobot() {
		return type.isJuniorRobot();
	}

	public boolean isAdvancedRobot() {
		return type.isAdvancedRobot();
	}

	public boolean isTeamRobot() {
		return type.isTeamRobot();
	}

	public boolean isDroid() {
		return type.isDroid();
	}

	public boolean isSentryRobot() {
		return type.isSentryRobot();
	}

	public boolean isInteractiveRobot() {
		return type.isInteractiveRobot();
	}

	public boolean isPaintRobot() {
		return type.isPaintRobot();
	}

	public boolean isTeamLeader() {
		return false;
	}

	public String getName() {
		return name;
	}

	public String getShortName() {
		return shortName;
	}

	public String getFullClassName() {
		return fullClassName;
	}

	public BattleRules getBattleRules() {
		return battleRules;
	}

	public String[] getTeammates() {
		return null;
	}

	public String getTeamName() {
		return name;
	}

	public int getRobotIndex() {
		return robotIndex;
	}

	public int getTeamIndex() {
		return -1;
	}
}
