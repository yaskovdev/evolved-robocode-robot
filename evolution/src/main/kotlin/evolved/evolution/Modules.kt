package evolved.evolution

import evolved.brain.Network

/**
 * A modular network: an ordinary [Network] whose hidden units are split between the movement (the first half) and the
 * gun with the radar (the second half). Each output listens only to the hidden units of its module, and the weights
 * between the modules stay zero, so the robot runs it like any other network. Every hidden unit sees all the inputs,
 * the memory of both modules included.
 *
 * The movement drives the body (move, turn, maximum velocity) and owns the first half of the memory; the gun with the
 * radar owns the rest. The modulating unit of a plastic network listens to both, its bias and rate belong to the
 * movement: how fast each module learns depends on the other, the only link between them.
 */
class Modules(val hidden: Int, val plastic: Boolean, val memory: Int, val noise: Boolean) {

    /** The indices of the weights of each module, movement first; the weights in neither stay zero. */
    val indices: List<IntArray>

    init {
        require(hidden >= 2) { "A modular network needs a hidden unit for each module" }
        val inputs = Network.SENSORS + (if (noise) 1 else 0) + memory
        val outputs = Network.ACTIONS + memory
        val ofHidden = { j: Int -> if (j < (hidden + 1) / 2) MOVEMENT else GUN }
        val ofOutput = { o: Int ->
            if (o in MOVEMENT_ACTIONS || (o >= Network.ACTIONS && o - Network.ACTIONS < memory / 2)) MOVEMENT else GUN
        }
        val modules = List(2) { mutableListOf<Int>() }
        for (j in 0 until hidden) {
            for (i in 0..inputs) {
                modules[ofHidden(j)].add(j * (inputs + 1) + i)
            }
        }
        val fixed = (inputs + 1) * hidden
        val traces = (hidden + 1) * outputs
        for (block in 0 until (if (plastic) 2 else 1)) {
            for (o in 0 until outputs) {
                val row = fixed + block * traces + o * (hidden + 1)
                modules[ofOutput(o)].add(row)
                for (j in 0 until hidden) {
                    if (ofHidden(j) == ofOutput(o)) {
                        modules[ofOutput(o)].add(row + 1 + j)
                    }
                }
            }
        }
        if (plastic) {
            val modulator = fixed + 2 * traces
            modules[MOVEMENT].add(modulator)
            for (j in 0 until hidden) {
                modules[ofHidden(j)].add(modulator + 1 + j)
            }
            modules[MOVEMENT].add(modulator + hidden + 1)
        }
        indices = modules.map { it.toIntArray() }
    }

    companion object {
        const val MOVEMENT = 0
        const val GUN = 1
        val NAMES = listOf("movement", "gun")
        private val MOVEMENT_ACTIONS = setOf(0, 1, 4)
    }
}
