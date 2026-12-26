// SPDX-License-Identifier: GPL-2.0-or-later
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;

public final class GraphicsSmoke {
    public static void main(String[] args) {
        GLFW.glfwSetErrorCallback((code, desc) ->
            System.err.println(org.lwjgl.system.MemoryUtil.memUTF8(desc)));
        if (!GLFW.glfwInit()) throw new IllegalStateException("GLFW init");
        try {
            long window = GLFW.glfwCreateWindow(320, 200, "NCL smoke", 0, 0);
            if (window == 0) throw new IllegalStateException("GLFW window");
            GLFW.glfwMakeContextCurrent(window);
            GL.createCapabilities();
            System.out.println("NCL renderer: " + GL11.glGetString(GL11.GL_RENDERER));
            GL11.glClearColor(0.25f, 0.5f, 0.75f, 1f);
            GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
            GLFW.glfwSwapBuffers(window);
            if (GL11.glGetError() != GL11.GL_NO_ERROR) throw new IllegalStateException("GL error");
            GLFW.glfwDestroyWindow(window);
        } finally {
            GLFW.glfwTerminate();
        }
    }
}
