package evolved;

import evolved.brain.BrainRobot;
import evolved.brain.Genome;

/** The evolved robot for Robocode: a {@link BrainRobot} with the evolved genome compiled in. */
public class EvolvedRobot extends BrainRobot {

    private static final Genome GENOME = Genome.parse(EvolvedGenome.TEXT);

    public EvolvedRobot() {
        super(GENOME);
    }
}
