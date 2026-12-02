package evolved.brain;

/** The {@code AdvancedRobot} setters available to the evolved programs. */
public interface Actuators {

    void setAhead(double distance);

    void setTurnRightRadians(double radians);

    void setTurnGunRightRadians(double radians);

    void setTurnRadarRightRadians(double radians);

    void setMaxVelocity(double velocity);

    void setMaxTurnRate(double degrees);

    void setFire(double power);

    void setAdjustGunForRobotTurn(boolean independent);

    void setAdjustRadarForGunTurn(boolean independent);

    void setAdjustRadarForRobotTurn(boolean independent);
}
