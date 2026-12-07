# Instructions for Copilot

- Prefer Kotlin over Java when the choice does not matter: Kotlin is more expressive.
- The exception is the `brain` module (`BrainRobot`, `NetworkRobot` and what they use): it is compiled into the real
  Robocode robot for Java 8, and Kotlin would have to bundle its standard library into the robot.
- Evolution from a blank slate was the starting aim, not a rule: it seems to have reached its limits, so use the method
  that suits the task best (for example, gradient descent where there is a right answer to learn from). Hand-made
  formulas in the robot remain the last resort.
