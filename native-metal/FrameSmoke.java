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
        GLFW.glfwDestroyWindow(window);
        GLFW.glfwTerminate();
        System.out.println("PASS: 854x480 LWJGL framebuffer read, pack state and fallback");
    }
}
