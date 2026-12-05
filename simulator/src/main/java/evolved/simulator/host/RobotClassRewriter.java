package evolved.simulator.host;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Rewrites the classes of robots, so that they are deterministic and quiet in the simulator:
 * <ul>
 * <li>{@code Math.random()}, {@code StrictMath.random()} and {@code robocode.util.Utils.getRandom()} are replaced with
 * the methods of {@link RobotRandom}.</li>
 * <li>{@code new java.util.Random()} is replaced with {@code new java.util.Random(RobotRandom.nextSeed())}.</li>
 * <li>{@code System.out} and {@code System.err} are replaced with the streams of {@link RobotConsole}.</li>
 * <li>{@code StringBuffer.lastIndexOf(String, int)} is replaced with the faster, but equivalent for these robots,
 * {@link RobotStrings#lastIndexOf} in the classes of {@link RobotStrings#APPEND_ONLY}.</li>
 * </ul>
 * And so that the classes can be used for one battle after another, as if they were loaded anew for each battle: a
 * class with static state (static fields or a static initializer) gets its static initializer moved into a method,
 * which is run again, after setting the static fields back to their default values, when the class is first used in
 * a new battle (see {@link RobotClassLoader#startBattle()}). A class is used in a battle where the JVM would initialize
 * it if it was loaded anew: before {@code new}, and before accessing a static field or calling a static method of the
 * class. Hence, the static initializers run at the same moments, e.g. draw the same random numbers, as with a new
 * class loader.
 */
final class RobotClassRewriter {

	private static final String RANDOM = "evolved/simulator/host/RobotRandom";
	private static final String CONSOLE = "evolved/simulator/host/RobotConsole";
	private static final String STRINGS = "evolved/simulator/host/RobotStrings";

	static final String CHECK = "$evolved$check";
	private static final String REINITIALIZE = "$evolved$reinitialize";
	private static final String INITIALIZER = "$evolved$initializer";
	private static final String BATTLE = "$evolved$battle";

	// Classes without any of these strings in their constant pool need no rewriting for randomness or output.
	private static final String[] MARKERS = { "java/lang/Math", "java/lang/StrictMath", "robocode/util/Utils",
			"java/util/Random", "java/lang/System", "java/lang/StringBuffer" };

	private RobotClassRewriter() {
	}

	static byte[] rewrite(byte[] classFile, RobotSource source) {
		if (!source.hasStatefulClasses() && !containsMarker(classFile)) {
			return classFile;
		}
		ClassReader reader = new ClassReader(classFile);
		String className = reader.getClassName();
		int version = ((classFile[6] & 0xFF) << 8) | (classFile[7] & 0xFF);
		boolean reinitialized = source.isReinitialized(className);
		RobotSource.ClassInfo info = source.classInfo(className);
		List<String[]> staticFields = new ArrayList<>();
		boolean[] hasInitializer = {false};
		// Rewritten methods need a bigger stack for the seed, the rest are copied as they are.
		ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
		reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
			@Override
			public FieldVisitor visitField(int access, String name, String descriptor, String signature, Object value) {
				if (reinitialized && (access & Opcodes.ACC_STATIC) != 0
						&& ((access & Opcodes.ACC_FINAL) == 0 || value == null)) {
					staticFields.add(new String[] { name, descriptor });
					// Set again outside of the static initializer.
					access &= ~Opcodes.ACC_FINAL;
				}
				return super.visitField(access, name, descriptor, signature, value);
			}

			@Override
			public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
					String[] exceptions) {
				if (reinitialized && name.equals("<clinit>")) {
					hasInitializer[0] = true;
					name = INITIALIZER;
					access = Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC | Opcodes.ACC_SYNTHETIC;
				}
				return new Rewriter(super.visitMethod(access, name, descriptor, signature, exceptions), source,
						className);
			}

			@Override
			public void visitEnd() {
				if (reinitialized) {
					addReinitialization(cv, className, source.isReinitialized(info.superName) ? info.superName : null,
							staticFields, hasInitializer[0], version >= Opcodes.V1_6);
				}
				super.visitEnd();
			}
		}, 0);
		return writer.toByteArray();
	}

	private static void addReinitialization(ClassVisitor cv, String className, String superName,
			List<String[]> staticFields, boolean hasInitializer, boolean hasFrames) {
		cv.visitField(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC | Opcodes.ACC_SYNTHETIC, BATTLE, "I", null, null)
				.visitEnd();

		// The static initializer: the class is initialized for the current battle.
		MethodVisitor mv = cv.visitMethod(Opcodes.ACC_STATIC, "<clinit>", "()V", null, null);
		mv.visitCode();
		initialize(mv, className, superName, hasInitializer);
		mv.visitInsn(Opcodes.RETURN);
		mv.visitMaxs(0, 0);
		mv.visitEnd();

		// Initializes the class again, if it was initialized in an earlier battle.
		mv = cv.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_SYNTHETIC, CHECK, "()V", null, null);
		mv.visitCode();
		mv.visitFieldInsn(Opcodes.GETSTATIC, className, BATTLE, "I");
		mv.visitFieldInsn(Opcodes.GETSTATIC, RobotClassLoader.GENERATION, "value", "I");
		Label initialized = new Label();
		mv.visitJumpInsn(Opcodes.IF_ICMPEQ, initialized);
		mv.visitMethodInsn(Opcodes.INVOKESTATIC, className, REINITIALIZE, "()V", false);
		mv.visitLabel(initialized);
		if (hasFrames) {
			mv.visitFrame(Opcodes.F_SAME, 0, null, 0, null);
		}
		mv.visitInsn(Opcodes.RETURN);
		mv.visitMaxs(0, 0);
		mv.visitEnd();

		mv = cv.visitMethod(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC | Opcodes.ACC_SYNTHETIC, REINITIALIZE, "()V", null,
				null);
		mv.visitCode();
		for (String[] field : staticFields) {
			switch (Type.getType(field[1]).getSort()) {
			case Type.OBJECT:
			case Type.ARRAY:
				mv.visitInsn(Opcodes.ACONST_NULL);
				break;
			case Type.LONG:
				mv.visitInsn(Opcodes.LCONST_0);
				break;
			case Type.FLOAT:
				mv.visitInsn(Opcodes.FCONST_0);
				break;
			case Type.DOUBLE:
				mv.visitInsn(Opcodes.DCONST_0);
				break;
			default:
				mv.visitInsn(Opcodes.ICONST_0);
			}
			mv.visitFieldInsn(Opcodes.PUTSTATIC, className, field[0], field[1]);
		}
		initialize(mv, className, superName, hasInitializer);
		mv.visitInsn(Opcodes.RETURN);
		mv.visitMaxs(0, 0);
		mv.visitEnd();
	}

	private static void initialize(MethodVisitor mv, String className, String superName, boolean hasInitializer) {
		mv.visitFieldInsn(Opcodes.GETSTATIC, RobotClassLoader.GENERATION, "value", "I");
		mv.visitFieldInsn(Opcodes.PUTSTATIC, className, BATTLE, "I");
		// Like the JVM, initialize the superclass first.
		if (superName != null) {
			mv.visitMethodInsn(Opcodes.INVOKESTATIC, superName, CHECK, "()V", false);
		}
		if (hasInitializer) {
			mv.visitMethodInsn(Opcodes.INVOKESTATIC, className, INITIALIZER, "()V", false);
		}
	}

	private static boolean containsMarker(byte[] classFile) {
		String text = new String(classFile, StandardCharsets.ISO_8859_1);
		for (String marker : MARKERS) {
			if (text.contains(marker)) {
				return true;
			}
		}
		return false;
	}

	private static final class Rewriter extends MethodVisitor {

		private final RobotSource source;
		private final String className;
		private final boolean appendOnly;

		Rewriter(MethodVisitor next, RobotSource source, String className) {
			super(Opcodes.ASM9, next);
			this.source = source;
			this.className = className;
			this.appendOnly = Arrays.asList(RobotStrings.APPEND_ONLY).contains(className);
		}

		/** Initializes the class again for the current battle where the JVM would initialize it. */
		private void checkInitialized(String owner, String member) {
			String declaring = member == null ? owner : source.declaringClass(owner, member, "");
			if (declaring == null || !source.isReinitialized(declaring)) {
				return;
			}
			RobotSource.ClassInfo info = source.classInfo(declaring);
			if (!info.isPublic && !samePackage(declaring, className)) {
				// Not accessible from here, but through the given class, which is initialized then as well.
				if (!source.isReinitialized(owner)) {
					return;
				}
				declaring = owner;
			}
			super.visitMethodInsn(Opcodes.INVOKESTATIC, declaring, CHECK, "()V", false);
		}

		private static boolean samePackage(String a, String b) {
			return a.substring(0, Math.max(0, a.lastIndexOf('/'))).equals(b.substring(0, Math.max(0, b.lastIndexOf('/'))));
		}

		@Override
		public void visitTypeInsn(int opcode, String type) {
			if (opcode == Opcodes.NEW) {
				checkInitialized(type, null);
			}
			super.visitTypeInsn(opcode, type);
		}

		@Override
		public void visitMethodInsn(int opcode, String owner, String name, String descriptor, boolean isInterface) {
			if (opcode == Opcodes.INVOKESTATIC && !isInterface) {
				checkInitialized(owner, name + descriptor);
			}
			if (opcode == Opcodes.INVOKESTATIC && name.equals("random") && descriptor.equals("()D")
					&& (owner.equals("java/lang/Math") || owner.equals("java/lang/StrictMath"))) {
				super.visitMethodInsn(Opcodes.INVOKESTATIC, RANDOM, "random", "()D", false);
			} else if (opcode == Opcodes.INVOKESTATIC && owner.equals("robocode/util/Utils") && name.equals("getRandom")
					&& descriptor.equals("()Ljava/util/Random;")) {
				super.visitMethodInsn(Opcodes.INVOKESTATIC, RANDOM, "getRandom", descriptor, false);
			} else if (opcode == Opcodes.INVOKESPECIAL && owner.equals("java/util/Random") && name.equals("<init>")
					&& descriptor.equals("()V")) {
				super.visitMethodInsn(Opcodes.INVOKESTATIC, RANDOM, "nextSeed", "()J", false);
				super.visitMethodInsn(Opcodes.INVOKESPECIAL, owner, name, "(J)V", false);
			} else if (opcode == Opcodes.INVOKEVIRTUAL && appendOnly && owner.equals("java/lang/StringBuffer")
					&& name.equals("lastIndexOf") && descriptor.equals("(Ljava/lang/String;I)I")) {
				super.visitMethodInsn(Opcodes.INVOKESTATIC, STRINGS, "lastIndexOf",
						"(Ljava/lang/StringBuffer;Ljava/lang/String;I)I", false);
			} else {
				super.visitMethodInsn(opcode, owner, name, descriptor, isInterface);
			}
		}

		@Override
		public void visitFieldInsn(int opcode, String owner, String name, String descriptor) {
			if (opcode == Opcodes.GETSTATIC || opcode == Opcodes.PUTSTATIC) {
				checkInitialized(owner, name + descriptor);
			}
			if (opcode == Opcodes.GETSTATIC && owner.equals("java/lang/System")
					&& (name.equals("out") || name.equals("err"))) {
				super.visitFieldInsn(opcode, CONSOLE, name, descriptor);
			} else {
				super.visitFieldInsn(opcode, owner, name, descriptor);
			}
		}
	}
}
