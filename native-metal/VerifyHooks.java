// SPDX-License-Identifier: GPL-2.0-or-later
// Offline verification against a separately installed vanilla 1.16.5 client.
import java.io.*;
import java.util.*;
import java.util.jar.JarFile;
import org.objectweb.asm.*;
import ncl.FrameAgent;

public final class VerifyHooks {
    private static void check(JarFile jar, String name, String... calls) throws Exception {
        List<String> pending = new ArrayList<>(Arrays.asList(calls));
        ByteArrayOutputStream input = new ByteArrayOutputStream();
        try (InputStream src = jar.getInputStream(jar.getJarEntry(name+".class"))) {
            byte[] buf = new byte[8192];
            for (int n; (n=src.read(buf))!=-1;) input.write(buf,0,n);
        }
        byte[] out = new FrameAgent().transform(null,name,null,null,input.toByteArray());
        if (out==null) throw new AssertionError(name);
        new ClassReader(out).accept(new ClassVisitor(Opcodes.ASM9) {
            @Override public MethodVisitor visitMethod(int access,String m,String desc,String sig,String[] ex) {
                return new MethodVisitor(Opcodes.ASM9) {
                    @Override public void visitMethodInsn(int opcode,String owner,String fn,String type,boolean iface) {
                        if (!owner.startsWith("ncl/")) return;
                        if (!pending.remove(fn) || (fn.equals("begin") && !desc.equals("(FJZ)V")))
                            throw new AssertionError(name+"."+m+desc+" -> "+fn);
                        try {
                            Class<?> target=Class.forName(owner.replace('/','.'),false,VerifyHooks.class.getClassLoader());
                            for (java.lang.reflect.Method method:target.getDeclaredMethods())
                                if (fn.equals(method.getName()) && type.equals(Type.getMethodDescriptor(method)) &&
                                    java.lang.reflect.Modifier.isPublic(method.getModifiers()) &&
                                    java.lang.reflect.Modifier.isStatic(method.getModifiers())) return;
                        } catch (ClassNotFoundException e) { throw new AssertionError(e); }
                        throw new AssertionError(owner+"."+fn+type);
                    }
                };
            }
        },0);
        if (!pending.isEmpty()) throw new AssertionError(name+" missing "+pending);
    }
    public static void main(String[] args) throws Exception {
        System.setProperty("ncl.direct","true");
        System.setProperty("ncl.stats","true");
        try (JarFile jar=new JarFile(args[0])) {
            check(jar,"dzz","begin","world");
            check(jar,"djz","loading");
            check(jar,"dzu","panorama","panorama");
            check(jar,"dem","glTexImage2D","glTexSubImage2D","glCopyTexSubImage2D","glDeleteTextures",
                  "glDeleteTextures","glBufferData","glDeleteBuffers");
            check(jar,"dfi","draw");
            check(jar,"dfp","vbo");
            check(jar,"deg","capture");
        }
        System.out.println("PASS: 1.16.5 menu, panorama, upload, world and presentation hook descriptors");
    }
}
