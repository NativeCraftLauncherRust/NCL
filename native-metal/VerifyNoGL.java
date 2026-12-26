// SPDX-License-Identifier: GPL-2.0-or-later
import java.util.*;
import java.util.jar.*;
import java.io.*;
import ncl.*;
import org.objectweb.asm.*;

// Offline verification against user-supplied, unmodified vanilla 1.16.5.
public final class VerifyNoGL {
    private static final FrameAgent first=new FrameAgent();
    private static final MetalOnly second=new MetalOnly();
    private static int classes, calls, windows;
    private static final Set<String> unsupported=new TreeSet<>();
    private static void audit(String name, InputStream stream) throws Exception {
        ByteArrayOutputStream data=new ByteArrayOutputStream();
        try(InputStream src=stream) {
            byte[] buf=new byte[16384];
            for(int n;(n=src.read(buf))!=-1;) data.write(buf,0,n);
        }
        byte[] bytes=data.toByteArray();
        byte[] hooked=first.transform(null,name,null,null,bytes);
        if(hooked!=null) bytes=hooked;
        byte[] replaced=second.transform(null,name,null,null,bytes);
        if(replaced!=null) bytes=replaced;
        classes++;
        new ClassReader(bytes).accept(new ClassVisitor(Opcodes.ASM9) {
            @Override public MethodVisitor visitMethod(int a,String m,String d,String s,String[] e) {
                return new MethodVisitor(Opcodes.ASM9) {
                    String literal;
                    public void visitLdcInsn(Object v) { literal=String.valueOf(v); }
                    void check(String owner,String fn,String desc) {
                        if(owner.startsWith("org/lwjgl/opengl/") ||
                           (owner.equals("org/lwjgl/glfw/GLFW") && fn.matches("glfw(.*Context.*|Swap.*|GetProcAddress)")))
                            throw new AssertionError(name+"."+m+" still calls "+owner+"."+fn);
                        if(fn.equals("glfwCreateWindow")) windows++;
                        if(owner.equals("ncl/NativeState") && desc.startsWith("(")) {
                            calls++;
                            if(fn.equals("unsupported")) unsupported.add(literal);
                            for(java.lang.reflect.Method method:NativeState.class.getDeclaredMethods())
                                if(method.getName().equals(fn) && Type.getMethodDescriptor(method).equals(desc)) return;
                            throw new AssertionError("missing "+fn+desc);
                        }
                    }
                    public void visitMethodInsn(int op,String o,String fn,String desc,boolean itf) { check(o,fn,desc); }
                    public void visitFieldInsn(int op,String o,String f,String t) { check(o,f,t); }
                    public void visitInvokeDynamicInsn(String fn,String desc,Handle b,Object... args) {
                        for(Object value:args) if(value instanceof Handle) {
                            Handle h=(Handle)value; check(h.getOwner(),h.getName(),h.getDesc());
                        }
                    }
                };
            }
        },ClassReader.SKIP_DEBUG);
    }
    public static void main(String[] args) throws Exception {
        System.setProperty("ncl.direct","true");
        System.setProperty("ncl.only","true");
        System.setProperty("ncl.stats","true");
        try(JarFile jar=new JarFile(args[0])) {
            for(JarEntry e:Collections.list(jar.entries())) if(e.getName().endsWith(".class"))
                audit(e.getName().substring(0,e.getName().length()-6),jar.getInputStream(e));
        }
        for(String name:new String[]{"Direct","Monitor","Present","Uploads","NativeState"})
            audit("ncl/"+name,VerifyNoGL.class.getResourceAsStream("/ncl/"+name+".class"));
        if(windows!=1 || calls<50) throw new AssertionError("wrong client");
        System.out.println("PASS: "+classes+" classes, "+calls+" state calls, no direct LWJGL GL calls");
        System.out.println("Unsupported calls: "+unsupported);
    }
}
