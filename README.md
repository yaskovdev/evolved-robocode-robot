# Evolved Robocode Robot

An attempt to evolve a [Robocode](https://robocode.sourceforge.io/) robot whose whole behaviour (movement, gun, radar,
firing) comes from evolution, starting from a blank slate.

The robot is a small register machine (linear genetic programming) with one program per Robocode callback: the
per-turn tick and the seven events a robot can receive. A program sees only raw values: memory cells, the values of the
Robocode getters and the fields of the event being handled. It can only do arithmetic, compare, loop and call the
Robocode setters. Its memory is 16 registers, which start from zero every round, and a long-term memory of 256 cells
that is kept for the whole battle and addressed by computed indices (`LOAD`/`STORE`), enough to record a history. A
loop (`BACK_IF_LESS`) jumps back while a comparison holds, at most 1024 instructions per callback.
Nothing is pre-processed and no behaviour is hard-coded: the evolution has to discover what the values mean, what to
remember and what to do.

The robot, `evolved.brain.BrainRobot` (an `AdvancedRobot`), has no hand-written loop either: its `run()` is empty, so
Robocode itself calls `execute()` every turn, and the brain runs only from the callbacks: the tick program from the
`StatusEvent` that Robocode sends every turn, the others from the other events.

## Modules

- `brain`: the interpreter of the evolved programs and `BrainRobot`, the robot that runs them, and `NetworkRobot`, the
  robot driven by an evolved neural network (plain Java 8, so the real robot can use them too).
