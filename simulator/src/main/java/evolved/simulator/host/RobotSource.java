package evolved.simulator.host;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.MalformedURLException;
import java.net.URI;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.stream.Stream;

/**
 * The files of robots in a jar or a directory, read once, with their classes rewritten once (see
 * {@link RobotClassRewriter}), so that a class loader per battle is cheap.
 */
public final class RobotSource {

	private final File location;
	private final Map<String, byte[]> files;
	private final Map<String, byte[]> rewrittenClasses = new ConcurrentHashMap<>();
	private final Map<String, Boolean> statelessClasses = new ConcurrentHashMap<>();
	private final Map<String, Boolean> reusableClasses = new ConcurrentHashMap<>();
	private final Map<String, ClassInfo> classInfos = new ConcurrentHashMap<>();
	private volatile Boolean hasStatefulClasses;

	private RobotSource(File location, Map<String, byte[]> files) {
		this.location = location;
		this.files = files;
	}

	private static final Map<File, RobotSource> CACHE = new ConcurrentHashMap<>();

	/** Returns the files of the jar or directory, which are read on the first call only. */
	public static RobotSource of(File location) {
		return CACHE.computeIfAbsent(location.getAbsoluteFile(), RobotSource::read);
	}

	private static RobotSource read(File location) {
		Map<String, byte[]> files = new HashMap<>();
		try {
			if (location.isDirectory()) {
				Path root = location.toPath();
				try (Stream<Path> paths = Files.walk(root)) {
					for (Path path : (Iterable<Path>) paths::iterator) {
						if (Files.isRegularFile(path)) {
							files.put(root.relativize(path).toString().replace(File.separatorChar, '/'),
									Files.readAllBytes(path));
						}
					}
				}
			} else {
				try (JarFile jar = new JarFile(location)) {
					for (JarEntry entry : Collections.list(jar.entries())) {
						if (!entry.isDirectory()) {
							try (InputStream in = jar.getInputStream(entry)) {
								files.put(entry.getName(), in.readAllBytes());
							}
						}
					}
				}
			}
		} catch (IOException e) {
			throw new UncheckedIOException("Cannot read robots from " + location, e);
		}
		return new RobotSource(location, files);
	}

	public File getLocation() {
		return location;
	}

	/** The names of the files, with '/' as separator. */
	public Iterable<String> getFileNames() {
		return files.keySet();
	}

	public byte[] getFile(String name) {
		return files.get(name);
	}

	/** Returns the class file of the class with the given binary name, rewritten for the simulator, or null. */
	byte[] getClassFile(String className) {
		String fileName = className.replace('.', '/') + ".class";
		byte[] original = files.get(fileName);
		if (original == null) {
			return null;
		}
		return rewrittenClasses.computeIfAbsent(fileName, name -> RobotClassRewriter.rewrite(original, this));
	}

	/**
	 * Whether the class with the given binary name, and every class of this source it refers to, directly or not, has
	 * neither static fields, except for compile-time constants, nor a static initializer. Such a robot behaves the
	 * same whether its classes are loaded once or once per battle, so they can be shared between battles, which saves
	 * loading and compiling them again and again.
	 */
	public boolean isStateless(String className) {
		return statelessClasses.computeIfAbsent(className, name -> {
			for (ClassInfo info : closure(name)) {
				if (info.isStateful) {
					return false;
				}
			}
			return true;
		});
	}

	/**
	 * Whether the classes of the robot with the given binary name can be loaded once and used for battle after battle,
	 * with their static state set back before each battle (see {@link RobotClassRewriter}). This takes all classes
	 * with static state to be classes but enums (whose constants the JVM caches) or interfaces.
	 */
	public boolean isReusable(String className) {
		return reusableClasses.computeIfAbsent(className, name -> {
			for (ClassInfo info : closure(name)) {
				if (info.isStateful && (info.isInterface || info.isEnum)) {
					return false;
				}
			}
			return true;
		});
	}

