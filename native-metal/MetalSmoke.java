// SPDX-License-Identifier: GPL-2.0-or-later
package ncl;

import java.nio.*;
import java.nio.file.*;
import org.lwjgl.glfw.GLFW;
import static ncl.NativeState.*;

public final class MetalSmoke {
    public static void main(String[] args) throws Exception {
        if (!GLFW.glfwInit()) throw new AssertionError("GLFW init");
        java.lang.reflect.Method open=Class.forName("dez").getMethod("open");
        open.setAccessible(true);
        long window=(Long)open.invoke(null);
        if (window==0 || GLFW.glfwGetWindowAttrib(window,GLFW.GLFW_CLIENT_API)!=GLFW.GLFW_NO_API ||
                GLFW.glfwGetCurrentContext()!=0) throw new AssertionError("GL context created");
        int id=glGenFramebuffers();
        glBindFramebuffer(0x8d40,id);
        int tex=glGenTextures();
        glBindTexture(3553,tex);
        glFramebufferTexture2D(0x8d40,0x8ce0,3553,tex,0);
        if (glCheckFramebufferStatus(0x8d40)!=0x8cd5) throw new AssertionError("framebuffer");
        Uploads.glTexImage2D(3553,0,6408,1,1,0,6408,5121,null);
        ByteBuffer pixels=ByteBuffer.allocateDirect(4);
        pixels.putInt(0,-1);
        Uploads.glTexSubImage2D(3553,0,0,0,1,1,6408,5121,org.lwjgl.system.MemoryUtil.memAddress(pixels));
        glEnable(3553);
        glEnable(2929);
        glDepthFunc(515);
        glEnableClientState(32884);
        glEnableClientState(32888);
        int vbo=glGenBuffers();
        glBindBuffer(34962,vbo);
        ByteBuffer verts=ByteBuffer.allocateDirect(80).order(ByteOrder.nativeOrder());
        for(int i=0;i<4;i++) verts.putFloat(i==0||i==3?-1:1).putFloat(i<2?-1:1)
            .putFloat(0).putFloat(0).putFloat(0);
        verts.flip();
        Uploads.glBufferData(34962,verts,35044);
        glVertexPointer(3,5126,20,0);
        glTexCoordPointer(2,5126,20,12);
        glColor4f(1,0,0,1);
        glMatrixMode(5888);
        glTranslatef(2,0,0);
        glPushMatrix();
        glRotatef(90,0,0,1);
        glPopMatrix();
        glMatrixMode(5889);
        glOrtho(1,3,-1,1,-1,1);
        ByteBuffer frame=ByteBuffer.allocateDirect(2048);
        Direct.start(frame,id,854,480);
        glClearColor(1,0,0,1);
        glClear(16384);
        glTexParameteri(3553,10240,9729);
        glAlphaFunc(516,0.5f);
        glEnable(3008);
        Direct.vbo(7,0,4);
        if (frame.getInt(8)!=1 || frame.getInt(16)!=6 || frame.getInt(4)!=0xff0000ff || frame.getInt(20)!=(291|8|3584|4096|(128<<13)|(4<<21)) ||
            frame.getFloat(80)!=2 || frame.getFloat(144)!=-2 || frame.getFloat(160)!=-1 ||
            frame.getFloat(184)!=1 || frame.getFloat(188)!=0 || frame.getInt(400)!=-1)
            throw new AssertionError("matrix, depth, upload or vertex packet");
        glBindBuffer(34962,0);
        long base=org.lwjgl.system.MemoryUtil.memAddress(verts);
        glVertexPointer(3,5126,20,base);
        glTexCoordPointer(2,5126,20,base+12);
        Direct.draw(7,0,4,verts);
        if(frame.getInt(8)!=2 || frame.getInt(412)!=0 || frame.getInt(416)!=1)
            throw new AssertionError("client draw");
        Uploads.glDeleteTextures(tex);
        Uploads.glDeleteBuffers(vbo);
        if (Uploads.image(tex)!=null || glGetInteger(32873)!=0) throw new AssertionError("delete");
        for(String line:Files.readAllLines(Paths.get("/proc/self/maps")))
            if(line.contains("liblwjgl_opengl") || line.contains("/libGL.so") ||
               line.contains("/libGLX") || line.contains("/libEGL") || line.contains("_dri.so"))
                throw new AssertionError("unexpected GL mapping "+line);
        GLFW.glfwDestroyWindow(window);
        GLFW.glfwTerminate();
        System.out.println("PASS: GLFW_NO_API, no GL driver mapped, client + VBO, matrices, texture upload and deletion");
    }
}
