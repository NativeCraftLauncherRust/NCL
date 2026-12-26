// SPDX-License-Identifier: GPL-2.0-or-later
package ncl;

import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.security.ProtectionDomain;
import org.objectweb.asm.*;

public final class FrameAgent implements ClassFileTransformer {
    public static void premain(String options, Instrumentation instrumentation) {
        try {
            instrumentation.addTransformer(new FrameAgent());
        } catch (LinkageError | RuntimeException error) {
            System.err.println("NCL: instrumentation unavailable, keeping original presentation");
        }
    }

    @Override public byte[] transform(ClassLoader loader, String name, Class<?> type,
                                      ProtectionDomain domain, byte[] bytes) {
        if (!"deg".equals(name)) return null;
        ClassReader reader = new ClassReader(bytes);
        ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
        boolean[] found = {false};
        reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
            @Override public MethodVisitor visitMethod(int access, String method, String descriptor,
                                                        String signature, String[] exceptions) {
                MethodVisitor original = super.visitMethod(access, method, descriptor, signature, exceptions);
                if (!method.equals("e") || !descriptor.equals("(IIZ)V") ||
                    (access & Opcodes.ACC_STATIC) != 0) return original;
                found[0] = true;
                return new MethodVisitor(Opcodes.ASM9, original) {
                    @Override public void visitCode() {
                        super.visitCode();
                        // Only instrument the render-thread blit. Keep the original intact.
                        visitVarInsn(Opcodes.ALOAD, 0);
                        visitMethodInsn(Opcodes.INVOKESTATIC, "djz", "C", "()Ldjz;", false);
                        visitMethodInsn(Opcodes.INVOKEVIRTUAL, "djz", "f", "()Ldeg;", false);
                        for (String field : new String[]{"f", "c", "d"}) {
                            visitVarInsn(Opcodes.ALOAD, 0);
                            visitFieldInsn(Opcodes.GETFIELD, "deg", field, "I");
                        }
                        visitMethodInsn(Opcodes.INVOKESTATIC, "ncl/Present", "capture",
                            "(Ljava/lang/Object;Ljava/lang/Object;III)V", false);
                    }
                };
            }
        }, 0);
        if (!found[0]) return null;
        System.err.println("NCL: 1.16.5 RenderTarget blit connected");
        return writer.toByteArray();
    }
}
