package evolved.evolution

import evolved.brain.Brain
import evolved.brain.Genome
import evolved.brain.Op
import evolved.brain.Program
import java.util.Random
import kotlin.math.pow

/** A mutable copy of a [Program], convenient for variation. */
private class Instruction(var op: Int, var dst: Int, var a: Int, var b: Int, var constant: Double)

/** Random variation of genomes: creation, mutation and crossover. Knows nothing about what the instructions mean. */
class Variation(private val random: Random, private val maxProgramSize: Int = 64) {

    fun randomGenome(maxInitialSize: Int): Genome = Genome(Array(Brain.CONTEXTS) {
        toProgram(MutableList(random.nextInt(maxInitialSize + 1)) { randomInstruction() })
    })

    fun mutate(genome: Genome): Genome {
        val programs = genome.programs.map(::toInstructions)
        val program = programs[random.nextInt(programs.size)]
        when (random.nextInt(4)) {
            0 -> if (program.size < maxProgramSize) {
                program.add(random.nextInt(program.size + 1), randomInstruction())
            }
            1 -> if (program.isNotEmpty()) {
                program.removeAt(random.nextInt(program.size))
            }
            2 -> if (program.size > 1) {
                val i = random.nextInt(program.size)
                val j = random.nextInt(program.size)
                program[i] = program[j].also { program[j] = program[i] }
            }
            else -> if (program.isNotEmpty()) {
                mutateInstruction(program[random.nextInt(program.size)])
            }
        }
        return Genome(programs.map(::toProgram).toTypedArray())
    }

    /** Two-point crossover of every program with the program of the other parent for the same callback. */
    fun crossover(mother: Genome, father: Genome): Genome = Genome(Array(Brain.CONTEXTS) { c ->
        val m = toInstructions(mother.programs[c])
        val f = toInstructions(father.programs[c])
        if (random.nextBoolean()) {
            toProgram(m)
        } else {
            val mFrom = random.nextInt(m.size + 1)
            val mTo = mFrom + random.nextInt(m.size - mFrom + 1)
            val fFrom = random.nextInt(f.size + 1)
            val fTo = fFrom + random.nextInt(f.size - fFrom + 1)
            val child = m.subList(0, mFrom) + f.subList(fFrom, fTo) + m.subList(mTo, m.size)
            toProgram(if (child.size <= maxProgramSize) child else m)
        }
    })

    private fun randomInstruction() = Instruction(
        random.nextInt(Op.COUNT), random.nextInt(Brain.MEMORY), random.nextInt(Brain.SOURCES), randomOperand(),
        randomConstant(),
    )

    private fun randomOperand() = if (random.nextBoolean()) Brain.CONSTANT else random.nextInt(Brain.SOURCES)

    /** Random sign and a magnitude spread evenly over the orders of magnitude from 0.01 to 1000. */
    private fun randomConstant(): Double {
        val magnitude = 10.0.pow(-2 + 5 * random.nextDouble())
        return if (random.nextBoolean()) magnitude else -magnitude
    }

    private fun mutateInstruction(instruction: Instruction) {
        when (random.nextInt(5)) {
            0 -> instruction.op = random.nextInt(Op.COUNT)
            1 -> instruction.dst = random.nextInt(Brain.MEMORY)
            2 -> instruction.a = random.nextInt(Brain.SOURCES)
            3 -> instruction.b = randomOperand()
            else -> instruction.constant = if (random.nextInt(4) == 0) {
                randomConstant()
            } else {
                instruction.constant * (1 + 0.1 * random.nextGaussian())
            }
        }
    }

    private fun toInstructions(program: Program): MutableList<Instruction> = MutableList(program.size()) { i ->
        val base = i * Program.FIELDS
        val code = program.code
        Instruction(code[base], code[base + 1], code[base + 2], code[base + 3], program.constants[i])
    }

    private fun toProgram(instructions: List<Instruction>): Program {
        val code = IntArray(instructions.size * Program.FIELDS)
        instructions.forEachIndexed { i, instruction ->
            val base = i * Program.FIELDS
            code[base] = instruction.op
            code[base + 1] = instruction.dst
            code[base + 2] = instruction.a
            code[base + 3] = instruction.b
        }
        return Program(code, DoubleArray(instructions.size) { instructions[it].constant })
    }
}
