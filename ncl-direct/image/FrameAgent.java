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
            if (Boolean.getBoolean("ncl.only")) {
                instrumentation.addTransformer(new MetalOnly());
                System.err.println("NCL Metal only: GLFW_NO_API backend installed");
            }
            if (Boolean.getBoolean("ncl.stats")) Monitor.start();
        } catch (LinkageError | RuntimeException error) {
            if (Boolean.getBoolean("ncl.only")) throw error;
            System.err.println("NCL: instrumentation unavailable, keeping original presentation");
        }
    }

    @Override public byte[] transform(ClassLoader loader, String name, Class<?> type,
                                      ProtectionDomain domain, byte[] bytes) {
        if ((Boolean.getBoolean("ncl.direct") && ("dzu".equals(name) || "dem".equals(name) || "dfp".equals(name) || "dfi".equals(name) || "dzz".equals(name)))
            || (Boolean.getBoolean("ncl.stats") && ("djz".equals(name) || "dzz".equals(name)))) {
            ClassReader input = new ClassReader(bytes);
            ClassWriter output = new ClassWriter(input, ClassWriter.COMPUTE_MAXS);
            input.accept(new ClassVisitor(Opcodes.ASM9, output) {
                @Override public MethodVisitor visitMethod(int access, String method, String desc,
                                                           String signature, String[] exceptions) {
                    MethodVisitor mv = super.visitMethod(access, method, desc, signature, exceptions);
                    return new MethodVisitor(Opcodes.ASM9, mv) {
                        private void panorama(boolean active) {
                            if (name.equals("dzu") && method.equals("a") && desc.equals("(Ldjz;FFF)V")) {
                                mv.visitInsn(active ? Opcodes.ICONST_1 : Opcodes.ICONST_0);
                                mv.visitMethodInsn(Opcodes.INVOKESTATIC,"ncl/Direct","panorama","(Z)V",false);
                            }
                        }
                        @Override public void visitInsn(int opcode) {
                            if (opcode==Opcodes.RETURN || opcode==Opcodes.ATHROW) panorama(false);
                            super.visitInsn(opcode);
                        }
                        @Override public void visitCode() {
                            super.visitCode();
                            panorama(true);
                            if (name.equals("djz") && method.equals("a") &&
                                desc.equals("(Ljava/lang/String;Lgn$b;Ljava/util/function/Function;Lcom/mojang/datafixers/util/Function4;ZLdjz$a;)V"))
                                mv.visitMethodInsn(Opcodes.INVOKESTATIC,"ncl/Monitor","loading","()V",false);
                            if (name.equals("dzz") && method.equals("a") && desc.equals("(FJLdfm;)V")) {
                                if (Boolean.getBoolean("ncl.stats"))
                                    mv.visitMethodInsn(Opcodes.INVOKESTATIC,"ncl/Monitor","world","()V",false);
                            }
                            if (name.equals("dzz") && method.equals("a") && desc.equals("(FJZ)V")
                                && Boolean.getBoolean("ncl.direct")) {
                                for (String field : new String[]{"f","c","d"}) {
                                    mv.visitMethodInsn(Opcodes.INVOKESTATIC,"djz","C","()Ldjz;",false);
                                    mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL,"djz","f","()Ldeg;",false);
                                    mv.visitFieldInsn(Opcodes.GETFIELD,"deg",field,"I");
                                }
                                mv.visitMethodInsn(Opcodes.INVOKESTATIC,"ncl/Direct","begin","(III)V",false);
                            }
                        }
                        @Override public void visitMethodInsn(int op,String owner,String fn,String sig,boolean itf) {
                            if (name.equals("dem") && op==Opcodes.INVOKESTATIC && owner.startsWith("org/lwjgl/opengl/GL")) {
                                switch (fn+sig) {
                                    case "glBufferData(ILjava/nio/ByteBuffer;I)V":
                                    case "glDeleteBuffers(I)V":
                                    case "glTexImage2D(IIIIIIIILjava/nio/IntBuffer;)V":
                                    case "glTexSubImage2D(IIIIIIIIJ)V":
                                    case "glCopyTexSubImage2D(IIIIIIII)V":
                                    case "glDeleteTextures(I)V":
                                    case "glDeleteTextures([I)V":
                                        mv.visitMethodInsn(op,"ncl/Uploads",fn,sig,false);
                                        return;
                                }
                            }
                            if (op==Opcodes.INVOKESTATIC && sig.equals("(III)V")) {
                                if (name.equals("dfp") && owner.equals("com/mojang/blaze3d/systems/RenderSystem")
                                    && fn.equals("drawArrays")) {
                                    mv.visitMethodInsn(op,"ncl/Direct","vbo",sig,false);
                                    return;
                                }
                                if (name.equals("dfi") && desc.equals("(Ljava/nio/ByteBuffer;ILdfr;I)V")
                                    && owner.equals("dem") && fn.equals("f")) {
                                    mv.visitVarInsn(Opcodes.ALOAD,0);
                                    mv.visitMethodInsn(op,"ncl/Direct","draw","(IIILjava/nio/ByteBuffer;)V",false);
                                    return;
                                }
                            }
                            super.visitMethodInsn(op,owner,fn,sig,itf);
                        }
                    };
                }
            },0);
            return output.toByteArray();
        }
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
