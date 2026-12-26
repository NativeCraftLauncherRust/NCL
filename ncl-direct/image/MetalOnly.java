// SPDX-License-Identifier: GPL-2.0-or-later
package ncl;

import java.lang.instrument.ClassFileTransformer;
import java.security.ProtectionDomain;
import java.util.*;
import org.objectweb.asm.*;
import static org.objectweb.asm.Opcodes.*;

// Second pass after the 1.16.5 draw hooks. Only these vanilla classes call
// LWJGL GL or context functions. The offline audit checks the entire client.
public final class MetalOnly implements ClassFileTransformer {
    private static final String GLFW="org/lwjgl/glfw/GLFW", STATE="ncl/NativeState";
    private static final Set<String> classes=new HashSet<>(Arrays.asList(
        "com/mojang/blaze3d/platform/GLX","com/mojang/blaze3d/systems/RenderSystem",
        "del","dem","dem$c","dex","dez","ncl/Direct","ncl/Uploads","ncl/Present","ncl/Monitor"));
    private final Set<String> supported=new HashSet<>();
    public MetalOnly() {
        for(java.lang.reflect.Method m:NativeState.class.getDeclaredMethods())
            if(java.lang.reflect.Modifier.isPublic(m.getModifiers()))
                supported.add(m.getName()+Type.getMethodDescriptor(m));
    }

    @Override public byte[] transform(ClassLoader loader,String name,Class<?> cls,ProtectionDomain pd,byte[] bytes) {
        if(!classes.contains(name)) return null;
        ClassReader input=new ClassReader(bytes);
        ClassWriter output=new ClassWriter(input,ClassWriter.COMPUTE_MAXS);
        input.accept(new ClassVisitor(ASM9,output) {
            @Override public MethodVisitor visitMethod(int flags,String method,String desc,String sig,String[] ex) {
                return new MethodVisitor(ASM9,super.visitMethod(flags,method,desc,sig,ex)) {
                    private void discard(String descriptor) {
                        Type[] args=Type.getArgumentTypes(descriptor);
                        for(int i=args.length-1;i>=0;i--) mv.visitInsn(args[i].getSize()==2?POP2:POP);
                    }
                    @Override public void visitFieldInsn(int op,String owner,String field,String type) {
                        if(op==GETFIELD && owner.equals("org/lwjgl/opengl/GLCapabilities") && type.equals("Z")) {
                            mv.visitInsn(POP);
                            // Select the core framebuffer dispatch table. No GL capabilities object exists.
                            mv.visitInsn(field.equals("OpenGL30")?ICONST_1:ICONST_0);
                        } else super.visitFieldInsn(op,owner,field,type);
                    }
                    @Override public void visitMethodInsn(int op,String owner,String fn,String d,boolean iface) {
                        if(owner.equals(GLFW)) {
                            if(fn.equals("glfwCreateWindow")) {
                                mv.visitLdcInsn(0x22001); // GLFW_CLIENT_API
                                mv.visitInsn(ICONST_0); // GLFW_NO_API
                                mv.visitMethodInsn(INVOKESTATIC,GLFW,"glfwWindowHint","(II)V",false);
                            } else if(fn.equals("glfwSwapBuffers")) {
                                mv.visitMethodInsn(INVOKESTATIC,STATE,"swap",d,false);
                                return;
                            } else if(fn.equals("glfwMakeContextCurrent") || fn.equals("glfwSwapInterval")) {
                                discard(d);
                                return;
                            } else if(fn.equals("glfwGetCurrentContext")) {
                                mv.visitInsn(LCONST_0);
                                return;
                            }
                        }
                        if(op!=INVOKESTATIC || !owner.startsWith("org/lwjgl/opengl/")) {
                            super.visitMethodInsn(op,owner,fn,d,iface);
                            return;
                        }
                        if(fn.equals("getCapabilities") || fn.equals("createCapabilities")) {
                            discard(d);
                            mv.visitInsn(ACONST_NULL);
                            return;
                        }
                        if(name.equals("dex") && fn.equals("glTexImage2D")) {
                            mv.visitMethodInsn(INVOKESTATIC,"ncl/Uploads",fn,d,false);
                            return;
                        }
                        String key=fn.endsWith("EXT")?fn.substring(0,fn.length()-3):fn;
                        if(supported.contains(key+d)) {
                            mv.visitMethodInsn(INVOKESTATIC,STATE,key,d,false);
                            return;
                        }
                        discard(d);
                        // Uploads owns the data already. Never duplicate it in a GL driver.
                        if(name.equals("ncl/Uploads") && Type.getReturnType(d).getSort()==Type.VOID) return;
                        mv.visitLdcInsn(fn);
                        mv.visitMethodInsn(INVOKESTATIC,STATE,"unsupported","(Ljava/lang/String;)V",false);
                        // Optional shader, debug and readback features are unavailable.
                        switch(Type.getReturnType(d).getSort()) {
                            case Type.VOID: break;
                            case Type.OBJECT:
                                if(d.endsWith("Ljava/lang/String;")) mv.visitLdcInsn("Unsupported by NCL Metal");
                                else mv.visitInsn(ACONST_NULL);
                                break;
                            case Type.LONG: mv.visitInsn(LCONST_0); break;
                            case Type.FLOAT: mv.visitInsn(FCONST_0); break;
                            case Type.DOUBLE: mv.visitInsn(DCONST_0); break;
                            default: mv.visitInsn(fn.endsWith("Location")?ICONST_M1:ICONST_0);
                        }
                    }
                };
            }
        },0);
        return output.toByteArray();
    }
}
