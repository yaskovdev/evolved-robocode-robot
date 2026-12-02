package evolved;

import evolved.brain.Brain;
import evolved.brain.BrainRobot;
import evolved.brain.Genome;

/** The evolved robot for Robocode: a {@link BrainRobot} with the evolved genome compiled in. */
public class EvolvedRobot extends BrainRobot {

    private static final Genome GENOME = Genome.parse(EvolvedGenome.TEXT);

    /** Static, so kept between the rounds of a battle; Robocode loads the class anew for every battle. */
    private static final double[] LONG_TERM = new double[Brain.LONG_TERM];

    public EvolvedRobot() {
        super(GENOME, LONG_TERM);
    }
}
