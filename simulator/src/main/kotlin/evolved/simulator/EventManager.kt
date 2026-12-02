// Ported from Robocode (https://github.com/robo-code/robocode), Eclipse Public License 1.0.
package evolved.simulator

internal class EventManager(private val proxy: RobotProxy) {

    private val queue = ArrayList<Event>()
    private val interruptible = BooleanArray(MAX_PRIORITY + 1)

    var currentTopEvent: Event? = null
        private set
    var currentTopEventPriority = Int.MIN_VALUE
        private set

    fun reset() {
        currentTopEventPriority = Int.MIN_VALUE
        queue.clear()
    }

    fun clearAllEvents() {
        queue.removeIf { !it.isCritical }
    }

    fun add(event: Event) {
        if (queue.size <= MAX_QUEUE_SIZE) {
            event.time = proxy.time
            queue.add(event)
        }
    }

    fun isInterruptible(priority: Int): Boolean = interruptible[priority]

    fun setInterruptible(priority: Int, value: Boolean) {
        if (priority in 0 until MAX_PRIORITY) {
            interruptible[priority] = value
        }
    }

    suspend fun processEvents() {
        val clearTime = proxy.time - MAX_EVENT_STACK
        queue.removeIf { it.time <= clearTime && !it.isCritical }

        queue.sort()

        while (true) {
            val currentEvent = queue.firstOrNull() ?: break
            if (currentEvent.priority < currentTopEventPriority) {
                break
            }
            if (currentEvent.priority == currentTopEventPriority) {
                if (currentTopEventPriority > Int.MIN_VALUE && isInterruptible(currentTopEventPriority)) {
                    setInterruptible(currentTopEventPriority, false)
                    throw EventInterruptedException()
                }
                break
            }

            val oldTopEventPriority = currentTopEventPriority
            currentTopEventPriority = currentEvent.priority
            currentTopEvent = currentEvent
            queue.removeAt(0)
            try {
                dispatch(currentEvent)
                setInterruptible(currentTopEventPriority, false)
            } catch (e: EventInterruptedException) {
                currentTopEvent = null
            } catch (e: Throwable) {
                currentTopEvent = null
                throw e
            } finally {
                currentTopEventPriority = oldTopEventPriority
            }
        }
    }

    private suspend fun dispatch(event: Event) {
        try {
            if (event.time > proxy.time - MAX_EVENT_STACK || event.isCritical) {
                proxy.robot.dispatch(event)
            }
        } catch (e: Exception) {
            // Robocode prints the exception of the robot and carries on.
        }
    }

    companion object {
        const val MAX_PRIORITY = 100
        const val MAX_EVENT_STACK = 2
        const val MAX_QUEUE_SIZE = 256
        const val SCANNED_ROBOT_EVENT_PRIORITY = 10
    }
}
