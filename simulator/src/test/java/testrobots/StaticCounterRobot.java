package testrobots;

import evolved.simulator.TestObservations;
import robocode.Robot;

import java.util.ArrayList;
import java.util.List;

/** Records how many rounds its static fields, and those of another class, have seen. */
public class StaticCounterRobot extends Robot {

    private static int rounds;
    private static final List<Integer> HISTORY = new ArrayList<>();

    static class Helper {
        static int count = 100;
    }

    @Override
    public void run() {
        HISTORY.add(++rounds);
        TestObservations.record(HISTORY.toString() + " " + ++Helper.count);
    }
}
