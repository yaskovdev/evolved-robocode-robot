// Ported from Robocode (https://github.com/robo-code/robocode), Eclipse Public License 1.0.
package evolved.simulator.host;

import net.sf.robocode.security.IHiddenBulletHelper;
import net.sf.robocode.security.IHiddenEventHelper;
import net.sf.robocode.security.IHiddenRulesHelper;
import net.sf.robocode.security.IHiddenStatusHelper;
import robocode.BattleRules;
import robocode.Bullet;
import robocode.Event;
import robocode.RobotStatus;

import java.lang.reflect.Method;

/**
 * The hidden helpers of the Robocode API, which {@code net.sf.robocode.security.HiddenAccess} provides in Robocode.
 * {@code HiddenAccess} itself cannot be used, as it exits the JVM when the rest of Robocode is missing, so the helpers
 * are created the same way it does.
 */
public final class Hidden {

    public static final IHiddenEventHelper EVENT = create(Event.class, "createHiddenHelper");
    public static final IHiddenBulletHelper BULLET = create(Bullet.class, "createHiddenHelper");
    public static final IHiddenStatusHelper STATUS = create(RobotStatus.class, "createHiddenSerializer");
    public static final IHiddenRulesHelper RULES = create(BattleRules.class, "createHiddenHelper");

    private Hidden() {
    }

    @SuppressWarnings("unchecked")
    private static <T> T create(Class<?> type, String factoryMethod) {
        try {
            Method method = type.getDeclaredMethod(factoryMethod);
            method.setAccessible(true);
            return (T) method.invoke(null);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot access the hidden helper of " + type.getName(), e);
        }
    }

    public static RobotStatus createStatus(double energy, double x, double y, double bodyHeading, double gunHeading,
            double radarHeading, double velocity, double bodyTurnRemaining, double radarTurnRemaining,
            double gunTurnRemaining, double distanceRemaining, double gunHeat, int others, int numSentries, int roundNum,
            int numRounds, long time) {
        return STATUS.createStatus(energy, x, y, bodyHeading, gunHeading, radarHeading, velocity, bodyTurnRemaining,
                radarTurnRemaining, gunTurnRemaining, distanceRemaining, gunHeat, others, numSentries, roundNum,
                numRounds, time);
    }

    public static boolean isCriticalEvent(Event event) {
        return EVENT.isCriticalEvent(event);
    }
}
