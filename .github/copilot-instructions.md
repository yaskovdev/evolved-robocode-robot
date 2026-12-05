# Instructions for Copilot

- Prefer Kotlin over Java when the choice does not matter: Kotlin is more expressive.
- The exception is the `brain` module (`BrainRobot`, `NetworkRobot` and what they use): it is compiled into the real
  Robocode robot for Java 8, and Kotlin would have to bundle its standard library into the robot.