- `simulator`: a headless, single-threaded port of the classic Robocode engine (the battle in Kotlin, the robot host in
  Java). It runs real Robocode robots: see [Real robots in the simulator](#real-robots-in-the-simulator). Many battles
  can run in parallel, one per core. It is a faithful port: see [Validation](#validation).
- `evolution`: the evolution loop. Runs the battles in parallel on all cores (about 8 million turns per second on 14
  cores against the sample robots) and writes the progress and the champion into `runs/<time>`.
- `robot`: the real Robocode robot, `evolved.EvolvedRobot`, a `BrainRobot` with the genome of a champion compiled in
  (or a `NetworkRobot` with a network).
- `opponents`: `nano.txt` lists RoboRumble nano robots; `tools/fetch-opponents.sh` downloads their jars into
  `opponents/jars`.
- `validation`: runs the same battles in the simulator and in the real Robocode and compares them turn by turn.
- `champions`: genomes. `best.genome` is the one compiled into the robot. `tracker-killer.genome` evolved in a
  minute from random programs against SittingDuck and Tracker: it drives in circles, spins the gun (the radar turns
  with it) and fires at full power whenever it sees the enemy. Both evolved when the robot still had a main loop that
  ran the tick program and called `execute()`; `best.genome` still wins about 94% of the score against Tracker and
  almost all of it against SittingDuck without it.

## Usage

Requires JDK 23. IntelliJ IDEA (Community is enough) opens the project as a Gradle project.

```shell
tools/install-robocode.sh          # downloads Robocode 1.12.0 into robocode-home (only for validation and playing)
./gradlew :simulator:test
./gradlew :validation:run          # compares the simulator with the real Robocode
tools/fetch-opponents.sh           # downloads the RoboRumble robots of opponents/nano.txt into opponents/jars
./gradlew :evolution:run --args="--population=1000 --battles=5 --rounds=5"
./gradlew :evolution:run --args="--evaluate=champions/best.genome --opponents=nano --rounds=35 --test-battles=10"
./gradlew :evolution:run --args="--simplify=champions/best.genome --test-battles=5" # drops the instructions that change nothing
./gradlew :robot:deployRobot       # puts evolved.EvolvedRobot into robocode-home/robots
tools/plot-fitness.py runs/<run> [runs/<other run> ...] # charts the fitness of a run or compares runs
tools/watch.sh [opponent] [genome] # opens a battle in the Robocode GUI; opponent: sample class or robot from opponents/*.txt
```

To start Robocode by hand, run `./robocode.sh` from inside `robocode-home`: the script looks for `set_java_options.sh`
in the current directory.

The evolution fights against the sample robots of Robocode (SittingDuck, Tracker, Walls, SpinBot, Crazy, RamFire,
Fire, Corners, TrackFire, VelociRobot) by default. `--opponents=` takes a comma-separated list of class names of robots
on the class path (`sample.Walls`), paths of robot jars (`opponents/jars/mae.Mae1_1.1.jar`), paths of evolved genomes
or networks (`champions/nano-novelty-gen2960.genome`, named `champion.nano-novelty-gen2960`), names of robots of
`opponents/nano.txt` with or without version (`mae.Mae1 1.1`, `mae.Mae1`), or `nano` for all of them. Some robots are
much slower to simulate than others: e.g. `simonton.GFNano_D` searches its whole history every turn (about 0.1 million
turns per second).

Selection is a tournament on the average score share by default. `--selection=lexicase` switches to epsilon-lexicase
selection, which keeps the robots that are the best against some of the opponents even if they are poor on average.
`--islands=N` splits the population into N islands that evolve separately; every `--migrate-every` generations the
best `--migrants` of each island join the next one. Every run directory keeps its arguments (`args.txt`) and the
current population (`population.txt`, `state.txt`), so an interrupted run continues with `--resume=runs/<run>`;
arguments given together with `--resume` override the saved ones (e.g. `--generations=` to run longer).
`--hall-every=N` keeps a hall of fame: every N generations the best robot joins it for good, and `--hall-sample`
(10 by default) random members of it fight the population together with the opponents, so that the evolution also has
to beat its own champions. The log and the test count only the opponents.
`--novelty=K` adds the novelty search (Lehman and Stanley) to the lexicase selection. Every battle records what the
robot does (speed, driving backwards, distance to the enemy and to the walls, orbiting, fire rate, bullet power, aiming
error and how much it leads the target), and the novelty of a robot is the mean distance of its behaviour to its
`--novelty-neighbours` (15) nearest neighbours among the population and an archive (`--archive-add` random robots per
generation, at most `--archive-size`). The novelty is one more lexicase case, repeated K times: when it comes first,
unusual robots survive, and the next cases keep those of them that are good against some opponents.

`--brain=network` evolves a neural network instead of a program: `evolved.brain.NetworkRobot` runs a network with one
hidden layer of `--hidden` (16) `tanh` units and 4 outputs fed back as inputs on the next turn (memory) once per turn,
after the events of the turn. Its 30 sensors are the robot status, the last scan (the enemy's bearing relative to the
body, gun and radar, distance, velocity across and along the line to it, energy and its last drop, how old the scan
is) and the events of the turn, scaled to about [-1, 1]; its outputs set every actuator (move, turns, maximum
velocity, fire and its power, the adjust flags). The weights (781 with 16 hidden units) evolve with separable CMA-ES:
every generation `--population` (100 by default) networks sampled around the mean fight the same battles, and the
distribution moves towards the better ones, starting from zero weights with the step size `--sigma` (0.5). The mean is
tested and becomes `champion.network`; `cma.txt` keeps the state for `--resume`, `cma.csv` the step sizes.
`--plastic` makes the network learn while it fights: each hidden-to-output weight becomes `w + alpha * trace`, and
after every turn `trace += eta * m * post * pre` (within [-1, 1]), where `m` is an evolved modulating unit, so the
network decides itself when to learn. The traces last for the whole battle, so the robot can adapt to its enemy round
by round. `--resume` of a fixed run with `--plastic` adds the 239 new weights at zero: the search goes on from the
network it had, which at first behaves exactly the same.
`--resume` with `--restart` leaves a plateau the way IPOP-CMA-ES does: the search starts again around the same mean
with the given `--sigma` and `--population` (e.g. doubled), keeping the learnt scales of the weights relative to each
other. It applies once and is not saved in `args.txt`.
`--memory=M` sets the number of memory units (4 by default). `--noise` adds an input with a fresh uniform random
number every turn, so the network can learn to move unpredictably against pattern-matching guns; it is seeded at the
start of each round from where the robot starts, which keeps the simulator's battles reproducible. `--start=<network>`
begins a new run from a saved network grown to `--hidden`, `--memory`, `--noise` and `--plastic`: the new units and
inputs start with zero weights, so it computes exactly what the saved network did. Grown from the plastic champion
(61.01% against the nano bots), neither the noise input nor a bigger network (noise, 8 memory units, 24 hidden) helped
in 300-350 generations: the mean fitness stayed at the plateau of the run they came from (about 0.698), the best
champion scored 61.14%, and it ignored the noise (the score does not change without it). Less noisy fitness did not
help either: with 8 battles a generation instead of 5, the mean stayed at about 0.702 for 270 generations and no test
beat the network it started from.
`--modular` splits the network in two: the hidden units of the movement (moving, turning, maximum velocity, half the
memory) and those of the gun with the radar (the rest), each output listening only to its own module, which every
generation evolve with separate distributions of `--population` each: the candidates of one module fight with the mean
of the other, so their scores differ only by what that module does. The saved network is an ordinary one, with zero
weights between the modules. `--name=<suffix>` ends the name of the run directory with it. From zero (plastic, noise,
8 memory units, 16 hidden, population 100 per module) it did not beat the same network evolved whole (population 200,
the same battles a generation): by generation 1300 its mean fitness was 0.573 against 0.582, and its best test (0.588)
came at generation 800 and was never beaten, so it was stopped. The whole network from zero, run on to compare, stalled too: its best test
(0.638) came at generation 2220 and was not beaten in the next 520 generations (mean fitness about 0.605), far below
the plastic champion's lineage (0.7294), which started from a network evolved without noise and memory.
`--analyze=<network>` shows what a network does: its behaviour against each opponent, including the lead slope (how
the angle of its shots to the enemy follows the angle of linear targeting: 0 aims at the enemy, 1 leads like linear
targeting), and how much its score drops without each sensor.

Pass `-Pgenome=path/to/file.genome` (or a `.network`) to `:robot:deployRobot` or `:validation:run` to use a genome
other than `champions/best.genome`. `--evaluate` takes networks too.

## Validation

`./gradlew :validation:run` plays 66 battles in both the simulator and Robocode 1.12.0 and compares the state of every
robot at the end of every turn: Tracker vs SittingDuck, Tracker vs Tracker, EvolvedRobot vs Tracker and SittingDuck
(10 rounds, three seeds each); EvolvedRobot vs each of the other sample robots (Walls, SpinBot, Crazy, RamFire, Fire,
Corners, TrackFire, MyFirstRobot, VelociRobot, MyFirstJuniorRobot, PaintingRobot, Target and `sampleex.Alien`) and vs each of the 14 robots of
`opponents/nano.txt`, and each of these vs the next one; and a melee. With the same start positions and the same random
seed (Robocode's `RANDOMSEED`), the simulator reproduces Robocode exactly in all of them: the maximum difference is
0.0. Pass `-Donly=<part of the title>` to play some of them only, `-Dverbose=1` to see the output of the robots.

Robocode itself is not quite deterministic, as its robots run in threads: it skips the turns of robots that are slow,
e.g. while the JVM warms up, and it sometimes plays a battle differently, e.g. when the thread of a robot that has just
died is slower than the battle and the robot still gets energy for a bullet hit. The simulator is deterministic and
plays the usual case, so the validation repeats such battles in Robocode (up to three times).

Simplifications of the simulator: no teams (team messages are not delivered), droids or sentries, no time limits and no
skipped turns.

## Real robots in the simulator

The simulator runs compiled Robocode robots, written against the real Robocode API (`net.sf.robocode:robocode.api`):
the sample robots (`net.sf.robocode:robocode.samples`), robot jars, e.g. from the RoboRumble, and `BrainRobot`. A
`RobotEntry` says how to load a robot: `RobotEntry.fromClasspath("sample.Tracker")`, `RobotEntry.fromJar(file)`,
`RobotEntry.fromDirectory(dir, className)` or `RobotEntry.of(name, type) { BrainRobot(genome) }`. Robots get the
names Robocode gives them: the class name, the version from the `.properties` file of a jar (`mae.Mae1 1.1`), `*` for
robots from class directories, and ` (1)`, ` (2)` for duplicates.

The robot host is a port of Robocode's (the robot proxies, the event manager and the event queue), so robots see the
same events, in the same order, as in Robocode. A robot runs as a `jdk.internal.vm.Continuation` on the thread of the
battle, which is why the JVM needs `--add-exports java.base/jdk.internal.vm=ALL-UNNAMED` (the Gradle tasks and the
start scripts pass it).

As in Robocode, the static fields of a robot are kept between the rounds of a battle, but not between battles: the
classes of a robot are loaded by a class loader of its own, from bytes that are read once. Robots without static state
share one class loader; for the others, class loaders are reused for one battle after another, and their classes are
rewritten (with ASM) so that they initialize their static fields again in the next battle. Robots whose classes cannot
be rewritten that way (enums, interfaces with state) get a new class loader for every battle, which is slower.

Randomness: the class loader also rewrites calls to `Math.random()` (and `StrictMath.random()`) so that they draw
from the random number generator of the battle, which is seeded with the seed of the battle. Robocode 1.12.0 does the
same (it rewrites them to `robocode.util.Utils.getRandom()`, which `RANDOMSEED` seeds), so robots using `Math.random()`
behave exactly as in Robocode: 10 of the validated RoboRumble robots use it. `new java.util.Random()` gets a seed that
depends on the seed of the battle and the robot, which makes it deterministic in the simulator, but not the same as in
Robocode, where it is not seeded. `ThreadLocalRandom` and `SecureRandom` are not deterministic.

Limitations:

- No security: robots run in the same JVM as the simulator, without any sandbox, so only run robots you trust.
- No preemption: a robot that loops forever without calling the API hangs the battle (Robocode would skip its turns
  and then stop it). Robocode's limit of 10000 calls of getters (or setters) per turn, after which the robot is
  disabled, is there, and catches loops that call getters.
- Robots cannot use threads of their own, and a robot that calls a blocking method of the API (e.g. `execute()` or
  `ahead()`) inside a `synchronized` block cannot be suspended, so it is disabled as if it had thrown an exception.
- Data files (`getDataFile()`) go to a temporary directory and are lost after the battle.

## License

MIT, see [LICENSE](LICENSE), except for the simulator, which is a port of Robocode and is therefore licensed under
the Eclipse Public License v1.0, see [simulator/LICENSE](simulator/LICENSE).