	/** The classes of this source that the given class refers to, directly or not, including itself. */
	private Iterable<ClassInfo> closure(String className) {
		Map<String, ClassInfo> seen = new HashMap<>();
		Deque<String> todo = new ArrayDeque<>();
		todo.add(className.replace('.', '/'));
		while (!todo.isEmpty()) {
			String name = todo.poll();
			if (seen.containsKey(name)) {
				continue;
			}
			ClassInfo info = classInfo(name);
			if (info == null) {
				continue;
			}
			seen.put(name, info);
			todo.addAll(info.references);
		}
		return seen.values();
	}

	/** What the rewriting needs to know about the class with the given internal name, or null if it is not here. */
	ClassInfo classInfo(String internalName) {
		if (internalName.startsWith("[") || !files.containsKey(internalName + ".class")) {
			return null;
		}
		return classInfos.computeIfAbsent(internalName, name -> new ClassInfo(files.get(name + ".class")));
	}

	/** Whether the class with the given internal name is here and has its static state set back per battle. */
	boolean isReinitialized(String internalName) {
		ClassInfo info = classInfo(internalName);
		if (info == null || info.isInterface) {
			return false;
		}
		return info.isStateful || isReinitialized(info.superName);
	}

	/** Whether any class here has static state. */
	boolean hasStatefulClasses() {
		if (hasStatefulClasses == null) {
			boolean stateful = false;
			for (String file : files.keySet()) {
				if (file.endsWith(".class")) {
					ClassInfo info = classInfo(file.substring(0, file.length() - ".class".length()));
					stateful |= info != null && info.isStateful;
				}
			}
			hasStatefulClasses = stateful;
		}
		return hasStatefulClasses;
	}

	/**
	 * The class here that declares the static field or method (descriptor starting with '(') that is referred to with
	 * the given class, i.e. the class that the JVM initializes on the access, or null if it is not here.
	 */
	String declaringClass(String owner, String name, String descriptor) {
		for (ClassInfo info = classInfo(owner); info != null; info = classInfo(info.superName)) {
			if (info.members.contains(name + descriptor)) {
				return info.name;
			}
		}
		return null;
	}

	static final class ClassInfo {
		final String name;
		final String superName;
		final boolean isPublic;
		final boolean isInterface;
		final boolean isEnum;
		/** Whether the class has static fields, but for compile-time constants, or a static initializer. */
		final boolean isStateful;
		/** Names and descriptors of the fields and methods of the class. */
		final Set<String> members = new HashSet<>();
		/** The classes that the class refers to, also by name in strings, e.g. for Class.forName. */
		final Set<String> references = new HashSet<>();

		ClassInfo(byte[] bytes) {
			ClassReader reader = new ClassReader(bytes);
			name = reader.getClassName();
			superName = reader.getSuperName() == null ? "" : reader.getSuperName();
			isPublic = (reader.getAccess() & Opcodes.ACC_PUBLIC) != 0;
			isInterface = (reader.getAccess() & Opcodes.ACC_INTERFACE) != 0;
			isEnum = (reader.getAccess() & Opcodes.ACC_ENUM) != 0;
			boolean[] stateful = {false};
			reader.accept(new ClassVisitor(Opcodes.ASM9) {
				@Override
				public FieldVisitor visitField(int access, String name, String descriptor, String signature, Object value) {
					members.add(name + descriptor);
					if ((access & Opcodes.ACC_STATIC) != 0 && ((access & Opcodes.ACC_FINAL) == 0 || value == null)) {
						stateful[0] = true;
					}
					return null;
				}

				@Override
				public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions) {
					members.add(name + descriptor);
					if (name.equals("<clinit>")) {
						stateful[0] = true;
					}
					return null;
				}
			}, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
			isStateful = stateful[0];
			char[] buffer = new char[reader.getMaxStringLength()];
			for (int i = 1; i < reader.getItemCount(); i++) {
				int offset = reader.getItem(i);
				if (offset > 0 && (bytes[offset - 1] == 7 || bytes[offset - 1] == 8)) {
					references.add(reader.readUTF8(offset, buffer).replace('.', '/'));
				}
			}
		}
	}

	URL getUrl(String name) {
		if (!files.containsKey(name)) {
			return null;
		}
		try {
			if (location.isDirectory()) {
				return new File(location, name).toURI().toURL();
			}
			return URI.create("jar:" + location.toURI() + "!/" + name).toURL();
		} catch (MalformedURLException e) {
			throw new IllegalStateException(e);
		}
	}
}
