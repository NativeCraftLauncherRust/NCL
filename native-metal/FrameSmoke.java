// SPDX-License-Identifier: GPL-2.0-or-later
package ncl;

import java.nio.ByteBuffer;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.*;

public final class FrameSmoke {
    public static void main(String[] args) {
        if (!GLFW.glfwInit()) throw new AssertionError();
        long window = GLFW.glfwCreateWindow(320, 200, "NCL transfer", 0, 0);
        if (window == 0) throw new AssertionError();
        GLFW.glfwMakeContextCurrent(window);
        GL.createCapabilities();
        final int w=854, h=480;
        int tex=GL11.glGenTextures();
        GL11.glBindTexture(GL11.GL_TEXTURE_2D,tex);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D,0,GL11.GL_RGBA8,w,h,0,GL11.GL_RGBA,GL11.GL_UNSIGNED_BYTE,0L);
        int fbo=GL30.glGenFramebuffers();
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER,fbo);
        GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER,GL30.GL_COLOR_ATTACHMENT0,GL11.GL_TEXTURE_2D,tex,0);
        GL11.glClearColor(1,0,0,1);
        GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
        GL11.glEnable(GL11.GL_SCISSOR_TEST);
        GL11.glScissor(0,h/2,w,h/2);
        GL11.glClearColor(0,0,1,1);
        GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
        GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,0);
        GL11.glPixelStorei(GL11.GL_PACK_ROW_LENGTH,42);
        ByteBuffer out=ByteBuffer.allocateDirect(w*h*4);
        Present.read(fbo,w,h,out);
        if(out.get(0)!=-1 || out.get(2)!=0 || out.get(out.capacity()-2)!=-1 ||
           GL11.glGetInteger(GL11.GL_PACK_ROW_LENGTH)!=42 ||
           GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING)!=0 || GL11.glGetError()!=0)
            throw new AssertionError("Frame pixels or state restoration failed");
        Present.capture(out,out,fbo,w,h);
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER,fbo);
        GL11.glDisable(GL11.GL_SCISSOR_TEST);
        GL11.glPixelStorei(GL11.GL_PACK_ROW_LENGTH,0);
        GL11.glClearColor(0,0,0,1);
        GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        int atlas=GL11.glGenTextures();
        GL11.glBindTexture(GL11.GL_TEXTURE_2D,atlas);
        ByteBuffer pixels=ByteBuffer.allocateDirect(4);
        pixels.putInt(0,-1);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D,0,GL11.GL_RGBA8,1,1,0,GL11.GL_RGBA,GL11.GL_UNSIGNED_BYTE,pixels);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_MIN_FILTER,GL11.GL_NEAREST);
        ByteBuffer vertices=ByteBuffer.allocateDirect(128).order(java.nio.ByteOrder.nativeOrder());
        for (int i=0;i<4;i++) {
            vertices.position(i*32);
            vertices.putFloat(i==0||i==3?-1:1).putFloat(i<2?-1:1).putFloat(0)
                .putInt(-1).putFloat(0).putFloat(0);
        }
        vertices.clear();
        GL11.glEnableClientState(GL11.GL_VERTEX_ARRAY);
        GL11.glEnableClientState(GL11.GL_COLOR_ARRAY);
        GL11.glEnableClientState(GL11.GL_TEXTURE_COORD_ARRAY);
        GL11.glVertexPointer(3,GL11.GL_FLOAT,32,vertices);
        vertices.position(12);
        GL11.glColorPointer(4,GL11.GL_UNSIGNED_BYTE,32,vertices);
        vertices.position(16);
        GL11.glTexCoordPointer(2,GL11.GL_FLOAT,32,vertices);
        vertices.clear();
        ByteBuffer packet=ByteBuffer.allocateDirect(2048);
        Direct.start(packet,fbo,w,h);
        Direct.draw(GL11.GL_QUADS,0,4,vertices);
        int vbo=GL15.glGenBuffers();
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER,vbo);
        GL15.glBufferData(GL15.GL_ARRAY_BUFFER,vertices,GL15.GL_STATIC_DRAW);
        GL11.glVertexPointer(3,GL11.GL_FLOAT,32,0L);
        GL11.glColorPointer(4,GL11.GL_UNSIGNED_BYTE,32,12L);
        GL11.glTexCoordPointer(2,GL11.GL_FLOAT,32,16L);
        Direct.vbo(GL11.GL_QUADS,0,4);
        Present.read(fbo,w,h,out);
        if (out.get(0)!=0 || packet.getInt(8)!=2 || packet.getInt(16)!=6 ||
            packet.getFloat(32)!=-1 || packet.getInt(272)!=-1 ||
            packet.getInt(284)!=0 || packet.getInt(288)!=1 || GL11.glGetError()!=0)
            throw new AssertionError("direct packet or unexpected Mesa draw");
        GL11.glDrawArrays(GL11.GL_QUADS,0,4);
        Present.read(fbo,w,h,out);
        if (out.get(0)!=-1) throw new AssertionError("Mesa control did not draw");
        System.out.println("PASS: client + VBO quads bypass Mesa, shared texture and GL control");
        GLFW.glfwDestroyWindow(window);
        GLFW.glfwTerminate();
        System.out.println("PASS: 854x480 LWJGL framebuffer read, pack state and fallback");
    }
}
