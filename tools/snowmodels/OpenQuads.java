import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Function;

/**
 * Test tool of chunk SN1: writes two classes of the game the way other mods change them when it starts, into the folder
 * named on the command line, which then goes first on the class path:
 * <ul>
 * <li>BakedQuad with its fields open, as for Domum Ornamentum (its access transformer). Without it a plain JVM refuses to
 * run Domum Ornamentum's model code.</li>
 * <li>BakedModel with the question {@code isVanillaAdapter()}, answered with yes, as Fabric's rendering API adds it (its
 * mixin; Sodium brings that API along).</li>
 * </ul>
 */
public final class OpenQuads {
    private OpenQuads() {
    }

    public static void main(final String[] args) throws Exception {
        final Path folder = Path.of(args[0]);
        write(folder, "net/minecraft/client/renderer/block/model/BakedQuad.class", out -> new ClassVisitor(Opcodes.ASM9, out) {
            @Override
            public FieldVisitor visitField(final int access, final String field, final String type, final String signature, final Object value) {
                final int open = access & ~(Opcodes.ACC_PRIVATE | Opcodes.ACC_PROTECTED | Opcodes.ACC_FINAL) | Opcodes.ACC_PUBLIC;
                return super.visitField(open, field, type, signature, value);
            }
        });
        write(folder, "net/minecraft/client/resources/model/BakedModel.class", out -> new ClassVisitor(Opcodes.ASM9, out) {
            @Override
            public void visitEnd() {
                final MethodVisitor yes = super.visitMethod(Opcodes.ACC_PUBLIC, "isVanillaAdapter", "()Z", null, null);
                yes.visitCode();
                yes.visitInsn(Opcodes.ICONST_1);
                yes.visitInsn(Opcodes.IRETURN);
                yes.visitMaxs(1, 1);
                yes.visitEnd();
                super.visitEnd();
            }
        });
    }

    private static void write(final Path folder, final String name, final Function<ClassVisitor, ClassVisitor> change) throws IOException {
        try (InputStream in = OpenQuads.class.getClassLoader().getResourceAsStream(name)) {
            final ClassWriter out = new ClassWriter(0);
            new ClassReader(in).accept(change.apply(out), 0);
            final Path file = folder.resolve(name);
            Files.createDirectories(file.getParent());
            Files.write(file, out.toByteArray());
        }
    }
}
