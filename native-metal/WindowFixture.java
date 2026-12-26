// SPDX-License-Identifier: GPL-2.0-or-later
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL;

// CI-only fixture matching the vanilla window class name. Never packaged.
class dez {
    public static long open() {
        GLFW.glfwDefaultWindowHints();
        long w=GLFW.glfwCreateWindow(320,200,"NCL no-context test",0,0);
        GLFW.glfwMakeContextCurrent(w);
        GL.createCapabilities();
        GLFW.glfwSwapInterval(1);
        return w;
    }
}
