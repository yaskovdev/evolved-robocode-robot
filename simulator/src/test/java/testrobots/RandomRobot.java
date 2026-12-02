package testrobots;

import evolved.simulator.TestObservations;
import robocode.Robot;

import java.util.Random;

/** Records random numbers from all the sources robots usually use. */
public class RandomRobot extends Robot {

    @Override
    public void run() {
        TestObservations.record(Math.random());
        TestObservations.record(StrictMath.random());
        TestObservations.record(new Random().nextLong());
        ahead(100 * Math.random());
    }
}
