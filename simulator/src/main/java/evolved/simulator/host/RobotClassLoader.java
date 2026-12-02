package evolved.simulator.host;

import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.URL;

/**
 * The class loader of a robot, for one battle at a time, so that the static fields of robots are kept between rounds,
 * as in Robocode, but not between battles: either a new class loader per battle, or one that is reused, with
 * {@link #startBattle()} before each battle. The classes of the robot come from its {@link RobotSource}, rewritten (see
 * {@link RobotClassRewriter}), even if the parent has them too. The parent provides everything else: Java, the API of
 * Robocode, and the host classes that the rewritten classes use.
 */
public final class RobotClassLoader extends ClassLoader {

	/** The internal name of the class with the number of the battle, which every robot class loader has its own of. */
	static final String GENERATION = "$evolved$/Generation";
	private static final String GENERATION_NAME = GENERATION.replace('/', '.');
	private static final byte[] GENERATION_CLASS = generationClass();

	private final RobotSource source;
	private int generation;

	public RobotClassLoader(RobotSource source, ClassLoader parent) {
		super(parent);
		this.source = source;
	}

	@Override
	protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
		synchronized (getClassLoadingLock(name)) {
			Class<?> loaded = findLoadedClass(name);
			if (loaded == null && name.equals(GENERATION_NAME)) {
				loaded = defineClass(name, GENERATION_CLASS, 0, GENERATION_CLASS.length);
			} else if (loaded == null) {
				byte[] classFile = isRobotClass(name) ? source.getClassFile(name) : null;
				if (classFile != null) {
					loaded = defineClass(name, classFile, 0, classFile.length);
				} else {
					return super.loadClass(name, resolve);
				}
			}
			if (resolve) {
				resolveClass(loaded);
			}
			return loaded;
		}
	}

	/** Lets the classes start again, as if they were loaded anew, for the next battle. */
	public void startBattle() {
		generation++;
		try {
			loadClass(GENERATION_NAME).getField("value").setInt(null, generation);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	private static byte[] generationClass() {
		ClassWriter writer = new ClassWriter(0);
		writer.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC | Opcodes.ACC_FINAL | Opcodes.ACC_SUPER, GENERATION, null,
				"java/lang/Object", null);
		writer.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "value", "I", null, null).visitEnd();
		writer.visitEnd();
		return writer.toByteArray();
	}

	private static boolean isRobotClass(String name) {
		return !(name.startsWith("java.") || name.startsWith("javax.") || name.startsWith("robocode.")
				|| name.startsWith("net.sf.robocode.") || name.startsWith("evolved.simulator."));
	}

	@Override
	public URL getResource(String name) {
		URL url = source.getUrl(name);
		return url != null ? url : super.getResource(name);
	}

	@Override
	public InputStream getResourceAsStream(String name) {
		byte[] file = source.getFile(name);
		return file != null ? new ByteArrayInputStream(file) : super.getResourceAsStream(name);
	}
}
