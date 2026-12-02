# Evolved Robocode Robot

An attempt to evolve a [Robocode](https://robocode.sourceforge.io/) robot whose whole behaviour (movement, gun, radar,
firing) comes from evolution, starting from a blank slate.

The robot is a small register machine (linear genetic programming) with one program per Robocode callback: the main
loop and the seven events a robot can receive. A program sees only raw values: memory cells, the values of the Robocode
getters and the fields of the event being handled. It can only do arithmetic and call the Robocode setters. Nothing
is pre-processed and no behaviour is hard-coded: the evolution has to discover what the values mean, what to remember
and what to do.

## Modules

- `brain`: the interpreter of the evolved programs (plain Java 8, so the real robot can use it too).
- `simulator`: a headless, single-threaded port of the classic Robocode engine in Kotlin. Many battles can run in
  parallel, one per core. It is a faithful port: see [Validation](#validation).
- `evolution`: the evolution loop. Runs the battles in parallel on all cores (about 12 million turns per second on 14
  cores) and writes the progress and the champion into `runs/<time>`.
- `robot`: the real Robocode robot, `evolved.EvolvedRobot`, with the genome of a champion compiled in.
- `validation`: runs the same battles in the simulator and in the real Robocode and compares them turn by turn.
- `champions`: genomes. `best.genome` is the one compiled into the robot. `tracker-killer.genome` evolved in a
  minute from random programs against SittingDuck and Tracker: it drives in circles, spins the gun (the radar turns
  with it) and fires at full power whenever it sees the enemy. It beats Tracker in the real Robocode too.

## Usage

Requires JDK 23. IntelliJ IDEA (Community is enough) opens the project as a Gradle project.

```shell
tools/install-robocode.sh          # downloads Robocode 1.12.0 into robocode-home (only for validation and playing)
./gradlew :simulator:test
./gradlew :validation:run          # compares the simulator with the real Robocode
./gradlew :evolution:run --args="--population=1000 --battles=5 --rounds=5"
./gradlew :robot:deployRobot       # puts evolved.EvolvedRobot into robocode-home/robots
tools/watch.sh [opponent] [genome] # deploys the robot and opens a battle in the Robocode GUI (default: sample.Tracker)
```

To start Robocode by hand, run `./robocode.sh` from inside `robocode-home`: the script looks for `set_java_options.sh`
in the current directory.

Pass `-Pgenome=path/to/file.genome` to `:robot:deployRobot` or `:validation:run` to use a genome other than
`champions/best.genome`.

## Validation

`./gradlew :validation:run` plays 10-round battles (Tracker vs SittingDuck, Tracker vs Tracker, EvolvedRobot vs
Tracker and SittingDuck, with three seeds each) in both the simulator and Robocode 1.12.0. It compares the state of
every robot at the end of every turn. With the same start positions and the same random seed (Robocode's `RANDOMSEED`),
the simulator reproduces Robocode exactly: the maximum difference is 0.0.

Simplifications of the simulator: no teams, droids or sentries, no limits on the number of calls, no skipped turns and
no custom events. Robots run in the same thread as the battle, so they cannot be slow.

## License

MIT, see [LICENSE](LICENSE), except for the simulator, which is a port of Robocode and is therefore licensed under
the Eclipse Public License v1.0, see [simulator/LICENSE](simulator/LICENSE).
