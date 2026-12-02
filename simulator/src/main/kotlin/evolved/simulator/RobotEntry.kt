package evolved.simulator

import evolved.simulator.host.RobotClass
import evolved.simulator.host.RobotClassLoader
import evolved.simulator.host.RobotSource
import robocode.robotinterfaces.IBasicRobot
import java.io.File
import java.util.Properties
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * A robot to take part in battles: its name, as Robocode names it (the class name, plus the version if it has one, plus
 * `*` for a development version), and how to load it for a battle. Robots loaded from compiled classes get a class
 * loader of their own per battle, so that their static fields are kept between the rounds of a battle, as in Robocode,
 * but not between battles. Robots without any static state (see [RobotSource.isStateless]) share one class loader;
 * the class loaders of the others are reused for one battle after another, with their static state set back (see
 * [RobotSource.isReusable]).
 */
class RobotEntry(val name: String, private val forBattle: () -> RobotClass) {

    internal fun loadForBattle(): RobotClass = forBattle()

    override fun toString() = name

    companion object {

        /** A robot created by the given function, e.g. a robot whose code is part of the simulator's class path. */
        @JvmStatic
        fun <T : IBasicRobot> of(name: String, type: Class<T>, create: () -> T): RobotEntry {
            val robotClass = RobotClass(type) { create() }
            return RobotEntry(name) { robotClass }
        }

        /**
         * Like [of], but [forBattle] is called once per battle and returns the function that creates the robot for each
         * round, so that the rounds of a battle can share state, like static fields do in Robocode.
         */
        @JvmStatic
        fun <T : IBasicRobot> perBattle(name: String, type: Class<T>, forBattle: () -> () -> T): RobotEntry =
            RobotEntry(name) {
                val create = forBattle()
                RobotClass(type) { create() }
            }

        /** The robot with the given class name from a directory or jar of compiled robots. */
        @JvmStatic
        fun fromSource(source: RobotSource, className: String): RobotEntry {
            require(source.getFile(classFileName(className)) != null) { "No $className in ${source.location}" }
            val version = properties(source, className)?.getProperty("robot.version")?.trim()
            // Like Robocode, mark robots from class directories (rather than jars) as development versions.
            val isDevelopment = source.location.isDirectory &&
                !(className.startsWith("sample") || className.startsWith("tested."))
            val name = (if (version.isNullOrEmpty()) className else "$className $version") +
                (if (isDevelopment) "*" else "")
            val parent = RobotEntry::class.java.classLoader
            if (source.isStateless(className)) {
                val shared by lazy { RobotClass.load(RobotClassLoader(source, parent), className) }
                return RobotEntry(name) { shared }
            }
            if (source.isReusable(className)) {
                // Class loaders are reused, one battle at a time, as loading classes anew for every battle is slow.
                val pool = ConcurrentLinkedQueue<Pair<RobotClassLoader, RobotClass>>()
                return RobotEntry(name) {
                    val reused = pool.poll()
                    val (loader, robotClass) = if (reused != null) {
                        reused.first.startBattle()
                        reused
                    } else {
                        val loader = RobotClassLoader(source, parent)
                        loader to RobotClass.load(loader, className)
                    }
                    robotClass.onRelease { pool.add(loader to robotClass) }
                    robotClass
                }
            }
            return RobotEntry(name) { RobotClass.load(RobotClassLoader(source, parent), className) }
        }

        /** A robot from a directory of compiled robots, like the `robots` directory of Robocode. */
        @JvmStatic
        fun fromDirectory(directory: File, className: String): RobotEntry =
            fromSource(RobotSource.of(directory), className)

        /**
         * A robot from a jar, as packaged for Robocode. Without a class name, the jar must contain exactly one robot,
         * which is named by a `.properties` file with `robot.classname`.
         */
        @JvmStatic
        @JvmOverloads
        fun fromJar(jar: File, className: String? = null): RobotEntry {
            val source = RobotSource.of(jar)
            return fromSource(source, className ?: robotClassNames(source).singleOrNull()
                ?: error("$jar must contain exactly one robot, but has ${robotClassNames(source)}"))
        }

        /**
         * A robot whose class is on the class path of the simulator, e.g. a sample robot of Robocode, but which is
         * loaded per battle from the directory or jar that contains it.
         */
        @JvmStatic
        fun fromClasspath(className: String): RobotEntry {
            val resource = classFileName(className)
            val url = RobotEntry::class.java.classLoader.getResource(resource)
                ?: throw ClassNotFoundException(className)
            val location = when (url.protocol) {
                "file" -> File(url.toURI()).path.removeSuffix(resource.replace('/', File.separatorChar)).let(::File)
                "jar" -> File(java.net.URI(url.path.substringBefore("!/")))
                else -> error("Cannot load robots from $url")
            }
            return fromSource(RobotSource.of(location), className)
        }

        /** The class names of the robots in a directory or jar, from the `.properties` files of the robots. */
        @JvmStatic
        fun robotClassNames(source: RobotSource): List<String> = source.fileNames
            .filter { it.endsWith(".properties") }
            .mapNotNull { file -> load(source.getFile(file)).getProperty("robot.classname")?.trim() }
            .filter { source.getFile(classFileName(it)) != null }
            .sorted()

        private fun properties(source: RobotSource, className: String): Properties? =
            source.getFile(className.replace('.', '/') + ".properties")?.let(::load)

        private fun load(bytes: ByteArray) = Properties().apply { load(bytes.inputStream()) }

        private fun classFileName(className: String) = className.replace('.', '/') + ".class"
    }
}
