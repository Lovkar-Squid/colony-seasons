import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.Opcodes;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Test tool of chunk SN1: writes BakedQuad with its fields open, the way the game's loader opens them for Domum Ornamentum
 * (its access transformer), into the folder named on the command line, which then goes first on the class path. Without it
 * a plain JVM refuses to run Domum Ornamentum's model code.
 */
public final class OpenQuads {
    private OpenQuads() {
    }

    public static void main(final String[] args) throws Exception {
        final String name = "net/minecraft/client/renderer/block/model/BakedQuad.class";
        try (InputStream in = OpenQuads.class.getClassLoader().getResourceAsStream(name)) {
            final ClassWriter out = new ClassWriter(0);
            new ClassReader(in).accept(new ClassVisitor(Opcodes.ASM9, out) {
                @Override
                public FieldVisitor visitField(final int access, final String field, final String type, final String signature, final Object value) {
                    final int open = access & ~(Opcodes.ACC_PRIVATE | Opcodes.ACC_PROTECTED | Opcodes.ACC_FINAL) | Opcodes.ACC_PUBLIC;
                    return super.visitField(open, field, type, signature, value);
                }
            }, 0);
            final Path file = Path.of(args[0]).resolve(name);
            Files.createDirectories(file.getParent());
            Files.write(file, out.toByteArray());
        }
    }
}
