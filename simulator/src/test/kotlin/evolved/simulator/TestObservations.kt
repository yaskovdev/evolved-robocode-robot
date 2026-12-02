package evolved.simulator

/** What test robots observe. Loaded by the class loader of the simulator, so it is shared by all battles. */
object TestObservations {

    private val values = ArrayList<Any>()

    @JvmStatic
    fun record(value: Any) {
        synchronized(values) { values.add(value) }
    }

    fun take(): List<Any> = synchronized(values) { ArrayList(values).also { values.clear() } }
}
